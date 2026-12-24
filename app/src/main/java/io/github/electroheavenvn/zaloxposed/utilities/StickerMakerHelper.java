package io.github.electroheavenvn.zaloxposed.utilities;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Pure-Java Liquid Glass & Glassmorphism Photo & Video Sticker Engine for zaloXpose.
 * - Photo -> crisp 512x512 PNG sticker with optical Liquid Glass, real frosted Glassmorphism,
 *   Crystal Lens dome, or classic die-cut white border + frosted Glassmorphism caption pill.
 * - Video -> smooth 12.5fps looping 280x280 animated GIF89a sticker with per-frame optical
 *   refraction, RGB chromatic bezel dispersion, sweeping specular sheen, adaptive Median-Cut
 *   255-color palette, and clamped Floyd-Steinberg error-diffusion dithering.
 * - Persistent private library under files/ZaloXposed/stickers/ + armed send queue for active chat.
 */
public final class StickerMakerHelper
{
    private StickerMakerHelper() {}

    public static final int SHAPE_ROUNDED = 0;
    public static final int SHAPE_CIRCLE = 1;
    public static final int SHAPE_SQUARE = 2;

    public static final int STYLE_NONE = 0;
    public static final int STYLE_LIQUID_GLASS = 1;
    public static final int STYLE_FROSTED_GLASS = 2;
    public static final int STYLE_CRYSTAL_LENS = 3;
    public static final int STYLE_WHITE_BORDER = 4;

    public static final int PHOTO_STICKER_SIZE = 512;
    public static final int VIDEO_STICKER_SIZE = 280;
    public static final int VIDEO_MAX_FRAMES = 30;
    public static final int VIDEO_FRAME_DELAY_CS = 8; // 80ms (~12.5 fps, silky smooth looping)

    public static final class ArmedSticker
    {
        public final File file;
        public final int width;
        public final int height;

        public ArmedSticker(File file, int width, int height)
        {
            this.file = file;
            this.width = width;
            this.height = height;
        }
    }

    private static volatile ArmedSticker armedSticker = null;

    public static void armForSend(File file, int width, int height)
    {
        if (file != null && file.isFile())
            armedSticker = new ArmedSticker(file, width > 0 ? width : PHOTO_STICKER_SIZE, height > 0 ? height : PHOTO_STICKER_SIZE);
    }

    public static ArmedSticker consumeArmed()
    {
        ArmedSticker s = armedSticker;
        armedSticker = null;
        return s;
    }

    public static File getStickersDir(Context ctx)
    {
        File base = (ctx != null && ctx.getFilesDir() != null)
            ? new File(ctx.getFilesDir(), "ZaloXposed/stickers")
            : new File(Utils.GetZaloXposedDir(), "stickers");
        if (!base.exists()) base.mkdirs();
        return base;
    }

    public static List<File> listSavedStickers(Context ctx)
    {
        List<File> out = new ArrayList<>();
        File dir = getStickersDir(ctx);
        File[] files = dir.listFiles((d, name) ->
        {
            String low = name.toLowerCase(Locale.ROOT);
            return low.endsWith(".png") || low.endsWith(".gif");
        });
        if (files == null || files.length == 0) return out;
        Arrays.sort(files, Comparator.comparingLong(File::lastModified).reversed());
        out.addAll(Arrays.asList(files));
        return out;
    }

    public static boolean isAnimatedSticker(File file)
    {
        return file != null && file.getName().toLowerCase(Locale.ROOT).endsWith(".gif");
    }

    public static boolean isGlassStyle(int glassStyle)
    {
        return glassStyle == STYLE_LIQUID_GLASS
            || glassStyle == STYLE_FROSTED_GLASS
            || glassStyle == STYLE_CRYSTAL_LENS;
    }

    // ==================== Photo -> 512x512 Sticker PNG ====================

    public static File createPhotoSticker(Context ctx, Uri uri, int shape, boolean whiteBorder, String caption)
    {
        return createPhotoSticker(ctx, uri, shape, whiteBorder ? STYLE_WHITE_BORDER : STYLE_NONE, caption);
    }

    public static File createPhotoSticker(Context ctx, Uri uri, int shape, int glassStyle, String caption)
    {
        if (ctx == null || uri == null) return null;
        Bitmap decoded = null;
        Bitmap styled = null;
        try
        {
            decoded = decodeSampledBitmap(ctx, uri, PHOTO_STICKER_SIZE * 2);
            if (decoded == null) return null;

            styled = renderStickerFrame(decoded, PHOTO_STICKER_SIZE, shape, glassStyle, 0.25f, true, caption, false);
            File out = new File(getStickersDir(ctx), "stk_" + System.currentTimeMillis() + ".png");
            try (FileOutputStream fos = new FileOutputStream(out, false))
            {
                styled.compress(Bitmap.CompressFormat.PNG, 100, fos);
                fos.flush();
            }
            Config.applyPrivatePermissions(out);
            return out;
        }
        catch (Throwable t)
        {
            Logger.e("createPhotoSticker failed", t);
            return null;
        }
        finally
        {
            if (decoded != null && !decoded.isRecycled()) decoded.recycle();
            if (styled != null && !styled.isRecycled()) styled.recycle();
        }
    }

    // ==================== Video -> Animated Looping Sticker GIF89a ====================

    public static File createVideoSticker(Context ctx, Uri uri, int shape, boolean whiteBorder, String caption)
    {
        return createVideoSticker(ctx, uri, shape, whiteBorder ? STYLE_WHITE_BORDER : STYLE_NONE, true, caption);
    }

    public static File createVideoSticker(
        Context ctx, Uri uri, int shape, int glassStyle, boolean animatedSheen, String caption)
    {
        if (ctx == null || uri == null) return null;
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        List<int[]> framesRgb = new ArrayList<>();
        try
        {
            retriever.setDataSource(ctx, uri);
            String durStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            long durationMs = 2400L;
            try
            {
                if (durStr != null) durationMs = Math.max(400L, Long.parseLong(durStr));
            }
            catch (Throwable ignored) {}

            long clipMs = Math.min(durationMs, 2800L);
            int frameCount = Math.max(6, Math.min(VIDEO_MAX_FRAMES, (int) (clipMs / (VIDEO_FRAME_DELAY_CS * 10L))));
            long stepUs = (clipMs * 1000L) / Math.max(1, frameCount);

            for (int i = 0; i < frameCount; i++)
            {
                long timeUs = i * stepUs;
                Bitmap raw = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST);
                if (raw == null)
                    raw = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                if (raw == null) continue;

                float framePhase = (float) i / Math.max(1, frameCount);
                Bitmap styled = renderStickerFrame(
                    raw, VIDEO_STICKER_SIZE, shape, glassStyle, framePhase, animatedSheen, caption, true);
                raw.recycle();

                int[] pixels = new int[VIDEO_STICKER_SIZE * VIDEO_STICKER_SIZE];
                styled.getPixels(pixels, 0, VIDEO_STICKER_SIZE, 0, 0, VIDEO_STICKER_SIZE, VIDEO_STICKER_SIZE);
                styled.recycle();
                framesRgb.add(pixels);
            }

            if (framesRgb.isEmpty()) return null;

            byte[] gifBytes = encodeAnimatedGif(VIDEO_STICKER_SIZE, VIDEO_STICKER_SIZE, framesRgb, VIDEO_FRAME_DELAY_CS);
            if (gifBytes == null || gifBytes.length == 0) return null;

            File out = new File(getStickersDir(ctx), "stk_" + System.currentTimeMillis() + ".gif");
            try (FileOutputStream fos = new FileOutputStream(out, false))
            {
                fos.write(gifBytes);
                fos.flush();
            }
            Config.applyPrivatePermissions(out);
            return out;
        }
        catch (Throwable t)
        {
            Logger.e("createVideoSticker failed", t);
            return null;
        }
        finally
        {
            try { retriever.release(); } catch (Throwable ignored) {}
        }
    }

    public static String exportToGallery(Context ctx, File stickerFile)
    {
        if (ctx == null || stickerFile == null || !stickerFile.isFile()) return null;
        try
        {
            boolean gif = isAnimatedSticker(stickerFile);
            String mime = gif ? "image/gif" : "image/png";
            String name = stickerFile.getName();
            byte[] data;
            try (FileInputStream fis = new FileInputStream(stickerFile))
            {
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = fis.read(buf)) != -1) baos.write(buf, 0, n);
                data = baos.toByteArray();
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            {
                ContentResolver cr = ctx.getContentResolver();
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                cv.put(MediaStore.MediaColumns.MIME_TYPE, mime);
                cv.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/zaloXpose_Stickers");
                cv.put(MediaStore.MediaColumns.IS_PENDING, 1);
                Uri uri = cr.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv);
                if (uri != null)
                {
                    boolean written = false;
                    try (OutputStream os = cr.openOutputStream(uri))
                    {
                        if (os != null)
                        {
                            os.write(data);
                            os.flush();
                            written = true;
                        }
                    }
                    if (written)
                    {
                        ContentValues done = new ContentValues();
                        done.put(MediaStore.MediaColumns.IS_PENDING, 0);
                        cr.update(uri, done, null, null);
                        return "Pictures/zaloXpose_Stickers/" + name;
                    }
                    try { cr.delete(uri, null, null); } catch (Throwable ignored) {}
                }
                return null;
            }

            // API 26-28 fallback: write directly to Pictures/zaloXpose_Stickers and scan
            @SuppressWarnings("deprecation")
            File picturesDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES);
            File outDir = new File(picturesDir, "zaloXpose_Stickers");
            if (!outDir.exists() && !outDir.mkdirs()) return null;
            File outFile = new File(outDir, name);
            try (FileOutputStream fos = new FileOutputStream(outFile, false))
            {
                fos.write(data);
                fos.flush();
            }
            try
            {
                android.media.MediaScannerConnection.scanFile(
                    ctx.getApplicationContext(), new String[]{outFile.getAbsolutePath()}, new String[]{mime}, null);
            }
            catch (Throwable ignored) {}
            return "Pictures/zaloXpose_Stickers/" + name;
        }
        catch (Throwable t)
        {
            Logger.e("exportToGallery failed", t);
            return null;
        }
    }

    // ==================== Pure-Java Real Liquid Glass & Glassmorphism Pixel Engine ====================

    /**
     * Exact signed distance field for a rounded rectangle centered at the origin.
     * Negative inside, 0 on boundary, positive outside.
     */
    public static float sdRoundRect(float px, float py, float halfW, float halfH, float radius)
    {
        float r = Math.max(0f, Math.min(radius, Math.min(halfW, halfH)));
        float qx = Math.abs(px) - halfW + r;
        float qy = Math.abs(py) - halfH + r;
        float outX = Math.max(qx, 0f);
        float outY = Math.max(qy, 0f);
        float outside = (float) Math.sqrt(outX * outX + outY * outY);
        float inside = Math.min(Math.max(qx, qy), 0f);
        return outside + inside - r;
    }

    private static float smoothstep(float edge0, float edge1, float x)
    {
        if (edge1 <= edge0) return x < edge0 ? 0f : 1f;
        float t = Math.max(0f, Math.min(1f, (x - edge0) / (edge1 - edge0)));
        return t * t * (3f - 2f * t);
    }

    private static float clamp01(float v)
    {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    private static int clamp255(int v)
    {
        return v < 0 ? 0 : (v > 255 ? 255 : v);
    }

    /**
     * Fast O(W*H) multi-pass separable box blur approximating a true Gaussian blur on ARGB pixels.
     */
    public static int[] boxBlurSeparable(int[] src, int w, int h, int radius, int passes)
    {
        if (src == null || w <= 0 || h <= 0 || src.length < w * h) return src;
        int r = Math.max(1, Math.min(radius, Math.max(w, h) / 2));
        int pCount = Math.max(1, Math.min(passes, 4));
        int[] cur = Arrays.copyOf(src, w * h);
        int[] tmp = new int[w * h];
        int div = 2 * r + 1;

        for (int pass = 0; pass < pCount; pass++)
        {
            // Horizontal pass
            for (int y = 0; y < h; y++)
            {
                int row = y * w;
                int sumA = 0, sumR = 0, sumG = 0, sumB = 0;
                for (int k = -r; k <= r; k++)
                {
                    int xk = k < 0 ? 0 : (k >= w ? w - 1 : k);
                    int c = cur[row + xk];
                    sumA += (c >>> 24) & 0xFF;
                    sumR += (c >>> 16) & 0xFF;
                    sumG += (c >>> 8) & 0xFF;
                    sumB += c & 0xFF;
                }
                for (int x = 0; x < w; x++)
                {
                    tmp[row + x] = ((sumA / div) << 24) | ((sumR / div) << 16) | ((sumG / div) << 8) | (sumB / div);
                    int remX = x - r;
                    int addX = x + r + 1;
                    int cRem = cur[row + (remX < 0 ? 0 : remX)];
                    int cAdd = cur[row + (addX >= w ? w - 1 : addX)];
                    sumA += ((cAdd >>> 24) & 0xFF) - ((cRem >>> 24) & 0xFF);
                    sumR += ((cAdd >>> 16) & 0xFF) - ((cRem >>> 16) & 0xFF);
                    sumG += ((cAdd >>> 8) & 0xFF) - ((cRem >>> 8) & 0xFF);
                    sumB += (cAdd & 0xFF) - (cRem & 0xFF);
                }
            }
            // Vertical pass
            for (int x = 0; x < w; x++)
            {
                int sumA = 0, sumR = 0, sumG = 0, sumB = 0;
                for (int k = -r; k <= r; k++)
                {
                    int yk = k < 0 ? 0 : (k >= h ? h - 1 : k);
                    int c = tmp[yk * w + x];
                    sumA += (c >>> 24) & 0xFF;
                    sumR += (c >>> 16) & 0xFF;
                    sumG += (c >>> 8) & 0xFF;
                    sumB += c & 0xFF;
                }
                for (int y = 0; y < h; y++)
                {
                    cur[y * w + x] = ((sumA / div) << 24) | ((sumR / div) << 16) | ((sumG / div) << 8) | (sumB / div);
                    int remY = y - r;
                    int addY = y + r + 1;
                    int cRem = tmp[(remY < 0 ? 0 : remY) * w + x];
                    int cAdd = tmp[(addY >= h ? h - 1 : addY) * w + x];
                    sumA += ((cAdd >>> 24) & 0xFF) - ((cRem >>> 24) & 0xFF);
                    sumR += ((cAdd >>> 16) & 0xFF) - ((cRem >>> 16) & 0xFF);
                    sumG += ((cAdd >>> 8) & 0xFF) - ((cRem >>> 8) & 0xFF);
                    sumB += (cAdd & 0xFF) - (cRem & 0xFF);
                }
            }
        }
        return cur;
    }

    private static int sampleBilinearChannel(int[] pixels, int size, float fx, float fy, int shift)
    {
        float cx = fx < 0f ? 0f : (fx > size - 1.001f ? size - 1.001f : fx);
        float cy = fy < 0f ? 0f : (fy > size - 1.001f ? size - 1.001f : fy);
        int x0 = (int) cx;
        int y0 = (int) cy;
        int x1 = Math.min(size - 1, x0 + 1);
        int y1 = Math.min(size - 1, y0 + 1);
        float tx = cx - x0;
        float ty = cy - y0;

        int c00 = (pixels[y0 * size + x0] >>> shift) & 0xFF;
        int c10 = (pixels[y0 * size + x1] >>> shift) & 0xFF;
        int c01 = (pixels[y1 * size + x0] >>> shift) & 0xFF;
        int c11 = (pixels[y1 * size + x1] >>> shift) & 0xFF;

        float top = c00 + (c10 - c00) * tx;
        float bot = c01 + (c11 - c01) * tx;
        return clamp255(Math.round(top + (bot - top) * ty));
    }

    /**
     * Applies real optical Liquid Glass, frosted Glassmorphism, Crystal Lens, or die-cut White Border
     * directly onto square ARGB frame pixels. Pure Java (runs on Android & JVM unit tests alike).
     *
     * @param srcPixels     square ARGB source pixels (length >= size * size)
     * @param size          width & height in pixels
     * @param shape         SHAPE_ROUNDED, SHAPE_CIRCLE, or SHAPE_SQUARE
     * @param glassStyle    STYLE_NONE..STYLE_WHITE_BORDER
     * @param framePhase    [0..1) animation phase for seamless sweeping specular reflection
     * @param animatedSheen whether to render the diagonal sweeping specular sheen
     */
    public static int[] applyLiquidGlassEffect(
        int[] srcPixels, int size, int shape, int glassStyle, float framePhase, boolean animatedSheen)
    {
        if (srcPixels == null || size <= 1 || srcPixels.length < size * size) return srcPixels;

        int[] out = new int[size * size];
        float pad = (glassStyle == STYLE_WHITE_BORDER)
            ? Math.max(4f, size * 0.032f)
            : (isGlassStyle(glassStyle) ? Math.max(3f, size * 0.022f) : 2f);
        float halfSpan = (size * 0.5f) - pad;
        float center = (size - 1) * 0.5f;
        float cornerR = (shape == SHAPE_CIRCLE)
            ? halfSpan
            : (shape == SHAPE_ROUNDED ? halfSpan * 0.40f : Math.max(2f, halfSpan * 0.08f));

        int[] blurred = null;
        if (glassStyle == STYLE_LIQUID_GLASS || glassStyle == STYLE_FROSTED_GLASS || glassStyle == STYLE_CRYSTAL_LENS)
        {
            int blurRadius = (glassStyle == STYLE_FROSTED_GLASS)
                ? Math.max(4, size / 24)
                : Math.max(2, size / 44);
            int blurPasses = (glassStyle == STYLE_FROSTED_GLASS) ? 2 : 1;
            blurred = boxBlurSeparable(srcPixels, size, size, blurRadius, blurPasses);
        }

        float phase = framePhase - (float) Math.floor(framePhase);
        // Sweeping diagonal sheen center from -0.35 to +1.35 across the sticker
        float sheenPos = -0.35f + phase * 1.70f;
        float bezelW = (glassStyle == STYLE_CRYSTAL_LENS)
            ? Math.max(12f, size * 0.19f)
            : (glassStyle == STYLE_FROSTED_GLASS ? Math.max(10f, size * 0.125f) : Math.max(10f, size * 0.145f));
        float whiteBorderW = Math.max(4f, size * 0.032f);

        for (int y = 0; y < size; y++)
        {
            float py = y - center;
            float v = y / (float) (size - 1);
            int rowOff = y * size;
            for (int x = 0; x < size; x++)
            {
                float px = x - center;
                float u = x / (float) (size - 1);
                float d = sdRoundRect(px, py, halfSpan, halfSpan, cornerR);
                if (d > 0.75f)
                {
                    out[rowOff + x] = 0x00000000;
                    continue;
                }

                float aa = 1f - smoothstep(-0.75f, 0.75f, d);
                int outA = clamp255(Math.round(aa * 255f));
                if (outA <= 0)
                {
                    out[rowOff + x] = 0x00000000;
                    continue;
                }

                if (glassStyle == STYLE_NONE)
                {
                    int c = srcPixels[rowOff + x];
                    out[rowOff + x] = (outA << 24) | (c & 0x00FFFFFF);
                    continue;
                }

                if (glassStyle == STYLE_WHITE_BORDER)
                {
                    int c = srcPixels[rowOff + x];
                    float borderMask = smoothstep(-whiteBorderW - 0.8f, -whiteBorderW + 0.8f, d);
                    int r = Math.round(((c >>> 16) & 0xFF) * (1f - borderMask) + 255f * borderMask);
                    int g = Math.round(((c >>> 8) & 0xFF) * (1f - borderMask) + 255f * borderMask);
                    int b = Math.round((c & 0xFF) * (1f - borderMask) + 255f * borderMask);
                    out[rowOff + x] = (outA << 24) | (clamp255(r) << 16) | (clamp255(g) << 8) | clamp255(b);
                    continue;
                }

                // Compute unit SDF outward normal via central differences
                float gx = sdRoundRect(px + 1f, py, halfSpan, halfSpan, cornerR)
                    - sdRoundRect(px - 1f, py, halfSpan, halfSpan, cornerR);
                float gy = sdRoundRect(px, py + 1f, halfSpan, halfSpan, cornerR)
                    - sdRoundRect(px, py - 1f, halfSpan, halfSpan, cornerR);
                float gLen = (float) Math.sqrt(gx * gx + gy * gy);
                float nx = gLen > 0.0001f ? gx / gLen : 0f;
                float ny = gLen > 0.0001f ? gy / gLen : 0f;

                float bezel = smoothstep(-bezelW, 0f, d);
                float diag = u * 0.76f + v * 0.65f;
                float sheenBand = 0f;
                if (animatedSheen)
                {
                    float distSheen = Math.abs(diag - sheenPos);
                    sheenBand = (float) Math.exp(-(distSheen * distSheen) / 0.014f);
                }

                float rF, gF, bF;

                if (glassStyle == STYLE_LIQUID_GLASS)
                {
                    // Optical curved-bezel refraction + RGB chromatic dispersion
                    float bend = (float) Math.pow(bezel, 1.85) * (size * 0.045f);
                    float disp = 0.24f * bezel;
                    int rS = sampleBilinearChannel(srcPixels, size, x - nx * bend * (1f + disp), y - ny * bend * (1f + disp), 16);
                    int gS = sampleBilinearChannel(srcPixels, size, x - nx * bend, y - ny * bend, 8);
                    int bS = sampleBilinearChannel(srcPixels, size, x - nx * bend * (1f - disp), y - ny * bend * (1f - disp), 0);

                    int bl = blurred[rowOff + x];
                    float frostMix = bezel * 0.30f;
                    rF = rS * (1f - frostMix) + ((bl >>> 16) & 0xFF) * frostMix;
                    gF = gS * (1f - frostMix) + ((bl >>> 8) & 0xFF) * frostMix;
                    bF = bS * (1f - frostMix) + (bl & 0xFF) * frostMix;

                    // Subtle cool liquid-glass tint & inner bezel depth
                    float innerShadow = smoothstep(-bezelW * 0.95f, -bezelW * 0.25f, d) * (1f - smoothstep(-2.4f, 0f, d));
                    float depthMul = 1f - innerShadow * 0.14f;
                    rF = rF * depthMul + bezel * 14f;
                    gF = gF * depthMul + bezel * 18f;
                    bF = bF * depthMul + bezel * 24f;

                    // Top-left bright white Fresnel rim + bottom-right caustic cyan-white rim
                    float topRim = smoothstep(-3.4f, -0.35f, d) * clamp01(-ny * 0.72f - nx * 0.42f + 0.38f);
                    float botRim = smoothstep(-3.0f, -0.35f, d) * clamp01(ny * 0.72f + nx * 0.42f + 0.25f) * 0.62f;
                    float sideFresnel = (float) Math.pow(bezel, 2.8) * 0.22f;
                    float spec = (topRim * 0.90f + sideFresnel) * 255f;
                    rF += spec + botRim * 150f;
                    gF += spec + botRim * 215f;
                    bF += spec + botRim * 255f;

                    // Sweeping specular glass reflection (strongest on bezel, gentle across dome)
                    if (sheenBand > 0.005f)
                    {
                        float sAmp = sheenBand * (26f + 135f * bezel);
                        rF += sAmp;
                        gF += sAmp * 1.03f;
                        bF += sAmp * 1.08f;
                    }
                }
                else if (glassStyle == STYLE_FROSTED_GLASS)
                {
                    // True Glassmorphism: blurred real pixels in the frosted bezel frame + crisp sharp viewport
                    int sharp = srcPixels[rowOff + x];
                    int bl = blurred[rowOff + x];
                    float frameMask = smoothstep(-bezelW - 1.2f, -bezelW + 1.2f, d);

                    // Deterministic frosted micro-grain inside the glass frame
                    int hash = (x * 374761393 + y * 668265263) ^ 0x5BF03635;
                    hash = (hash ^ (hash >>> 13)) * 1274126177;
                    float grain = (((hash >>> 24) & 0xFF) / 255f - 0.5f) * 14f * frameMask;

                    // Frosted border: blurred pixels + translucent frost milk wash + grain
                    float frR = ((bl >>> 16) & 0xFF) * 0.70f + 240f * 0.30f + grain;
                    float frG = ((bl >>> 8) & 0xFF) * 0.70f + 246f * 0.30f + grain;
                    float frB = (bl & 0xFF) * 0.68f + 255f * 0.32f + grain;

                    rF = ((sharp >>> 16) & 0xFF) * (1f - frameMask) + frR * frameMask;
                    gF = ((sharp >>> 8) & 0xFF) * (1f - frameMask) + frG * frameMask;
                    bF = (sharp & 0xFF) * (1f - frameMask) + frB * frameMask;

                    // Crisp 1.5px outer white specular hairline + subtle inner frost lip
                    float outerHairline = smoothstep(-2.4f, -0.25f, d) * (0.65f + 0.35f * clamp01(-ny * 0.7f - nx * 0.4f + 0.5f));
                    float innerLip = (1f - Math.min(1f, Math.abs(d + bezelW) / 1.6f)) * 0.50f;
                    float rimBoost = (outerHairline * 0.88f + innerLip * 0.55f) * 255f;
                    rF += rimBoost;
                    gF += rimBoost;
                    bF += rimBoost;

                    if (sheenBand > 0.005f)
                    {
                        float sAmp = sheenBand * (16f + 98f * frameMask);
                        rF += sAmp;
                        gF += sAmp;
                        bF += sAmp * 1.04f;
                    }
                }
                else
                {
                    // STYLE_CRYSTAL_LENS: full convex liquid-lens dome + radial magnification + caustic rim
                    float rNorm = (float) Math.sqrt((px * px + py * py) / Math.max(1f, halfSpan * halfSpan));
                    float domeMag = Math.max(0f, 1f - rNorm * rNorm) * (size * 0.028f);
                    float edgeBend = (float) Math.pow(bezel, 1.7) * (size * 0.056f);
                    float dx = -(px / Math.max(1f, halfSpan)) * domeMag - nx * edgeBend;
                    float dy = -(py / Math.max(1f, halfSpan)) * domeMag - ny * edgeBend;
                    float disp = 0.06f + 0.30f * bezel;

                    int rS = sampleBilinearChannel(srcPixels, size, x + dx * (1f + disp), y + dy * (1f + disp), 16);
                    int gS = sampleBilinearChannel(srcPixels, size, x + dx, y + dy, 8);
                    int bS = sampleBilinearChannel(srcPixels, size, x + dx * (1f - disp), y + dy * (1f - disp), 0);

                    rF = rS;
                    gF = gS;
                    bF = bS;

                    // Convex top-left crystal dome sheen
                    float domeDx = u - 0.32f;
                    float domeDy = v - 0.22f;
                    float domeGlow = (float) Math.exp(-(domeDx * domeDx * 4.5f + domeDy * domeDy * 6.5f)) * 68f;
                    // Prismatic caustic edge glow
                    float topRim = smoothstep(-3.6f, -0.3f, d) * clamp01(-ny * 0.75f - nx * 0.45f + 0.42f);
                    float botCaustic = smoothstep(-5.2f, -0.4f, d) * clamp01(ny * 0.75f + nx * 0.45f + 0.28f);
                    float fresnel = (float) Math.pow(bezel, 2.4) * 0.28f;

                    rF += domeGlow + (topRim * 0.95f + fresnel) * 240f + botCaustic * 135f;
                    gF += domeGlow + (topRim * 0.98f + fresnel) * 250f + botCaustic * 215f;
                    bF += domeGlow * 1.1f + (topRim + fresnel) * 255f + botCaustic * 255f;

                    if (sheenBand > 0.005f)
                    {
                        float sAmp = sheenBand * (44f + 150f * bezel);
                        rF += sAmp * 0.96f;
                        gF += sAmp * 1.02f;
                        bF += sAmp * 1.10f;
                    }
                }

                out[rowOff + x] = (outA << 24)
                    | (clamp255(Math.round(rF)) << 16)
                    | (clamp255(Math.round(gF)) << 8)
                    | clamp255(Math.round(bF));
            }
        }
        return out;
    }

    // ==================== Sticker Frame Rendering ====================

    private static Bitmap decodeSampledBitmap(Context ctx, Uri uri, int reqMaxDim) throws IOException
    {
        if (reqMaxDim <= 0) return null;
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inJustDecodeBounds = true;
        try (InputStream is = ctx.getContentResolver().openInputStream(uri))
        {
            if (is == null) return null;
            BitmapFactory.decodeStream(is, null, opts);
        }
        int maxOrig = Math.max(opts.outWidth, opts.outHeight);
        if (maxOrig <= 0) return null;
        int sample = 1;
        while (maxOrig / sample > reqMaxDim) sample *= 2;

        BitmapFactory.Options decOpts = new BitmapFactory.Options();
        decOpts.inSampleSize = Math.max(1, sample);
        decOpts.inPreferredConfig = Bitmap.Config.ARGB_8888;
        try (InputStream is2 = ctx.getContentResolver().openInputStream(uri))
        {
            if (is2 == null) return null;
            return BitmapFactory.decodeStream(is2, null, decOpts);
        }
    }

    private static Bitmap renderStickerFrame(
        Bitmap src, int size, int shape, int glassStyle,
        float framePhase, boolean animatedSheen, String caption, boolean opaqueForGif)
    {
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        if (opaqueForGif)
            canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR);

        // Center-crop source onto full square buffer first so optical bezel refraction has real edge pixels to sample
        int sw = src.getWidth();
        int sh = src.getHeight();
        int side = Math.min(sw, sh);
        int left = (sw - side) / 2;
        int top = (sh - side) / 2;
        Rect srcRect = new Rect(left, top, left + side, top + side);
        RectF fullRect = new RectF(0f, 0f, size, size);
        Paint bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        canvas.drawBitmap(src, srcRect, fullRect, bmpPaint);

        int[] rawPixels = new int[size * size];
        out.getPixels(rawPixels, 0, size, 0, 0, size, size);
        int[] styledPixels = applyLiquidGlassEffect(rawPixels, size, shape, glassStyle, framePhase, animatedSheen);
        out.setPixels(styledPixels, 0, size, 0, 0, size, size);

        // Optional sticker caption
        String cleanCap = caption != null ? caption.trim() : "";
        if (!cleanCap.isEmpty())
        {
            if (cleanCap.length() > 28) cleanCap = cleanCap.substring(0, 28);
            drawCaption(out, canvas, styledPixels, size, glassStyle, cleanCap);
        }

        return out;
    }

    private static void drawCaption(
        Bitmap target, Canvas canvas, int[] framePixels, int size, int glassStyle, String cleanCap)
    {
        Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        textPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        textPaint.setTextAlign(Paint.Align.CENTER);
        float textSize = size * (cleanCap.length() > 14 ? 0.088f : 0.112f);
        textPaint.setTextSize(textSize);

        float cx = size * 0.5f;
        float baselineY = size - Math.max(12f, size * 0.105f);

        if (isGlassStyle(glassStyle))
        {
            // Real frosted Glassmorphism caption pill backed by blurred actual sticker pixels!
            float textW = textPaint.measureText(cleanCap);
            Paint.FontMetrics fm = textPaint.getFontMetrics();
            float padH = Math.max(10f, size * 0.048f);
            float padV = Math.max(5f, size * 0.022f);
            float pillW = Math.min(size * 0.84f, textW + padH * 2f);
            float pillTop = Math.max(size * 0.1f, baselineY + fm.ascent - padV);
            float pillBot = Math.min(size - Math.max(6f, size * 0.04f), baselineY + fm.descent + padV);
            float pillLeft = (size - pillW) * 0.5f;
            float pillRight = pillLeft + pillW;
            float pillR = (pillBot - pillTop) * 0.5f;

            int ix0 = Math.max(0, (int) Math.floor(pillLeft));
            int iy0 = Math.max(0, (int) Math.floor(pillTop));
            int ix1 = Math.min(size, (int) Math.ceil(pillRight));
            int iy1 = Math.min(size, (int) Math.ceil(pillBot));
            int pw = ix1 - ix0;
            int ph = iy1 - iy0;
            if (pw > 4 && ph > 4)
            {
                int[] patch = new int[pw * ph];
                for (int y = 0; y < ph; y++)
                {
                    System.arraycopy(framePixels, (iy0 + y) * size + ix0, patch, y * pw, pw);
                }
                int[] frosted = boxBlurSeparable(patch, pw, ph, Math.max(3, size / 40), 2);
                for (int i = 0; i < frosted.length; i++)
                {
                    int c = frosted[i];
                    // Smoked frosted glass wash so white text stays crisp over bright or dark videos
                    int r = Math.round(((c >>> 16) & 0xFF) * 0.52f + 22f);
                    int g = Math.round(((c >>> 8) & 0xFF) * 0.52f + 28f);
                    int b = Math.round((c & 0xFF) * 0.52f + 42f);
                    frosted[i] = 0xE8000000 | (clamp255(r) << 16) | (clamp255(g) << 8) | clamp255(b);
                }
                Bitmap pillBmp = Bitmap.createBitmap(frosted, pw, ph, Bitmap.Config.ARGB_8888);
                RectF pillRect = new RectF(pillLeft, pillTop, pillRight, pillBot);
                Path pillClip = new Path();
                pillClip.addRoundRect(pillRect, pillR, pillR, Path.Direction.CW);

                int save = canvas.save();
                canvas.clipPath(pillClip);
                canvas.drawBitmap(pillBmp, ix0, iy0, null);
                canvas.restoreToCount(save);
                pillBmp.recycle();

                // Crisp 1.5px white specular hairline border
                Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
                rim.setStyle(Paint.Style.STROKE);
                rim.setStrokeWidth(Math.max(1.5f, size * 0.0055f));
                rim.setColor(0xD8FFFFFF);
                canvas.drawRoundRect(pillRect, pillR, pillR, rim);
            }

            // Crisp white text with subtle dark legibility stroke
            Paint shadow = new Paint(textPaint);
            shadow.setStyle(Paint.Style.STROKE);
            shadow.setStrokeWidth(Math.max(2f, size * 0.009f));
            shadow.setStrokeJoin(Paint.Join.ROUND);
            shadow.setColor(0x99081020);
            canvas.drawText(cleanCap, cx, baselineY, shadow);

            textPaint.setColor(Color.WHITE);
            canvas.drawText(cleanCap, cx, baselineY, textPaint);
            return;
        }

        // Classic meme caption for White Border / None styles
        Paint outlinePaint = new Paint(textPaint);
        outlinePaint.setStyle(Paint.Style.STROKE);
        outlinePaint.setStrokeWidth(Math.max(4f, size * 0.022f));
        outlinePaint.setStrokeJoin(Paint.Join.ROUND);
        outlinePaint.setColor(0xEE111827);
        canvas.drawText(cleanCap, cx, baselineY, outlinePaint);

        textPaint.setColor(Color.WHITE);
        canvas.drawText(cleanCap, cx, baselineY, textPaint);
    }

    // ==================== Adaptive Median-Cut Palette + Dithered GIF89a Encoder ====================

    private static final class ColorBox
    {
        final int[] samples;
        final int start;
        final int end;
        int minR, maxR, minG, maxG, minB, maxB;

        ColorBox(int[] samples, int start, int end)
        {
            this.samples = samples;
            this.start = start;
            this.end = end;
            computeBounds();
        }

        void computeBounds()
        {
            minR = minG = minB = 255;
            maxR = maxG = maxB = 0;
            for (int i = start; i < end; i++)
            {
                int c = samples[i];
                int r = (c >>> 16) & 0xFF;
                int g = (c >>> 8) & 0xFF;
                int b = c & 0xFF;
                if (r < minR) minR = r;
                if (r > maxR) maxR = r;
                if (g < minG) minG = g;
                if (g > maxG) maxG = g;
                if (b < minB) minB = b;
                if (b > maxB) maxB = b;
            }
        }

        int range()
        {
            return Math.max(maxR - minR, Math.max(maxG - minG, maxB - minB));
        }

        int count()
        {
            return end - start;
        }

        int widestChannel()
        {
            int rR = maxR - minR;
            int gR = maxG - minG;
            int bR = maxB - minB;
            if (gR >= rR && gR >= bR) return 1;
            if (rR >= bR) return 0;
            return 2;
        }

        int averageRgb()
        {
            long sumR = 0, sumG = 0, sumB = 0;
            int n = Math.max(1, end - start);
            for (int i = start; i < end; i++)
            {
                int c = samples[i];
                sumR += (c >>> 16) & 0xFF;
                sumG += (c >>> 8) & 0xFF;
                sumB += c & 0xFF;
            }
            return (clamp255((int) (sumR / n)) << 16)
                | (clamp255((int) (sumG / n)) << 8)
                | clamp255((int) (sumB / n));
        }
    }

    /**
     * Builds an adaptive RGB palette (up to maxColors, e.g. 255) across all video frames using
     * Median-Cut quantization so frosted glass gradients and specular highlights stay smooth in GIF89a.
     */
    public static int[] buildAdaptivePalette(List<int[]> argbFrames, int maxColors)
    {
        int cap = Math.max(2, Math.min(255, maxColors));
        int[] palette = new int[256];

        // Collect bounded opaque samples across frames (max ~24,000 samples for fast quantization)
        long totalPixels = 0L;
        if (argbFrames != null)
        {
            for (int[] f : argbFrames)
            {
                if (f != null) totalPixels += f.length;
            }
        }
        int stride = (int) Math.max(1L, totalPixels / 20_000L);
        int estSize = (int) Math.min(24_000L, Math.max(64L, totalPixels / stride + 16L));
        int[] samples = new int[estSize];
        int sCount = 0;
        if (argbFrames != null)
        {
            for (int[] f : argbFrames)
            {
                if (f == null) continue;
                for (int i = 0; i < f.length; i += stride)
                {
                    int c = f[i];
                    if (((c >>> 24) & 0xFF) >= 96)
                    {
                        if (sCount == samples.length)
                        {
                            samples = Arrays.copyOf(samples, samples.length * 2);
                        }
                        samples[sCount++] = c & 0x00FFFFFF;
                    }
                }
            }
        }

        if (sCount == 0)
        {
            fillFallbackWebPalette(palette);
            return palette;
        }

        List<ColorBox> boxes = new ArrayList<>(cap);
        boxes.add(new ColorBox(samples, 0, sCount));

        while (boxes.size() < cap)
        {
            int bestIdx = -1;
            int bestScore = 0;
            for (int i = 0; i < boxes.size(); i++)
            {
                ColorBox b = boxes.get(i);
                if (b.count() >= 2)
                {
                    int r = b.range();
                    if (r > bestScore)
                    {
                        bestScore = r;
                        bestIdx = i;
                    }
                }
            }
            if (bestIdx < 0 || bestScore <= 1) break;

            ColorBox splitBox = boxes.remove(bestIdx);
            int channel = splitBox.widestChannel();
            sortBoxByChannel(splitBox.samples, splitBox.start, splitBox.end, channel);
            int mid = splitBox.start + (splitBox.end - splitBox.start) / 2;
            boxes.add(new ColorBox(splitBox.samples, splitBox.start, mid));
            boxes.add(new ColorBox(splitBox.samples, mid, splitBox.end));
        }

        int idx = 0;
        for (ColorBox b : boxes)
        {
            if (idx >= cap) break;
            palette[idx++] = b.averageRgb();
        }
        // Always include pure white & near-black if slots remain (helps glass rims & text)
        if (idx < cap) palette[idx++] = 0xFFFFFF;
        if (idx < cap) palette[idx++] = 0x000000;
        while (idx < 255)
        {
            int v = (idx * 255) / 254;
            palette[idx++] = (v << 16) | (v << 8) | v;
        }
        palette[255] = 0x000000; // Transparent index
        return palette;
    }

    private static void sortBoxByChannel(int[] arr, int start, int end, int channel)
    {
        // Counting sort by 8-bit channel value: O(N) instead of O(N log N) boxing!
        int shift = (channel == 0) ? 16 : (channel == 1 ? 8 : 0);
        int[] counts = new int[256];
        for (int i = start; i < end; i++)
        {
            counts[(arr[i] >>> shift) & 0xFF]++;
        }
        int[] pos = new int[256];
        int sum = 0;
        for (int i = 0; i < 256; i++)
        {
            pos[i] = sum;
            sum += counts[i];
        }
        int[] tmp = new int[end - start];
        for (int i = start; i < end; i++)
        {
            int c = arr[i];
            int key = (c >>> shift) & 0xFF;
            tmp[pos[key]++] = c;
        }
        System.arraycopy(tmp, 0, arr, start, tmp.length);
    }

    private static void fillFallbackWebPalette(int[] palette)
    {
        int idx = 0;
        for (int r = 0; r < 6; r++)
            for (int g = 0; g < 6; g++)
                for (int b = 0; b < 6; b++)
                    palette[idx++] = ((r * 51) << 16) | ((g * 51) << 8) | (b * 51);
        for (int i = 0; i < 39; i++)
        {
            int v = Math.round(i * 255f / 38f);
            palette[idx++] = (v << 16) | (v << 8) | v;
        }
        palette[255] = 0x000000;
    }

    private static int findNearestColor(int r, int g, int b, int[] palR, int[] palG, int[] palB, int[] lut)
    {
        int key = ((r >>> 3) << 10) | ((g >>> 3) << 5) | (b >>> 3);
        int cached = lut[key];
        if (cached >= 0) return cached;

        int bestIdx = 0;
        int bestDist = Integer.MAX_VALUE;
        for (int i = 0; i < 255; i++)
        {
            int dr = r - palR[i];
            int dg = g - palG[i];
            int db = b - palB[i];
            // Perceptual weighting (2*dr^2 + 4*dg^2 + 3*db^2) preserves glass highlights cleanly
            int dist = (dr * dr << 1) + (dg * dg << 2) + (db * db * 3);
            if (dist < bestDist)
            {
                bestDist = dist;
                bestIdx = i;
                if (dist == 0) break;
            }
        }
        lut[key] = bestIdx;
        return bestIdx;
    }

    /**
     * Encodes ARGB frames into a valid looping GIF89a binary with transparency index 255,
     * adaptive 255-color Median-Cut palette, and clamped Floyd-Steinberg error-diffusion dithering.
     */
    public static byte[] encodeAnimatedGif(int width, int height, List<int[]> argbFrames, int delayCs)
    {
        if (width <= 0 || height <= 0 || argbFrames == null || argbFrames.isEmpty())
            return null;
        try
        {
            int[] palette = buildAdaptivePalette(argbFrames, 255);
            int[] palR = new int[255];
            int[] palG = new int[255];
            int[] palB = new int[255];
            for (int i = 0; i < 255; i++)
            {
                palR[i] = (palette[i] >>> 16) & 0xFF;
                palG[i] = (palette[i] >>> 8) & 0xFF;
                palB[i] = palette[i] & 0xFF;
            }
            int[] lut = new int[32 * 32 * 32];
            Arrays.fill(lut, -1);

            ByteArrayOutputStream out = new ByteArrayOutputStream(64 * 1024);
            // Header: GIF89a
            out.write("GIF89a".getBytes("US-ASCII"));
            // Logical Screen Descriptor
            writeShortLE(out, width);
            writeShortLE(out, height);
            out.write(0xF7); // Global Color Table Flag=1, ColorRes=7, Sort=0, Size=7 (256 colors)
            out.write(255);  // Background color index (transparent)
            out.write(0);    // Pixel aspect ratio

            // Adaptive Global Color Table (256 * 3 bytes)
            for (int i = 0; i < 256; i++)
            {
                int c = palette[i];
                out.write((c >>> 16) & 0xFF);
                out.write((c >>> 8) & 0xFF);
                out.write(c & 0xFF);
            }

            // NETSCAPE2.0 Infinite Loop Application Extension
            out.write(0x21); out.write(0xFF); out.write(11);
            out.write("NETSCAPE2.0".getBytes("US-ASCII"));
            out.write(3); out.write(1);
            writeShortLE(out, 0); // 0 = infinite loop
            out.write(0);

            byte[] indexed = new byte[width * height];
            float[] errRCur = new float[width + 2];
            float[] errGCur = new float[width + 2];
            float[] errBCur = new float[width + 2];
            float[] errRNxt = new float[width + 2];
            float[] errGNxt = new float[width + 2];
            float[] errBNxt = new float[width + 2];

            for (int[] pixels : argbFrames)
            {
                if (pixels == null || pixels.length < width * height) continue;
                Arrays.fill(errRCur, 0f);
                Arrays.fill(errGCur, 0f);
                Arrays.fill(errBCur, 0f);

                for (int y = 0; y < height; y++)
                {
                    Arrays.fill(errRNxt, 0f);
                    Arrays.fill(errGNxt, 0f);
                    Arrays.fill(errBNxt, 0f);
                    int row = y * width;

                    for (int x = 0; x < width; x++)
                    {
                        int c = pixels[row + x];
                        int a = (c >>> 24) & 0xFF;
                        if (a < 96)
                        {
                            indexed[row + x] = (byte) 255;
                            continue;
                        }
                        int xi = x + 1;
                        int r = clamp255(Math.round(((c >>> 16) & 0xFF) + errRCur[xi]));
                        int g = clamp255(Math.round(((c >>> 8) & 0xFF) + errGCur[xi]));
                        int b = clamp255(Math.round((c & 0xFF) + errBCur[xi]));

                        int pIdx = findNearestColor(r, g, b, palR, palG, palB, lut);
                        indexed[row + x] = (byte) pIdx;

                        // Clamped subtle Floyd-Steinberg error diffusion (0.62 weight prevents speckle)
                        float er = Math.max(-44f, Math.min(44f, (r - palR[pIdx]) * 0.62f));
                        float eg = Math.max(-44f, Math.min(44f, (g - palG[pIdx]) * 0.62f));
                        float eb = Math.max(-44f, Math.min(44f, (b - palB[pIdx]) * 0.62f));

                        errRCur[xi + 1] += er * (7f / 16f);
                        errGCur[xi + 1] += eg * (7f / 16f);
                        errBCur[xi + 1] += eb * (7f / 16f);

                        errRNxt[xi - 1] += er * (3f / 16f);
                        errGNxt[xi - 1] += eg * (3f / 16f);
                        errBNxt[xi - 1] += eb * (3f / 16f);

                        errRNxt[xi] += er * (5f / 16f);
                        errGNxt[xi] += eg * (5f / 16f);
                        errBNxt[xi] += eb * (5f / 16f);

                        errRNxt[xi + 1] += er * (1f / 16f);
                        errGNxt[xi + 1] += eg * (1f / 16f);
                        errBNxt[xi + 1] += eb * (1f / 16f);
                    }

                    // Swap error rows
                    float[] tr = errRCur; errRCur = errRNxt; errRNxt = tr;
                    float[] tg = errGCur; errGCur = errGNxt; errGNxt = tg;
                    float[] tb = errBCur; errBCur = errBNxt; errBNxt = tb;
                }

                // Graphic Control Extension (disposal=2 restore to background, transparent=255)
                out.write(0x21); out.write(0xF9); out.write(4);
                out.write(0x09); // disposal=2 (bits 4..2 = 010), transparent flag=1
                writeShortLE(out, Math.max(4, delayCs));
                out.write(255);  // transparent color index
                out.write(0);

                // Image Descriptor
                out.write(0x2C);
                writeShortLE(out, 0);
                writeShortLE(out, 0);
                writeShortLE(out, width);
                writeShortLE(out, height);
                out.write(0); // no local color table

                // LZW Image Data (minCodeSize = 8)
                writeLzwData(out, indexed, 8);
            }

            out.write(0x3B); // GIF Trailer
            return out.toByteArray();
        }
        catch (Throwable t)
        {
            Logger.e("encodeAnimatedGif failed", t);
            return null;
        }
    }

    private static void writeShortLE(OutputStream out, int v) throws IOException
    {
        out.write(v & 0xFF);
        out.write((v >>> 8) & 0xFF);
    }

    /**
     * Standard GIF LZW encoder with 12-bit dictionary and 255-byte sub-blocks.
     */
    private static void writeLzwData(OutputStream out, byte[] pixels, int minCodeSize) throws IOException
    {
        out.write(minCodeSize);
        int clearCode = 1 << minCodeSize;
        int eofCode = clearCode + 1;
        int nextCode = eofCode + 1;
        int codeSize = minCodeSize + 1;
        int maxCodeForSize = (1 << codeSize) - 1;

        final int hashSize = 5003;
        int[] hashKey = new int[hashSize];
        int[] hashVal = new int[hashSize];
        Arrays.fill(hashKey, -1);

        byte[] block = new byte[255];
        int blockLen = 0;
        int bitBuf = 0;
        int bitCount = 0;

        // Emit Clear Code
        bitBuf |= (clearCode << bitCount);
        bitCount += codeSize;
        while (bitCount >= 8)
        {
            block[blockLen++] = (byte) (bitBuf & 0xFF);
            bitBuf >>>= 8;
            bitCount -= 8;
            if (blockLen == 255) { out.write(255); out.write(block, 0, 255); blockLen = 0; }
        }

        int prefix = pixels[0] & 0xFF;
        for (int i = 1; i < pixels.length; i++)
        {
            int k = pixels[i] & 0xFF;
            int combined = (prefix << 8) | k;
            int idx = (combined * 31) % hashSize;
            if (idx < 0) idx += hashSize;

            int found = -1;
            while (hashKey[idx] != -1)
            {
                if (hashKey[idx] == combined) { found = hashVal[idx]; break; }
                idx++;
                if (idx >= hashSize) idx = 0;
            }

            if (found != -1)
            {
                prefix = found;
            }
            else
            {
                // Emit prefix
                bitBuf |= (prefix << bitCount);
                bitCount += codeSize;
                while (bitCount >= 8)
                {
                    block[blockLen++] = (byte) (bitBuf & 0xFF);
                    bitBuf >>>= 8;
                    bitCount -= 8;
                    if (blockLen == 255) { out.write(255); out.write(block, 0, 255); blockLen = 0; }
                }

                if (nextCode < 4096)
                {
                    hashKey[idx] = combined;
                    hashVal[idx] = nextCode++;
                    if (nextCode - 1 > maxCodeForSize && codeSize < 12)
                    {
                        codeSize++;
                        maxCodeForSize = (1 << codeSize) - 1;
                    }
                }
                else
                {
                    // Emit Clear Code and reset table
                    bitBuf |= (clearCode << bitCount);
                    bitCount += codeSize;
                    while (bitCount >= 8)
                    {
                        block[blockLen++] = (byte) (bitBuf & 0xFF);
                        bitBuf >>>= 8;
                        bitCount -= 8;
                        if (blockLen == 255) { out.write(255); out.write(block, 0, 255); blockLen = 0; }
                    }
                    Arrays.fill(hashKey, -1);
                    nextCode = eofCode + 1;
                    codeSize = minCodeSize + 1;
                    maxCodeForSize = (1 << codeSize) - 1;
                }
                prefix = k;
            }
        }

        // Emit final prefix + EOF
        for (int code : new int[]{prefix, eofCode})
        {
            bitBuf |= (code << bitCount);
            bitCount += codeSize;
            while (bitCount >= 8)
            {
                block[blockLen++] = (byte) (bitBuf & 0xFF);
                bitBuf >>>= 8;
                bitCount -= 8;
                if (blockLen == 255) { out.write(255); out.write(block, 0, 255); blockLen = 0; }
            }
        }
        if (bitCount > 0)
        {
            block[blockLen++] = (byte) (bitBuf & 0xFF);
        }
        if (blockLen > 0)
        {
            out.write(blockLen);
            out.write(block, 0, blockLen);
        }
        out.write(0); // Block terminator
    }
}
