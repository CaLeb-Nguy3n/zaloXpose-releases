package io.github.electroheavenvn.zaloxposed.utilities;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Holds pending native Zalo Rich Text Formatting (RTF) selections for outgoing messages.
 * Builds official Zalo RTF JSON (`action: "rtf"`, `params: {"ver":0,"styles":[...]}`)
 * so colored text, rainbow text, font sizes, and bold/italic/underline/strike are
 * rendered natively for ALL recipients on iOS, Android, and PC!
 */
public final class OutgoingRtfState
{
    private OutgoingRtfState() {}

    public static final String COLOR_NONE = "";
    public static final String COLOR_RED = "db342e";
    public static final String COLOR_ORANGE = "f27806";
    public static final String COLOR_YELLOW = "f7b503";
    public static final String COLOR_GREEN = "15a85f";
    public static final String COLOR_DARK = "050a19";
    public static final String COLOR_BLUE = "0068ff";
    public static final String COLOR_PURPLE = "a855f7";
    public static final String COLOR_PINK = "ec4899";
    public static final String COLOR_RAINBOW = "rainbow";

    private static final String[] RAINBOW_OFFICIAL = {
        COLOR_RED, COLOR_ORANGE, COLOR_YELLOW, COLOR_GREEN
    };

    private static volatile String pendingColor = COLOR_NONE;
    private static volatile int pendingFontSize = 0; // 0=default, 13=small, 18=large, 24=xl
    private static volatile boolean pendingBold = false;
    private static volatile boolean pendingItalic = false;
    private static volatile boolean pendingUnderline = false;
    private static volatile boolean pendingStrike = false;
    private static volatile boolean stickyMode = false;

    public static void setColor(String hexOrRainbow) { pendingColor = hexOrRainbow != null ? hexOrRainbow : COLOR_NONE; }
    public static String getColor() { return pendingColor; }

    public static void setFontSize(int size) { pendingFontSize = size; }
    public static int getFontSize() { return pendingFontSize; }

    public static void setBold(boolean v) { pendingBold = v; }
    public static boolean isBold() { return pendingBold; }

    public static void setItalic(boolean v) { pendingItalic = v; }
    public static boolean isItalic() { return pendingItalic; }

    public static void setUnderline(boolean v) { pendingUnderline = v; }
    public static boolean isUnderline() { return pendingUnderline; }

    public static void setStrike(boolean v) { pendingStrike = v; }
    public static boolean isStrike() { return pendingStrike; }

    public static void setStickyMode(boolean v) { stickyMode = v; }
    public static boolean isStickyMode() { return stickyMode; }

    public static void clearAll()
    {
        pendingColor = COLOR_NONE;
        pendingFontSize = 0;
        pendingBold = false;
        pendingItalic = false;
        pendingUnderline = false;
        pendingStrike = false;
    }

    public static void consumeAfterSend()
    {
        if (!stickyMode)
        {
            clearAll();
        }
    }

    public static boolean hasAnyActiveStyle()
    {
        if (!pendingColor.isEmpty() || pendingFontSize > 0 || pendingBold || pendingItalic || pendingUnderline || pendingStrike)
            return true;
        String defColor = Config.getDefaultRtfColor();
        int defSize = Config.getDefaultRtfSize();
        return (defColor != null && !defColor.isEmpty()) || defSize > 0;
    }

    public static int getPreviewColorInt(int fallbackColor)
    {
        String c = !pendingColor.isEmpty() ? pendingColor : Config.getDefaultRtfColor();
        if (c == null || c.isEmpty()) return fallbackColor;
        if (COLOR_RAINBOW.equals(c)) return 0xFFFF6B35;
        try
        {
            return android.graphics.Color.parseColor("#" + c);
        }
        catch (Throwable ignored)
        {
            return fallbackColor;
        }
    }

    /**
     * Builds the official Zalo `j20.n0` JSONObject (`action: "rtf"`, `params: ...`)
     * for the given outgoing message text, or returns null if no RTF formatting is active.
     */
    public static JSONObject buildRtfAttachJson(String msgText)
    {
        if (msgText == null || msgText.isEmpty()) return null;

        String activeColor = !pendingColor.isEmpty() ? pendingColor : Config.getDefaultRtfColor();
        int activeSize = pendingFontSize > 0 ? pendingFontSize : Config.getDefaultRtfSize();
        boolean b = pendingBold;
        boolean i = pendingItalic;
        boolean u = pendingUnderline;
        boolean s = pendingStrike;

        boolean hasColor = activeColor != null && !activeColor.isEmpty();
        if (!hasColor && activeSize <= 0 && !b && !i && !u && !s)
            return null;

        try
        {
            JSONArray styles = new JSONArray();
            List<String> commonTokens = new ArrayList<>();
            if (b) commonTokens.add("b");
            if (i) commonTokens.add("i");
            if (u) commonTokens.add("u");
            if (s) commonTokens.add("s");
            if (activeSize > 0) commonTokens.add("f_" + activeSize);

            if (COLOR_RAINBOW.equals(activeColor))
            {
                // Color each word sequentially using Zalo's 4 official whitelisted colors
                // so EVERY recipient on iOS, Android, and PC sees real rainbow text!
                int len = msgText.length();
                int idx = 0;
                int wordColorIdx = 0;
                while (idx < len)
                {
                    while (idx < len && Character.isWhitespace(msgText.charAt(idx))) idx++;
                    int start = idx;
                    while (idx < len && !Character.isWhitespace(msgText.charAt(idx))) idx++;
                    int wordLen = idx - start;
                    if (wordLen > 0)
                    {
                        List<String> tokens = new ArrayList<>(commonTokens);
                        tokens.add("c_" + RAINBOW_OFFICIAL[wordColorIdx % RAINBOW_OFFICIAL.length]);
                        wordColorIdx++;

                        JSONObject span = new JSONObject();
                        span.put("start", start);
                        span.put("len", wordLen);
                        span.put("st", joinTokens(tokens));
                        styles.put(span);
                    }
                }
            }
            else
            {
                List<String> tokens = new ArrayList<>(commonTokens);
                if (hasColor) tokens.add("c_" + activeColor);
                JSONObject span = new JSONObject();
                span.put("start", 0);
                span.put("len", msgText.length());
                span.put("st", joinTokens(tokens));
                styles.put(span);
            }

            if (styles.length() == 0) return null;

            JSONObject paramsObj = new JSONObject();
            paramsObj.put("ver", 0);
            paramsObj.put("styles", styles);

            JSONObject root = new JSONObject();
            root.put("title", "");
            root.put("description", "");
            root.put("href", "");
            root.put("thumb", "");
            root.put("action", "rtf");
            root.put("params", paramsObj.toString());
            return root;
        }
        catch (Throwable t)
        {
            Logger.e("buildRtfAttachJson failed", t);
            return null;
        }
    }

    private static String joinTokens(List<String> tokens)
    {
        StringBuilder sb = new StringBuilder();
        for (int idx = 0; idx < tokens.size(); idx++)
        {
            if (idx > 0) sb.append(',');
            sb.append(tokens.get(idx));
        }
        return sb.toString();
    }
}
