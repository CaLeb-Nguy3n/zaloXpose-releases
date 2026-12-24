package io.github.electroheavenvn.zaloxposed;

import static org.junit.Assert.*;

import io.github.electroheavenvn.zaloxposed.hooks.ui.CustomReactionHook;
import io.github.electroheavenvn.zaloxposed.utilities.Config;
import io.github.electroheavenvn.zaloxposed.utilities.DriveBackupHelper;
import io.github.electroheavenvn.zaloxposed.utilities.LiquidGlassKit;
import io.github.electroheavenvn.zaloxposed.utilities.LiquidGlassShader;
import io.github.electroheavenvn.zaloxposed.utilities.MemberNotesStore;
import io.github.electroheavenvn.zaloxposed.utilities.ModUpdateChecker;
import io.github.electroheavenvn.zaloxposed.utilities.StickerMakerHelper;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.attribute.PosixFilePermission;
import java.util.List;
import java.util.Set;

public class V11FeaturesContractTest
{
    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    @Before
    public void setUp() throws Exception
    {
        Config.setConfigFileForTest(new File(tmp.newFolder("cfg"), "config.json"));
        Config.Load();
        DriveBackupHelper.setAuthFileForTest(new File(tmp.newFolder("drive"), "drive_auth.json"));
        MemberNotesStore.setFileForTest(new File(tmp.newFolder("notes"), "member_notes.json"));
    }

    @After
    public void tearDown()
    {
        DriveBackupHelper.setAuthFileForTest(null);
        MemberNotesStore.setFileForTest(null);
        Config.setConfigFileForTest(null);
    }

    @Test
    public void versionBumpedTo114AndUpdateFormattingClean()
    {
        assertEquals(BuildConfig.VERSION_NAME, ModUpdateChecker.CURRENT_VERSION);
        byte[] zaloCert = io.github.electroheavenvn.zaloxposed.hooks.permanent.SpoofZaloSignatureHook.getOfficialCertBytes();
        assertEquals(417, zaloCert.length);
        byte[] sha = io.github.electroheavenvn.zaloxposed.hooks.permanent.SpoofZaloSignatureHook.getOfficialCertSha256();
        StringBuilder hex = new StringBuilder();
        for (byte b : sha) hex.append(String.format("%02x", b & 0xff));
        assertEquals("d86efe151e09bf4ca8440cb3bfa0a81be2544f70c78587daf0266dfca2fa25df", hex.toString());
        String raw = "## Title\n### Tiếng Việt\n- **Sửa lỗi:** Mượt hơn\n### English\n- **Fix:** Smoother\n---\nSHA";
        String vi = ModUpdateChecker.cleanChangelogText(raw, false);
        String en = ModUpdateChecker.cleanChangelogText(raw, true);
        assertTrue(vi.contains("Sửa lỗi: Mượt hơn"));
        assertFalse(vi.contains("**"));
        assertFalse(vi.contains("Smoother"));
        assertTrue(en.contains("Fix: Smoother"));
        assertFalse(en.contains("Mượt hơn"));

        String sizeStr = ModUpdateChecker.formatFileSizeMb(107_190_584L);
        assertTrue(sizeStr.contains("102") && sizeStr.endsWith("MB"));

        // ZaloLauncherActivity is Zalo's single main UI activity and must trigger startup OTA check
        assertTrue(ModUpdateChecker.isEligibleStartupActivity("ZaloLauncherActivity"));
        assertFalse(ModUpdateChecker.isEligibleStartupActivity("StartupActivity"));
        assertFalse(ModUpdateChecker.isEligibleStartupActivity("SplashActivity"));
        assertFalse(ModUpdateChecker.isEligibleStartupActivity("PasscodeActivity"));
        assertFalse(ModUpdateChecker.isEligibleStartupActivity("ZmInCallActivity"));
        assertFalse(ModUpdateChecker.isEligibleStartupActivity("NotificationReceiverTrampolineActivity"));
        assertFalse(ModUpdateChecker.isEligibleStartupActivity("ZAdsActivity"));
        assertFalse(ModUpdateChecker.isEligibleStartupActivity("MessagePopupActivity"));

        // Verify AGSL shaders contain valid main entry point and live backdrop lens uniforms
        assertTrue(LiquidGlassShader.OPTICAL_GLASS_AGSL.contains("half4 main(float2 fragCoord)"));
        assertTrue(LiquidGlassShader.BACKDROP_REFRACT_AGSL.contains("uniform shader uBackdrop;"));
        assertTrue(LiquidGlassShader.LIVE_BACKDROP_LENS_AGSL.contains("uniform shader uBackdrop;"));
        assertTrue(LiquidGlassShader.LIVE_BACKDROP_LENS_AGSL.contains("half4 main(float2 fragCoord)"));

        // Verify perceptual luminance check used for Zalo in-app Light/Dark theme detection
        assertTrue(LiquidGlassKit.isDarkColor(0xFF1A1A1A));
        assertTrue(LiquidGlassKit.isDarkColor(0xFF111111));
        assertFalse(LiquidGlassKit.isDarkColor(0xFFFFFFFF));
        assertFalse(LiquidGlassKit.isDarkColor(0xFFF4F6FA));
    }

    @Test
    public void stickerMaker_encodesValidLoopingGif89aAndArmsFile() throws Exception
    {
        int w = 16, h = 16;
        int[] f1 = new int[w * h];
        int[] f2 = new int[w * h];
        for (int i = 0; i < w * h; i++)
        {
            f1[i] = (i % 2 == 0) ? 0xFFFF0000 : 0x00000000;
            f2[i] = (i % 2 == 0) ? 0xFF00FF00 : 0xFF0000FF;
        }
        byte[] gif = StickerMakerHelper.encodeAnimatedGif(w, h, java.util.Arrays.asList(f1, f2), 12);
        assertNotNull(gif);
        assertTrue(gif.length > 800);
        String header = new String(gif, 0, 6, java.nio.charset.StandardCharsets.US_ASCII);
        assertEquals("GIF89a", header);
        assertEquals(0x3B, gif[gif.length - 1] & 0xFF);
        String bodyStr = new String(gif, java.nio.charset.StandardCharsets.ISO_8859_1);
        assertTrue("Must contain NETSCAPE2.0 loop extension", bodyStr.contains("NETSCAPE2.0"));

        File dummy = tmp.newFile("test_stk.gif");
        assertTrue(StickerMakerHelper.isAnimatedSticker(dummy));
        StickerMakerHelper.armForSend(dummy, 280, 280);
        StickerMakerHelper.ArmedSticker armed = StickerMakerHelper.consumeArmed();
        assertNotNull(armed);
        assertEquals(dummy, armed.file);
        assertEquals(280, armed.width);
        assertNull(StickerMakerHelper.consumeArmed());
    }

    @Test
    public void driveBackupHelper_normalizesTokensAndStoresPrivately() throws Exception
    {
        assertEquals("ya29.abc123", DriveBackupHelper.normalizeTokenInput("  Bearer ya29.abc123  "));
        assertEquals("ya29.fromjson", DriveBackupHelper.normalizeTokenInput("{\"access_token\":\"ya29.fromjson\"}"));
        assertEquals("", DriveBackupHelper.normalizeTokenInput("   "));

        assertTrue(DriveBackupHelper.saveOAuthCredentials(
            "user@example.com", "Bearer ya29.test_token_value_123456", "", "", "", 3600));
        assertTrue(DriveBackupHelper.hasSavedToken("user@example.com"));
        assertEquals("ya29.test_token_value_123456", DriveBackupHelper.getValidAccessToken("user@example.com"));
        assertEquals("user@example.com", DriveBackupHelper.getConnectedEmail());

        File f = DriveBackupHelper.getAuthFile();
        assertTrue(f.exists());
        Set<PosixFilePermission> perms = Files.getPosixFilePermissions(f.toPath());
        assertFalse(perms.contains(PosixFilePermission.GROUP_READ));
        assertFalse(perms.contains(PosixFilePermission.OTHERS_READ));

        // Drive OAuth token must NEVER appear in redacted config export
        assertFalse(Config.exportJsonRedacted().contains("ya29.test_token_value_123456"));

        String gaiaId = DriveBackupHelper.deriveStableAccountId("user@example.com");
        assertEquals(21, gaiaId.length());
        assertEquals(gaiaId, DriveBackupHelper.deriveStableAccountId("USER@example.com"));

        DriveBackupHelper.clearCredentials();
        assertFalse(DriveBackupHelper.hasSavedToken("user@example.com"));
    }

    @Test
    public void customReaction_normalizesTextAndEmojiAndTracksRecents()
    {
        assertEquals("Đỉnh 🔥", CustomReactionHook.normalizeReactionInput("  Đỉnh\n🔥  "));
        assertEquals("", CustomReactionHook.normalizeReactionInput("   \n  "));
        assertEquals(24, CustomReactionHook.normalizeReactionInput("123456789012345678901234567890").length());

        Config.addRecentCustomReaction("Quá đỉnh");
        Config.addRecentCustomReaction("👑");
        List<String> recents = Config.getRecentCustomReactions();
        assertEquals("👑", recents.get(0));
        assertEquals("Quá đỉnh", recents.get(1));
    }

    @Test
    public void liquidGlassKit_continuousOpacityLightingAndColorResolution()
    {
        int clearA = LiquidGlassKit.computeSurfaceAlpha(0.0f, 20, 255);
        int midA = LiquidGlassKit.computeSurfaceAlpha(0.5f, 20, 255);
        int opaqueA = LiquidGlassKit.computeSurfaceAlpha(1.0f, 20, 255);
        assertEquals(20, clearA);
        assertEquals(255, opaqueA);
        assertTrue(clearA < midA && midA < opaqueA);

        int darkLight = LiquidGlassKit.computeLightAlpha(120, 0.0f, 0.5f);
        int normLight = LiquidGlassKit.computeLightAlpha(120, 1.0f, 0.5f);
        int vividLight = LiquidGlassKit.computeLightAlpha(120, 1.5f, 0.5f);
        assertEquals(0, darkLight);
        assertTrue(normLight > 0 && vividLight >= normLight);

        // Clear glass boosts rim brightness slightly over opaque glass for edge legibility
        int clearRim = LiquidGlassKit.computeLightAlpha(120, 1.0f, 0.0f);
        int solidRim = LiquidGlassKit.computeLightAlpha(120, 1.0f, 1.0f);
        assertTrue(clearRim > solidRim);

        // Palette & per-component override resolution
        Config.setUiPaletteId("aurora_violet");
        assertEquals("aurora_violet", LiquidGlassKit.getActivePalette().id);
        assertEquals(0xFF7C3AED, LiquidGlassKit.resolveAccentColor(false));

        Config.setUiColorAccent(0xFF10B981);
        assertEquals(0xFF10B981, LiquidGlassKit.resolveAccentColor(false));

        Config.setUiColorDock(0xFF223344);
        assertEquals(0x223344, LiquidGlassKit.resolveDockRgb(false));
        Config.setUiColorDock(0);
        assertEquals(LiquidGlassKit.getActivePalette().surfaceLightRgb, LiquidGlassKit.resolveDockRgb(false));
    }

    @Test
    public void memberNotesStore_tagsAndLocalMutePersist()
    {
        MemberNotesStore.setTag("g100", "u55", "VIP");
        MemberNotesStore.setLocallyMuted("g100", "u55", true);
        assertEquals("VIP", MemberNotesStore.getTag("g100", "u55"));
        assertTrue(MemberNotesStore.isLocallyMuted("g100", "u55"));
        assertTrue(MemberNotesStore.isMutedAnywhere("u55"));

        MemberNotesStore.setLocallyMuted("g100", "u55", false);
        assertFalse(MemberNotesStore.isLocallyMuted("g100", "u55"));
        assertFalse(MemberNotesStore.isMutedAnywhere("u55"));
    }
}
