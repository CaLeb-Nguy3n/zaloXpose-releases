package io.github.electroheavenvn.zaloxposed;

import static org.junit.Assert.*;

import io.github.electroheavenvn.zaloxposed.utilities.Config;
import io.github.electroheavenvn.zaloxposed.utilities.HookHealthRegistry;
import io.github.electroheavenvn.zaloxposed.utilities.MediaRecorderDspSession;
import io.github.electroheavenvn.zaloxposed.utilities.ModUpdateChecker;
import io.github.electroheavenvn.zaloxposed.utilities.VoiceDspProcessor;
import io.github.electroheavenvn.zaloxposed.utilities.ZaloResolver;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

/**
 * Phase 3 (v1.3.0) unit test suite verifying:
 *  - Voice Clone DSP modes: Woman, Man, Boy, Encrypted Synth (distinct spectral signatures & stability)
 *  - NUKE VOICE (Discord loud mic): massive sub-bass boom, mic static/rumble injection, brickwall clipping without int16 wraparound
 *  - Stacking NUKE VOICE on top of Voice Clone modes
 *  - Config Phase 3 Voice Clone / Nuke clamping & JSON import sanitization
 *  - HookHealthRegistry diagnostics & ZaloResolver centralized class lookup
 */
public class V13Phase3VoiceMorphAndUiTest
{
    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    @Before
    public void setUp() throws Exception
    {
        Config.setAsyncPersistenceForTest(false);
        File cfg = new File(tmp.newFolder("cfg130"), "config.json");
        Config.setConfigFileForTest(cfg);
        Config.Load();
        HookHealthRegistry.clearForTest();
        ZaloResolver.clearCacheForTest();
    }

    @After
    public void tearDown()
    {
        Config.setAsyncPersistenceForTest(false);
        Config.setConfigFileForTest(null);
        HookHealthRegistry.clearForTest();
        ZaloResolver.clearCacheForTest();
    }

    @Test
    public void versionIsBumpedTo130AndClonePresetsExist()
    {
        assertEquals(BuildConfig.VERSION_NAME, ModUpdateChecker.CURRENT_VERSION);
        assertNotNull(VoiceDspProcessor.findPreset("woman"));
        assertNotNull(VoiceDspProcessor.findPreset("man"));
        assertNotNull(VoiceDspProcessor.findPreset("boy"));
        assertNotNull(VoiceDspProcessor.findPreset("synth_encrypted"));
        assertNotNull(VoiceDspProcessor.findPreset("nuke"));
        assertEquals(VoiceDspProcessor.MODE_WOMAN, VoiceDspProcessor.findPreset("woman").voiceMode);
        assertEquals(VoiceDspProcessor.MODE_MAN, VoiceDspProcessor.findPreset("man").voiceMode);
        assertEquals(VoiceDspProcessor.MODE_BOY, VoiceDspProcessor.findPreset("boy").voiceMode);
        assertEquals(VoiceDspProcessor.MODE_SYNTH_ENCRYPTED, VoiceDspProcessor.findPreset("synth_encrypted").voiceMode);
        assertTrue(VoiceDspProcessor.findPreset("nuke").nukeEnabled);
    }

    @Test
    public void voiceCloneModesProduceDistinctSpectralProfiles()
    {
        int sr = 48000;
        // Low chest frequency (160 Hz) vs bright vocal formant frequency (2800 Hz)
        short[] lowSrc = generateSine(sr, 160.0, 5000.0, 4800);
        short[] highSrc = generateSine(sr, 2800.0, 5000.0, 4800);

        double manLow = runModeRms(sr, VoiceDspProcessor.MODE_MAN, lowSrc);
        double manHigh = runModeRms(sr, VoiceDspProcessor.MODE_MAN, highSrc);

        double womanLow = runModeRms(sr, VoiceDspProcessor.MODE_WOMAN, lowSrc);
        double womanHigh = runModeRms(sr, VoiceDspProcessor.MODE_WOMAN, highSrc);

        double boyLow = runModeRms(sr, VoiceDspProcessor.MODE_BOY, lowSrc);
        double boyHigh = runModeRms(sr, VoiceDspProcessor.MODE_BOY, highSrc);

        double manRatio = manHigh / Math.max(1.0, manLow);
        double womanRatio = womanHigh / Math.max(1.0, womanLow);
        double boyRatio = boyHigh / Math.max(1.0, boyLow);

        assertTrue("Woman clone must brighten high/low ratio far above Man clone (woman=" + womanRatio + ", man=" + manRatio + ")",
            womanRatio > manRatio * 2.5);
        assertTrue("Boy clone must have an even brighter high/low ratio than Man clone (boy=" + boyRatio + ", man=" + manRatio + ")",
            boyRatio > manRatio * 3.0);
        assertTrue("Man clone must preserve/boost low chest energy above Woman clone (manLow=" + manLow + ", womanLow=" + womanLow + ")",
            manLow > womanLow * 1.8);
    }

    @Test
    public void encryptedSynthTransformsVoiceWithRingModAndBitcrush()
    {
        int sr = 16000;
        short[] dry = generateSine(sr, 600.0, 9000.0, 2048);
        short[] wet = Arrays.copyOf(dry, dry.length);

        VoiceDspProcessor dsp = new VoiceDspProcessor(sr, 1);
        dsp.configure(true, 2.0f, -60.0f, 0f, 0f, 0f, 1.0f,
            VoiceDspProcessor.MODE_SYNTH_ENCRYPTED, 0.92f, false, 0.0f);
        dsp.processPcm16(wet, 0, wet.length);

        double rmsWet = rmsTail(wet, 512);
        assertTrue("Encrypted synth must produce clear audible signal (rms=" + rmsWet + ")", rmsWet > 2000.0);

        // Ensure signal was genuinely transformed (large RMS difference vs dry sine)
        double diffSum = 0.0;
        for (int i = 512; i < wet.length; i++)
        {
            double d = wet[i] - dry[i];
            diffSum += d * d;
        }
        double diffRms = Math.sqrt(diffSum / (wet.length - 512));
        assertTrue("Encrypted synth must strongly alter waveform texture (diffRms=" + diffRms + ")", diffRms > 3000.0);
    }

    @Test
    public void nukeVoiceProducesLoudOverdrivenBoomAndNoiseWithoutWraparound()
    {
        int sr = 16000;
        // 1. Even very quiet speech (amp=400, ~-38 dBFS) gets slammed near brickwall ceiling
        short[] quietSpeech = generateSine(sr, 180.0, 400.0, 4096);
        VoiceDspProcessor nukeMax = new VoiceDspProcessor(sr, 1);
        nukeMax.configure(true, 14.0f, -35.0f, 10.0f, 3.0f, 2.0f, 0.95f,
            VoiceDspProcessor.MODE_NORMAL, 0.0f, true, 1.0f);
        nukeMax.processPcm16(quietSpeech, 0, quietSpeech.length);

        double nukeRms = rmsTail(quietSpeech, 1024);
        assertTrue("NUKE VOICE must boost quiet speech into massive brickwall loudness (rms=" + nukeRms + ")",
            nukeRms > 20000.0);
        for (short s : quietSpeech)
        {
            assertTrue("Nuke brickwall must cap strictly within safe PCM16 bounds", Math.abs((int) s) <= 32550);
        }

        // 2. Digital silence must stay quiet (no roaring "vù vù" noise wall during pauses!)
        short[] silence = new short[2048];
        VoiceDspProcessor nukeSilence = new VoiceDspProcessor(sr, 1);
        nukeSilence.configure(true, 10.0f, -60.0f, 4.0f, 6.0f, 3.0f, 1.0f,
            VoiceDspProcessor.MODE_NORMAL, 0.0f, true, 0.85f);
        nukeSilence.processPcm16(silence, 0, silence.length);
        double silenceNormRms = rmsTail(silence, 512) / 32768.0;
        assertTrue("NUKE VOICE must keep silence quiet (< 0.08 normalized RMS, got " + silenceNormRms + ")",
            silenceNormRms < 0.08);

        // 3. Higher nukeIntensity yields louder output than low intensity on subtle speech
        short[] lowIntBuf = generateSine(sr, 300.0, 600.0, 2048);
        short[] highIntBuf = generateSine(sr, 300.0, 600.0, 2048);
        VoiceDspProcessor pLow = new VoiceDspProcessor(sr, 1);
        VoiceDspProcessor pHigh = new VoiceDspProcessor(sr, 1);
        pLow.configure(true, 0.0f, -60.0f, 0f, 0f, 0f, 1.0f, VoiceDspProcessor.MODE_NORMAL, 0f, true, 0.1f);
        pHigh.configure(true, 0.0f, -60.0f, 0f, 0f, 0f, 1.0f, VoiceDspProcessor.MODE_NORMAL, 0f, true, 1.0f);
        pLow.processPcm16(lowIntBuf, 0, lowIntBuf.length);
        pHigh.processPcm16(highIntBuf, 0, highIntBuf.length);
        assertTrue("High Nuke intensity must drive subtle speech louder than low intensity",
            rmsTail(highIntBuf, 512) > rmsTail(lowIntBuf, 512) * 2.0);
    }

    @Test
    public void nukeVoiceStacksSafelyWithAllCloneModes()
    {
        int sr = 16000;
        String[] modes = {
            VoiceDspProcessor.MODE_WOMAN,
            VoiceDspProcessor.MODE_MAN,
            VoiceDspProcessor.MODE_BOY,
            VoiceDspProcessor.MODE_SYNTH_ENCRYPTED
        };
        for (String mode : modes)
        {
            VoiceDspProcessor dsp = new VoiceDspProcessor(sr, 2);
            dsp.configure(true, 12.0f, -45.0f, 8.0f, 2.0f, 2.0f, 1.15f, mode, 0.9f, true, 0.9f);
            short[] stereo = generateSine(sr, 350.0, 5000.0, 2048);
            dsp.processPcm16(stereo, 0, stereo.length);
            double rms = rmsTail(stereo, 512);
            assertTrue("Nuke + " + mode + " must output loud bounded audio (rms=" + rms + ")",
                rms > 18000.0 && rms <= 32767.0);
        }
    }

    @Test
    public void configSanitizesPhase3VoiceMorphAndNukeKeys()
    {
        Config.setVoiceDspMode("WOMAN");
        assertEquals("woman", Config.getVoiceDspMode());
        Config.setVoiceDspMorphStrength(2.5f);
        assertEquals(1.0f, Config.getVoiceDspMorphStrength(), 0.001f);
        Config.setVoiceDspMorphStrength(-1.0f);
        assertEquals(0.0f, Config.getVoiceDspMorphStrength(), 0.001f);

        Config.setVoiceDspNukeEnabled(true);
        assertTrue(Config.getVoiceDspNukeEnabled());
        Config.setVoiceDspNukeIntensity(9.0f);
        assertEquals(1.0f, Config.getVoiceDspNukeIntensity(), 0.001f);
        Config.setVoiceDspNukeIntensity(Float.NaN);
        assertEquals(0.82f, Config.getVoiceDspNukeIntensity(), 0.001f);

        String raw = "{"
            + "\"voice_dsp_mode\":\"synth_encrypted\","
            + "\"voice_dsp_morph_strength\":5.0,"
            + "\"voice_dsp_nuke_enabled\":true,"
            + "\"voice_dsp_nuke_intensity\":-3.0"
            + "}";
        assertTrue(Config.importFromStream(new ByteArrayInputStream(raw.getBytes(StandardCharsets.UTF_8))));
        assertEquals("synth_encrypted", Config.getVoiceDspMode());
        assertEquals(1.0f, Config.getVoiceDspMorphStrength(), 0.001f);
        assertTrue(Config.getVoiceDspNukeEnabled());
        assertEquals(0.0f, Config.getVoiceDspNukeIntensity(), 0.001f);
    }

    @Test
    public void hookHealthRegistryAndZaloResolverBehaveDeterministically()
    {
        assertEquals(0, HookHealthRegistry.getTotalCount());
        HookHealthRegistry.report("anti_recall", "Chống thu hồi", "Anti-Recall", true, "1 handler");
        HookHealthRegistry.report("block_seen", "Ẩn đã xem", "Block Seen", false, "Method missing");
        HookHealthRegistry.report("voice_dsp", "Voice DSP", "Voice DSP", true, "AudioRecord PCM16");

        assertEquals(3, HookHealthRegistry.getTotalCount());
        assertEquals(2, HookHealthRegistry.getHealthyCount());
        assertEquals(1, HookHealthRegistry.getFailedCount());

        // Failed hooks sort first so warnings surface at the top of Diagnostics
        List<HookHealthRegistry.HookStatus> all = HookHealthRegistry.getAll();
        assertEquals(3, all.size());
        assertFalse(all.get(0).healthy);
        assertEquals("block_seen", all.get(0).id);

        // ZaloResolver handles unknown classloader safely and registers dynamic message classes
        assertNull(ZaloResolver.resolveMessageClass(getClass().getClassLoader(), null));
        ZaloResolver.registerMessageClass(String.class);
        assertEquals(String.class, ZaloResolver.getCachedMessageClass());
        assertTrue(ZaloResolver.isMessageClass(String.class));
        assertFalse(ZaloResolver.isMessageClass(int.class));
    }

    @Test
    public void mediaRecorderDspSessionAdtsHeaderAndEligibilityRules()
    {
        // Standard ADTS sampling frequency indices
        assertEquals(8, MediaRecorderDspSession.sampleRateToAdtsFreqIndex(16000));
        assertEquals(4, MediaRecorderDspSession.sampleRateToAdtsFreqIndex(44100));
        assertEquals(3, MediaRecorderDspSession.sampleRateToAdtsFreqIndex(48000));

        // 7-byte ADTS header for 16kHz mono AAC-LC payload of 128 bytes -> packetLen = 135
        byte[] hdr = new byte[7];
        MediaRecorderDspSession.writeAdtsHeader(hdr, 128, 16000, 1);
        assertEquals((byte) 0xFF, hdr[0]);
        assertEquals((byte) 0xF9, hdr[1]);
        // profile-1 = 1 (01), freqIdx = 8 (1000), chanCfg>>2 = 0 -> 01_1000_0 = 0x60
        assertEquals((byte) 0x60, hdr[2]);
        int decodedLen = ((hdr[3] & 0x03) << 11) | ((hdr[4] & 0xFF) << 3) | ((hdr[5] & 0xE0) >>> 5);
        assertEquals(135, decodedLen);
        assertEquals((byte) 0xFC, hdr[6]);

        // Eligibility: audio-only AAC_ADTS (6) and MPEG_4 (2) pass; video or AMR are skipped safely
        assertTrue(MediaRecorderDspSession.isEligibleConfig(true, false, 6, 3, true));
        assertTrue(MediaRecorderDspSession.isEligibleConfig(true, false, 2, 3, true));
        assertFalse(MediaRecorderDspSession.isEligibleConfig(true, true, 2, 3, true));
        assertFalse(MediaRecorderDspSession.isEligibleConfig(true, false, 3, 1, true));
        assertFalse(MediaRecorderDspSession.isEligibleConfig(false, false, 6, 3, true));
        assertFalse(MediaRecorderDspSession.isEligibleConfig(true, false, 6, 3, false));
    }

    private static double runModeRms(int sr, String mode, short[] src)
    {
        short[] copy = Arrays.copyOf(src, src.length);
        VoiceDspProcessor dsp = new VoiceDspProcessor(sr, 1);
        dsp.configure(true, 0.0f, -60.0f, 0f, 0f, 0f, 1.0f, mode, 0.9f, false, 0.0f);
        dsp.processPcm16(copy, 0, copy.length);
        return rmsTail(copy, copy.length / 2);
    }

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
