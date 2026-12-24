package io.github.electroheavenvn.zaloxposed.utilities;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Zero-width Unicode steganography helper.
 * Hides a secret UTF-8 payload invisibly inside any normal chat message so standard
 * Zalo clients see only the cover message while modded clients can reveal the secret.
 */
public final class SecretMessageHelper
{
    private SecretMessageHelper() {}

    public static final int MAX_SECRET_BYTES = 4096;
    private static final int MAX_PAYLOAD_CHARS = MAX_SECRET_BYTES * 9 + 16;
    private static final int MAX_STRIP_PASSES = 32;
    private static final int MAX_GENERATOR_INPUT_LEN = 500;

    private static final char MARKER_START = '\u2060'; // Word Joiner
    private static final char MARKER_END = '\uFEFF';   // Zero-Width No-Break Space
    private static final char BIT_ZERO = '\u200B';     // Zero-Width Space
    private static final char BIT_ONE = '\u200C';      // Zero-Width Non-Joiner
    private static final char BYTE_SEP = '\u200D';     // Zero-Width Joiner

    public static String encode(String coverText, String secretText)
    {
        if (secretText == null || secretText.isEmpty())
            return coverText != null ? coverText : "";
        String cover = (coverText == null || coverText.isEmpty()) ? " " : coverText;

        byte[] bytes = secretText.getBytes(StandardCharsets.UTF_8);
        try
        {
            if (bytes.length > MAX_SECRET_BYTES)
            {
                // Safely truncate UTF-8 without exceeding MAX_SECRET_BYTES
                int len = MAX_SECRET_BYTES;
                while (len > 0 && (bytes[len] & 0xC0) == 0x80) len--;
                bytes = Arrays.copyOf(bytes, len);
            }
            StringBuilder hidden = new StringBuilder(bytes.length * 9 + 2);
            hidden.append(MARKER_START);
            for (int bIdx = 0; bIdx < bytes.length; bIdx++)
            {
                int b = bytes[bIdx] & 0xFF;
                for (int bit = 7; bit >= 0; bit--)
                {
                    hidden.append(((b >> bit) & 1) == 1 ? BIT_ONE : BIT_ZERO);
                }
                if (bIdx < bytes.length - 1)
                {
                    hidden.append(BYTE_SEP);
                }
            }
            hidden.append(MARKER_END);

            // Insert after the first full Unicode code point (never splits a surrogate pair!)
            int splitIdx = Character.offsetByCodePoints(cover, 0, 1);
            return cover.substring(0, splitIdx) + hidden.toString() + cover.substring(splitIdx);
        }
        finally
        {
            Arrays.fill(bytes, (byte) 0);
        }
    }

    public static boolean hasSecret(String text)
    {
        if (text == null || text.length() < 10) return false;
        int start = text.indexOf(MARKER_START);
        if (start < 0) return false;
        int end = text.indexOf(MARKER_END, start + 1);
        return end > start + 8 && (end - start - 1) <= MAX_PAYLOAD_CHARS;
    }

    public static String decode(String text)
    {
        if (!hasSecret(text)) return null;
        byte[] out = null;
        try
        {
            int start = text.indexOf(MARKER_START);
            int end = text.indexOf(MARKER_END, start + 1);
            int payloadLen = end - start - 1;
            if (payloadLen < 8 || payloadLen > MAX_PAYLOAD_CHARS) return null;
            // Format is exactly 8 bit chars per byte separated by 1 BYTE_SEP -> payloadLen == 9*N - 1
            if ((payloadLen + 1) % 9 != 0) return null;
            int byteCount = (payloadLen + 1) / 9;
            if (byteCount <= 0 || byteCount > MAX_SECRET_BYTES) return null;

            out = new byte[byteCount];
            int pos = start + 1;
            for (int i = 0; i < byteCount; i++)
            {
                int val = 0;
                for (int bit = 0; bit < 8; bit++)
                {
                    char c = text.charAt(pos++);
                    val <<= 1;
                    if (c == BIT_ONE) val |= 1;
                    else if (c != BIT_ZERO) return null;
                }
                out[i] = (byte) val;
                if (i < byteCount - 1)
                {
                    if (text.charAt(pos++) != BYTE_SEP) return null;
                }
            }
            return new String(out, StandardCharsets.UTF_8);
        }
        catch (Throwable ignored)
        {
            return null;
        }
        finally
        {
            if (out != null) Arrays.fill(out, (byte) 0);
        }
    }

    public static String stripSecret(String text)
    {
        if (text == null) return null;
        String cur = text;
        for (int pass = 0; pass < MAX_STRIP_PASSES; pass++)
        {
            int start = cur.indexOf(MARKER_START);
            if (start < 0) break;
            int end = cur.indexOf(MARKER_END, start + 1);
            if (end <= start + 8) break;
            cur = cur.substring(0, start) + cur.substring(end + 1);
        }
        return cur;
    }

    private static String clampGeneratorInput(String text)
    {
        if (text == null) return "";
        if (text.length() <= MAX_GENERATOR_INPUT_LEN) return text;
        int end = MAX_GENERATOR_INPUT_LEN;
        if (end > 0 && Character.isHighSurrogate(text.charAt(end - 1))) end--;
        return text.substring(0, end);
    }

    // ==================== Special Text Generators ====================

    public static String makeStaircase(String text)
    {
        if (text == null || text.trim().isEmpty()) return "";
        String clean = clampGeneratorInput(text.trim());
        int maxLen = Math.min(clean.length(), 18);
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i <= maxLen; i++)
        {
            sb.append(clean, 0, i);
            if (i < maxLen) sb.append('\n');
        }
        return sb.toString();
    }

    public static String makeWave(String text)
    {
        if (text == null || text.trim().isEmpty()) return "";
        String clean = clampGeneratorInput(text.trim());
        int[] indents = {0, 2, 5, 8, 5, 2, 0};
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < indents.length; i++)
        {
            for (int s = 0; s < indents[i]; s++) sb.append(' ');
            sb.append(clean);
            if (i < indents.length - 1) sb.append('\n');
        }
        return sb.toString();
    }

    public static String makeSpaced(String text)
    {
        if (text == null || text.isEmpty()) return "";
        String clean = clampGeneratorInput(text);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < clean.length(); i++)
        {
            sb.append(clean.charAt(i));
            if (i < clean.length() - 1 && clean.charAt(i) != ' ') sb.append(' ');
        }
        return sb.toString();
    }

    public static String makeRepeat(String text, int count)
    {
        if (text == null || text.trim().isEmpty()) return "";
        int clamped = Math.max(2, Math.min(count, 20));
        String clean = clampGeneratorInput(text.trim());
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < clamped; i++)
        {
            sb.append(clean);
            if (i < clamped - 1) sb.append('\n');
        }
        return sb.toString();
    }
}
