package io.github.electroheavenvn.zaloxposed.utilities;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;

import java.io.File;
import java.io.FileOutputStream;

/**
 * Pure-GPU/Canvas Ultra-HD (1200x780) Zalo System & Group Event Banner Card generator.
 * Renders crisp, authentic Zalo eCard visuals ("Bạn trở thành trưởng nhóm" with golden key,
 * floating member circles, sparkles, bold Vietnamese typography, and Zalo card footer bar)
 * to a local PNG file ready to be dispatched natively via Zalo's HD photo pipeline (`j20.k0`).
 */
public final class SystemCardRenderer
{
    public static final int FULL_WIDTH = 1200;
    public static final int FULL_HEIGHT = 780;

    private SystemCardRenderer() {}

    public static File renderToCacheFile(Context ctx, SystemCardState.CardSpec card)
    {
        if (ctx == null || card == null) return null;
        Bitmap bmp = null;
        try
        {
            bmp = renderBitmap(ctx, card, FULL_WIDTH, FULL_HEIGHT);
            File dir = new File(ctx.getCacheDir(), "zx_cards");
            if (!dir.exists()) dir.mkdirs();

            // Clean old temp cards (> 10 files)
            File[] existing = dir.listFiles();
            if (existing != null && existing.length > 10)
            {
                for (File f : existing) { try { f.delete(); } catch (Throwable ignored) {} }
            }

            File outFile = new File(dir, "card_" + System.currentTimeMillis() + ".png");
            try (FileOutputStream fos = new FileOutputStream(outFile))
            {
                bmp.compress(Bitmap.CompressFormat.PNG, 100, fos);
                fos.flush();
            }
            return outFile;
        }
        catch (Throwable t)
        {
            Logger.e("SystemCardRenderer.renderToCacheFile failed", t);
            return null;
        }
        finally
        {
            if (bmp != null && !bmp.isRecycled()) bmp.recycle();
        }
    }

    public static Bitmap renderBitmap(Context ctx, SystemCardState.CardSpec card, int w, int h)
    {
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        float s = w / 1200f;

        boolean dark = LiquidGlassKit.isDarkMode(ctx);
        float footerH = h * 0.165f;
        float topH = h - footerH;

        int c1 = card.colorStart;
        int c2 = card.colorEnd;

        // 1. Vibrant Zalo Royal Blue / Theme Gradient Banner
        Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        bgPaint.setShader(new LinearGradient(0, 0, w * 0.85f, topH, c1, c2, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, topH, bgPaint);

        // Soft radial center glow behind the hero emblem
        Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        glowPaint.setShader(new RadialGradient(
            w * 0.5f, topH * 0.37f, w * 0.44f,
            new int[]{0x4A9CE0FF, 0x1A60B8FF, Color.TRANSPARENT},
            new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, topH, glowPaint);

        // Subtle concentric wave rings like Zalo's real Group Owner eCard
        Paint ringBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        ringBgPaint.setStyle(Paint.Style.STROKE);
        ringBgPaint.setStrokeWidth(3f * s);
        ringBgPaint.setColor(0x18FFFFFF);
        c.drawCircle(w * 0.5f, topH * 0.37f, 185f * s, ringBgPaint);
        c.drawCircle(w * 0.5f, topH * 0.37f, 290f * s, ringBgPaint);
        c.drawCircle(w * 0.5f, topH * 0.37f, 415f * s, ringBgPaint);

        // 2. Subtle Geometric Watermark Tiles (Docs / Gear / Chat silhouettes)
        drawWatermarkPattern(c, w, topH, s);

        // 3. Floating Member / Decorative Avatar Circles on Left & Right
        drawFloatingMemberBadge(c, w * 0.145f, topH * 0.32f, 52f * s, 0xFFFFE4C4, 0xFFEF4444, 0xFF3E2723, true, s);
        drawFloatingMemberBadge(c, w * 0.295f, topH * 0.52f, 42f * s, 0xFFFDE68A, 0xFFF59E0B, 0xFF451A03, false, s);
        drawFloatingMemberBadge(c, w * 0.725f, topH * 0.28f, 44f * s, 0xFFDBEAFE, 0xFF2563EB, 0xFF1E293B, true, s);
        drawFloatingMemberBadge(c, w * 0.855f, topH * 0.48f, 50f * s, 0xFFE0F2FE, 0xFF0284C7, 0xFF0F172A, false, s);

        // Subtle small floating utility circles (gear / image / doc)
        drawFloatingMiniOrb(c, w * 0.25f, topH * 0.17f, 24f * s, s);
        drawFloatingMiniOrb(c, w * 0.80f, topH * 0.16f, 22f * s, s);
        drawFloatingMiniOrb(c, w * 0.15f, topH * 0.61f, 22f * s, s);

        // 4. Sparkling 4-point Stars around Center Hero
        drawSparkle(c, w * 0.39f, topH * 0.22f, 14f * s, 0xCCFFFFFF);
        drawSparkle(c, w * 0.62f, topH * 0.20f, 11f * s, 0xAAFFFFFF);
        drawSparkle(c, w * 0.37f, topH * 0.46f, 10f * s, 0x99FFF59D);
        drawSparkle(c, w * 0.635f, topH * 0.44f, 15f * s, 0xDDFFF59D);
        drawSparkle(c, w * 0.50f, topH * 0.11f, 9f * s, 0x88FFFFFF);

        // 5. Center Hero Circular Glass Medallion + Sculpted Emblem
        float cx = w * 0.5f;
        float cy = topH * 0.36f;
        float heroR = 104f * s;

        // Outer luminous halo ring
        Paint haloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        haloPaint.setColor(0x36FFFFFF);
        c.drawCircle(cx, cy, heroR + 18f * s, haloPaint);

        // Crisp white circular medallion with subtle top-to-bottom depth
        Paint medPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        medPaint.setShader(new LinearGradient(cx, cy - heroR, cx, cy + heroR,
            0xFFFFFFFF, 0xFFEAF3FF, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, heroR, medPaint);

        Paint medRim = new Paint(Paint.ANTI_ALIAS_FLAG);
        medRim.setStyle(Paint.Style.STROKE);
        medRim.setStrokeWidth(4.5f * s);
        medRim.setColor(0x99FFFFFF);
        c.drawCircle(cx, cy, heroR - 2f * s, medRim);

        // Draw icon based on preset/iconType
        String iconType = card.iconType != null ? card.iconType : "key";
        switch (iconType)
        {
            case "admin":
                drawAdminStarShield(c, cx, cy, heroR * 0.58f, s);
                break;
            case "zalo":
                drawZaloZEmblem(c, cx, cy, heroR * 0.54f, s);
                break;
            case "birthday":
                drawCrownEmblem(c, cx, cy, heroR * 0.58f, s);
                break;
            case "event":
                drawCalendarEmblem(c, cx, cy, heroR * 0.52f, s);
                break;
            case "game":
                drawTrophyEmblem(c, cx, cy, heroR * 0.56f, s);
                break;
            default:
                drawGoldenKey(c, cx, cy, heroR * 0.62f, s);
                break;
        }

        // 6. Crisp Bold Vietnamese Title & Multi-line Subtitle
        TextPaint titlePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        titlePaint.setColor(Color.WHITE);
        titlePaint.setTextSize(50f * s);
        titlePaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        titlePaint.setShadowLayer(8f * s, 0f, 3f * s, 0x44001A4D);

        int textMaxW = Math.round(w - 110f * s);
        String titleStr = card.title.isEmpty() ? "Bạn trở thành trưởng nhóm" : card.title;
        StaticLayout titleLayout = StaticLayout.Builder
            .obtain(titleStr, 0, titleStr.length(), titlePaint, textMaxW)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setMaxLines(2)
            .build();

        float titleY = topH * 0.64f;
        c.save();
        c.translate((w - textMaxW) * 0.5f, titleY);
        titleLayout.draw(c);
        c.restore();

        if (!card.description.isEmpty())
        {
            TextPaint descPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            descPaint.setColor(0xF0EAF4FF);
            descPaint.setTextSize(32f * s);
            descPaint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            descPaint.setShadowLayer(5f * s, 0f, 2f * s, 0x33001A4D);

            StaticLayout descLayout = StaticLayout.Builder
                .obtain(card.description, 0, card.description.length(), descPaint, textMaxW)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setMaxLines(2)
                .build();

            float descY = titleY + titleLayout.getHeight() + 14f * s;
            c.save();
            c.translate((w - textMaxW) * 0.5f, descY);
            descLayout.draw(c);
            c.restore();
        }

        // 7. Authentic Zalo Bottom Footer Bar (Dark or Light matching theme)
        Paint footerBg = new Paint(Paint.ANTI_ALIAS_FLAG);
        footerBg.setColor(dark ? 0xFF23262E : 0xFFF4F7FC);
        c.drawRect(0, topH, w, h, footerBg);

        // Subtle separator line
        Paint sepPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        sepPaint.setColor(dark ? 0x22FFFFFF : 0x16000000);
        c.drawRect(0, topH, w, topH + 2f * s, sepPaint);

        if (!card.source.isEmpty())
        {
            Paint footerText = new Paint(Paint.ANTI_ALIAS_FLAG);
            footerText.setColor(dark ? 0xFF4CA6FF : 0xFF0068FF);
            footerText.setTextSize(33f * s);
            footerText.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            footerText.setTextAlign(Paint.Align.CENTER);
            Paint.FontMetrics fm = footerText.getFontMetrics();
            float textBaseline = topH + footerH * 0.5f - (fm.ascent + fm.descent) * 0.5f;
            c.drawText(card.source, w * 0.5f, textBaseline, footerText);
        }

        return bmp;
    }

    private static void drawWatermarkPattern(Canvas c, float w, float topH, float s)
    {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2.5f * s);
        p.setColor(0x16FFFFFF);

        float[][] rects = {
            {0.06f, 0.14f}, {0.92f, 0.24f}, {0.07f, 0.72f}, {0.91f, 0.74f},
            {0.34f, 0.10f}, {0.66f, 0.12f}
        };
        for (float[] pt : rects)
        {
            float rx = w * pt[0];
            float ry = topH * pt[1];
            float sz = 22f * s;
            c.drawRoundRect(new RectF(rx - sz, ry - sz * 1.15f, rx + sz, ry + sz * 1.15f), 6f * s, 6f * s, p);
            c.drawLine(rx - sz * 0.55f, ry - sz * 0.3f, rx + sz * 0.55f, ry - sz * 0.3f, p);
            c.drawLine(rx - sz * 0.55f, ry + sz * 0.25f, rx + sz * 0.35f, ry + sz * 0.25f, p);
        }
    }

    private static void drawFloatingMemberBadge(
        Canvas c, float cx, float cy, float r,
        int skinColor, int shirtColor, int hairColor, boolean isMale, float s)
    {
        Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG);
        halo.setColor(0x28FFFFFF);
        c.drawCircle(cx, cy, r + 11f * s, halo);

        Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        bg.setColor(0xF5FFFFFF);
        c.drawCircle(cx, cy, r, bg);

        int save = c.save();
        Path clip = new Path();
        clip.addCircle(cx, cy, r * 0.88f, Path.Direction.CW);
        c.clipPath(clip);

        Paint inner = new Paint(Paint.ANTI_ALIAS_FLAG);
        inner.setColor(0xFFEAF2FF);
        c.drawCircle(cx, cy, r * 0.88f, inner);

        // Shoulders / shirt
        Paint shirt = new Paint(Paint.ANTI_ALIAS_FLAG);
        shirt.setColor(shirtColor);
        c.drawCircle(cx, cy + r * 0.78f, r * 0.62f, shirt);

        // Hair back for female
        Paint hair = new Paint(Paint.ANTI_ALIAS_FLAG);
        hair.setColor(hairColor);
        if (!isMale)
        {
            c.drawCircle(cx, cy - r * 0.05f, r * 0.44f, hair);
        }

        // Head
        Paint skin = new Paint(Paint.ANTI_ALIAS_FLAG);
        skin.setColor(skinColor);
        c.drawCircle(cx, cy - r * 0.12f, r * 0.33f, skin);

        // Top hair cap
        c.drawArc(new RectF(cx - r * 0.34f, cy - r * 0.46f, cx + r * 0.34f, cy + r * 0.06f),
            180f, 180f, true, hair);

        c.restoreToCount(save);
    }

    private static void drawFloatingMiniOrb(Canvas c, float cx, float cy, float r, float s)
    {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0x28FFFFFF);
        c.drawCircle(cx, cy, r + 6f * s, p);
        p.setColor(0xDDF0F7FF);
        c.drawCircle(cx, cy, r, p);

        Paint icon = new Paint(Paint.ANTI_ALIAS_FLAG);
        icon.setStyle(Paint.Style.STROKE);
        icon.setStrokeWidth(2.6f * s);
        icon.setColor(0xFF3B82F6);
        c.drawCircle(cx, cy, r * 0.38f, icon);
    }

    private static void drawSparkle(Canvas c, float cx, float cy, float r, int color)
    {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        Path path = new Path();
        path.moveTo(cx, cy - r);
        path.quadTo(cx, cy, cx + r, cy);
        path.quadTo(cx, cy, cx, cy + r);
        path.quadTo(cx, cy, cx - r, cy);
        path.quadTo(cx, cy, cx, cy - r);
        path.close();
        c.drawPath(path, p);
    }

    /**
     * Sculpted diagonal 3D Golden Key (matches Zalo's official Group Owner golden key icon).
     */
    private static void drawGoldenKey(Canvas c, float cx, float cy, float sz, float s)
    {
        c.save();
        c.translate(cx, cy);
        c.rotate(-40f);

        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setShader(new LinearGradient(-sz, -sz * 0.5f, sz, sz * 0.5f,
            new int[]{0xFFFFEB75, 0xFFFFB703, 0xFFE68A00},
            new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP));

        Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(4.5f * s);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        stroke.setColor(0xFFB45309);

        // Key bow (ring) on left
        float bowCx = -sz * 0.44f;
        float bowR = sz * 0.40f;
        c.drawCircle(bowCx, 0f, bowR, fill);
        c.drawCircle(bowCx, 0f, bowR, stroke);

        // Key shaft
        RectF shaft = new RectF(bowCx + bowR * 0.65f, -sz * 0.14f, sz * 0.88f, sz * 0.14f);
        c.drawRoundRect(shaft, sz * 0.12f, sz * 0.12f, fill);
        c.drawRoundRect(shaft, sz * 0.12f, sz * 0.12f, stroke);

        // Key teeth (2 notches downward)
        RectF tooth1 = new RectF(sz * 0.36f, sz * 0.08f, sz * 0.54f, sz * 0.38f);
        RectF tooth2 = new RectF(sz * 0.64f, sz * 0.08f, sz * 0.82f, sz * 0.44f);
        c.drawRoundRect(tooth1, 4f * s, 4f * s, fill);
        c.drawRoundRect(tooth1, 4f * s, 4f * s, stroke);
        c.drawRoundRect(tooth2, 4f * s, 4f * s, fill);
        c.drawRoundRect(tooth2, 4f * s, 4f * s, stroke);

        // Inner hole of key bow
        Paint hole = new Paint(Paint.ANTI_ALIAS_FLAG);
        hole.setColor(0xFFF3F8FF);
        c.drawCircle(bowCx - bowR * 0.08f, 0f, bowR * 0.40f, hole);
        c.drawCircle(bowCx - bowR * 0.08f, 0f, bowR * 0.40f, stroke);

        c.restore();
    }

    private static void drawAdminStarShield(Canvas c, float cx, float cy, float sz, float s)
    {
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setShader(new LinearGradient(cx, cy - sz, cx, cy + sz, 0xFF38A5FF, 0xFF0052CC, Shader.TileMode.CLAMP));

        Path shield = new Path();
        shield.moveTo(cx, cy - sz);
        shield.lineTo(cx + sz * 0.82f, cy - sz * 0.62f);
        shield.lineTo(cx + sz * 0.72f, cy + sz * 0.25f);
        shield.quadTo(cx + sz * 0.45f, cy + sz * 0.82f, cx, cy + sz);
        shield.quadTo(cx - sz * 0.45f, cy + sz * 0.82f, cx - sz * 0.72f, cy + sz * 0.25f);
        shield.lineTo(cx - sz * 0.82f, cy - sz * 0.62f);
        shield.close();
        c.drawPath(shield, fill);

        // White star inside shield
        drawFivePointStar(c, cx, cy - sz * 0.02f, sz * 0.42f, Color.WHITE);
    }

    private static void drawZaloZEmblem(Canvas c, float cx, float cy, float sz, float s)
    {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(16f * s);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setShader(new LinearGradient(cx - sz, cy - sz, cx + sz, cy + sz, 0xFF2B92FF, 0xFF0052CC, Shader.TileMode.CLAMP));

        Path z = new Path();
        z.moveTo(cx - sz * 0.65f, cy - sz * 0.62f);
        z.lineTo(cx + sz * 0.65f, cy - sz * 0.62f);
        z.lineTo(cx - sz * 0.65f, cy + sz * 0.62f);
        z.lineTo(cx + sz * 0.65f, cy + sz * 0.62f);
        c.drawPath(z, p);
    }

    private static void drawCrownEmblem(Canvas c, float cx, float cy, float sz, float s)
    {
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setShader(new LinearGradient(cx, cy - sz, cx, cy + sz, 0xFFFFE259, 0xFFF97316, Shader.TileMode.CLAMP));

        Path crown = new Path();
        crown.moveTo(cx - sz * 0.78f, cy + sz * 0.52f);
        crown.lineTo(cx - sz * 0.88f, cy - sz * 0.35f);
        crown.lineTo(cx - sz * 0.36f, cy + sz * 0.05f);
        crown.lineTo(cx, cy - sz * 0.62f);
        crown.lineTo(cx + sz * 0.36f, cy + sz * 0.05f);
        crown.lineTo(cx + sz * 0.88f, cy - sz * 0.35f);
        crown.lineTo(cx + sz * 0.78f, cy + sz * 0.52f);
        crown.close();
        c.drawPath(crown, fill);
    }

    private static void drawCalendarEmblem(Canvas c, float cx, float cy, float sz, float s)
    {
        Paint body = new Paint(Paint.ANTI_ALIAS_FLAG);
        body.setColor(0xFF059669);
        RectF r = new RectF(cx - sz * 0.78f, cy - sz * 0.68f, cx + sz * 0.78f, cy + sz * 0.76f);
        c.drawRoundRect(r, 14f * s, 14f * s, body);

        Paint inner = new Paint(Paint.ANTI_ALIAS_FLAG);
        inner.setColor(Color.WHITE);
        c.drawRoundRect(new RectF(r.left + 8f * s, cy - sz * 0.15f, r.right - 8f * s, r.bottom - 8f * s), 8f * s, 8f * s, inner);

        drawFivePointStar(c, cx, cy + sz * 0.28f, sz * 0.28f, 0xFF059669);
    }

    private static void drawTrophyEmblem(Canvas c, float cx, float cy, float sz, float s)
    {
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setShader(new LinearGradient(cx, cy - sz, cx, cy + sz, 0xFFFFD54F, 0xFFEA580C, Shader.TileMode.CLAMP));
        c.drawRoundRect(new RectF(cx - sz * 0.55f, cy - sz * 0.65f, cx + sz * 0.55f, cy + sz * 0.15f), 20f * s, 26f * s, fill);
        c.drawRect(cx - sz * 0.14f, cy + sz * 0.10f, cx + sz * 0.14f, cy + sz * 0.52f, fill);
        c.drawRoundRect(new RectF(cx - sz * 0.46f, cy + sz * 0.46f, cx + sz * 0.46f, cy + sz * 0.68f), 8f * s, 8f * s, fill);
    }

    private static void drawFivePointStar(Canvas c, float cx, float cy, float r, int color)
    {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        Path star = new Path();
        for (int i = 0; i < 10; i++)
        {
            double angle = Math.toRadians(-90 + i * 36);
            float rad = (i % 2 == 0) ? r : r * 0.44f;
            float px = cx + (float) (Math.cos(angle) * rad);
            float py = cy + (float) (Math.sin(angle) * rad);
            if (i == 0) star.moveTo(px, py); else star.lineTo(px, py);
        }
        star.close();
        c.drawPath(star, p);
    }
}
