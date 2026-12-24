package io.github.electroheavenvn.zaloxposed;

import static org.junit.Assert.*;

import io.github.electroheavenvn.zaloxposed.hooks.custommenu.ZaloXposedSettingsMenuHook;
import io.github.electroheavenvn.zaloxposed.hooks.morphe.FixProviderHook;
import io.github.electroheavenvn.zaloxposed.ui.SecurityLockHelper;
import io.github.electroheavenvn.zaloxposed.utilities.Config;
import io.github.electroheavenvn.zaloxposed.utilities.Logger;
import io.github.electroheavenvn.zaloxposed.utilities.ModUpdateChecker;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.attribute.PosixFilePermission;
import java.util.EnumSet;
import java.util.Set;

public class M1SecurityConfigTest
{
    @Rule
    public TemporaryFolder tempFolder = new TemporaryFolder();

    private File configFile;

    @Before
    public void setUp() throws Exception
    {
        Logger.Init(null);
        Logger.setVerboseEnabled(false);
        configFile = new File(tempFolder.newFolder("cfg"), "config.json");
        Config.setConfigFileForTest(configFile);
        Config.Load();
    }

    @After
    public void tearDown()
    {
        Logger.setVerboseEnabled(false);
        Config.setConfigFileForTest(null);
    }

    @Test
    public void configAtomicSaveAndPosix0600() throws Exception
    {
        Config.setGlassOpacity(0.55f);
        Config.setUiPaletteId("aurora_teal");
        Config.setUiColorAccent(0xFF123456);

        assertTrue(configFile.exists());
        File tmpFile = new File(configFile.getParentFile(), "config.json.tmp");
        assertFalse("Leftover tmp file must not remain", tmpFile.exists());

        Set<PosixFilePermission> perms = Files.getPosixFilePermissions(configFile.toPath());
        assertEquals(
            EnumSet.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE),
            perms
        );

        Config.setConfigFileForTest(configFile);
        Config.Load();
        assertEquals(0.55f, Config.getGlassOpacity(), 0.001f);
        assertEquals("aurora_teal", Config.getUiPaletteId());
        assertEquals(0xFF123456, Config.getUiColorAccent());
    }

    @Test
    public void configDefaultsAndClamping()
    {
        assertFalse("FLAG_SECURE disable default must be false", Config.getDisableFlagSecure());
        assertEquals(0.72f, Config.getGlassOpacity(), 0.001f);
        assertEquals(1.0f, Config.getGlassLightingIntensity(), 0.001f);
        assertEquals("ios_ice", Config.getUiPaletteId());
        assertEquals(0, Config.getUiColorAccent());
        assertFalse(Config.getAppLockEnabled());
        assertTrue(Config.getAppLockBiometric());
        assertTrue(Config.getAppLockProtectControlCenter());
        assertTrue(Config.getAppLockProtectPrivacyShield());
        assertFalse(Config.getPrivacyShieldPersist());
        assertFalse(Config.getPrivacyShieldActive());
        assertFalse(Config.getEnableDoh());

        Config.setGlassOpacity(-2.5f);
        assertEquals(0.0f, Config.getGlassOpacity(), 0.001f);
        Config.setGlassOpacity(5.0f);
        assertEquals(1.0f, Config.getGlassOpacity(), 0.001f);

        Config.setGlassLightingIntensity(-1.0f);
        assertEquals(0.0f, Config.getGlassLightingIntensity(), 0.001f);
        Config.setGlassLightingIntensity(9.0f);
        assertEquals(1.5f, Config.getGlassLightingIntensity(), 0.001f);
    }

    @Test
    public void configMalformedAndWrongTypeResilience() throws Exception
    {
        Files.write(configFile.toPath(), "{ not valid json !!!".getBytes(StandardCharsets.UTF_8));
        Config.setConfigFileForTest(configFile);
        Config.Load();
        assertEquals(0.72f, Config.getGlassOpacity(), 0.001f);
        assertFalse(Config.getDisableFlagSecure());

        String wrongTypes = new JSONObject()
            .put(Config.KEY_DISABLE_FLAG_SECURE, "yes_string_not_bool")
            .put(Config.KEY_GLASS_OPACITY, "not_a_number")
            .put(Config.KEY_UI_PALETTE_ID, 12345)
            .put(Config.KEY_UI_COLOR_DOCK, "red")
            .put(Config.KEY_MSG_TTL, "forever")
            .toString();
        Files.write(configFile.toPath(), wrongTypes.getBytes(StandardCharsets.UTF_8));
        Config.setConfigFileForTest(configFile);
        Config.Load();

        assertFalse(Config.getDisableFlagSecure());
        assertEquals(0.72f, Config.getGlassOpacity(), 0.001f);
        assertEquals("ios_ice", Config.getUiPaletteId());
        assertEquals(0, Config.getUiColorDock());
        assertEquals(0L, Config.getTTL());
    }

    @Test
    public void configRejectsOversizedImport() throws Exception
    {
        byte[] huge = new byte[Config.MAX_CONFIG_BYTES + 128];
        for (int i = 0; i < huge.length; i++) huge[i] = ' ';
        huge[0] = '{';
        huge[huge.length - 1] = '}';

        assertFalse(Config.importFromStream(new ByteArrayInputStream(huge)));

        File oversizedFile = tempFolder.newFile("huge.json");
        Files.write(oversizedFile.toPath(), huge);
        assertFalse(Config.importFromFile(oversizedFile));
    }

    @Test
    public void configExportRedactsPinHashAndLegacyKeys() throws Exception
    {
        assertTrue(SecurityLockHelper.setPin("2580"));
        Config.setAppLockEnabled(true);

        String importPayload = new JSONObject()
            .put("enable_fake_group_role", true)
            .put("fake_group_role_level", 1)
            .put(Config.KEY_GLASS_OPACITY, 2.0)
            .put(Config.KEY_UI_COLOR_CARD, 0xFF00AAFF)
            .toString();
        assertTrue(Config.importFromStream(new ByteArrayInputStream(importPayload.getBytes(StandardCharsets.UTF_8))));

        // PIN hash preserved across import when absent in import JSON
        assertTrue(SecurityLockHelper.isPinConfigured());
        assertTrue(SecurityLockHelper.verifyPin("2580"));
        assertEquals(1.0f, Config.getGlassOpacity(), 0.001f);
        assertEquals(0xFF00AAFF, Config.getUiColorCard());

        String exported = Config.exportJsonRedacted();
        assertFalse(exported.contains(Config.KEY_APP_LOCK_PIN_HASH));
        assertFalse(exported.contains("enable_fake_group_role"));
        assertFalse(exported.contains("fake_group_role_level"));
    }

    @Test
    public void securityLockHelperPinHashingAndVerification()
    {
        assertFalse(SecurityLockHelper.isPinConfigured());
        assertFalse(SecurityLockHelper.setPin(null));
        assertFalse(SecurityLockHelper.setPin("123"));
        assertFalse(SecurityLockHelper.setPin("   "));

        assertTrue(SecurityLockHelper.setPin("4829"));
        String hash1 = Config.getAppLockPinHash();
        assertTrue(SecurityLockHelper.isPinConfigured());
        assertTrue(hash1.startsWith("v1$"));
        assertTrue(SecurityLockHelper.verifyPin("4829"));
        assertFalse(SecurityLockHelper.verifyPin("0000"));
        assertFalse(SecurityLockHelper.verifyPin(null));

        assertTrue(SecurityLockHelper.setPin("4829"));
        String hash2 = Config.getAppLockPinHash();
        assertNotEquals("Salted hashes must differ for identical PINs", hash1, hash2);

        Config.setAppLockEnabled(true);
        SecurityLockHelper.clearPin();
        assertFalse(SecurityLockHelper.isPinConfigured());
        assertFalse(Config.getAppLockEnabled());
    }

    @Test
    public void modUpdateCheckerUrlAndFilenameValidation()
    {
        assertTrue(ModUpdateChecker.isAllowedUpdateUrl(
            "https://github.com/CaLeb-Nguy3n/zaloXpose-releases/releases/latest"));
        assertTrue(ModUpdateChecker.isAllowedUpdateUrl(
            "https://objects.githubusercontent.com/github-production-release-asset-2e65be/zaloXpose.apk"));
        assertTrue(ModUpdateChecker.isAllowedUpdateUrl(
            "https://release-assets.githubusercontent.com/abc/zaloXpose.apk"));
        assertTrue(ModUpdateChecker.isAllowedUpdateUrl(
            "https://github-releases.githubusercontent.com/abc/zaloXpose.apk"));

        assertFalse(ModUpdateChecker.isAllowedUpdateUrl(
            "http://github.com/CaLeb-Nguy3n/zaloXpose-releases/releases/latest"));
        assertFalse(ModUpdateChecker.isAllowedUpdateUrl("file:///sdcard/evil.apk"));
        assertFalse(ModUpdateChecker.isAllowedUpdateUrl("https://evil.com/github.com/CaLeb-Nguy3n/zaloXpose-releases/"));
        assertFalse(ModUpdateChecker.isAllowedUpdateUrl("https://github.com/other/repo/releases/latest"));
        assertFalse(ModUpdateChecker.isAllowedUpdateUrl("https://user:pass@github.com/CaLeb-Nguy3n/zaloXpose-releases/releases"));
        assertFalse(ModUpdateChecker.isAllowedUpdateUrl("https://github.com:8443/CaLeb-Nguy3n/zaloXpose-releases/releases"));

        assertEquals("evil.apk", ModUpdateChecker.sanitizeApkFileName("../../evil.apk", "v1.1.0"));
        assertEquals("bad_name.apk", ModUpdateChecker.sanitizeApkFileName("../dir/bad name", "v1.1.0"));
        assertEquals("zaloXpose_v1.1.0.apk", ModUpdateChecker.sanitizeApkFileName("..", "v1.1.0"));
    }

    @Test
    public void settingsMenuUriValidationRejectsFileAndSelfProviders()
    {
        assertFalse(ZaloXposedSettingsMenuHook.isAllowedUriParts("file", "", "com.zing.zalo"));
        assertFalse(ZaloXposedSettingsMenuHook.isAllowedUriParts("content", "com.zing.zalo.provider.InternalProvider", "com.zing.zalo"));
        assertFalse(ZaloXposedSettingsMenuHook.isAllowedUriParts("content", "com.zing.zalo.db.preferencesprovider", "com.zing.zalo"));
        assertFalse(ZaloXposedSettingsMenuHook.isAllowedUriParts("content", "", "com.zing.zalo"));

        assertTrue(ZaloXposedSettingsMenuHook.isAllowedUriParts(
            "content", "com.android.providers.downloads.documents", "com.zing.zalo"));
    }

    @Test
    public void loggerDefaultsAndNullSafety()
    {
        assertFalse(Logger.isVerboseEnabled());
        Logger.Init(null);
        Logger.v("verbose");
        Logger.d("debug");
        Logger.i("info");
        Logger.w("warn");
        Logger.e("error");
        Logger.e("error", new RuntimeException("boom"));
        Logger.e(new RuntimeException("boom"));

        String sanitized = Logger.sanitize("err\n/data/user/0/com.zing.zalo/files token=abc123 /storage/emulated/0/x");
        assertFalse(sanitized.contains("\n"));
        assertFalse(sanitized.contains("/data/user/0"));
        assertFalse(sanitized.contains("/storage/emulated/0"));
        assertFalse(sanitized.contains("abc123"));
    }

    @Test
    public void fixProviderHookPackageValidation()
    {
        assertFalse(FixProviderHook.isValidMorpheTargetPackage(null));
        assertFalse(FixProviderHook.isValidMorpheTargetPackage(""));
        assertFalse(FixProviderHook.isValidMorpheTargetPackage("com.zing.zalo"));
        assertFalse(FixProviderHook.isValidMorpheTargetPackage("invalidpkg"));
        assertTrue(FixProviderHook.isValidMorpheTargetPackage("com.zing.zalo.morphe"));
    }
}
