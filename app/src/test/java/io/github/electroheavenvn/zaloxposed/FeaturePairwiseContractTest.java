package io.github.electroheavenvn.zaloxposed;

import io.github.electroheavenvn.zaloxposed.utilities.Config;
import io.github.electroheavenvn.zaloxposed.utilities.FontHelper;
import io.github.electroheavenvn.zaloxposed.utilities.OutgoingRtfState;
import io.github.electroheavenvn.zaloxposed.utilities.SecretMessageHelper;

import org.json.JSONObject;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;

import static org.junit.Assert.*;

public class FeaturePairwiseContractTest {
    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    @Before
    public void setUp() throws Exception {
        TestContracts.bindConfigToFile(new File(tmp.getRoot(), "config.json"));
        OutgoingRtfState.clearAll();
        OutgoingRtfState.setStickyMode(false);
    }

    @Test
    public void configRedaction_stripsPinHashWhilePreservingPreferences() throws Exception {
        Config.setUnlockZCloud(true);
        Config.setTTL(15_000L);
        TestContracts.requireOrAssume(
            TestContracts.hasMethod(Config.class, "exportJsonRedacted")
                && TestContracts.hasMethod(Config.class, "setAppLockPinHash", String.class),
            "Config redaction / PIN hash API not implemented");

        TestContracts.invokeStatic(Config.class, "setAppLockPinHash", new Class<?>[]{String.class}, "v1$secret_salt_hash");
        String exported = (String) TestContracts.invokeStatic(Config.class, "exportJsonRedacted", new Class<?>[]{});
        assertNotNull(exported);
        assertFalse(exported.contains("v1$secret_salt_hash"));

        // Importing redacted export must not erase active PIN hash
        assertTrue(Config.importFromStream(new ByteArrayInputStream(exported.getBytes(StandardCharsets.UTF_8))));
        assertEquals(15_000L, Config.getTTL());
        String pinAfter = (String) TestContracts.invokeStatic(Config.class, "getAppLockPinHash", new Class<?>[]{});
        assertEquals("v1$secret_salt_hash", pinAfter);
    }

    @Test
    public void exportImportRoundTrip_preservesGlassAndColorsWhileRedactingPin() throws Exception {
        TestContracts.requireOrAssume(
            TestContracts.hasMethod(Config.class, "setGlassOpacity", float.class)
                && TestContracts.hasMethod(Config.class, "setUiPaletteId", String.class)
                && TestContracts.hasMethod(Config.class, "setUiColorDock", int.class),
            "Config M3 glass/color schema not implemented");

        TestContracts.invokeStatic(Config.class, "setGlassOpacity", new Class<?>[]{float.class}, 0.18f);
        TestContracts.invokeStatic(Config.class, "setGlassLightingIntensity", new Class<?>[]{float.class}, 1.35f);
        TestContracts.invokeStatic(Config.class, "setUiPaletteId", new Class<?>[]{String.class}, "midnight_rose");
        TestContracts.invokeStatic(Config.class, "setUiColorAccent", new Class<?>[]{int.class}, 0xFF3366FF);
        TestContracts.invokeStatic(Config.class, "setUiColorDock", new Class<?>[]{int.class}, 0xCC101828);
        TestContracts.invokeStatic(Config.class, "setUiColorTopBar", new Class<?>[]{int.class}, 0xAA0A1220);
        TestContracts.invokeStatic(Config.class, "setUiColorChatBar", new Class<?>[]{int.class}, 0xBB162238);
        TestContracts.invokeStatic(Config.class, "setUiColorSheet", new Class<?>[]{int.class}, 0xDD111927);
        TestContracts.invokeStatic(Config.class, "setUiColorCard", new Class<?>[]{int.class}, 0x99202B3D);
        if (TestContracts.hasMethod(Config.class, "setAppLockPinHash", String.class)) {
            TestContracts.invokeStatic(Config.class, "setAppLockPinHash", new Class<?>[]{String.class}, "hash_do_not_export");
        }

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        assertTrue(Config.exportToStream(baos));
        String jsonOut = baos.toString(StandardCharsets.UTF_8);
        assertFalse(jsonOut.contains("hash_do_not_export"));

        // Reset to another file and import exported JSON
        TestContracts.bindConfigToFile(new File(tmp.getRoot(), "config2.json"));
        assertTrue(Config.importFromStream(new ByteArrayInputStream(jsonOut.getBytes(StandardCharsets.UTF_8))));

        assertEquals(0.18f, (Float) TestContracts.invokeStatic(Config.class, "getGlassOpacity", new Class<?>[]{}), 0.001f);
        assertEquals(1.35f, (Float) TestContracts.invokeStatic(Config.class, "getGlassLightingIntensity", new Class<?>[]{}), 0.001f);
        assertEquals("midnight_rose", TestContracts.invokeStatic(Config.class, "getUiPaletteId", new Class<?>[]{}));
        assertEquals(0xFF3366FF, (int) (Integer) TestContracts.invokeStatic(Config.class, "getUiColorAccent", new Class<?>[]{}));
        assertEquals(0xCC101828, (int) (Integer) TestContracts.invokeStatic(Config.class, "getUiColorDock", new Class<?>[]{}));
        assertEquals(0xAA0A1220, (int) (Integer) TestContracts.invokeStatic(Config.class, "getUiColorTopBar", new Class<?>[]{}));
        assertEquals(0xBB162238, (int) (Integer) TestContracts.invokeStatic(Config.class, "getUiColorChatBar", new Class<?>[]{}));
        assertEquals(0xDD111927, (int) (Integer) TestContracts.invokeStatic(Config.class, "getUiColorSheet", new Class<?>[]{}));
        assertEquals(0x99202B3D, (int) (Integer) TestContracts.invokeStatic(Config.class, "getUiColorCard", new Class<?>[]{}));
    }

    @Test
    public void chatUtilitiesPairwise_fontPlusSecretAndRtfDefaults() throws Exception {
        Config.setDefaultRtfColor(OutgoingRtfState.COLOR_GREEN);
        Config.setDefaultRtfSize(18);

        String styled = FontHelper.processText("/b Chào bạn", FontHelper.STYLE_NONE);
        String hidden = SecretMessageHelper.encode(styled, "secret_code");
        assertTrue(SecretMessageHelper.hasSecret(hidden));
        assertEquals("secret_code", SecretMessageHelper.decode(hidden));
        assertEquals(styled, SecretMessageHelper.stripSecret(hidden));

        JSONObject rtf = OutgoingRtfState.buildRtfAttachJson(styled);
        assertNotNull(rtf);
        assertEquals("rtf", rtf.getString("action"));
        assertTrue(rtf.getString("params").contains("c_" + OutgoingRtfState.COLOR_GREEN));
        assertTrue(rtf.getString("params").contains("f_18"));
    }
}
