package io.github.electroheavenvn.zaloxposed;

import static org.junit.Assert.*;

import io.github.electroheavenvn.zaloxposed.utilities.Config;
import io.github.electroheavenvn.zaloxposed.utilities.EncryptedBackupHelper;
import io.github.electroheavenvn.zaloxposed.utilities.HookDescriptorCache;
import io.github.electroheavenvn.zaloxposed.utilities.ModUpdateChecker;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

/**
 * Phase 4 (v2.0.0) unit test suite covering:
 *  - BuildConfig.VERSION_NAME single-source sync ("2.0.0")
 *  - Persistent HookDescriptorCache (warm hit, atomic persistence, fingerprint invalidation)
 *  - AES-256-GCM EncryptedBackupHelper (round-trip, wrong password, tamper detection, DoS iter cap)
 *  - Config selective export/import scopes (appearance, voice_dsp, privacy_chat) & encrypted stream backup
 */
public class V20Phase4PlatformTest
{
    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    @Before
    public void setUp() throws Exception
    {
        Config.setAsyncPersistenceForTest(false);
        Config.setConfigFileForTest(new File(tmp.newFolder("cfg200"), "config.json"));
        Config.Load();
        HookDescriptorCache.clearForTest();
    }

    @After
    public void tearDown()
    {
        Config.setAsyncPersistenceForTest(false);
        Config.setConfigFileForTest(null);
        HookDescriptorCache.clearForTest();
    }

    @Test
    public void versionSyncedFromBuildConfigTo200()
    {
        assertEquals("2.0.0", BuildConfig.VERSION_NAME);
        assertEquals(BuildConfig.VERSION_NAME, ModUpdateChecker.CURRENT_VERSION);
    }

    // ==================== Persistent HookDescriptorCache Tests ====================

    @Test
    public void hookDescriptorCachePersistsAndInvalidatesOnFingerprintChange() throws Exception
    {
        File fakeApk = new File(tmp.newFolder("apk"), "zalo.apk");
        try (FileOutputStream fos = new FileOutputStream(fakeApk))
        {
            fos.write("fake-zalo-apk-v26.11".getBytes(StandardCharsets.UTF_8));
        }
        File cacheFile = new File(tmp.newFolder("cache"), "hook_cache.json");
        String fp1 = HookDescriptorCache.computeFingerprint(fakeApk.getAbsolutePath(), "2.0.0");

        // 1. Cold start -> miss -> populate -> flush
        HookDescriptorCache.init(cacheFile, fp1);
        assertFalse(HookDescriptorCache.wasLoadedFromDisk());
        assertNull(HookDescriptorCache.getCachedClass("utils.cfgClass", getClass().getClassLoader()));

        Method sampleMethod = String.class.getDeclaredMethod("substring", int.class, int.class);
        Method sampleMethod2 = String.class.getDeclaredMethod("trim");
        HookDescriptorCache.putClass("utils.cfgClass", String.class);
        HookDescriptorCache.putClasses("utils.resClasses", Arrays.asList(Integer.class, Long.class));
        HookDescriptorCache.putMethod("utils.sample", sampleMethod);
        HookDescriptorCache.putMethods("hook.list", Arrays.asList(sampleMethod, sampleMethod2));
        assertTrue(HookDescriptorCache.flushIfDirty());
        assertTrue(cacheFile.exists());
        assertFalse("Second flush without changes must be a no-op", HookDescriptorCache.flushIfDirty());

        // 2. Warm start with identical fingerprint -> full cache hit
        HookDescriptorCache.clearForTest();
        HookDescriptorCache.init(cacheFile, fp1);
        assertTrue(HookDescriptorCache.wasLoadedFromDisk());
        assertEquals(String.class, HookDescriptorCache.getCachedClass("utils.cfgClass", getClass().getClassLoader()));
        assertEquals(Arrays.asList(Integer.class, Long.class),
            HookDescriptorCache.getCachedClasses("utils.resClasses", getClass().getClassLoader()));
        assertEquals(sampleMethod, HookDescriptorCache.getCachedMethod("utils.sample", getClass().getClassLoader()));
        assertEquals(Arrays.asList(sampleMethod, sampleMethod2),
            HookDescriptorCache.getCachedMethods("hook.list", getClass().getClassLoader()));

        // 3. Fingerprint change (Zalo or module updated) -> automatic invalidation
        String fp2 = HookDescriptorCache.computeFingerprint(fakeApk.getAbsolutePath(), "2.0.1");
        assertNotEquals(fp1, fp2);
        HookDescriptorCache.init(cacheFile, fp2);
        assertFalse(HookDescriptorCache.wasLoadedFromDisk());
        assertEquals(0, HookDescriptorCache.size());
        assertNull(HookDescriptorCache.getCachedClass("utils.cfgClass", getClass().getClassLoader()));
    }

    // ==================== AES-256-GCM Encrypted Backup Tests ====================

    @Test
    public void encryptedBackupRoundTripAndTamperRejection() throws Exception
    {
        String secretPayload = "{\"voice_dsp_mode\":\"woman\",\"note\":\"Xin chào Zalo 😂\"}";
        char[] pass = "MyStr0ngPass!".toCharArray();

        // Short password rejected
        assertNull(EncryptedBackupHelper.encryptToEnvelope(secretPayload, "12345".toCharArray()));

        // Valid AES-256-GCM envelope round-trip
        String env = EncryptedBackupHelper.encryptToEnvelope(secretPayload, pass);
        assertNotNull(env);
        assertTrue(EncryptedBackupHelper.isEncryptedEnvelope(env));
        assertFalse("Ciphertext must not leak plaintext", env.contains("Xin chào"));

        String decrypted = EncryptedBackupHelper.decryptEnvelope(env, "MyStr0ngPass!".toCharArray());
        assertEquals(secretPayload, decrypted);

        // Wrong password rejected by GCM tag
        assertNull(EncryptedBackupHelper.decryptEnvelope(env, "WrongPassword!".toCharArray()));

        // Tampered ciphertext rejected by GCM tag
        JSONObject tampered = new JSONObject(env);
        String ct = tampered.getString("ct");
        char flipped = ct.charAt(0) == 'A' ? 'B' : 'A';
        tampered.put("ct", flipped + ct.substring(1));
        assertNull(EncryptedBackupHelper.decryptEnvelope(tampered.toString(), "MyStr0ngPass!".toCharArray()));

        // Anti-DoS excessive PBKDF2 iteration count rejected immediately
        JSONObject dosEnv = new JSONObject(env);
        dosEnv.put("iter", 5_000_000);
        assertNull(EncryptedBackupHelper.decryptEnvelope(dosEnv.toString(), "MyStr0ngPass!".toCharArray()));
    }

    // ==================== Selective Export/Import & Encrypted Config Streams ====================

    @Test
    public void selectiveExportAndMergeImportPreserveUnrelatedScopesAndSecurity() throws Exception
    {
        // Configure Appearance + Voice DSP + Privacy + Protected PIN
        Config.setGlassOpacity(0.42f);
        Config.setUiPaletteId("sakura_bloom");
        Config.setVoiceDspEnabled(true);
        Config.setVoiceDspMode("synth_encrypted");
        Config.setVoiceDspNukeEnabled(true);
        Config.setVoiceDspNukeIntensity(0.95f);
        Config.setBlockSendSeen(true);
        Config.setAppLockEnabled(true);
        Config.setAppLockPinHash("v1$100000$salt$hash");

        // Export ONLY Voice DSP scope
        String voiceJson = Config.exportJsonRedacted(Config.SCOPE_VOICE_DSP);
        JSONObject voiceObj = new JSONObject(voiceJson);
        assertEquals(Config.SCOPE_VOICE_DSP, voiceObj.getString("_export_scope"));
        assertEquals("synth_encrypted", voiceObj.getString(Config.KEY_VOICE_DSP_MODE));
        assertTrue(voiceObj.getBoolean(Config.KEY_VOICE_DSP_NUKE_ENABLED));
        assertFalse("Voice export must exclude glass_opacity", voiceObj.has(Config.KEY_GLASS_OPACITY));
        assertFalse("Voice export must exclude block_send_seen", voiceObj.has("block_send_seen"));
        assertFalse("Voice export must redact PIN hash", voiceObj.has(Config.KEY_APP_LOCK_PIN_HASH));

        // Export ONLY Appearance scope
        String appJson = Config.exportJsonRedacted(Config.SCOPE_APPEARANCE);
        JSONObject appObj = new JSONObject(appJson);
        assertEquals(Config.SCOPE_APPEARANCE, appObj.getString("_export_scope"));
        assertEquals("sakura_bloom", appObj.getString(Config.KEY_UI_PALETTE_ID));
        assertFalse("Appearance export must exclude voice_dsp keys", appObj.has(Config.KEY_VOICE_DSP_MODE));

        // Reset Voice DSP & change Appearance locally, then selectively import ONLY Voice DSP backup
        Config.setGlassOpacity(0.88f);
        Config.setUiPaletteId("emerald_mist");
        Config.setVoiceDspEnabled(false);
        Config.setVoiceDspMode("normal");
        Config.setVoiceDspNukeEnabled(false);

        assertTrue(Config.importFromJsonString(voiceJson, null));
        // Voice DSP restored from selective backup
        assertTrue(Config.getVoiceDspEnabled());
        assertEquals("synth_encrypted", Config.getVoiceDspMode());
        assertTrue(Config.getVoiceDspNukeEnabled());
        assertEquals(0.95f, Config.getVoiceDspNukeIntensity(), 0.001f);
        // Appearance & Security stayed completely untouched!
        assertEquals(0.88f, Config.getGlassOpacity(), 0.001f);
        assertEquals("emerald_mist", Config.getUiPaletteId());
        assertTrue(Config.getAppLockEnabled());
        assertEquals("v1$100000$salt$hash", Config.getAppLockPinHash());

        // Encrypted stream export -> reset -> encrypted stream import
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        assertTrue(Config.exportEncryptedToStream(baos, "VaultKey99".toCharArray(), Config.SCOPE_APPEARANCE));
        byte[] encBytes = baos.toByteArray();

        Config.setUiPaletteId("ios_ice");
        Config.setGlassOpacity(0.15f);

        // Wrong password fails without altering state
        assertFalse(Config.importEncryptedFromStream(new ByteArrayInputStream(encBytes), "WrongPass".toCharArray(), null));
        assertEquals("ios_ice", Config.getUiPaletteId());

        // Correct password restores Appearance scope while keeping Voice DSP intact
        assertTrue(Config.importEncryptedFromStream(new ByteArrayInputStream(encBytes), "VaultKey99".toCharArray(), null));
        assertEquals("emerald_mist", Config.getUiPaletteId());
        assertEquals(0.88f, Config.getGlassOpacity(), 0.001f);
        assertEquals("synth_encrypted", Config.getVoiceDspMode());
    }

    // ==================== Startup ANR & Main-Screen Freeze Hotfix Regression Tests ====================

    @Test
    public void childProcessDetectionIsolatesZaloBackgroundProcesses()
    {
        assertFalse(Common.isChildProcessName("com.zing.zalo"));
        assertFalse(Common.isChildProcessName(""));
        assertFalse(Common.isChildProcessName(null));
        assertTrue(Common.isChildProcessName("com.zing.zalo:push"));
        assertTrue(Common.isChildProcessName("com.zing.zalo:remote"));
        assertTrue(Common.isChildProcessName("com.zing.zalo:call"));
        assertTrue(Common.isChildProcessName("com.zing.zalo:miniapp"));
    }

    @Test
    public void hookDescriptorCachePersistsFieldNameStringsAcrossWarmStarts() throws Exception
    {
        File cacheFile = new File(tmp.newFolder("strcache"), "hook_cache.json");
        String fp = "zalo.apk|12345|67890|2.0.0";
        HookDescriptorCache.init(cacheFile, fp);
        HookDescriptorCache.putString("tabMe.trackingField", "g");
        HookDescriptorCache.putString("hook.antiRecallRow.msgTypeField", "p");
        assertTrue(HookDescriptorCache.flushIfDirty());

        HookDescriptorCache.clearForTest();
        HookDescriptorCache.init(cacheFile, fp);
        assertTrue(HookDescriptorCache.wasLoadedFromDisk());
        assertEquals("g", HookDescriptorCache.getString("tabMe.trackingField"));
        assertEquals("p", HookDescriptorCache.getString("hook.antiRecallRow.msgTypeField"));
        assertNull(HookDescriptorCache.getString("missing.key"));
    }

    @Test
    public void hookDescriptorCacheAsyncFlushWritesToDiskNonBlocking() throws Exception
    {
        File cacheFile = new File(tmp.newFolder("asynccache"), "hook_cache.json");
        String fp = "zalo.apk|999|888|2.0.0";
        HookDescriptorCache.init(cacheFile, fp);
        HookDescriptorCache.putString("hook.sticker.isHiddenField", "n");
        HookDescriptorCache.flushAsyncIfDirty();

        long deadline = System.currentTimeMillis() + 3000L;
        while (!cacheFile.exists() && System.currentTimeMillis() < deadline)
        {
            Thread.sleep(15L);
        }
        assertTrue("Async flush should persist hook_cache.json", cacheFile.isFile() && cacheFile.length() > 0);
        HookDescriptorCache.clearForTest();
        HookDescriptorCache.init(cacheFile, fp);
        assertTrue(HookDescriptorCache.wasLoadedFromDisk());
        assertEquals("n", HookDescriptorCache.getString("hook.sticker.isHiddenField"));
    }

    @Test
    public void configLoadSkipsSynchronousDiskWriteWhenAsyncPersistenceEnabled() throws Exception
    {
        File coldCfg = new File(tmp.newFolder("coldcfg"), "config.json");
        assertFalse(coldCfg.exists());
        Config.setConfigFileForTest(coldCfg);
        Config.setAsyncPersistenceForTest(true);
        try
        {
            Config.Load();
            // Must return immediately without blocking on fsync; debounced writer persists shortly after
            assertFalse("Cold async load should defer initial disk write", coldCfg.exists());
            long deadline = System.currentTimeMillis() + 3000L;
            while (!coldCfg.exists() && System.currentTimeMillis() < deadline)
            {
                Thread.sleep(25L);
            }
            assertTrue("Async persistence must eventually create config.json", coldCfg.isFile());
        }
        finally
        {
            Config.setAsyncPersistenceForTest(false);
        }
    }

    @Test
    public void hookDescriptorCacheColdVsWarmDetectionMatchesDiskPresence() throws Exception
    {
        File coldCache = new File(tmp.newFolder("coldcache"), "hook_cache.json");
        String fp = "zalo.apk|200000000|1700000000|2.0.0";
        HookDescriptorCache.init(coldCache, fp);
        assertFalse("Fresh install without cache file must be detected as cold start", HookDescriptorCache.wasLoadedFromDisk());

        HookDescriptorCache.putClass("utils.cfgClass", String.class);
        assertTrue(HookDescriptorCache.flushIfDirty());

        HookDescriptorCache.clearForTest();
        HookDescriptorCache.init(coldCache, fp);
        assertTrue("Second launch with matching fingerprint must be warm start", HookDescriptorCache.wasLoadedFromDisk());

        HookDescriptorCache.clearForTest();
        HookDescriptorCache.init(coldCache, "zalo.apk|200000001|1700000000|2.0.0");
        assertFalse("Updated Zalo APK fingerprint must invalidate cache back to cold start", HookDescriptorCache.wasLoadedFromDisk());
    }
}
