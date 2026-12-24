package io.github.electroheavenvn.zaloxposed;

import static org.junit.Assert.*;

import android.text.TextPaint;

import io.github.electroheavenvn.zaloxposed.hooks.functional.UnlockHiddenFeaturesHook;
import io.github.electroheavenvn.zaloxposed.hooks.ui.ClientMessageEditorHook;
import io.github.electroheavenvn.zaloxposed.hooks.ui.CustomBackgroundHook;
import io.github.electroheavenvn.zaloxposed.ui.SecurityLockHelper;
import io.github.electroheavenvn.zaloxposed.utilities.Config;
import io.github.electroheavenvn.zaloxposed.utilities.DriveBackupHelper;
import io.github.electroheavenvn.zaloxposed.utilities.EncryptedBackupHelper;
import io.github.electroheavenvn.zaloxposed.utilities.HookDescriptorCache;
import io.github.electroheavenvn.zaloxposed.utilities.MemberNotesStore;
import io.github.electroheavenvn.zaloxposed.utilities.ModUpdateChecker;
import io.github.electroheavenvn.zaloxposed.utilities.SecretMessageHelper;
import io.github.electroheavenvn.zaloxposed.utilities.VoiceDspProcessor;
import io.github.electroheavenvn.zaloxposed.utilities.ZaloResolver;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

/**
 * Comprehensive regression suite covering:
 *  1. ClientMessageEditorHook 26.11.02 + 26.10.02 reflection resolvers & cache invalidation
 *  2. VoiceDspProcessor NUKE VOICE intelligibility, quiet silence, zero-DC & loudness
 *  3. UnlockHiddenFeaturesHook unlimited pin keys, 26.11.02 enable gates & nested pin_setting JSON
 *  4. Security audit patches across SecurityLockHelper, EncryptedBackupHelper, ModUpdateChecker,
 *     DriveBackupHelper, HookDescriptorCache, MemberNotesStore, SecretMessageHelper, CustomBackgroundHook
 */
public class CoreFixesAndSecurityTest
{
    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    @Before
    public void setUp() throws Exception
    {
        Config.setAsyncPersistenceForTest(false);
        File cfg = new File(tmp.newFolder("cfg_core"), "config.json");
        Config.setConfigFileForTest(cfg);
        Config.Load();
        SecurityLockHelper.resetLockoutForTest();
        ZaloResolver.clearCacheForTest();
        HookDescriptorCache.clearForTest();
    }

    @After
    public void tearDown()
    {
        SecurityLockHelper.clearPin();
        SecurityLockHelper.resetLockoutForTest();
        DriveBackupHelper.setAuthFileForTest(null);
        MemberNotesStore.setFileForTest(null);
        HookDescriptorCache.clearForTest();
        ZaloResolver.clearCacheForTest();
        Config.setConfigFileForTest(null);
    }

    // ==================== Task 1: ClientMessageEditorHook 26.11.02 Resolvers ====================

    static class FakeQuote2611
    {
        public String c = "sender";
        public String f = "original quoted text";
    }

    static class FakeLayoutWrapper
    {
        public android.text.StaticLayout c;
        public String l = "cached";
    }

    static class FakeMessage2611
    {
        public String f = "hello world";
        public FakeQuote2611 W1 = new FakeQuote2611();
        public TextPaint S3 = null;
        public FakeLayoutWrapper T3 = new FakeLayoutWrapper();
        public FakeLayoutWrapper U3 = new FakeLayoutWrapper();
        public boolean P3 = false;
        public boolean v5Called = false;

        public TextPaint a2()
        {
            return S3;
        }

        public void V5()
        {
            v5Called = true;
            P3 = true;
            S3 = null;
            T3 = null;
            U3 = null;
        }
    }

    static class FakeMessage2610
    {
        public String f = "legacy";
        public FakeLayoutWrapper cachedLayout = new FakeLayoutWrapper();

        public TextPaint Y1()
        {
            return null;
        }
    }

    static class FakeChatRow2611
    {
        public FakeMessage2611 getMessage()
        {
            return null;
        }
    }

    @Test
    public void clientMessageEditor_resolves2611And2610ModelsAndClearsCaches() throws Exception
    {
        // 1. Direct message class resolution from ChatRow.getMessage() (Tier 0, no DexKit)
        Class<?> resolved = ClientMessageEditorHook.resolveMessageClassFromChatRow(FakeChatRow2611.class);
        assertEquals(FakeMessage2611.class, resolved);
        assertEquals(FakeMessage2611.class, ZaloResolver.getCachedMessageClass());

        // 2. TextPaint getter resolves a2() on 26.11.02 and Y1() on 26.10.02
        Method m2611 = ClientMessageEditorHook.resolveTextPaintMethod(FakeMessage2611.class);
        assertNotNull(m2611);
        assertEquals("a2", m2611.getName());

        Method m2610 = ClientMessageEditorHook.resolveTextPaintMethod(FakeMessage2610.class);
        assertNotNull(m2610);
        assertEquals("Y1", m2610.getName());

        // 3. Per-message TextPaint field S3 resolved cleanly
        Field s3 = ClientMessageEditorHook.resolveTextPaintField(FakeMessage2611.class);
        assertNotNull(s3);
        assertEquals("S3", s3.getName());

        // 4. Quote object W1 and quote text field f resolved cleanly
        Field quoteField = ClientMessageEditorHook.resolveQuoteField(FakeMessage2611.class);
        assertNotNull(quoteField);
        assertEquals("W1", quoteField.getName());

        FakeMessage2611 msg = new FakeMessage2611();
        Field quoteTextField = ClientMessageEditorHook.resolveQuoteTextField(msg.W1);
        assertNotNull(quoteTextField);
        assertEquals("f", quoteTextField.getName());
        assertEquals("original quoted text", quoteTextField.get(msg.W1));

        // 5. Cache invalidation calls V5(), clears T3/U3 layout wrappers, and sets P3=true
        int cleared2611 = ClientMessageEditorHook.invalidateMessageTextCaches(msg);
        assertTrue(cleared2611 >= 1);
        assertTrue(msg.v5Called);
        assertTrue(msg.P3);
        assertNull(msg.T3);
        assertNull(msg.U3);

        // 6. Legacy model without V5() still gets StaticLayout-wrapper fields cleared
        FakeMessage2610 legacy = new FakeMessage2610();
        int clearedLegacy = ClientMessageEditorHook.invalidateMessageTextCaches(legacy);
        assertTrue(clearedLegacy >= 1);
        assertNull(legacy.cachedLayout);
    }

    // ==================== Task 2: Voice DSP NUKE Mode Intelligibility ====================

    @Test
    public void nukeVoice_silenceIsQuietAndSpeechIsLoudClearAndZeroDc()
    {
        int sr = 16000;
        VoiceDspProcessor.PresetSpec nuke = VoiceDspProcessor.findPreset("nuke");
        assertNotNull(nuke);
        assertTrue(nuke.nukeEnabled);
        assertTrue("Preset gainDb should be balanced (<= 12 dB)", nuke.gainDb <= 12.0f);
        assertTrue("Preset bassDb should avoid excessive sub-bass stacking (<= 6 dB)", nuke.bassDb <= 6.0f);
        assertTrue("Preset midDb should boost vocal presence (>= 4 dB)", nuke.midDb >= 4.0f);

        // (a) Silence must NOT produce roaring "vù vù" noise wall (normalized RMS < 0.08)
        short[] silence = new short[4096];
        VoiceDspProcessor dspSil = new VoiceDspProcessor(sr, 1);
        dspSil.configure(true, nuke.gainDb, nuke.noiseGateDb, nuke.bassDb, nuke.midDb, nuke.trebleDb,
            nuke.pitch, nuke.voiceMode, nuke.morphStrength, nuke.nukeEnabled, nuke.nukeIntensity);
        dspSil.processPcm16(silence, 0, silence.length);

        double silRmsNorm = rmsNorm(silence, 1024);
        double silDcNorm = dcNorm(silence, 1024);
        assertTrue("Nuke silence RMS must be < 0.08 (got " + silRmsNorm + ")", silRmsNorm < 0.08);
        assertTrue("Nuke silence DC offset must be < 0.02 (got " + silDcNorm + ")", silDcNorm < 0.02);

        // (b) Modulated speech (300 Hz + 1200 Hz with 4 Hz syllable envelope) must be loud,
        //     preserve speech envelope intelligibility, and stay DC-centered (< 0.05)
        int len = 8000; // 0.5s at 16 kHz
        short[] inputSpeech = new short[len];
        for (int i = 0; i < len; i++)
        {
            double env = 0.5 + 0.5 * Math.sin(2.0 * Math.PI * 4.0 * i / sr);
            double wave = 4500.0 * Math.sin(2.0 * Math.PI * 300.0 * i / sr)
                + 2500.0 * Math.sin(2.0 * Math.PI * 1200.0 * i / sr);
            inputSpeech[i] = (short) Math.round(env * wave);
        }
        short[] processed = Arrays.copyOf(inputSpeech, inputSpeech.length);

        VoiceDspProcessor dspSpeech = new VoiceDspProcessor(sr, 1);
        dspSpeech.configure(true, nuke.gainDb, nuke.noiseGateDb, nuke.bassDb, nuke.midDb, nuke.trebleDb,
            1.0f, nuke.voiceMode, nuke.morphStrength, nuke.nukeEnabled, nuke.nukeIntensity);
        dspSpeech.processPcm16(processed, 0, processed.length);

        double speechRmsNorm = rmsNorm(processed, 1024);
        double speechDcNorm = dcNorm(processed, 1024);
        assertTrue("Nuke speech must be loud & punchy (> 0.65 RMS, got " + speechRmsNorm + ")",
            speechRmsNorm > 0.65);
        assertTrue("Nuke speech DC offset must be < 0.05 (got " + speechDcNorm + ")",
            speechDcNorm < 0.05);

        for (short s : processed)
        {
            assertTrue("Must stay strictly within PCM16 brickwall bounds", Math.abs((int) s) <= 32550);
        }

        double envCorr = envelopeCorrelation(inputSpeech, processed, 1024, 160);
        assertTrue("Nuke speech must preserve syllable envelope intelligibility (corr=" + envCorr + ")",
            envCorr > 0.65);
    }

    // ==================== Task 3: Unlock Unlimited Pinned Conversations ====================

    @Test
    public void unlockHiddenFeatures_unlimitedPinKeysAndNestedJsonContract() throws Exception
    {
        String[] countKeys = {
            "MAX_ITEM_PIN_PREF",
            "features@pin_setting@maxPinOther",
            "features@pin_setting@maxPin",
            "maxPin",
            "maxPinOther",
            "pinboard_max",
            "csc_pinboard_max",
            "PIN_MAX"
        };
        for (String key : countKeys)
        {
            assertTrue("Must recognize pin count key: " + key, UnlockHiddenFeaturesHook.isPinCountKey(key));
            assertEquals(Integer.valueOf(999), UnlockHiddenFeaturesHook.resolvePinIntOverride(key, true));
            assertNull(UnlockHiddenFeaturesHook.resolvePinIntOverride(key, false));
        }

        String[] enableKeys = {
            "features@pin_setting@enablePinOther",
            "features@pin_setting@enablePinOA",
            "features@pin_setting@enable_pin_stranger"
        };
        for (String key : enableKeys)
        {
            assertTrue("Must recognize pin enable key: " + key, UnlockHiddenFeaturesHook.isPinEnableKey(key));
            assertEquals(Integer.valueOf(1), UnlockHiddenFeaturesHook.resolvePinIntOverride(key, true));
            assertNull(UnlockHiddenFeaturesHook.resolvePinIntOverride(key, false));
        }

        assertNull(UnlockHiddenFeaturesHook.resolvePinIntOverride("unrelated_key", true));

        // Nested pin_setting JSON (Zalo 26.11.02 wcz.w) + top-level legacy keys
        JSONObject serverPayload = new JSONObject()
            .put("maxPin", 5)
            .put("pin_setting", new JSONObject().put("maxPin", 5).put("version", 2));
        UnlockHiddenFeaturesHook.patchPinJson(serverPayload, true);

        assertEquals(999, serverPayload.getInt("maxPin"));
        assertEquals(999, serverPayload.getInt("pinboard_max"));
        assertEquals(999, serverPayload.getInt("csc_pinboard_max"));
        JSONObject pinSetting = serverPayload.getJSONObject("pin_setting");
        assertEquals(999, pinSetting.getInt("maxPin"));
        assertEquals(999, pinSetting.getInt("maxPinOther"));
        assertEquals(1, pinSetting.getInt("enablePinOther"));
        assertEquals(1, pinSetting.getInt("enablePinOA"));
        assertEquals(1, pinSetting.getInt("enable_pin_stranger"));
    }

    // ==================== Task 4: Security Audit & Hardening Regressions ====================

    @Test
    public void securityLockHelper_exponentialBackoffAndOversizedPinRejection()
    {
        assertEquals(30_000L, SecurityLockHelper.computeLockoutDurationMs(0));
        assertEquals(60_000L, SecurityLockHelper.computeLockoutDurationMs(1));
        assertEquals(120_000L, SecurityLockHelper.computeLockoutDurationMs(2));
        assertEquals(240_000L, SecurityLockHelper.computeLockoutDurationMs(3));
        assertEquals(480_000L, SecurityLockHelper.computeLockoutDurationMs(4));
        assertEquals(900_000L, SecurityLockHelper.computeLockoutDurationMs(5));
        assertEquals(900_000L, SecurityLockHelper.computeLockoutDurationMs(99));

        assertTrue(SecurityLockHelper.setPin("2580"));
        assertEquals(0, SecurityLockHelper.getLockoutLevel());

        // Oversized PIN input must be rejected fast without running PBKDF2
        char[] huge = new char[100_000];
        Arrays.fill(huge, '1');
        assertFalse(SecurityLockHelper.verifyPin(new String(huge)));

        // 5 failed attempts trigger lockout and bump lockout level to 1
        for (int i = 0; i < 5; i++)
        {
            assertFalse(SecurityLockHelper.verifyPin("0000"));
        }
        assertEquals(1, SecurityLockHelper.getLockoutLevel());
        assertTrue(SecurityLockHelper.getRemainingLockoutSeconds() > 0L);
        assertFalse(SecurityLockHelper.verifyPin("2580"));
    }

    @Test
    public void encryptedBackupHelper_boundsAndKdfValidation() throws Exception
    {
        char[] pass = "StrongPass#2026".toCharArray();
        String env1 = EncryptedBackupHelper.encryptToEnvelope("{\"ok\":true}", pass);
        String env2 = EncryptedBackupHelper.encryptToEnvelope("{\"ok\":true}", pass);
        assertNotNull(env1);
        assertNotNull(env2);
        assertNotEquals("Each encryption must use fresh random IV/salt", env1, env2);
        assertEquals("{\"ok\":true}", EncryptedBackupHelper.decryptEnvelope(env1, pass));

        // Reject tampered KDF
        JSONObject tampered = new JSONObject(env1);
        tampered.put("kdf", "MD5");
        assertNull(EncryptedBackupHelper.decryptEnvelope(tampered.toString(), pass));

        // Reject oversized plaintext (> 2 MB)
        char[] bigPlain = new char[EncryptedBackupHelper.MAX_PLAINTEXT_BYTES + 128];
        Arrays.fill(bigPlain, 'x');
        assertNull(EncryptedBackupHelper.encryptToEnvelope(new String(bigPlain), pass));

        // Reject oversized passphrase (> 256)
        char[] bigPass = new char[300];
        Arrays.fill(bigPass, 'a');
        assertNull(EncryptedBackupHelper.encryptToEnvelope("{}", bigPass));
    }

    @Test
    public void modUpdateChecker_strictApiAndUpdateUrlAllowlists()
    {
        assertTrue(ModUpdateChecker.isAllowedApiUrl(ModUpdateChecker.LATEST_API_URL));
        assertFalse(ModUpdateChecker.isAllowedApiUrl("http://api.github.com/repos/CaLeb-Nguy3n/zaloXpose-releases/releases/latest"));
        assertFalse(ModUpdateChecker.isAllowedApiUrl("https://api.github.com/repos/evil/repo/releases/latest"));
        assertFalse(ModUpdateChecker.isAllowedApiUrl("https://api.github.com:8443/repos/CaLeb-Nguy3n/zaloXpose-releases/releases/latest"));
        assertFalse(ModUpdateChecker.isAllowedApiUrl("https://user@api.github.com/repos/CaLeb-Nguy3n/zaloXpose-releases/releases/latest"));

        // Reject CRLF, backslashes, userinfo, non-443 ports
        assertFalse(ModUpdateChecker.isAllowedUpdateUrl("https://github.com\\evil.com/CaLeb-Nguy3n/zaloXpose-releases/app.apk"));
        assertFalse(ModUpdateChecker.isAllowedUpdateUrl("https://github.com/CaLeb-Nguy3n/zaloXpose-releases/app.apk\r\nX-Injected: 1"));
        assertFalse(ModUpdateChecker.isAllowedUpdateUrl("https://github.com@evil.com/CaLeb-Nguy3n/zaloXpose-releases/app.apk"));
        assertFalse(ModUpdateChecker.isAllowedUpdateUrl("https://objects.githubusercontent.com:8080/a.apk"));
    }

    @Test
    public void driveBackupAndStorageHelpers_blockCrlfAndSymlinks() throws Exception
    {
        // Header CRLF injection stripped from OAuth token
        assertEquals("ya29.cleanToken",
            DriveBackupHelper.normalizeTokenInput("Bearer ya29.cleanToken\r\nX-Evil: injected"));
        assertEquals("ya29.noCtrl",
            DriveBackupHelper.normalizeTokenInput("ya29.\u0000\u0007noCtrl"));

        // Symlink rejection in DriveBackupHelper, HookDescriptorCache, MemberNotesStore
        File dir = tmp.newFolder("sec_sym");
        File realTarget = new File(dir, "real_secret.txt");
        Files.write(realTarget.toPath(), "sensitive".getBytes(StandardCharsets.UTF_8));

        Path authLink = new File(dir, "drive_auth.json").toPath();
        Files.createSymbolicLink(authLink, realTarget.toPath());
        DriveBackupHelper.setAuthFileForTest(authLink.toFile());
        assertFalse("Must refuse writing OAuth credentials through a symlink",
            DriveBackupHelper.saveOAuthCredentials("a@b.com", "ya29.abcdef1234567890", "", "", "", 3600));
        assertEquals("sensitive", new String(Files.readAllBytes(realTarget.toPath()), StandardCharsets.UTF_8));

        // Safe child check rejects symlink and traversal
        assertFalse(DriveBackupHelper.isSafeRegularChild(dir, authLink.toFile()));
        assertTrue(DriveBackupHelper.isSafeRegularChild(dir, realTarget));

        Path notesLink = new File(dir, "member_notes.json").toPath();
        Files.createSymbolicLink(notesLink, realTarget.toPath());
        MemberNotesStore.setFileForTest(notesLink.toFile());
        MemberNotesStore.setNote("g1", "u1", "note");
        assertEquals("sensitive", new String(Files.readAllBytes(realTarget.toPath()), StandardCharsets.UTF_8));

        Path cacheLink = new File(dir, "hook_cache.json").toPath();
        Files.createSymbolicLink(cacheLink, realTarget.toPath());
        HookDescriptorCache.init(cacheLink.toFile(), "fp-test");
        assertFalse(HookDescriptorCache.wasLoadedFromDisk());
        HookDescriptorCache.putString("k", "v");
        assertFalse("Must refuse flushing descriptor cache through a symlink", HookDescriptorCache.flushIfDirty());
        assertEquals("sensitive", new String(Files.readAllBytes(realTarget.toPath()), StandardCharsets.UTF_8));

        // MemberNotesStore clamps oversized notes cleanly
        File realNotes = new File(dir, "real_notes.json");
        MemberNotesStore.setFileForTest(realNotes);
        char[] longNote = new char[5000];
        Arrays.fill(longNote, 'n');
        MemberNotesStore.setNote("g1", "u1", new String(longNote));
        assertEquals(2000, MemberNotesStore.getNote("g1", "u1").length());
    }

    @Test
    public void secretMessageAndCustomBackground_securityHardening()
    {
        // Emoji cover text (surrogate pair) must not be corrupted by SecretMessageHelper.encode
        String encoded = SecretMessageHelper.encode("😀 hi", "top-secret");
        assertTrue(SecretMessageHelper.hasSecret(encoded));
        assertEquals("top-secret", SecretMessageHelper.decode(encoded));
        String stripped = SecretMessageHelper.stripSecret(encoded);
        assertEquals("😀 hi", stripped);
        assertFalse(Character.isHighSurrogate(stripped.charAt(stripped.length() - 1)));

        // Multi-block stripSecret removes ALL hidden payloads
        String doubleHidden = SecretMessageHelper.encode(SecretMessageHelper.encode("hello", "s1"), "s2");
        assertEquals("hello", SecretMessageHelper.stripSecret(doubleHidden));

        // Oversized stego payload rejected without OOM/regex DoS
        StringBuilder bomb = new StringBuilder();
        bomb.append('\u2060');
        for (int i = 0; i < 60_000; i++) bomb.append('\u200B');
        bomb.append('\uFEFF');
        assertFalse(SecretMessageHelper.hasSecret(bomb.toString()));
        assertNull(SecretMessageHelper.decode(bomb.toString()));

        // CustomBackgroundHook URI scheme & asset name validation
        assertTrue(CustomBackgroundHook.isAllowedBackgroundUriScheme("content"));
        assertTrue(CustomBackgroundHook.isAllowedBackgroundUriScheme("android.resource"));
        assertFalse(CustomBackgroundHook.isAllowedBackgroundUriScheme("file"));
        assertFalse(CustomBackgroundHook.isAllowedBackgroundUriScheme("http"));
        assertFalse(CustomBackgroundHook.isAllowedBackgroundUriScheme(null));

        assertTrue(CustomBackgroundHook.isSafeAssetName("wall_01.jpg"));
        assertFalse(CustomBackgroundHook.isSafeAssetName("../secret.db"));
        assertFalse(CustomBackgroundHook.isSafeAssetName("a/b.png"));
    }

    // ==================== Signal Helpers ====================

    private static double rmsNorm(short[] buf, int startIdx)
    {
        double sumSq = 0.0;
        int n = buf.length - startIdx;
        for (int i = startIdx; i < buf.length; i++)
        {
            double v = buf[i] / 32768.0;
            sumSq += v * v;
        }
        return Math.sqrt(sumSq / Math.max(1, n));
    }

    private static double dcNorm(short[] buf, int startIdx)
    {
        double sum = 0.0;
        int n = buf.length - startIdx;
        for (int i = startIdx; i < buf.length; i++)
        {
            sum += buf[i] / 32768.0;
        }
        return Math.abs(sum / Math.max(1, n));
    }

    private static double envelopeCorrelation(short[] a, short[] b, int startIdx, int win)
    {
        int frames = (Math.min(a.length, b.length) - startIdx) / win;
        double[] ea = new double[frames];
        double[] eb = new double[frames];
        double ma = 0.0, mb = 0.0;
        for (int f = 0; f < frames; f++)
        {
            int off = startIdx + f * win;
            double sa = 0.0, sb = 0.0;
            for (int k = 0; k < win; k++)
            {
                double va = a[off + k];
                double vb = b[off + k];
                sa += va * va;
                sb += vb * vb;
            }
            ea[f] = Math.sqrt(sa / win);
            eb[f] = Math.sqrt(sb / win);
            ma += ea[f];
            mb += eb[f];
        }
        ma /= frames;
        mb /= frames;
        double cov = 0.0, va = 0.0, vb = 0.0;
        for (int f = 0; f < frames; f++)
        {
            double da = ea[f] - ma;
            double db = eb[f] - mb;
            cov += da * db;
            va += da * da;
            vb += db * db;
        }
        return cov / Math.sqrt(Math.max(1e-12, va * vb));
    }
}
