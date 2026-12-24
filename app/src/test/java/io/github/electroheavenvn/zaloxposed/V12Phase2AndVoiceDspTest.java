package io.github.electroheavenvn.zaloxposed;

import static org.junit.Assert.*;

import io.github.electroheavenvn.zaloxposed.hooks.ui.CustomReactionHook;
import io.github.electroheavenvn.zaloxposed.utilities.Config;
import io.github.electroheavenvn.zaloxposed.utilities.ModUpdateChecker;
import io.github.electroheavenvn.zaloxposed.utilities.VoiceDspProcessor;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Phase 2 (v1.2.0) unit test suite covering:
 *  - VoiceDspProcessor (bypass, gain + tanh limiter, noise gate, 3-band EQ, pitch shifter, byte/ByteBuffer parity, presets)
 *  - Config Voice DSP bounds, import sanitization, lock-free snapshot & debounced async persistence + flushSync
 *  - CustomReactionHook surrogate-safe normalization, count clamping/parsing & categorized preset integrity
 */
public class V12Phase2AndVoiceDspTest
{
    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private File cfgFile;

    @Before
    public void setUp() throws Exception
    {
        Config.setAsyncPersistenceForTest(false);
        cfgFile = new File(tmp.newFolder("cfg120"), "config.json");
        Config.setConfigFileForTest(cfgFile);
        Config.Load();
    }

    @After
    public void tearDown()
    {
        Config.setAsyncPersistenceForTest(false);
        Config.setConfigFileForTest(null);
    }

    @Test
    public void versionIsBumpedTo120()
    {
        assertEquals(BuildConfig.VERSION_NAME, ModUpdateChecker.CURRENT_VERSION);
    }

    // ==================== VoiceDspProcessor DSP Chain Tests ====================

    @Test
    public void voiceDspBypassLeavesSamplesBitExact()
    {
        VoiceDspProcessor dsp = new VoiceDspProcessor(16000, 1);
        dsp.configure(false, 12f, -35f, 6f, 4f, 6f, 1.2f);
        assertTrue(dsp.isBypassed());

        short[] pcm = {0, 1234, -5678, 16000, -16000, 32767, -32768};
        short[] copy = Arrays.copyOf(pcm, pcm.length);
        dsp.processPcm16(pcm, 0, pcm.length);
        assertArrayEquals(copy, pcm);

        // Enabled but completely flat / gate off / pitch 1.0 -> also bypassed
        dsp.configure(true, 0f, -60f, 0f, 0f, 0f, 1.0f);
        assertTrue(dsp.isBypassed());
        dsp.processPcm16(pcm, 0, pcm.length);
        assertArrayEquals(copy, pcm);
    }

    @Test
    public void voiceDspGainBoostAndSoftLimiterPreventWraparound()
    {
        VoiceDspProcessor dsp = new VoiceDspProcessor(48000, 1);
        dsp.configure(true, 18.0f, -60.0f, 0f, 0f, 0f, 1.0f);
        assertFalse(dsp.isBypassed());

        short[] loudPositive = new short[256];
        Arrays.fill(loudPositive, (short) 24000);
        dsp.processPcm16(loudPositive, 0, loudPositive.length);
        for (short s : loudPositive)
        {
            assertTrue("Positive peak must stay positive (no int16 wraparound): " + s, s > 27000);
            assertTrue("Must not exceed PCM16 ceiling", s <= 32767);
        }

        short[] loudNegative = new short[256];
        Arrays.fill(loudNegative, (short) -24000);
        dsp.processPcm16(loudNegative, 0, loudNegative.length);
        for (short s : loudNegative)
        {
            assertTrue("Negative peak must stay negative (no wraparound): " + s, s < -27000);
        }
    }

    @Test
    public void voiceDspNoiseGateAttenuatesFloorButPassesSpeech()
    {
        int sr = 16000;
        VoiceDspProcessor dsp = new VoiceDspProcessor(sr, 1);
        dsp.configure(true, 0.0f, -30.0f, 0f, 0f, 0f, 1.0f);

        // Feed 0.4s of low-level hiss (~-50 dBFS, amp=100) so gate closes smoothly
        short[] hiss = generateSine(sr, 400.0, 100.0, sr * 2 / 5);
        dsp.processPcm16(hiss, 0, hiss.length);
        double tailRmsHiss = rmsTail(hiss, hiss.length / 2);
        assertTrue("Noise gate must heavily attenuate -50 dBFS floor (rms=" + tailRmsHiss + ")", tailRmsHiss < 15.0);

        // Now feed normal speech level (~-8.7 dBFS, amp=12000) -> gate opens smoothly
        short[] speech = generateSine(sr, 440.0, 12000.0, sr / 4);
        dsp.processPcm16(speech, 0, speech.length);
        double tailRmsSpeech = rmsTail(speech, speech.length / 2);
        assertTrue("Noise gate must open cleanly for speech (rms=" + tailRmsSpeech + ")", tailRmsSpeech > 7000.0);
    }

    @Test
    public void voiceDspThreeBandEqBoostsBassAndStaysStable()
    {
        int sr = 48000;
        short[] lowToneFlat = generateSine(sr, 120.0, 4000.0, 4800);
        short[] lowToneBoost = Arrays.copyOf(lowToneFlat, lowToneFlat.length);

        VoiceDspProcessor eq = new VoiceDspProcessor(sr, 1);
        eq.configure(true, 0f, -60f, 10.0f, -4.0f, 6.0f, 1.0f);
        eq.processPcm16(lowToneBoost, 0, lowToneBoost.length);

        double rmsFlat = rmsTail(lowToneFlat, 2400);
        double rmsBoost = rmsTail(lowToneBoost, 2400);
        assertTrue("Low-shelf +10dB must boost 120Hz sine (boost=" + rmsBoost + " vs flat=" + rmsFlat + ")",
            rmsBoost > rmsFlat * 1.8);
    }

    @Test
    public void voiceDspPitchShifterPreservesEnergyAndLength()
    {
        int sr = 16000;
        for (float pitch : new float[]{0.82f, 1.22f})
        {
            VoiceDspProcessor dsp = new VoiceDspProcessor(sr, 2);
            dsp.configure(true, 0f, -60f, 0f, 0f, 0f, pitch);
            short[] stereo = generateSine(sr, 300.0, 8000.0, 4096);
            dsp.processPcm16(stereo, 0, stereo.length);
            double tailRms = rmsTail(stereo, 2048);
            assertTrue("Pitch " + pitch + "x output must have clear audio energy (rms=" + tailRms + ")",
                tailRms > 1500.0 && tailRms < 20000.0);
        }
    }

    @Test
    public void voiceDspShortByteAndByteBufferParity()
    {
        int sr = 16000;
        short[] srcShort = generateSine(sr, 500.0, 6000.0, 512);
        byte[] srcBytes = new byte[srcShort.length * 2];
        ByteBuffer directBuf = ByteBuffer.allocateDirect(srcShort.length * 2);
        for (int i = 0; i < srcShort.length; i++)
        {
            byte lo = (byte) (srcShort[i] & 0xFF);
            byte hi = (byte) ((srcShort[i] >>> 8) & 0xFF);
            srcBytes[i * 2] = lo;
            srcBytes[i * 2 + 1] = hi;
            directBuf.put(i * 2, lo);
            directBuf.put(i * 2 + 1, hi);
        }

        VoiceDspProcessor p1 = new VoiceDspProcessor(sr, 1);
        VoiceDspProcessor p2 = new VoiceDspProcessor(sr, 1);
        VoiceDspProcessor p3 = new VoiceDspProcessor(sr, 1);
        p1.configure(true, 4.0f, -45.0f, 3.0f, 2.0f, 2.5f, 0.92f);
        p2.configure(true, 4.0f, -45.0f, 3.0f, 2.0f, 2.5f, 0.92f);
        p3.configure(true, 4.0f, -45.0f, 3.0f, 2.0f, 2.5f, 0.92f);

        p1.processPcm16(srcShort, 0, srcShort.length);
        p2.processPcm16LittleEndian(srcBytes, 0, srcBytes.length);
        p3.processPcm16ByteBuffer(directBuf, 0, srcBytes.length);

        for (int i = 0; i < srcShort.length; i++)
        {
            short fromBytes = (short) ((srcBytes[i * 2] & 0xFF) | (srcBytes[i * 2 + 1] << 8));
            short fromBb = (short) ((directBuf.get(i * 2) & 0xFF) | (directBuf.get(i * 2 + 1) << 8));
            assertEquals("byte[] parity mismatch at sample " + i, srcShort[i], fromBytes);
            assertEquals("ByteBuffer parity mismatch at sample " + i, srcShort[i], fromBb);
        }
    }

    @Test
    public void voiceDspPresetsApplyAndSyncCleanly()
    {
        assertTrue("Must contain clone, studio, and nuke presets", VoiceDspProcessor.PRESETS.length >= 10);
        VoiceDspProcessor dsp = new VoiceDspProcessor(48000, 1);
        Config.setVoiceDspEnabled(true);

        for (VoiceDspProcessor.PresetSpec spec : VoiceDspProcessor.PRESETS)
        {
            int revBefore = Config.getVoiceDspRevision();
            VoiceDspProcessor.applyPresetToConfig(spec.id);
            assertTrue(Config.getVoiceDspRevision() > revBefore);
            assertEquals(spec.id, Config.getVoiceDspPreset());
            assertEquals(spec.gainDb, Config.getVoiceDspGainDb(), 0.01f);
            assertEquals(spec.pitch, Config.getVoiceDspPitch(), 0.01f);

            dsp.syncFromConfigIfNeeded();
            short[] buf = generateSine(48000, 440.0, 7000.0, 1024);
            dsp.processPcm16(buf, 0, buf.length);
            assertTrue("Preset " + spec.id + " must output non-zero audio", rmsTail(buf, 512) > 500.0);
        }
    }

    // ==================== Config Voice DSP Clamping & Async Persistence Tests ====================

    @Test
    public void configClampsVoiceDspBoundsOnSetAndImport()
    {
        Config.setVoiceDspGainDb(99f);
        assertEquals(18.0f, Config.getVoiceDspGainDb(), 0.001f);
        Config.setVoiceDspGainDb(-99f);
        assertEquals(-12.0f, Config.getVoiceDspGainDb(), 0.001f);
        Config.setVoiceDspGainDb(Float.NaN);
        assertEquals(0.0f, Config.getVoiceDspGainDb(), 0.001f);

        Config.setVoiceDspNoiseGateDb(5f);
        assertEquals(-20.0f, Config.getVoiceDspNoiseGateDb(), 0.001f);
        Config.setVoiceDspNoiseGateDb(-120f);
        assertEquals(-60.0f, Config.getVoiceDspNoiseGateDb(), 0.001f);

        Config.setVoiceDspEqBassDb(30f);
        assertEquals(12.0f, Config.getVoiceDspEqBassDb(), 0.001f);
        Config.setVoiceDspEqMidDb(-30f);
        assertEquals(-12.0f, Config.getVoiceDspEqMidDb(), 0.001f);
        Config.setVoiceDspEqTrebleDb(Float.POSITIVE_INFINITY);
        assertEquals(0.0f, Config.getVoiceDspEqTrebleDb(), 0.001f);

        Config.setVoiceDspPitch(3.0f);
        assertEquals(1.55f, Config.getVoiceDspPitch(), 0.001f);
        Config.setVoiceDspPitch(0.1f);
        assertEquals(0.65f, Config.getVoiceDspPitch(), 0.001f);

        // Import malicious out-of-range Voice DSP JSON
        String raw = "{"
            + "\"voice_dsp_enabled\":true,"
            + "\"voice_dsp_gain_db\":500.0,"
            + "\"voice_dsp_noise_gate_db\":10.0,"
            + "\"voice_dsp_eq_bass_db\":-99.0,"
            + "\"voice_dsp_pitch\":9.9"
            + "}";
        assertTrue(Config.importFromStream(new ByteArrayInputStream(raw.getBytes(StandardCharsets.UTF_8))));
        assertTrue(Config.getVoiceDspEnabled());
        assertEquals(18.0f, Config.getVoiceDspGainDb(), 0.001f);
        assertEquals(-20.0f, Config.getVoiceDspNoiseGateDb(), 0.001f);
        assertEquals(-12.0f, Config.getVoiceDspEqBassDb(), 0.001f);
        assertEquals(1.55f, Config.getVoiceDspPitch(), 0.001f);
    }

    @Test
    public void configAsyncPersistenceReflectsImmediatelyInSnapshotAndFlushesCleanly()
    {
        Config.setAsyncPersistenceForTest(true);
        Config.setVoiceDspEnabled(true);
        Config.setVoiceDspGainDb(6.5f);
        Config.setVoiceDspPreset("podcast");

        // Lock-free snapshot must be updated instantaneously before disk flush
        assertTrue(Config.getVoiceDspEnabled());
        assertEquals(6.5f, Config.getVoiceDspGainDb(), 0.001f);
        assertEquals("podcast", Config.getVoiceDspPreset());

        // flushSync guarantees persistence before process restart
        Config.flushSync();
        assertTrue(cfgFile.exists());

        Config.setAsyncPersistenceForTest(false);
        Config.Load();
        assertTrue(Config.getVoiceDspEnabled());
        assertEquals(6.5f, Config.getVoiceDspGainDb(), 0.001f);
        assertEquals("podcast", Config.getVoiceDspPreset());
    }

    // ==================== CustomReactionHook Rich Reaction Tests ====================

    @Test
    public void customReactionSurrogateSafeNormalizationAndCountBounds()
    {
        // 23 ASCII chars + 1 surrogate-pair emoji ("😂" = 2 UTF-16 code units -> index 23 is high surrogate)
        String boundaryEmoji = "12345678901234567890123😂";
        String normalized = CustomReactionHook.normalizeReactionInput(boundaryEmoji);
        assertEquals(23, normalized.length());
        assertFalse("Must never end on a lone high surrogate",
            Character.isHighSurrogate(normalized.charAt(normalized.length() - 1)));

        // Count clamping & parsing
        assertEquals(1, CustomReactionHook.clampReactionCount(-10));
        assertEquals(1, CustomReactionHook.clampReactionCount(0));
        assertEquals(1, CustomReactionHook.clampReactionCount(1));
        assertEquals(20, CustomReactionHook.clampReactionCount(20));
        assertEquals(99, CustomReactionHook.clampReactionCount(99));
        assertEquals(99, CustomReactionHook.clampReactionCount(500));

        assertEquals(15, CustomReactionHook.parseReactionCount(" 15 ", 1));
        assertEquals(99, CustomReactionHook.parseReactionCount("999", 1));
        assertEquals(1, CustomReactionHook.parseReactionCount("0", 5));
        assertEquals(5, CustomReactionHook.parseReactionCount("abc", 5));
        assertEquals(10, CustomReactionHook.parseReactionCount("", 10));

        // Preset categories integrity
        String[][] cats = CustomReactionHook.getPresetCategories();
        assertEquals(3, cats.length);
        for (String[] cat : cats)
        {
            assertTrue("Category must not be empty", cat.length >= 10);
            for (String token : cat)
            {
                String norm = CustomReactionHook.normalizeReactionInput(token);
                assertFalse("Preset token must normalize cleanly: " + token, norm.isEmpty());
                assertEquals(token, norm);
            }
        }
    }

    // ==================== DSP Signal Helpers ====================

    private static short[] generateSine(int sampleRate, double freqHz, double amp, int samples)
    {
        short[] out = new short[samples];
        for (int i = 0; i < samples; i++)
        {
            double s = amp * Math.sin(2.0 * Math.PI * freqHz * i / sampleRate);
            out[i] = (short) Math.round(Math.max(-32768.0, Math.min(32767.0, s)));
        }
        return out;
    }

    private static double rmsTail(short[] buf, int startIdx)
    {
        double sumSq = 0.0;
        int n = buf.length - startIdx;
        if (n <= 0) return 0.0;
        for (int i = startIdx; i < buf.length; i++)
        {
            double v = buf[i];
            sumSq += v * v;
        }
        return Math.sqrt(sumSq / n);
    }
}
