package io.github.electroheavenvn.zaloxposed;

import static org.junit.Assert.*;

import io.github.electroheavenvn.zaloxposed.hooks.ui.FontInjectHook;
import io.github.electroheavenvn.zaloxposed.utilities.Config;
import io.github.electroheavenvn.zaloxposed.utilities.LiquidGlassShader;
import io.github.electroheavenvn.zaloxposed.utilities.MotionKit;
import io.github.electroheavenvn.zaloxposed.utilities.StickerMakerHelper;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Pure-JVM unit tests covering:
 * - Real Liquid Glass / Glassmorphism / Crystal Lens sticker pixel & adaptive GIF89a engine
 * - MotionKit spring interpolators & intensity scaling
 * - FontInjectHook magic-byte validator & filename sanitizer
 * - LiquidGlassShader AGSL source & uniform contracts
 */
public class GlassStickerMotionFontTest
{
    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    @Before
    public void setUp() throws Exception
    {
        Config.setConfigFileForTest(new File(tmp.newFolder("cfg"), "config.json"));
        Config.Load();
    }

    @After
    public void tearDown()
    {
        Config.setConfigFileForTest(null);
    }

    // ==================== 1. StickerMakerHelper: Glass Math & Adaptive GIF89a ====================

    @Test
    public void stickerMaker_styleConstantsAndSdfGeometry()
    {
        assertEquals(0, StickerMakerHelper.STYLE_NONE);
        assertEquals(1, StickerMakerHelper.STYLE_LIQUID_GLASS);
        assertEquals(2, StickerMakerHelper.STYLE_FROSTED_GLASS);
        assertEquals(3, StickerMakerHelper.STYLE_CRYSTAL_LENS);
        assertEquals(4, StickerMakerHelper.STYLE_WHITE_BORDER);
        assertTrue(StickerMakerHelper.isGlassStyle(StickerMakerHelper.STYLE_LIQUID_GLASS));
        assertTrue(StickerMakerHelper.isGlassStyle(StickerMakerHelper.STYLE_FROSTED_GLASS));
        assertTrue(StickerMakerHelper.isGlassStyle(StickerMakerHelper.STYLE_CRYSTAL_LENS));
        assertFalse(StickerMakerHelper.isGlassStyle(StickerMakerHelper.STYLE_NONE));
        assertFalse(StickerMakerHelper.isGlassStyle(StickerMakerHelper.STYLE_WHITE_BORDER));

        // Center of rounded rect must be strictly negative (inside), outside strictly positive
        assertTrue(StickerMakerHelper.sdRoundRect(0f, 0f, 20f, 20f, 6f) < -10f);
        assertEquals(0f, StickerMakerHelper.sdRoundRect(20f, 0f, 20f, 20f, 6f), 0.001f);
        assertTrue(StickerMakerHelper.sdRoundRect(25f, 25f, 20f, 20f, 6f) > 5f);
    }

    @Test
    public void stickerMaker_boxBlurAndAllGlassStylesProduceValidPixels()
    {
        int size = 48;
        int[] src = new int[size * size];
        for (int y = 0; y < size; y++)
        {
            for (int x = 0; x < size; x++)
            {
                int r = (x * 255) / (size - 1);
                int g = (y * 255) / (size - 1);
                int b = ((x + y) * 127) / (size - 1);
                src[y * size + x] = 0xFF000000 | (r << 16) | (g << 8) | b;
            }
        }

        // Separable blur preserves opaque alpha & softens sharp transitions
        int[] blurred = StickerMakerHelper.boxBlurSeparable(src, size, size, 3, 2);
        assertNotNull(blurred);
        assertEquals(src.length, blurred.length);
        assertEquals(255, (blurred[(size / 2) * size + (size / 2)] >>> 24) & 0xFF);

        // Apply all 5 styles and verify corners clip transparent (rounded shape) while center stays opaque
        int[] styles = {
            StickerMakerHelper.STYLE_NONE,
            StickerMakerHelper.STYLE_LIQUID_GLASS,
            StickerMakerHelper.STYLE_FROSTED_GLASS,
            StickerMakerHelper.STYLE_CRYSTAL_LENS,
            StickerMakerHelper.STYLE_WHITE_BORDER
        };
        for (int style : styles)
        {
            int[] styled = StickerMakerHelper.applyLiquidGlassEffect(
                src, size, StickerMakerHelper.SHAPE_ROUNDED, style, 0.25f, true);
            assertNotNull(styled);
            assertEquals(src.length, styled.length);
            assertEquals("Corner pixel must be transparent for rounded style " + style, 0, (styled[0] >>> 24) & 0xFF);
            assertEquals("Center pixel must be opaque for style " + style,
                255, (styled[(size / 2) * size + (size / 2)] >>> 24) & 0xFF);
        }

        // Animated sheen at phase 0.1 vs 0.65 must produce visibly distinct glass frames
        int[] phaseA = StickerMakerHelper.applyLiquidGlassEffect(
            src, size, StickerMakerHelper.SHAPE_ROUNDED, StickerMakerHelper.STYLE_LIQUID_GLASS, 0.10f, true);
        int[] phaseB = StickerMakerHelper.applyLiquidGlassEffect(
            src, size, StickerMakerHelper.SHAPE_ROUNDED, StickerMakerHelper.STYLE_LIQUID_GLASS, 0.65f, true);
        int diffCount = 0;
        for (int i = 0; i < phaseA.length; i++)
        {
            if (phaseA[i] != phaseB[i]) diffCount++;
        }
        assertTrue("Animated specular sheen must vary across video sticker frames", diffCount > size);
    }

    @Test
    public void stickerMaker_adaptivePaletteAndDitheredGif89aEncoding()
    {
        int size = 32;
        int[] frame1 = new int[size * size];
        int[] frame2 = new int[size * size];
        for (int y = 0; y < size; y++)
        {
            for (int x = 0; x < size; x++)
            {
                int r = (x * 255) / (size - 1);
                int g = (y * 255) / (size - 1);
                frame1[y * size + x] = 0xFF000000 | (r << 16) | (g << 8) | 0xA8;
                frame2[y * size + x] = 0xFF000000 | (g << 16) | (r << 8) | 0xE0;
            }
        }
        int[] g1 = StickerMakerHelper.applyLiquidGlassEffect(
            frame1, size, StickerMakerHelper.SHAPE_ROUNDED, StickerMakerHelper.STYLE_LIQUID_GLASS, 0.0f, true);
        int[] g2 = StickerMakerHelper.applyLiquidGlassEffect(
            frame2, size, StickerMakerHelper.SHAPE_ROUNDED, StickerMakerHelper.STYLE_FROSTED_GLASS, 0.5f, true);

        int[] palette = StickerMakerHelper.buildAdaptivePalette(Arrays.asList(g1, g2), 255);
        assertEquals(256, palette.length);

        byte[] gif = StickerMakerHelper.encodeAnimatedGif(size, size, Arrays.asList(g1, g2), StickerMakerHelper.VIDEO_FRAME_DELAY_CS);
        assertNotNull(gif);
        assertTrue("GIF must contain header, 768B GCT, extensions, and 2 frames", gif.length > 850);
        assertEquals("GIF89a", new String(gif, 0, 6, StandardCharsets.US_ASCII));
        assertEquals("Background index must be transparent 255", 255, gif[11] & 0xFF);
        assertEquals("GIF trailer must be 0x3B", 0x3B, gif[gif.length - 1] & 0xFF);
        String latin1 = new String(gif, StandardCharsets.ISO_8859_1);
        assertTrue("Must embed NETSCAPE2.0 infinite loop block", latin1.contains("NETSCAPE2.0"));
    }

    // ==================== 2. MotionKit: Spring Physics & Intensity Scale ====================

    @Test
    public void motionKit_springInterpolatorBoundariesAndOvershoot()
    {
        MotionKit.SpringInterpolator[] springs = {
            new MotionKit.SpringInterpolator(7.6f, 6.2f),  // GENTLE
            new MotionKit.SpringInterpolator(8.2f, 8.8f),  // SNAPPY
            new MotionKit.SpringInterpolator(5.6f, 10.6f), // BOUNCY
            new MotionKit.SpringInterpolator(5.0f, 12.2f), // LIQUID_JELLY
            new MotionKit.SpringInterpolator(9.2f, 5.4f),  // SILKY
            new MotionKit.SpringInterpolator(4.8f, 11.4f)  // POP
        };

        for (MotionKit.SpringInterpolator sp : springs)
        {
            assertEquals(0f, sp.getInterpolation(0f), 0.0001f);
            assertEquals(0f, sp.getInterpolation(-0.2f), 0.0001f);
            assertEquals(1f, sp.getInterpolation(1f), 0.0001f);
            assertEquals(1f, sp.getInterpolation(1.3f), 0.0001f);
            for (int step = 0; step <= 50; step++)
            {
                float t = step / 50f;
                float v = sp.getInterpolation(t);
                assertFalse("Spring value must be finite at t=" + t, Float.isNaN(v) || Float.isInfinite(v));
            }
        }

        // Bouncy / Jelly / Pop springs must visibly overshoot 1.0f mid-curve
        MotionKit.SpringInterpolator bouncy = new MotionKit.SpringInterpolator(5.6f, 10.6f);
        MotionKit.SpringInterpolator jelly = new MotionKit.SpringInterpolator(5.0f, 12.2f);
        float maxBouncy = 0f;
        float maxJelly = 0f;
        for (int step = 1; step < 100; step++)
        {
            float t = step / 100f;
            maxBouncy = Math.max(maxBouncy, bouncy.getInterpolation(t));
            maxJelly = Math.max(maxJelly, jelly.getInterpolation(t));
        }
        assertTrue("SPRING_BOUNCY must overshoot > 1.0 (got " + maxBouncy + ")", maxBouncy > 1.02f);
        assertTrue("SPRING_LIQUID_JELLY must overshoot > 1.0 (got " + maxJelly + ")", maxJelly > 1.04f);
    }

    @Test
    public void motionKit_intensityScaleRespondsToConfig()
    {
        Config.setAnimationIntensity(0);
        float subtle = MotionKit.intensityScale();
        Config.setAnimationIntensity(1);
        float vivid = MotionKit.intensityScale();
        Config.setAnimationIntensity(2);
        float expressive = MotionKit.intensityScale();

        assertTrue("Subtle < Vivid < Expressive", subtle < vivid && vivid < expressive);
        assertEquals(1.0f, vivid, 0.001f);
    }

    // ==================== 3. FontInjectHook: Magic Bytes & Filename Sanitizer ====================

    @Test
    public void fontInject_validatesTrueTypeOpenTypeHeadersAndRejectsNonFonts()
    {
        // Valid SFNT TrueType (00 01 00 00)
        assertTrue(FontInjectHook.isValidFontHeader(new byte[]{0x00, 0x01, 0x00, 0x00, 0x00, 0x0F}));
        // Valid OpenType CFF ("OTTO")
        assertTrue(FontInjectHook.isValidFontHeader("OTTO\0\0".getBytes(StandardCharsets.US_ASCII)));
        // Valid Apple TrueType ("true")
        assertTrue(FontInjectHook.isValidFontHeader("true\0\0".getBytes(StandardCharsets.US_ASCII)));
        // Valid TrueType Collection ("ttcf")
        assertTrue(FontInjectHook.isValidFontHeader("ttcf\0\1".getBytes(StandardCharsets.US_ASCII)));

        // Reject PNG, ZIP, HTML, empty, short, null
        assertFalse(FontInjectHook.isValidFontHeader(new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A}));
        assertFalse(FontInjectHook.isValidFontHeader(new byte[]{'P', 'K', 0x03, 0x04}));
        assertFalse(FontInjectHook.isValidFontHeader("<html>".getBytes(StandardCharsets.US_ASCII)));
        assertFalse(FontInjectHook.isValidFontHeader(new byte[]{0x00, 0x01, 0x00}));
        assertFalse(FontInjectHook.isValidFontHeader(new byte[0]));
        assertFalse(FontInjectHook.isValidFontHeader(null));
    }

    @Test
    public void fontInject_sanitizesFilenamesAndBlocksTraversal()
    {
        assertEquals("SF_Pro_Rounded.ttf", FontInjectHook.sanitizeFontFilename("SF Pro Rounded.ttf"));
        assertEquals("Inter-Bold.otf", FontInjectHook.sanitizeFontFilename("Inter-Bold.OTF"));
        assertEquals("PingFang.ttc", FontInjectHook.sanitizeFontFilename("PingFang.ttc"));

        // Traversal & non-font extensions must be rejected
        assertNull(FontInjectHook.sanitizeFontFilename("../evil.ttf"));
        assertNull(FontInjectHook.sanitizeFontFilename("../../etc/passwd.ttf"));
        assertNull(FontInjectHook.sanitizeFontFilename("dir/font.ttf"));
        assertNull(FontInjectHook.sanitizeFontFilename("dir\\font.otf"));
        assertNull(FontInjectHook.sanitizeFontFilename("bad\0name.ttf"));
        assertNull(FontInjectHook.sanitizeFontFilename("image.png"));
        assertNull(FontInjectHook.sanitizeFontFilename("script.sh"));
        assertNull(FontInjectHook.sanitizeFontFilename(".ttf"));
        assertNull(FontInjectHook.sanitizeFontFilename(""));
        assertNull(FontInjectHook.sanitizeFontFilename(null));
    }

    // ==================== 4. LiquidGlassShader: AGSL Syntax & Uniform Sanity ====================

    @Test
    public void liquidGlassShader_agslSourcesContainRequiredUniformsAndFunctions()
    {
        String[] shaders = {
            LiquidGlassShader.OPTICAL_GLASS_AGSL,
            LiquidGlassShader.BACKDROP_REFRACT_AGSL,
            LiquidGlassShader.LIVE_BACKDROP_LENS_AGSL
        };
        for (String src : shaders)
        {
            assertNotNull(src);
            assertTrue(src.contains("uniform float2 uSize;"));
            assertTrue(src.contains("uniform float uRadius;"));
            assertTrue(src.contains("uniform float uOpacity;"));
            assertTrue(src.contains("uniform float uLight;"));
            assertTrue(src.contains("uniform float uDark;"));
            assertTrue(src.contains("uniform float4 uTint;"));
            assertTrue(src.contains("float sdRoundBox(float2 p, float2 b, float r)"));
            assertTrue(src.contains("float frostGrain(float2 p)"));
            assertTrue(src.contains("half4 main(float2 fragCoord)"));
        }
        assertTrue(LiquidGlassShader.BACKDROP_REFRACT_AGSL.contains("uniform shader uBackdrop;"));
        assertTrue(LiquidGlassShader.LIVE_BACKDROP_LENS_AGSL.contains("uniform shader uBackdrop;"));
        assertTrue(LiquidGlassShader.LIVE_BACKDROP_LENS_AGSL.contains("float disp ="));
    }
}
