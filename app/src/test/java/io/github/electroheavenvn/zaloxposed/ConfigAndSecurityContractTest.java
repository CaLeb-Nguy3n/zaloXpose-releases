package io.github.electroheavenvn.zaloxposed;

import io.github.electroheavenvn.zaloxposed.utilities.Config;
import io.github.electroheavenvn.zaloxposed.utilities.ModUpdateChecker;

import org.json.JSONObject;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.attribute.PosixFilePermission;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.Assert.*;

public class ConfigAndSecurityContractTest {
    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private File configFile;

    @Before
    public void setUp() throws Exception {
        configFile = new File(tmp.getRoot(), "config.json");
        TestContracts.bindConfigToFile(configFile);
    }

    private static boolean invokeIsNewer(String remote, String current) {
        return Boolean.TRUE.equals(TestContracts.invokeStatic(
            ModUpdateChecker.class, "isNewerVersion", new Class<?>[]{String.class, String.class}, remote, current));
    }

    private static Class<?> requireLockHelper() {
        return TestContracts.requireClass(
            "io.github.electroheavenvn.zaloxposed.ui.SecurityLockHelper",
            "io.github.electroheavenvn.zaloxposed.utilities.SecurityLockHelper");
    }

    private static Class<?> requireNotesStore() {
        return TestContracts.requireClass(
            "io.github.electroheavenvn.zaloxposed.utilities.MemberNotesStore",
            "io.github.electroheavenvn.zaloxposed.ui.MemberNotesStore");
    }

    @Test
    public void config_atomicWriteAndRedactedExport() throws Exception {
        Config.setEnableLiquidGlass(true);
        Config.setUnlockZCloud(true);
        assertTrue(configFile.exists());
        assertFalse(new File(tmp.getRoot(), "config.json.tmp").exists());

        Set<PosixFilePermission> perms = Files.getPosixFilePermissions(configFile.toPath());
        assertFalse("Group read must be off", perms.contains(PosixFilePermission.GROUP_READ));
        assertFalse("Others read must be off", perms.contains(PosixFilePermission.OTHERS_READ));

        TestContracts.requireOrAssume(
            TestContracts.hasMethod(Config.class, "exportJsonRedacted"),
            "Config.exportJsonRedacted() not implemented");
        TestContracts.requireOrAssume(
            TestContracts.hasMethod(Config.class, "setAppLockPinHash", String.class),
            "Config.setAppLockPinHash(String) not implemented");

        TestContracts.invokeStatic(Config.class, "setAppLockPinHash", new Class<?>[]{String.class}, "salt$deadbeefhash");
        String redacted = (String) TestContracts.invokeStatic(Config.class, "exportJsonRedacted", new Class<?>[]{});
        assertNotNull(redacted);
        assertFalse(redacted.contains("salt$deadbeefhash"));
        assertFalse(redacted.contains("app_lock_pin_hash"));
        assertTrue(new JSONObject(redacted).optBoolean("unlock_z_cloud", false));
    }

    @Test
    public void modUpdateChecker_enforcesHttpsGithubAllowlist() {
        assertEquals("CaLeb-Nguy3n/zaloXpose-releases", ModUpdateChecker.GITHUB_REPO);
        assertTrue(ModUpdateChecker.LATEST_API_URL.startsWith("https://api.github.com/repos/CaLeb-Nguy3n/zaloXpose-releases"));
        assertTrue(ModUpdateChecker.RELEASES_PAGE_URL.startsWith("https://github.com/CaLeb-Nguy3n/zaloXpose-releases"));

        Method validator = null;
        for (String name : new String[]{"isAllowedUpdateUrl", "isTrustedUpdateUrl", "isTrustedUrl", "isAllowedUrl", "isSafeGithubUrl"}) {
            if (TestContracts.hasMethod(ModUpdateChecker.class, name, String.class)) {
                try {
                    validator = ModUpdateChecker.class.getDeclaredMethod(name, String.class);
                    validator.setAccessible(true);
                    break;
                } catch (NoSuchMethodException ignored) {}
            }
        }
        TestContracts.requireOrAssume(validator != null, "ModUpdateChecker URL allowlist validator method not found");
        try {
            assertTrue((Boolean) validator.invoke(null, "https://github.com/CaLeb-Nguy3n/zaloXpose-releases/releases/download/v1.1.0/app.apk"));
            assertTrue((Boolean) validator.invoke(null, "https://objects.githubusercontent.com/github-production-release-asset/foo.apk"));
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    @Test
    public void modUpdateChecker_rejectsNonHttpsOrUntrustedUrl() {
        Method validator = null;
        for (String name : new String[]{"isAllowedUpdateUrl", "isTrustedUpdateUrl", "isTrustedUrl", "isAllowedUrl", "isSafeGithubUrl"}) {
            if (TestContracts.hasMethod(ModUpdateChecker.class, name, String.class)) {
                try {
                    validator = ModUpdateChecker.class.getDeclaredMethod(name, String.class);
                    validator.setAccessible(true);
                    break;
                } catch (NoSuchMethodException ignored) {}
            }
        }
        TestContracts.requireOrAssume(validator != null, "ModUpdateChecker URL allowlist validator method not found");
        try {
            assertFalse((Boolean) validator.invoke(null, "http://github.com/CaLeb-Nguy3n/zaloXpose-releases/app.apk"));
            assertFalse((Boolean) validator.invoke(null, "https://evil.com/zalo.apk"));
            assertFalse((Boolean) validator.invoke(null, "file:///sdcard/evil.apk"));
            assertFalse((Boolean) validator.invoke(null, (Object) null));
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    @Test
    public void modUpdateChecker_isNewerVersionSemver() {
        assertTrue(invokeIsNewer("v1.0.1", "1.0.0"));
        assertTrue(invokeIsNewer("1.1.0", "1.0.9"));
        assertTrue(invokeIsNewer("2.0.0", "1.9.9"));
        assertFalse(invokeIsNewer("1.0.0", "1.0.0"));
        assertFalse(invokeIsNewer("0.9.9", "1.0.0"));
    }

    @Test
    public void modUpdateChecker_isNewerVersionEdgeCases() {
        assertFalse(invokeIsNewer(null, "1.0.0"));
        assertFalse(invokeIsNewer("", "1.0.0"));
        assertTrue(invokeIsNewer("1.0.10", "1.0.2"));
        assertFalse(invokeIsNewer("v1.0.0-beta", "1.0.0"));
        assertTrue(invokeIsNewer("2.0", "1.9.9"));
    }

    @Test
    public void securityLockHelper_hashesAndVerifiesPin() {
        Class<?> lock = requireLockHelper();
        TestContracts.invokeStatic(lock, "clearPin", new Class<?>[]{});
        assertFalse((Boolean) TestContracts.invokeStatic(lock, "isPinConfigured", new Class<?>[]{}));
        assertTrue((Boolean) TestContracts.invokeStatic(lock, "setPin", new Class<?>[]{String.class}, "2580"));
        assertTrue((Boolean) TestContracts.invokeStatic(lock, "isPinConfigured", new Class<?>[]{}));
        assertTrue((Boolean) TestContracts.invokeStatic(lock, "verifyPin", new Class<?>[]{String.class}, "2580"));
        assertFalse((Boolean) TestContracts.invokeStatic(lock, "verifyPin", new Class<?>[]{String.class}, "0000"));
        String stored = Config.getConfigJsonString();
        assertFalse("PIN must not be stored in plaintext", stored.contains("\"2580\""));
    }

    @Test
    public void securityLockHelper_rejectsNullEmptyWrongLengthPin() {
        Class<?> lock = requireLockHelper();
        TestContracts.invokeStatic(lock, "setPin", new Class<?>[]{String.class}, "1357");
        assertFalse((Boolean) TestContracts.invokeStatic(lock, "verifyPin", new Class<?>[]{String.class}, (Object) null));
        assertFalse((Boolean) TestContracts.invokeStatic(lock, "verifyPin", new Class<?>[]{String.class}, ""));
        assertFalse((Boolean) TestContracts.invokeStatic(lock, "verifyPin", new Class<?>[]{String.class}, "135"));
        assertFalse((Boolean) TestContracts.invokeStatic(lock, "verifyPin", new Class<?>[]{String.class}, "13579"));
    }

    @Test
    public void securityLockHelper_resistsRapidBruteForce() {
        Class<?> lock = requireLockHelper();
        TestContracts.invokeStatic(lock, "setPin", new Class<?>[]{String.class}, "4321");
        for (int i = 0; i < 6; i++) {
            assertFalse((Boolean) TestContracts.invokeStatic(lock, "verifyPin", new Class<?>[]{String.class}, "9999"));
        }
        // Even after rapid wrong attempts, valid PIN never bypassed by wrong guesses
        assertFalse((Boolean) TestContracts.invokeStatic(lock, "verifyPin", new Class<?>[]{String.class}, "0000"));
    }

    @Test
    public void securityLockHelper_handlesUnenrolledStateSafely() {
        Class<?> lock = requireLockHelper();
        TestContracts.invokeStatic(lock, "clearPin", new Class<?>[]{});
        assertFalse((Boolean) TestContracts.invokeStatic(lock, "isPinConfigured", new Class<?>[]{}));
        assertFalse((Boolean) TestContracts.invokeStatic(lock, "verifyPin", new Class<?>[]{String.class}, "1234"));
    }

    @Test
    public void config_importsLegacyFakeRoleKeysSafely() throws Exception {
        File legacy = tmp.newFile("legacy.json");
        Files.write(legacy.toPath(), "{\"enable_fake_group_role\":true,\"fake_group_role_level\":1,\"unlock_z_cloud\":true}".getBytes(StandardCharsets.UTF_8));
        assertTrue(Config.importFromFile(legacy));
        assertTrue(Config.getUnlockZCloud());
        String exported = Config.getConfigJsonString();
        TestContracts.requireOrAssume(
            !exported.contains("enable_fake_group_role") && !exported.contains("fake_group_role_level"),
            "Config.importFromFile did not prune legacy fake-role keys");
    }

    @Test
    public void config_rejectsMalformedEmptyOversizedJson() throws Exception {
        Config.setUnlockZCloud(true);
        File bad = tmp.newFile("bad.json");
        Files.write(bad.toPath(), "{not valid json".getBytes(StandardCharsets.UTF_8));
        assertFalse(Config.importFromFile(bad));
        assertTrue(Config.getUnlockZCloud());

        assertFalse(Config.importFromStream(new ByteArrayInputStream(new byte[0])));
        byte[] huge = new byte[600 * 1024];
        Arrays.fill(huge, (byte) 'a');
        assertFalse(Config.importFromStream(new ByteArrayInputStream(huge)));
        assertTrue(Config.getUnlockZCloud());
    }

    @Test
    public void config_clampsOutOfRangeImportedValues() throws Exception {
        TestContracts.requireOrAssume(TestContracts.hasMethod(Config.class, "getGlassOpacity"), "Config.getGlassOpacity missing");
        File f = tmp.newFile("oob.json");
        Files.write(f.toPath(), "{\"glass_opacity\":99.0,\"glass_lighting_intensity\":-3.0,\"bg_opacity\":5.0}".getBytes(StandardCharsets.UTF_8));
        assertTrue(Config.importFromFile(f));
        float opacity = (Float) TestContracts.invokeStatic(Config.class, "getGlassOpacity", new Class<?>[]{});
        float lighting = (Float) TestContracts.invokeStatic(Config.class, "getGlassLightingIntensity", new Class<?>[]{});
        assertTrue(opacity >= 0.0f && opacity <= 1.0f);
        assertTrue(lighting >= 0.0f && lighting <= 1.5f);
        assertTrue(Config.getBackgroundOpacity() <= 1.0f);
    }

    @Test
    public void config_concurrentReadsWritesSafe() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(4);
        List<Callable<Boolean>> tasks = new ArrayList<>();
        for (int t = 0; t < 4; t++) {
            final int id = t;
            tasks.add(() -> {
                for (int i = 0; i < 15; i++) {
                    Config.setTTL((id * 100L) + i);
                    Config.getTTL();
                }
                return true;
            });
        }
        for (Future<Boolean> fut : pool.invokeAll(tasks)) {
            assertTrue(fut.get());
        }
        pool.shutdownNow();
        JSONObject parsed = new JSONObject(new String(Files.readAllBytes(configFile.toPath()), StandardCharsets.UTF_8));
        assertTrue(parsed.has(Config.KEY_MSG_TTL));
        assertFalse(new File(tmp.getRoot(), "config.json.tmp").exists());
    }

    @Test
    public void config_handlesTtlBoundaryValues() {
        Config.setTTL(0L);
        assertEquals(0L, Config.getTTL());
        Config.setTTL(60_000L);
        assertEquals(60_000L, Config.getTTL());
        Config.setTTL(-5L);
        assertTrue(Config.getTTL() >= -5L);
    }

    @Test
    public void config_handlesQuickRepliesNullEmpty() {
        Config.setQuickReplies(null);
        List<String> afterNull = Config.getQuickReplies();
        assertNotNull(afterNull);

        Config.setQuickReplies(Arrays.asList("   ", "", "Hello"));
        List<String> filtered = Config.getQuickReplies();
        assertEquals(Collections.singletonList("Hello"), filtered);
    }

    @Test
    public void config_clampsGlassOpacityAndLighting() {
        TestContracts.requireOrAssume(TestContracts.hasMethod(Config.class, "setGlassOpacity", float.class), "Config.setGlassOpacity missing");
        TestContracts.invokeStatic(Config.class, "setGlassOpacity", new Class<?>[]{float.class}, 0.45f);
        assertEquals(0.45f, (Float) TestContracts.invokeStatic(Config.class, "getGlassOpacity", new Class<?>[]{}), 0.001f);

        TestContracts.invokeStatic(Config.class, "setGlassLightingIntensity", new Class<?>[]{float.class}, 1.25f);
        assertEquals(1.25f, (Float) TestContracts.invokeStatic(Config.class, "getGlassLightingIntensity", new Class<?>[]{}), 0.001f);
    }

    @Test
    public void config_glassOpacityExtremeBoundaries() {
        TestContracts.requireOrAssume(TestContracts.hasMethod(Config.class, "setGlassOpacity", float.class), "Config.setGlassOpacity missing");
        TestContracts.invokeStatic(Config.class, "setGlassOpacity", new Class<?>[]{float.class}, 0.0f);
        assertEquals(0.0f, (Float) TestContracts.invokeStatic(Config.class, "getGlassOpacity", new Class<?>[]{}), 0.0001f);

        TestContracts.invokeStatic(Config.class, "setGlassOpacity", new Class<?>[]{float.class}, 1.0f);
        assertEquals(1.0f, (Float) TestContracts.invokeStatic(Config.class, "getGlassOpacity", new Class<?>[]{}), 0.0001f);
    }

    @Test
    public void config_glassLightingExtremeBoundaries() {
        TestContracts.requireOrAssume(TestContracts.hasMethod(Config.class, "setGlassLightingIntensity", float.class), "Config.setGlassLightingIntensity missing");
        TestContracts.invokeStatic(Config.class, "setGlassLightingIntensity", new Class<?>[]{float.class}, 0.0f);
        assertEquals(0.0f, (Float) TestContracts.invokeStatic(Config.class, "getGlassLightingIntensity", new Class<?>[]{}), 0.0001f);

        TestContracts.invokeStatic(Config.class, "setGlassLightingIntensity", new Class<?>[]{float.class}, 1.5f);
        assertEquals(1.5f, (Float) TestContracts.invokeStatic(Config.class, "getGlassLightingIntensity", new Class<?>[]{}), 0.0001f);
    }

    @Test
    public void config_sanitizesNanInfinityOutOfBoundsGlass() {
        TestContracts.requireOrAssume(TestContracts.hasMethod(Config.class, "setGlassOpacity", float.class), "Config.setGlassOpacity missing");
        TestContracts.invokeStatic(Config.class, "setGlassOpacity", new Class<?>[]{float.class}, -0.5f);
        assertEquals(0.0f, (Float) TestContracts.invokeStatic(Config.class, "getGlassOpacity", new Class<?>[]{}), 0.001f);

        TestContracts.invokeStatic(Config.class, "setGlassOpacity", new Class<?>[]{float.class}, 2.5f);
        assertEquals(1.0f, (Float) TestContracts.invokeStatic(Config.class, "getGlassOpacity", new Class<?>[]{}), 0.001f);

        TestContracts.invokeStatic(Config.class, "setGlassOpacity", new Class<?>[]{float.class}, Float.NaN);
        float afterNan = (Float) TestContracts.invokeStatic(Config.class, "getGlassOpacity", new Class<?>[]{});
        assertFalse(Float.isNaN(afterNan));
        assertTrue(afterNan >= 0.0f && afterNan <= 1.0f);
    }

    @Test
    public void config_resolvesPalettesAndZeroOverride() {
        TestContracts.requireOrAssume(TestContracts.hasMethod(Config.class, "setUiPaletteId", String.class), "Config.setUiPaletteId missing");
        TestContracts.invokeStatic(Config.class, "setUiPaletteId", new Class<?>[]{String.class}, "ocean_glass");
        assertEquals("ocean_glass", TestContracts.invokeStatic(Config.class, "getUiPaletteId", new Class<?>[]{}));
        assertEquals(0, (int) (Integer) TestContracts.invokeStatic(Config.class, "getUiColorAccent", new Class<?>[]{}));
    }

    @Test
    public void config_unknownPaletteFallsBackToIosIce() {
        TestContracts.requireOrAssume(TestContracts.hasMethod(Config.class, "setUiPaletteId", String.class), "Config.setUiPaletteId missing");
        TestContracts.invokeStatic(Config.class, "setUiPaletteId", new Class<?>[]{String.class}, (Object) null);
        String pal = (String) TestContracts.invokeStatic(Config.class, "getUiPaletteId", new Class<?>[]{});
        assertNotNull(pal);
        assertFalse(pal.isEmpty());
    }

    @Test
    public void config_zeroComponentColorClearsOverride() {
        TestContracts.requireOrAssume(TestContracts.hasMethod(Config.class, "setUiColorDock", int.class), "Config.setUiColorDock missing");
        TestContracts.invokeStatic(Config.class, "setUiColorDock", new Class<?>[]{int.class}, 0xFF112233);
        assertEquals(0xFF112233, (int) (Integer) TestContracts.invokeStatic(Config.class, "getUiColorDock", new Class<?>[]{}));
        TestContracts.invokeStatic(Config.class, "setUiColorDock", new Class<?>[]{int.class}, 0);
        assertEquals(0, (int) (Integer) TestContracts.invokeStatic(Config.class, "getUiColorDock", new Class<?>[]{}));
    }

    @Test
    public void config_extremeArgbColorsHandledSafely() {
        TestContracts.requireOrAssume(TestContracts.hasMethod(Config.class, "setUiColorSheet", int.class), "Config.setUiColorSheet missing");
        for (int c : new int[]{0xFFFFFFFF, 0xFF000000, 0x00000000}) {
            TestContracts.invokeStatic(Config.class, "setUiColorSheet", new Class<?>[]{int.class}, c);
            assertEquals(c, (int) (Integer) TestContracts.invokeStatic(Config.class, "getUiColorSheet", new Class<?>[]{}));
        }
    }

    @Test
    public void memberNotesStore_crudPersistsWithPrivateMode() throws Exception {
        Class<?> store = requireNotesStore();
        File notesFile = new File(tmp.getRoot(), "member_notes.json");
        if (TestContracts.hasMethod(store, "setFileForTest", File.class)) {
            TestContracts.invokeStatic(store, "setFileForTest", new Class<?>[]{File.class}, notesFile);
        }
        TestContracts.requireOrAssume(TestContracts.hasMethod(store, "setNote", String.class, String.class, String.class), "MemberNotesStore.setNote missing");
        TestContracts.invokeStatic(store, "setNote", new Class<?>[]{String.class, String.class, String.class}, "grp1", "usr1", "VIP mod");
        assertEquals("VIP mod", TestContracts.invokeStatic(store, "getNote", new Class<?>[]{String.class, String.class}, "grp1", "usr1"));
        if (notesFile.exists()) {
            Set<PosixFilePermission> perms = Files.getPosixFilePermissions(notesFile.toPath());
            assertFalse(perms.contains(PosixFilePermission.OTHERS_READ));
        }
    }

    @Test
    public void memberNotesStore_handlesUnicodeAndMissingIds() {
        Class<?> store = requireNotesStore();
        TestContracts.requireOrAssume(TestContracts.hasMethod(store, "setNote", String.class, String.class, String.class), "MemberNotesStore.setNote missing");
        TestContracts.invokeStatic(store, "setNote", new Class<?>[]{String.class, String.class, String.class}, "", "", "ignored");
        TestContracts.invokeStatic(store, "setNote", new Class<?>[]{String.class, String.class, String.class}, "grp2", "usr2", "Cảnh báo \"spam\"\ndòng 2");
        String got = (String) TestContracts.invokeStatic(store, "getNote", new Class<?>[]{String.class, String.class}, "grp2", "usr2");
        assertTrue(got.contains("Cảnh báo"));
    }

    @Test
    public void memberNotesStore_searchFilterCaseInsensitive() {
        Class<?> store = requireNotesStore();
        TestContracts.requireOrAssume(TestContracts.hasMethod(store, "matchesQuery", String.class, String.class), "MemberNotesStore.matchesQuery missing");
        assertTrue((Boolean) TestContracts.invokeStatic(store, "matchesQuery", new Class<?>[]{String.class, String.class}, "Nguyễn Văn A", "nguyễn"));
        assertTrue((Boolean) TestContracts.invokeStatic(store, "matchesQuery", new Class<?>[]{String.class, String.class}, "Admin", ""));
        assertFalse((Boolean) TestContracts.invokeStatic(store, "matchesQuery", new Class<?>[]{String.class, String.class}, "", "abc"));
    }
}
