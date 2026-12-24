package io.github.electroheavenvn.zaloxposed;

import static org.junit.Assert.*;

import io.github.electroheavenvn.zaloxposed.hooks.custommenu.ZaloXposedSettingsMenuHook;
import io.github.electroheavenvn.zaloxposed.ui.SecurityLockHelper;
import io.github.electroheavenvn.zaloxposed.utilities.Config;
import io.github.electroheavenvn.zaloxposed.utilities.DriveBackupHelper;
import io.github.electroheavenvn.zaloxposed.utilities.MemberNotesStore;
import io.github.electroheavenvn.zaloxposed.utilities.ModUpdateChecker;
import io.github.electroheavenvn.zaloxposed.utilities.SystemCardState;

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

/**
 * Regression suite for P0 hotfix (v1.1.8): security bypasses, DoS caps, data-loss guards, and crash fixes.
 */
public class P0HotfixRegressionTest
{
    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private File configFile;
    private File driveAuthFile;
    private File notesFile;

    @Before
    public void setUp() throws Exception
    {
        configFile = new File(tmp.newFolder("cfg"), "config.json");
        driveAuthFile = new File(tmp.newFolder("drive"), "drive_auth.json");
        notesFile = new File(tmp.newFolder("notes"), "member_notes.json");
        Config.setConfigFileForTest(configFile);
        Config.Load();
        DriveBackupHelper.setAuthFileForTest(driveAuthFile);
        MemberNotesStore.setFileForTest(notesFile);
    }

    @After
    public void tearDown()
    {
        SecurityLockHelper.clearPin();
        DriveBackupHelper.setAuthFileForTest(null);
        MemberNotesStore.setFileForTest(null);
        Config.setConfigFileForTest(null);
    }

    @Test
    public void configImport_cannotWipeOrDisableLocalSecurityAndClampsOutOfRangeFields() throws Exception
    {
        assertTrue(SecurityLockHelper.setPin("2580"));
        Config.setAppLockEnabled(true);
        Config.setAppLockProtectPrivacyShield(true);
        Config.setDisableFlagSecure(false);
        String originalHash = Config.getAppLockPinHash();

        String maliciousImport = new JSONObject()
            .put(Config.KEY_APP_LOCK_PIN_HASH, "")
            .put(Config.KEY_APP_LOCK_ENABLED, false)
            .put(Config.KEY_APP_LOCK_PROTECT_PRIVACY_SHIELD, false)
            .put(Config.KEY_DISABLE_FLAG_SECURE, true)
            .put(Config.KEY_CHAT_FONT_SCALE, 999999.0)
            .put(Config.KEY_MSG_TTL, -500L)
            .put(Config.KEY_DEFAULT_RTF_SIZE, 999)
            .put(Config.KEY_UNLOCK_Z_CLOUD, true)
            .toString();

        assertTrue(Config.importFromStream(new ByteArrayInputStream(maliciousImport.getBytes(StandardCharsets.UTF_8))));

        assertEquals(originalHash, Config.getAppLockPinHash());
        assertTrue(Config.getAppLockEnabled());
        assertTrue(Config.getAppLockProtectPrivacyShield());
        assertFalse(Config.getDisableFlagSecure());
        assertTrue(SecurityLockHelper.verifyPin("2580"));

        assertTrue(Config.getChatFontScale() >= 0.7f && Config.getChatFontScale() <= 2.0f);
        assertEquals(0L, Config.getTTL());
        assertTrue(Config.getUnlockZCloud());
    }

    @Test
    public void securityLockHelper_rejectsExcessivePbkdf2IterationsAndEnforcesLockout()
    {
        // 2.1B PBKDF2 iterations must be rejected immediately without hanging
        Config.setAppLockPinHash("v1$2147483647$AAAAAAAAAAAAAAAAAAAAAA==$AAAAAAAAAAAAAAAAAAAAAA==");
        long start = System.nanoTime();
        assertFalse(SecurityLockHelper.isPinConfigured());
        assertFalse(SecurityLockHelper.verifyPin("1234"));
        long elapsedMs = (System.nanoTime() - start) / 1_000_000L;
        assertTrue("Excessive iterations should fail fast, took " + elapsedMs + "ms", elapsedMs < 500L);

        // Lockout after 5 failed attempts must block even the correct PIN
        assertTrue(SecurityLockHelper.setPin("4829"));
        for (int i = 0; i < 5; i++)
        {
            assertFalse(SecurityLockHelper.verifyPin("0000"));
        }
        assertTrue(SecurityLockHelper.getRemainingLockoutSeconds() > 0L);
        assertFalse("Valid PIN must remain blocked during active lockout", SecurityLockHelper.verifyPin("4829"));
    }

    @Test
    public void modUpdateChecker_blocksPathTraversalAndExtractsSha256()
    {
        assertFalse(ModUpdateChecker.isAllowedUpdateUrl(
            "https://github.com/CaLeb-Nguy3n/zaloXpose-releases/../../attacker/repo/releases/download/v1/evil.apk"));
        assertFalse(ModUpdateChecker.isAllowedUpdateUrl(
            "https://github.com/CaLeb-Nguy3n/zaloXpose-releases/%2e%2e/attacker/evil.apk"));
        assertTrue(ModUpdateChecker.isAllowedUpdateUrl(
            "https://github.com/CaLeb-Nguy3n/zaloXpose-releases/releases/download/v1.1.8/app.apk"));

        String expected = "d86efe151e09bf4ca8440cb3bfa0a81be2544f70c78587daf0266dfca2fa25df";
        assertEquals(expected, ModUpdateChecker.extractExpectedSha256("sha256:" + expected.toUpperCase(), ""));
        assertEquals(expected, ModUpdateChecker.extractExpectedSha256("", "Release notes\nSHA-256: " + expected));
        assertEquals("", ModUpdateChecker.extractExpectedSha256("sha256:nothex", "no hash here"));
    }

    @Test
    public void settingsMenuUriFilter_blocksMultiUserAtPrefixSelfProviders()
    {
        assertFalse(ZaloXposedSettingsMenuHook.isAllowedUriParts(
            "content", "0@com.zing.zalo.provider.InternalProvider", "com.zing.zalo"));
        assertFalse(ZaloXposedSettingsMenuHook.isAllowedUriParts(
            "content", "10@com.zing.zalo:443", "com.zing.zalo"));
        assertFalse(ZaloXposedSettingsMenuHook.isAllowedUriParts(
            "content", "0@COM.ZING.ZALO.db.preferencesprovider", "com.zing.zalo"));
        assertTrue(ZaloXposedSettingsMenuHook.isAllowedUriParts(
            "content", "0@com.android.providers.downloads.documents", "com.zing.zalo"));
    }

    @Test
    public void driveBackupHelper_isolatesOAuthTokensPerEmailAccount()
    {
        assertTrue(DriveBackupHelper.saveOAuthCredentials(
            "alice@example.com", "ya29.alice_secret_token_123456", "", "", "", 3600));

        assertTrue(DriveBackupHelper.hasSavedToken("alice@example.com"));
        assertEquals("ya29.alice_secret_token_123456", DriveBackupHelper.getValidAccessToken("alice@example.com"));

        // Must NEVER leak Alice's token when Bob's email is requested
        assertFalse(DriveBackupHelper.hasSavedToken("bob@example.com"));
        assertNull(DriveBackupHelper.getValidAccessToken("bob@example.com"));
    }

    @Test
    public void systemCardState_pipeOnlySlashCommandsReturnNullWithoutCrash()
    {
        assertNull(SystemCardState.parseSlashCommand("/sys |"));
        assertNull(SystemCardState.parseSlashCommand("/sys |||"));
        assertNull(SystemCardState.parseSlashCommand("/bday |"));
        assertNull(SystemCardState.parseSlashCommand("/ecard |"));
        assertNotNull(SystemCardState.parseSlashCommand("/sys Title | Body"));
    }

    @Test
    public void memberNotesStore_refusesToWipeCorruptFileOnSubsequentWrite() throws Exception
    {
        String corrupt = "{corrupt_user_data_keep_intact";
        Files.write(notesFile.toPath(), corrupt.getBytes(StandardCharsets.UTF_8));
        MemberNotesStore.setFileForTest(notesFile);

        assertEquals("", MemberNotesStore.getNote("g1", "u1"));
        MemberNotesStore.setNote("g1", "u2", "new note");

        String stillOnDisk = new String(Files.readAllBytes(notesFile.toPath()), StandardCharsets.UTF_8);
        assertEquals("Corrupt notes file must not be silently wiped", corrupt, stillOnDisk);
    }
}
