package io.github.electroheavenvn.zaloxposed.utilities;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Locale;

/**
 * Pure-Java real-time PCM16 Voice DSP, Voice Clone Morph & Nuke Loud-Mic engine.
 *
 * Processing chain per sample:
 *   1. Smooth RMS-like envelope follower + Noise Gate (bypassed during Nuke Voice)
 *   2. User 3-band Audio EQ Cookbook Biquad EQ (180 Hz / 2.2 kHz / 6.5 kHz)
 *   3. Dual-head Hann-windowed ring-buffer Pitch Shifter (0.65x .. 1.55x)
 *   4. Voice Clone / Morph Engine:
 *        - woman          : female vocal-tract formant shaper (+high-pass, chest scoop, F1/F2 brighten)
 *        - man            : deep baritone chest resonance shaper
 *        - boy            : youthful bright short-tract formant shaper
 *        - synth_encrypted: band-limited dual-carrier ring-modulator + metallic comb + 4-bit decimation
 *   5. NUKE VOICE (Discord Loud Mic overdrive):
 *        - 60 Hz DC/rumble high-pass filter so handling noise never saturates the clipper
 *        - Balanced loud-mic EQ: punchy bass boom (+4..+10.5 dB @ 180 Hz, +2..+6.5 dB @ 135 Hz)
 *          + speech presence boost (+4..+9 dB @ 2.4 kHz) so words cut cleanly through hard clip
 *        - Envelope-gated mic grit/crackle (quiet during pauses, crunchy only when speaking)
 *        - Adaptive loud-mic auto-leveler + zero-DC overdrive clipper (+/-0.985) + post DC blocker
 *   6. Output Gain (-12..+18 dB) + tanh soft limiter (when Nuke is off) preventing int16 wraparound
 */
public final class VoiceDspProcessor
{
    public static final String MODE_NORMAL = "normal";
    public static final String MODE_WOMAN = "woman";
    public static final String MODE_MAN = "man";
    public static final String MODE_BOY = "boy";
    public static final String MODE_SYNTH_ENCRYPTED = "synth_encrypted";

    public static final class PresetSpec
    {
        public final String id;
        public final String nameVi;
        public final String nameEn;
        public final String descVi;
        public final String descEn;
        public final String voiceMode;
        public final float morphStrength;
        public final boolean nukeEnabled;
        public final float nukeIntensity;
        public final float gainDb;
        public final float noiseGateDb;
        public final float bassDb;
        public final float midDb;
        public final float trebleDb;
        public final float pitch;
        public final boolean hwNs;
        public final boolean hwAec;
        public final boolean hwAgc;
        public final int accentRgb;
        public final boolean isCloneCard;

        PresetSpec(String id, String nameVi, String nameEn, String descVi, String descEn,
            String voiceMode, float morphStrength, boolean nukeEnabled, float nukeIntensity,
            float gainDb, float noiseGateDb,
            float bassDb, float midDb, float trebleDb,
            float pitch, boolean hwNs, boolean hwAec, boolean hwAgc,
            int accentRgb, boolean isCloneCard)
        {
            this.id = id;
            this.nameVi = nameVi;
            this.nameEn = nameEn;
            this.descVi = descVi;
            this.descEn = descEn;
            this.voiceMode = voiceMode;
            this.morphStrength = morphStrength;
            this.nukeEnabled = nukeEnabled;
            this.nukeIntensity = nukeIntensity;
            this.gainDb = gainDb;
            this.noiseGateDb = noiseGateDb;
            this.bassDb = bassDb;
            this.midDb = midDb;
            this.trebleDb = trebleDb;
            this.pitch = pitch;
            this.hwNs = hwNs;
            this.hwAec = hwAec;
            this.hwAgc = hwAgc;
            this.accentRgb = accentRgb;
            this.isCloneCard = isCloneCard;
        }
    }

    public static final PresetSpec[] PRESETS = {
        // ---- Voice Clone & Morph Profiles (2x2 featured grid in VoiceDspSheet) ----
        new PresetSpec("woman", "Giọng Phụ Nữ", "Woman Voice",
            "Pitch +1.26× · Formant nữ sáng thanh", "Pitch +1.26× · Bright female formants",
            MODE_WOMAN, 0.88f, false, 0.0f,
            3.0f, -46.0f, -2.5f, 2.0f, 3.5f, 1.26f, true, true, false, 0xEC4899, true),

        new PresetSpec("man", "Giọng Đàn Ông", "Man Voice",
            "Pitch 0.80× · Trầm dày, vang ấm nam tính", "Pitch 0.80× · Deep baritone chest resonance",
            MODE_MAN, 0.88f, false, 0.0f,
            3.5f, -46.0f, 4.5f, 0.5f, -2.0f, 0.80f, true, true, false, 0x2563EB, true),

        new PresetSpec("boy", "Giọng Cậu Bé", "Boy Voice",
            "Pitch +1.36× · Cao trong, trẻ trung", "Pitch +1.36× · High youthful vocal tract",
            MODE_BOY, 0.90f, false, 0.0f,
            2.5f, -46.0f, -4.0f, 3.0f, 4.0f, 1.36f, true, true, false, 0x10B981, true),

        new PresetSpec("synth_encrypted", "Tổng Hợp Mã Hoá", "Encrypted Synth",
            "Vocoder vòng kép · Biến giọng kỹ thuật số", "Dual-carrier vocoder · Scrambled cyber voice",
            MODE_SYNTH_ENCRYPTED, 0.92f, false, 0.0f,
            4.0f, -44.0f, -1.0f, 3.5f, 2.0f, 1.00f, true, true, false, 0x8B5CF6, true),

        // ---- Studio & Pro Tuning Presets ----
        new PresetSpec("natural", "Tự nhiên", "Natural",
            "Giữ nguyên giọng gốc sạch sẽ", "Transparent unmodified voice",
            MODE_NORMAL, 0.0f, false, 0.0f,
            0.0f, -60.0f, 0.0f, 0.0f, 0.0f, 1.00f, true, true, false, 0x38BDF8, false),

        new PresetSpec("studio", "Phòng thu", "Studio",
            "Cân bằng ấm sáng chuẩn mic condenser", "Balanced condenser studio curve",
            MODE_NORMAL, 0.0f, false, 0.0f,
            3.0f, -46.0f, 2.5f, 1.5f, 3.0f, 1.00f, true, true, false, 0x0EA5E9, false),

        new PresetSpec("podcast", "Podcast ấm", "Warm Podcast",
            "Dày tiếng gần mic, hạn chế tạp âm", "Warm proximity podcast tone",
            MODE_NORMAL, 0.0f, false, 0.0f,
            4.5f, -44.0f, 4.5f, 2.0f, 1.5f, 0.97f, true, true, true, 0xF59E0B, false),

        new PresetSpec("broadcast", "Rõ giọng", "Clear Call",
            "Cắt ù nền, đẩy rõ âm lời gọi thoại", "Cut rumble, boost speech clarity",
            MODE_NORMAL, 0.0f, false, 0.0f,
            5.0f, -40.0f, -2.0f, 4.0f, 3.5f, 1.00f, true, true, true, 0x06B6D4, false),

        new PresetSpec("deep", "Trầm ấm", "Deep Voice",
            "Hạ tông nhẹ, ấm áp không méo tiếng", "Subtle deep vocal warmth",
            MODE_MAN, 0.45f, false, 0.0f,
            2.5f, -46.0f, 5.0f, 0.0f, -1.5f, 0.86f, true, true, false, 0x3B82F6, false),

        new PresetSpec("bright", "Sáng / Cao", "Bright High",
            "Nâng tông nhẹ, giọng thoáng và rõ", "Light bright upward inflection",
            MODE_WOMAN, 0.40f, false, 0.0f,
            2.0f, -46.0f, -2.0f, 2.0f, 4.5f, 1.16f, true, true, false, 0xF472B6, false),

        // ---- NUKE VOICE (Discord Loud Mic) ----
        new PresetSpec("nuke", "NUKE VOICE", "NUKE VOICE",
            "Loud mic kiểu Discord · Rõ giọng, trầm lực & siêu to", "Discord loud-mic overdrive · Clear loud punchy clip",
            MODE_NORMAL, 0.0f, true, 0.85f,
            10.0f, -60.0f, 4.0f, 6.0f, 3.0f, 0.96f, false, false, false, 0xEF4444, false)
    };

    public static PresetSpec findPreset(String id)
    {
        if (id != null)
        {
            for (PresetSpec p : PRESETS)
            {
                if (p.id.equalsIgnoreCase(id.trim())) return p;
            }
        }
        return null;
    }

    public static String normalizeVoiceMode(String mode)
    {
        if (mode == null) return MODE_NORMAL;
        String low = mode.trim().toLowerCase(Locale.ROOT);
        switch (low)
        {
            case MODE_WOMAN:
            case MODE_MAN:
            case MODE_BOY:
            case MODE_SYNTH_ENCRYPTED:
                return low;
            default:
                return MODE_NORMAL;
        }
    }

    public static void applyPresetToConfig(String presetId)
    {
        PresetSpec p = findPreset(presetId);
        if (p == null) p = findPreset("natural");
        Config.setVoiceDspPreset(p.id);
        Config.setVoiceDspMode(p.voiceMode);
        Config.setVoiceDspMorphStrength(p.morphStrength);
        Config.setVoiceDspNukeEnabled(p.nukeEnabled);
        if (p.nukeEnabled)
        {
            Config.setVoiceDspNukeIntensity(p.nukeIntensity);
        }
        Config.setVoiceDspGainDb(p.gainDb);
        Config.setVoiceDspNoiseGateDb(p.noiseGateDb);
        Config.setVoiceDspEqBassDb(p.bassDb);
        Config.setVoiceDspEqMidDb(p.midDb);
        Config.setVoiceDspEqTrebleDb(p.trebleDb);
        Config.setVoiceDspPitch(p.pitch);
        Config.setVoiceDspHwNs(p.hwNs);
        Config.setVoiceDspHwAec(p.hwAec);
        Config.setVoiceDspHwAgc(p.hwAgc);
    }

    private static final int PITCH_BUF_SIZE = 1024;
    private static final int PITCH_BUF_MASK = PITCH_BUF_SIZE - 1;
    private static final float PITCH_WINDOW = 512.0f;
    private static final int COMB_BUF_SIZE = 1024;
    private static final int COMB_BUF_MASK = COMB_BUF_SIZE - 1;

    private static final class Biquad
    {
        double b0 = 1.0, b1 = 0.0, b2 = 0.0, a1 = 0.0, a2 = 0.0;
        double z1 = 0.0, z2 = 0.0;
        boolean bypass = true;

        void setBypass()
        {
            bypass = true;
        }

        void resetState()
        {
            z1 = 0.0;
            z2 = 0.0;
        }

        void configureHighPass(int sampleRate, double freqHz, double q)
        {
            double f = Math.max(20.0, Math.min(freqHz, sampleRate * 0.42));
            double w0 = 2.0 * Math.PI * f / sampleRate;
            double cosW = Math.cos(w0);
            double sinW = Math.sin(w0);
            double alpha = sinW / (2.0 * Math.max(0.2, q));

            double a0 = 1.0 + alpha;
            b0 = ((1.0 + cosW) * 0.5) / a0;
            b1 = (-(1.0 + cosW)) / a0;
            b2 = ((1.0 + cosW) * 0.5) / a0;
            a1 = (-2.0 * cosW) / a0;
            a2 = (1.0 - alpha) / a0;
            bypass = false;
        }

        void configureLowPass(int sampleRate, double freqHz, double q)
        {
            double f = Math.max(80.0, Math.min(freqHz, sampleRate * 0.44));
            double w0 = 2.0 * Math.PI * f / sampleRate;
            double cosW = Math.cos(w0);
            double sinW = Math.sin(w0);
            double alpha = sinW / (2.0 * Math.max(0.2, q));

            double a0 = 1.0 + alpha;
            b0 = ((1.0 - cosW) * 0.5) / a0;
            b1 = (1.0 - cosW) / a0;
            b2 = ((1.0 - cosW) * 0.5) / a0;
            a1 = (-2.0 * cosW) / a0;
            a2 = (1.0 - alpha) / a0;
            bypass = false;
        }

        void configureLowShelf(int sampleRate, double freqHz, double gainDb)
        {
            if (Math.abs(gainDb) < 0.05)
            {
                bypass = true;
                return;
            }
            double f = Math.min(freqHz, sampleRate * 0.42);
            double a = Math.pow(10.0, gainDb / 40.0);
            double w0 = 2.0 * Math.PI * f / sampleRate;
            double cosW = Math.cos(w0);
            double sinW = Math.sin(w0);
            double alpha = sinW / Math.sqrt(2.0);
            double twoSqrtAAlpha = 2.0 * Math.sqrt(a) * alpha;

            double a0 = (a + 1.0) + (a - 1.0) * cosW + twoSqrtAAlpha;
            b0 = (a * ((a + 1.0) - (a - 1.0) * cosW + twoSqrtAAlpha)) / a0;
            b1 = (2.0 * a * ((a - 1.0) - (a + 1.0) * cosW)) / a0;
            b2 = (a * ((a + 1.0) - (a - 1.0) * cosW - twoSqrtAAlpha)) / a0;
            a1 = (-2.0 * ((a - 1.0) + (a + 1.0) * cosW)) / a0;
            a2 = ((a + 1.0) + (a - 1.0) * cosW - twoSqrtAAlpha) / a0;
            bypass = false;
        }

        void configurePeaking(int sampleRate, double freqHz, double q, double gainDb)
        {
            if (Math.abs(gainDb) < 0.05)
            {
                bypass = true;
                return;
            }
            double f = Math.min(freqHz, sampleRate * 0.42);
            double a = Math.pow(10.0, gainDb / 40.0);
            double w0 = 2.0 * Math.PI * f / sampleRate;
            double cosW = Math.cos(w0);
            double sinW = Math.sin(w0);
            double alpha = sinW / (2.0 * q);

            double a0 = 1.0 + alpha / a;
            b0 = (1.0 + alpha * a) / a0;
            b1 = (-2.0 * cosW) / a0;
            b2 = (1.0 - alpha * a) / a0;
            a1 = (-2.0 * cosW) / a0;
            a2 = (1.0 - alpha / a) / a0;
            bypass = false;
        }

        void configureHighShelf(int sampleRate, double freqHz, double gainDb)
        {
            if (Math.abs(gainDb) < 0.05)
            {
                bypass = true;
                return;
            }
            double f = Math.min(freqHz, sampleRate * 0.42);
            double a = Math.pow(10.0, gainDb / 40.0);
            double w0 = 2.0 * Math.PI * f / sampleRate;
            double cosW = Math.cos(w0);
            double sinW = Math.sin(w0);
            double alpha = sinW / Math.sqrt(2.0);
            double twoSqrtAAlpha = 2.0 * Math.sqrt(a) * alpha;

            double a0 = (a + 1.0) - (a - 1.0) * cosW + twoSqrtAAlpha;
            b0 = (a * ((a + 1.0) + (a - 1.0) * cosW + twoSqrtAAlpha)) / a0;
            b1 = (-2.0 * a * ((a - 1.0) + (a + 1.0) * cosW)) / a0;
            b2 = (a * ((a + 1.0) + (a - 1.0) * cosW - twoSqrtAAlpha)) / a0;
            a1 = (2.0 * ((a - 1.0) - (a + 1.0) * cosW)) / a0;
            a2 = ((a + 1.0) - (a - 1.0) * cosW - twoSqrtAAlpha) / a0;
            bypass = false;
        }

        double process(double x)
        {
            if (bypass) return x;
            double y = b0 * x + z1;
            z1 = b1 * x - a1 * y + z2;
            z2 = b2 * x - a2 * y;
            if (!Double.isFinite(y))
            {
                resetState();
                return x;
            }
            return y;
        }
    }

    private static final class ChannelState
    {
        final Biquad lowShelf = new Biquad();
        final Biquad midPeak = new Biquad();
        final Biquad highShelf = new Biquad();

        // Voice Clone formant shaper bank
        final Biquad morphB1 = new Biquad();
        final Biquad morphB2 = new Biquad();
        final Biquad morphB3 = new Biquad();
        final Biquad morphB4 = new Biquad();

        // Nuke Voice DC/rumble high-pass + balanced boom & speech-presence EQ
        final Biquad nukeDcHp = new Biquad();
        final Biquad nukeSubShelf = new Biquad();
        final Biquad nukeBoomPeak = new Biquad();
        final Biquad nukePresencePeak = new Biquad();

        final float[] pitchRing = new float[PITCH_BUF_SIZE];
        int pitchWritePos = 0;
        double pitchPhase = 0.0;

        // Encrypted Synth vocoder state
        final float[] combRing = new float[COMB_BUF_SIZE];
        int combPos = 0;
        double synthPhase1 = 0.0;
        double synthPhase2 = 0.0;
        double synthLfoPhase = 0.0;
        int decimateCounter = 0;
        double decimatedHold = 0.0;

        // Noise gate & Nuke envelope-gated grit + post-clipper DC blocker state
        double env = 0.0;
        double gateGain = 1.0;
        double nukeVoiceEnv = 0.0;
        double nukePink = 0.0;
        double nukeDcPrevIn = 0.0;
        double nukeDcPrevOut = 0.0;
        int prngState = 0x5A10C3E1;

        void reset()
        {
            lowShelf.resetState();
            midPeak.resetState();
            highShelf.resetState();
            morphB1.resetState();
            morphB2.resetState();
            morphB3.resetState();
            morphB4.resetState();
            nukeDcHp.resetState();
            nukeSubShelf.resetState();
            nukeBoomPeak.resetState();
            nukePresencePeak.resetState();
            Arrays.fill(pitchRing, 0f);
            Arrays.fill(combRing, 0f);
            pitchWritePos = 0;
            pitchPhase = 0.0;
            combPos = 0;
            synthPhase1 = 0.0;
            synthPhase2 = 0.0;
            synthLfoPhase = 0.0;
            decimateCounter = 0;
            decimatedHold = 0.0;
            env = 0.0;
            gateGain = 1.0;
            nukeVoiceEnv = 0.0;
            nukePink = 0.0;
            nukeDcPrevIn = 0.0;
            nukeDcPrevOut = 0.0;
            prngState = 0x5A10C3E1;
        }

        double nextNoiseUnit()
        {
            int x = prngState;
            x ^= (x << 13);
            x ^= (x >>> 17);
            x ^= (x << 5);
            prngState = x;
            // Map signed 32-bit int to [-1.0, 1.0]
            return x * (1.0 / 2147483648.0);
        }
    }

    private final int sampleRate;
    private final int channels;
    private final ChannelState[] chStates;
    private final int combDelaySamples;

    private boolean enabled = false;
    private float gainDb = 0.0f;
    private float noiseGateDb = -60.0f;
    private float bassDb = 0.0f;
    private float midDb = 0.0f;
    private float trebleDb = 0.0f;
    private float pitchRatio = 1.0f;
    private String voiceMode = MODE_NORMAL;
    private float morphStrength = 0.85f;
    private boolean nukeEnabled = false;
    private float nukeIntensity = 0.82f;

    private double linearGain = 1.0;
    private double gateThreshold = 0.0;
    private boolean gateActive = false;
    private boolean pitchActive = false;
    private boolean morphActive = false;
    private boolean synthEncryptedActive = false;

    private double envAttackCoeff;
    private double envReleaseCoeff;
    private double gateSmoothOpen;
    private double gateSmoothClose;
    private int lastConfigRevision = -1;

    public VoiceDspProcessor(int sampleRate, int channels)
    {
        this.sampleRate = Math.max(8000, Math.min(96000, sampleRate));
        this.channels = Math.max(1, Math.min(2, channels));
        this.combDelaySamples = Math.max(32, Math.min(COMB_BUF_SIZE - 4, (int) Math.round(this.sampleRate * 0.011)));
        this.chStates = new ChannelState[this.channels];
        for (int i = 0; i < this.channels; i++)
        {
            this.chStates[i] = new ChannelState();
            this.chStates[i].prngState ^= (i * 0x1F123BB5);
        }
        this.envAttackCoeff = 1.0 - Math.exp(-1.0 / (this.sampleRate * 0.005));
        this.envReleaseCoeff = 1.0 - Math.exp(-1.0 / (this.sampleRate * 0.080));
        this.gateSmoothOpen = 1.0 - Math.exp(-1.0 / (this.sampleRate * 0.006));
        this.gateSmoothClose = 1.0 - Math.exp(-1.0 / (this.sampleRate * 0.060));
    }

    public int getSampleRate()
    {
        return sampleRate;
    }

    public int getChannels()
    {
        return channels;
    }

    public String getVoiceMode()
    {
        return voiceMode;
    }

    public boolean isNukeEnabled()
    {
        return nukeEnabled;
    }

    public void reset()
    {
        for (ChannelState st : chStates) st.reset();
    }

    /**
     * Syncs parameters from Config only when Voice DSP config revision has changed.
     */
    public void syncFromConfigIfNeeded()
    {
        int rev = Config.getVoiceDspRevision();
        if (rev == lastConfigRevision) return;
        lastConfigRevision = rev;
        configure(
            Config.getVoiceDspEnabled(),
            Config.getVoiceDspGainDb(),
            Config.getVoiceDspNoiseGateDb(),
            Config.getVoiceDspEqBassDb(),
            Config.getVoiceDspEqMidDb(),
            Config.getVoiceDspEqTrebleDb(),
            Config.getVoiceDspPitch(),
            Config.getVoiceDspMode(),
            Config.getVoiceDspMorphStrength(),
            Config.getVoiceDspNukeEnabled(),
            Config.getVoiceDspNukeIntensity());
    }

    /**
     * Backwards-compatible 7-argument configure (normal mode, Nuke off).
     */
    public void configure(boolean enabled, float gainDb, float noiseGateDb,
        float bassDb, float midDb, float trebleDb, float pitchRatio)
    {
        configure(enabled, gainDb, noiseGateDb, bassDb, midDb, trebleDb, pitchRatio,
            MODE_NORMAL, 0.0f, false, 0.0f);
    }

    public void configure(boolean enabled, float gainDb, float noiseGateDb,
        float bassDb, float midDb, float trebleDb, float pitchRatio,
        String voiceMode, float morphStrength, boolean nukeEnabled, float nukeIntensity)
    {
        this.enabled = enabled;
        this.gainDb = clampFloat(gainDb, -12.0f, 18.0f, 0.0f);
        this.noiseGateDb = clampFloat(noiseGateDb, -60.0f, -20.0f, -45.0f);
        this.bassDb = clampFloat(bassDb, -12.0f, 12.0f, 0.0f);
        this.midDb = clampFloat(midDb, -12.0f, 12.0f, 0.0f);
        this.trebleDb = clampFloat(trebleDb, -12.0f, 12.0f, 0.0f);
        this.pitchRatio = clampFloat(pitchRatio, 0.65f, 1.55f, 1.0f);
        this.voiceMode = normalizeVoiceMode(voiceMode);
        this.morphStrength = clampFloat(morphStrength, 0.0f, 1.0f, 0.85f);
        this.nukeEnabled = nukeEnabled;
        this.nukeIntensity = clampFloat(nukeIntensity, 0.0f, 1.0f, 0.82f);

        this.linearGain = Math.pow(10.0, this.gainDb / 20.0);
        // Disable noise gate during Nuke Voice so ambient hiss/rumble is amplified too
        this.gateActive = !this.nukeEnabled && this.noiseGateDb > -59.5f;
        this.gateThreshold = Math.pow(10.0, this.noiseGateDb / 20.0);
        this.pitchActive = Math.abs(this.pitchRatio - 1.0f) >= 0.01f;
        this.morphActive = !MODE_NORMAL.equals(this.voiceMode) && this.morphStrength > 0.02f;
        this.synthEncryptedActive = MODE_SYNTH_ENCRYPTED.equals(this.voiceMode) && this.morphStrength > 0.02f;

        double s = this.morphStrength;
        double nInt = this.nukeIntensity;
        for (ChannelState st : chStates)
        {
            st.lowShelf.configureLowShelf(sampleRate, 180.0, this.bassDb);
            st.midPeak.configurePeaking(sampleRate, 2200.0, 1.0, this.midDb);
            st.highShelf.configureHighShelf(sampleRate, 6500.0, this.trebleDb);

            // Configure Voice Clone formant filters
            if (!morphActive)
            {
                st.morphB1.setBypass();
                st.morphB2.setBypass();
                st.morphB3.setBypass();
                st.morphB4.setBypass();
            }
            else if (MODE_WOMAN.equals(this.voiceMode))
            {
                st.morphB1.configureHighPass(sampleRate, 145.0 + 45.0 * s, 0.707);
                st.morphB2.configurePeaking(sampleRate, 320.0, 1.1, -4.5 * s);
                st.morphB3.configurePeaking(sampleRate, 1150.0, 1.5, 5.5 * s);
                st.morphB4.configurePeaking(sampleRate, 2950.0, 1.3, 5.0 * s);
            }
            else if (MODE_MAN.equals(this.voiceMode))
            {
                st.morphB1.configureLowShelf(sampleRate, 150.0, 7.0 * s);
                st.morphB2.configurePeaking(sampleRate, 410.0, 1.2, 5.0 * s);
                st.morphB3.configurePeaking(sampleRate, 2600.0, 1.1, -4.0 * s);
                st.morphB4.configureHighShelf(sampleRate, 5200.0, -4.0 * s);
            }
            else if (MODE_BOY.equals(this.voiceMode))
            {
                st.morphB1.configureHighPass(sampleRate, 180.0 + 55.0 * s, 0.707);
                st.morphB2.configureLowShelf(sampleRate, 340.0, -6.5 * s);
                st.morphB3.configurePeaking(sampleRate, 1500.0, 1.4, 6.0 * s);
                st.morphB4.configurePeaking(sampleRate, 3600.0, 1.2, 5.5 * s);
            }
            else // MODE_SYNTH_ENCRYPTED
            {
                st.morphB1.configureHighPass(sampleRate, 300.0, 0.707);
                st.morphB2.configureLowPass(sampleRate, 3400.0, 0.8);
                st.morphB3.configurePeaking(sampleRate, 1600.0, 1.8, 5.0 * s);
                st.morphB4.setBypass();
            }

            // Configure Nuke Voice filters: 60 Hz rumble HPF + controlled bass boom + vocal presence boost
            if (this.nukeEnabled)
            {
                st.nukeDcHp.configureHighPass(sampleRate, 60.0, 0.707);
                st.nukeSubShelf.configureLowShelf(sampleRate, 180.0, 4.0 + 6.5 * nInt);
                st.nukeBoomPeak.configurePeaking(sampleRate, 135.0, 1.1, 2.0 + 4.5 * nInt);
                st.nukePresencePeak.configurePeaking(sampleRate, 2400.0, 1.0, 4.0 + 5.0 * nInt);
            }
            else
            {
                st.nukeDcHp.setBypass();
                st.nukeSubShelf.setBypass();
                st.nukeBoomPeak.setBypass();
                st.nukePresencePeak.setBypass();
            }
        }
    }

    public boolean isBypassed()
    {
        if (!enabled) return true;
        return !nukeEnabled
            && !morphActive
            && !gateActive
            && !pitchActive
            && Math.abs(gainDb) < 0.05f
            && Math.abs(bassDb) < 0.05f
            && Math.abs(midDb) < 0.05f
            && Math.abs(trebleDb) < 0.05f;
    }

    private static float clampFloat(float v, float min, float max, float fallback)
    {
        if (Float.isNaN(v) || Float.isInfinite(v)) return fallback;
        return Math.max(min, Math.min(max, v));
    }

    private double processSingleSample(ChannelState st, double x)
    {
        // 1. Noise Gate (automatically bypassed during Nuke Voice)
        if (gateActive)
        {
            double absX = Math.abs(x);
            double coeff = absX > st.env ? envAttackCoeff : envReleaseCoeff;
            st.env += coeff * (absX - st.env);
            double targetGain = st.env >= gateThreshold ? 1.0 : 0.02;
            double gCoeff = targetGain > st.gateGain ? gateSmoothOpen : gateSmoothClose;
            st.gateGain += gCoeff * (targetGain - st.gateGain);
            x *= st.gateGain;
        }

        // 2. User 3-Band EQ
        x = st.lowShelf.process(x);
        x = st.midPeak.process(x);
        x = st.highShelf.process(x);

        // 3. Dual-head Hann-windowed Pitch Shifter
        if (pitchActive)
        {
            st.pitchRing[st.pitchWritePos] = (float) x;
            double phaseA = st.pitchPhase;
            double phaseB = phaseA + 0.5;
            if (phaseB >= 1.0) phaseB -= 1.0;

            double sA = readInterpolated(st.pitchRing, st.pitchWritePos, phaseA * PITCH_WINDOW);
            double sB = readInterpolated(st.pitchRing, st.pitchWritePos, phaseB * PITCH_WINDOW);

            double wA = 0.5 * (1.0 - Math.cos(2.0 * Math.PI * phaseA));
            double wB = 0.5 * (1.0 - Math.cos(2.0 * Math.PI * phaseB));
            x = sA * wA + sB * wB;

            st.pitchWritePos = (st.pitchWritePos + 1) & PITCH_BUF_MASK;
            st.pitchPhase += (1.0 - pitchRatio) / PITCH_WINDOW;
            if (st.pitchPhase >= 1.0) st.pitchPhase -= 1.0;
            else if (st.pitchPhase < 0.0) st.pitchPhase += 1.0;
        }

        // 4. Voice Clone Formant Shaping & Encrypted Vocoder Synth
        if (morphActive)
        {
            x = st.morphB1.process(x);
            x = st.morphB2.process(x);
            x = st.morphB3.process(x);
            x = st.morphB4.process(x);

            if (synthEncryptedActive)
            {
                double dry = x;
                // Dual-carrier frequency-wobbled ring modulation (scrambled cipher voice)
                double lfo = Math.sin(st.synthLfoPhase);
                double f1 = 135.0 + 42.0 * lfo;
                double f2 = 410.0 - 55.0 * lfo;
                double carrier = 0.62 * Math.sin(st.synthPhase1) + 0.38 * Math.sin(st.synthPhase2);
                double ringMod = dry * (0.35 + 1.25 * carrier);

                // Robotic metallic comb resonator (11 ms delay with 0.42 feedback)
                int readIdx = (st.combPos - combDelaySamples) & COMB_BUF_MASK;
                double delayed = st.combRing[readIdx];
                double combed = ringMod + 0.42 * delayed;
                st.combRing[st.combPos] = (float) Math.max(-2.0, Math.min(2.0, combed));
                st.combPos = (st.combPos + 1) & COMB_BUF_MASK;

                // 3x sample-and-hold decimation + 4-bit codec bitcrushing
                if (st.decimateCounter == 0)
                {
                    double clamped = Math.max(-1.0, Math.min(1.0, combed));
                    st.decimatedHold = Math.round(clamped * 14.0) / 14.0;
                }
                st.decimateCounter = (st.decimateCounter + 1) % 3;

                double wet = 0.55 * st.decimatedHold + 0.45 * combed;
                x = dry * (1.0 - morphStrength) + wet * morphStrength;

                double twoPiOverSr = (2.0 * Math.PI) / sampleRate;
                st.synthPhase1 += f1 * twoPiOverSr;
                st.synthPhase2 += f2 * twoPiOverSr;
                st.synthLfoPhase += 5.5 * twoPiOverSr;
                if (st.synthPhase1 > 2.0 * Math.PI) st.synthPhase1 -= 2.0 * Math.PI;
                if (st.synthPhase2 > 2.0 * Math.PI) st.synthPhase2 -= 2.0 * Math.PI;
                if (st.synthLfoPhase > 2.0 * Math.PI) st.synthLfoPhase -= 2.0 * Math.PI;
            }
        }

        // 5. NUKE VOICE (Intelligible Discord Loud Mic: rumble HPF + boom/presence EQ + voice-gated grit + zero-DC clip)
        if (nukeEnabled)
        {
            double nInt = nukeIntensity;

            // 5a. Strip sub-60 Hz handling rumble & DC offset BEFORE overdrive
            x = st.nukeDcHp.process(x);

            // 5b. Track real speech envelope BEFORE injecting any mic grit
            double absSpeech = Math.abs(x);
            double envCoeff = absSpeech > st.nukeVoiceEnv ? envAttackCoeff : envReleaseCoeff;
            st.nukeVoiceEnv += envCoeff * (absSpeech - st.nukeVoiceEnv);

            // Smooth voice activity gate: 0 during pauses/silence, ramps to 1 on speech
            double voiceGate = Math.max(0.0, Math.min(1.0, (st.nukeVoiceEnv - 0.004) / 0.020));

            // 5c. Balanced chest/bass boom + 2.4 kHz consonant presence boost so speech cuts cleanly
            x = st.nukeSubShelf.process(x);
            x = st.nukeBoomPeak.process(x);
            x = st.nukePresencePeak.process(x);

            // 5d. Envelope-gated loud-mic grit/crackle (keeps pauses quiet, adds punchy crunch while speaking)
            double white = st.nextNoiseUnit();
            st.nukePink += 0.25 * (white - st.nukePink);
            double idleHiss = st.nukePink * (0.0012 + 0.0022 * nInt);
            double speechGrit = st.nukePink * (0.010 + 0.028 * nInt) * voiceGate;
            if (voiceGate > 0.15 && (st.prngState & 0x1FF) == 0)
            {
                speechGrit += white * (0.065 * nInt * voiceGate);
            }
            x += idleHiss + speechGrit;

            // 5e. Adaptive loud-mic auto-leveler (lifts quiet speech smoothly without amplifying silence)
            double autoMakeup = 1.0 + voiceGate * (Math.min(2.6, 0.20 / Math.max(0.035, st.nukeVoiceEnv)) - 1.0);
            double boundedGain = Math.max(0.65, Math.min(2.2, Math.sqrt(linearGain)));
            double drive = (3.2 + 8.8 * nInt) * boundedGain * autoMakeup;
            double driven = x * drive;

            // 5f. Zero-DC odd soft-to-hard saturation into brickwall clip at +/-0.985
            if (!Double.isFinite(driven)) return 0.0;
            double shaped = Math.tanh(driven * 0.85) * 1.18 + 0.14 * nInt * Math.tanh(driven * 2.1);
            double clipped = Math.max(-0.985, Math.min(0.985, shaped));

            // 5g. Post-shaper 1-pole DC blocker so waveform stays centered at 0.0
            double dcBlocked = clipped - st.nukeDcPrevIn + 0.995 * st.nukeDcPrevOut;
            st.nukeDcPrevIn = clipped;
            st.nukeDcPrevOut = Double.isFinite(dcBlocked) ? dcBlocked : 0.0;
            return Math.max(-0.985, Math.min(0.985, st.nukeDcPrevOut));
        }

        // 6. Standard Gain + Soft Limiter
        x *= linearGain;
        return softLimit(x);
    }

    private static double readInterpolated(float[] ring, int writePos, double delaySamples)
    {
        double readPos = writePos - delaySamples;
        while (readPos < 0.0) readPos += PITCH_BUF_SIZE;
        int idx0 = ((int) readPos) & PITCH_BUF_MASK;
        int idx1 = (idx0 + 1) & PITCH_BUF_MASK;
        double frac = readPos - Math.floor(readPos);
        return ring[idx0] + frac * (ring[idx1] - ring[idx0]);
    }

    public static double softLimit(double x)
    {
        if (!Double.isFinite(x)) return 0.0;
        double absX = Math.abs(x);
        if (absX <= 0.85) return x;
        double limited = 0.85 + 0.15 * Math.tanh((absX - 0.85) / 0.15);
        return x >= 0.0 ? limited : -limited;
    }

    private static short floatToPcm16(double sample)
    {
        double scaled = Math.max(-1.0, Math.min(1.0, sample)) * 32767.0;
        return (short) Math.round(scaled);
    }

    public void processPcm16(short[] samples, int offset, int length)
    {
        if (samples == null || length <= 0 || isBypassed()) return;
        int start = Math.max(0, offset);
        int end = Math.min(samples.length, start + length);
        for (int i = start; i < end; i++)
        {
            ChannelState st = chStates[(i - start) % channels];
            double in = samples[i] / 32768.0;
            double out = processSingleSample(st, in);
            samples[i] = floatToPcm16(out);
        }
    }

    public void processPcm16LittleEndian(byte[] bytes, int offset, int byteLength)
    {
        if (bytes == null || byteLength < 2 || isBypassed()) return;
        int start = Math.max(0, offset);
        int end = Math.min(bytes.length, start + byteLength);
        int sampleIdx = 0;
        for (int pos = start; pos + 1 < end; pos += 2)
        {
            short s = (short) ((bytes[pos] & 0xFF) | (bytes[pos + 1] << 8));
            ChannelState st = chStates[sampleIdx % channels];
            sampleIdx++;
            double out = processSingleSample(st, s / 32768.0);
            short outS = floatToPcm16(out);
            bytes[pos] = (byte) (outS & 0xFF);
            bytes[pos + 1] = (byte) ((outS >>> 8) & 0xFF);
        }
    }

    public void processPcm16ByteBuffer(ByteBuffer buffer, int startByteOffset, int byteLength)
    {
        if (buffer == null || byteLength < 2 || isBypassed()) return;
        int start = Math.max(0, startByteOffset);
        int end = Math.min(buffer.capacity(), start + byteLength);
        int sampleIdx = 0;
        for (int pos = start; pos + 1 < end; pos += 2)
        {
            int lo = buffer.get(pos) & 0xFF;
            int hi = buffer.get(pos + 1);
            short s = (short) (lo | (hi << 8));
            ChannelState st = chStates[sampleIdx % channels];
            sampleIdx++;
            double out = processSingleSample(st, s / 32768.0);
            short outS = floatToPcm16(out);
            buffer.put(pos, (byte) (outS & 0xFF));
            buffer.put(pos + 1, (byte) ((outS >>> 8) & 0xFF));
        }
    }
}
