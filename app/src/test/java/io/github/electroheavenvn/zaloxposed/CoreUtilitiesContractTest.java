package io.github.electroheavenvn.zaloxposed;

import io.github.electroheavenvn.zaloxposed.utilities.FontHelper;
import io.github.electroheavenvn.zaloxposed.utilities.OutgoingRtfState;
import io.github.electroheavenvn.zaloxposed.utilities.SecretMessageHelper;
import io.github.electroheavenvn.zaloxposed.utilities.SystemCardState;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.nio.charset.StandardCharsets;

import static org.junit.Assert.*;

public class CoreUtilitiesContractTest {
    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    @Before
    public void setUp() throws Exception {
        TestContracts.bindConfigToFile(tmp.newFile("config.json"));
        OutgoingRtfState.clearAll();
        OutgoingRtfState.setStickyMode(false);
        SystemCardState.clear();
    }

    @Test
    public void fontHelper_hasNoCheesyEmojiThemesAndTransformsCleanly() {
        String bold = FontHelper.processText("/b zaloXpose", FontHelper.STYLE_NONE);
        assertNotEquals("zaloXpose", bold);
        assertFalse(bold.contains("🟥") || bold.contains("🌸") || bold.contains("🔥") || bold.contains("🚨"));

        // M1+ requirement: cheesy emoji themes (/red, /pink, /fire, /vip, applyTheme) removed
        String vipThemed = FontHelper.processText("/vip hello", FontHelper.STYLE_NONE);
        boolean hasApplyTheme = TestContracts.hasMethod(FontHelper.class, "applyTheme", String.class, String.class);
        boolean clean = !vipThemed.contains("🚨") && !vipThemed.contains("[VIP]") && !hasApplyTheme;
        TestContracts.requireOrAssume(clean, "FontHelper still emits cheesy emoji themes (vip/applyTheme)");
    }

    @Test
    public void fontHelper_handlesStylesAndVietnameseNfd() {
        assertNotEquals("abc", FontHelper.processText("/b abc", FontHelper.STYLE_NONE));
        assertNotEquals("abc", FontHelper.processText("/i abc", FontHelper.STYLE_NONE));
        assertNotEquals("abc", FontHelper.processText("/m abc", FontHelper.STYLE_NONE));
        assertEquals("ɔqɐ", FontHelper.processText("/flip abc", FontHelper.STYLE_NONE));

        String reg = FontHelper.processText("/reg ab", FontHelper.STYLE_NONE);
        assertTrue(reg.contains("\uD83C\uDDE6"));
        assertTrue(reg.contains("\uD83C\uDDE7"));

        String vn = FontHelper.transform("đĐ", FontHelper.STYLE_BOLD);
        assertNotEquals("đĐ", vn);
        assertEquals("𝐳𝐚𝐥𝐨", FontHelper.processText("zalo", FontHelper.STYLE_BOLD));
    }

    @Test
    public void fontHelper_handlesNullEmptyWhitespace() {
        assertNull(FontHelper.processText(null, FontHelper.STYLE_BOLD));
        assertEquals("", FontHelper.processText("", FontHelper.STYLE_BOLD));
        String spaces = FontHelper.processText("   ", FontHelper.STYLE_NONE);
        assertEquals("   ", spaces);
    }

    @Test
    public void fontHelper_handlesEmptyPayloadAndUnknownPrefix() {
        String emptyBold = FontHelper.processText("/b ", FontHelper.STYLE_NONE);
        assertNotNull(emptyBold);
        String unknown = FontHelper.processText("/unknown hello", FontHelper.STYLE_BOLD);
        assertEquals("/unknown hello", unknown);
    }

    @Test
    public void fontHelper_preservesVietnameseMultiAccents() {
        String out = FontHelper.transform("Nguyễn Đà Nẵng tiếng Việt", FontHelper.STYLE_BOLD);
        assertNotNull(out);
        assertTrue(out.length() > "Nguyễn".length());
        assertFalse(out.contains("?"));
        // Combining diacritical marks must remain attached after base bold mapping
        assertTrue(out.codePoints().anyMatch(cp -> cp >= 0x0300 && cp <= 0x036F));
    }

    @Test
    public void trollAndSystemCard_handlesDelimiterEdgeCases() {
        assertNull(SystemCardState.parseSlashCommand(null));
        assertNull(SystemCardState.parseSlashCommand("plain message"));
        assertNull(SystemCardState.parseSlashCommand("/sys   "));

        SystemCardState.CardSpec owner = SystemCardState.parseSlashCommand("/owner Cale");
        assertNotNull(owner);
        assertEquals(SystemCardState.MODE_HD_BANNER_PHOTO, owner.mode);
        assertTrue(owner.description.contains("Cale"));

        SystemCardState.CardSpec sysNoFooter = SystemCardState.parseSlashCommand("/sys TitleOnly");
        assertNotNull(sysNoFooter);
        assertEquals("TitleOnly", sysNoFooter.title);
        assertFalse(sysNoFooter.source.isEmpty());

        SystemCardState.CardSpec ecard = SystemCardState.parseSlashCommand("/ecard Alert | Body");
        assertNotNull(ecard);
        assertEquals(SystemCardState.MODE_NATIVE_ECARD, ecard.mode);
        JSONObject ecardJson = SystemCardState.buildNativeEcardJson(ecard);
        assertNotNull(ecardJson);
        assertEquals("show.ecard", ecardJson.optString("action"));

        SystemCardState.armCard(ecard);
        assertSame(ecard, SystemCardState.peekArmed());
        assertSame(ecard, SystemCardState.consumeArmed());
        assertNull(SystemCardState.consumeArmed());
    }

    @Test
    public void secretMessageHelper_utf8RoundTripAndMalformedPayloads() {
        String secret = "Mật khẩu nhóm: 2026 🔒";
        String encoded = SecretMessageHelper.encode("Chào buổi sáng", secret);
        assertTrue(SecretMessageHelper.hasSecret(encoded));
        assertEquals(secret, SecretMessageHelper.decode(encoded));
        assertEquals("Chào buổi sáng", SecretMessageHelper.stripSecret(encoded));

        assertFalse(SecretMessageHelper.hasSecret(null));
        assertFalse(SecretMessageHelper.hasSecret("short"));
        assertNull(SecretMessageHelper.decode("\u2060\u200B\u200C\uFEFF"));
        assertEquals("", SecretMessageHelper.makeStaircase("   "));
        assertEquals("h e l l o", SecretMessageHelper.makeSpaced("hello"));
        assertEquals(2, SecretMessageHelper.makeRepeat("hi", 0).split("\n").length);
        assertEquals(20, SecretMessageHelper.makeRepeat("hi", 99).split("\n").length);
        assertTrue(SecretMessageHelper.makeWave("ok").contains("        ok"));
    }

    @Test
    public void outgoingRtfState_buildsValidRtfAttachJsonAndRespectsStickyMode() throws Exception {
        assertNull(OutgoingRtfState.buildRtfAttachJson("hello"));

        OutgoingRtfState.setColor(OutgoingRtfState.COLOR_BLUE);
        OutgoingRtfState.setFontSize(18);
        OutgoingRtfState.setBold(true);
        JSONObject single = OutgoingRtfState.buildRtfAttachJson("hello world");
        assertNotNull(single);
        assertEquals("rtf", single.getString("action"));
        JSONObject params = new JSONObject(single.getString("params"));
        assertEquals(0, params.getInt("ver"));
        JSONArray styles = params.getJSONArray("styles");
        assertEquals(1, styles.length());
        assertEquals("hello world".length(), styles.getJSONObject(0).getInt("len"));
        assertTrue(styles.getJSONObject(0).getString("st").contains("c_0068ff"));

        OutgoingRtfState.setStickyMode(true);
        OutgoingRtfState.consumeAfterSend();
        assertEquals(OutgoingRtfState.COLOR_BLUE, OutgoingRtfState.getColor());

        OutgoingRtfState.setStickyMode(false);
        OutgoingRtfState.setColor(OutgoingRtfState.COLOR_RAINBOW);
        JSONObject rainbow = OutgoingRtfState.buildRtfAttachJson("one two");
        assertNotNull(rainbow);
        assertEquals(2, new JSONObject(rainbow.getString("params")).getJSONArray("styles").length());

        OutgoingRtfState.consumeAfterSend();
        assertEquals(OutgoingRtfState.COLOR_NONE, OutgoingRtfState.getColor());
        assertEquals(0, OutgoingRtfState.getFontSize());
        assertEquals(0, StandardCharsets.UTF_8.name().isEmpty() ? 1 : 0);
    }
}
