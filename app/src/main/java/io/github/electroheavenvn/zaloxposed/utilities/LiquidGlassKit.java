package io.github.electroheavenvn.zaloxposed.utilities;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.RecordingCanvas;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.InsetDrawable;
import android.os.Build;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;

import io.github.electroheavenvn.zaloxposed.hooks.custommenu.ZaloXposedSettingsMenuHook;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * High-performance 120Hz Optical Liquid Glass drawing system.
 * - Pure GPU vector primitives (zero Paint.setShadowLayer CPU blur overhead,
 *   zero per-frame allocations inside draw()).
 * - Continuous glass opacity from 0.0 (crystal-clear glass) to 1.0 (opaque solid surface).
 * - Full optical lighting model (0.0..1.5): radial convex dome sheen, top-edge caustic
 *   highlight, diagonal Fresnel double-rim refraction, and accent-tinted prismatic edge.
 * - Curated system-suggested palettes + per-component custom ARGB color overrides.
 */
public final class LiquidGlassKit
{
    private LiquidGlassKit() {}

    public static final int DEFAULT_SHEET_BLUR_RADIUS = 36;

    private static final AtomicInteger STYLE_REVISION = new AtomicInteger(1);

    public static int getStyleRevision()
    {
        return STYLE_REVISION.get();
    }

    public static void notifyStyleChanged()
    {
        STYLE_REVISION.incrementAndGet();
    }

    // ==================== System-Suggested Color Palettes ====================

    public static final class PaletteSpec
    {
        public final String id;
        public final String nameVi;
        public final String nameEn;
        public final int accentLight;
        public final int accentDark;
        public final int surfaceLightRgb;
        public final int surfaceDarkRgb;
        public final int topBarLightRgb;
        public final int topBarDarkRgb;
        public final int cardLightRgb;
        public final int cardDarkRgb;
        public final int causticRimRgb;

        public PaletteSpec(
            String id, String nameVi, String nameEn,
            int accentLight, int accentDark,
            int surfaceLightRgb, int surfaceDarkRgb,
            int topBarLightRgb, int topBarDarkRgb,
            int cardLightRgb, int cardDarkRgb,
            int causticRimRgb)
        {
            this.id = id;
            this.nameVi = nameVi;
            this.nameEn = nameEn;
            this.accentLight = accentLight;
            this.accentDark = accentDark;
            this.surfaceLightRgb = surfaceLightRgb;
            this.surfaceDarkRgb = surfaceDarkRgb;
            this.topBarLightRgb = topBarLightRgb;
            this.topBarDarkRgb = topBarDarkRgb;
            this.cardLightRgb = cardLightRgb;
            this.cardDarkRgb = cardDarkRgb;
            this.causticRimRgb = causticRimRgb;
        }
    }

    public static final PaletteSpec[] PALETTES = new PaletteSpec[]{
        new PaletteSpec(
            "ios_ice", "Băng iOS", "iOS Ice",
            0xFF007AFF, 0xFF389BFF,
            0xF4F8FF, 0x171B26,
            0x0E7CFF, 0x131620,
            0xFFFFFF, 0x262C3C,
            0x74B8FF
        ),
        new PaletteSpec(
            "sapphire", "Sapphire", "Sapphire",
            0xFF0068FF, 0xFF4DA3FF,
            0xECF4FF, 0x101A2C,
            0x0068FF, 0x0E182B,
            0xF6FAFF, 0x1A2842,
            0x60A5FA
        ),
        new PaletteSpec(
            "aurora_violet", "Tím Cực Quang", "Aurora Violet",
            0xFF7C3AED, 0xFFA78BFA,
            0xF5F1FF, 0x1B152C,
            0x6D28D9, 0x181129,
            0xFCF9FF, 0x2A2142,
            0xC4B5FD
        ),
        new PaletteSpec(
            "sakura_rose", "Hồng Anh Đào", "Sakura Rose",
            0xFFE11D48, 0xFFFB7185,
            0xFFF2F5, 0x26141C,
            0xDB2777, 0x24111A,
            0xFFF9FA, 0x391F2B,
            0xFDA4AF
        ),
        new PaletteSpec(
            "emerald_jade", "Ngọc Lục Bảo", "Emerald Jade",
            0xFF059669, 0xFF34D399,
            0xEEFBF5, 0x10221C,
            0x047857, 0x0E1F19,
            0xF7FEFB, 0x1A352C,
            0x6EE7B7
        ),
        new PaletteSpec(
            "obsidian_gold", "Hổ Phách", "Obsidian Gold",
            0xFFD97706, 0xFFFBBF24,
            0xFDF8EE, 0x1D1913,
            0xB45309, 0x1B1711,
            0xFFFCF7, 0x2E271E,
            0xFDE68A
        )
    };

    public static PaletteSpec getActivePalette()
    {
        String id = Config.getUiPaletteId();
        for (PaletteSpec p : PALETTES)
        {
            if (p.id.equalsIgnoreCase(id)) return p;
        }
        return PALETTES[0];
    }

    // ==================== Pure-Java Optical Math Helpers ====================

    public static float clamp(float val, float min, float max)
    {
        if (Float.isNaN(val) || Float.isInfinite(val)) return min;
        return Math.max(min, Math.min(max, val));
    }

    /**
     * Maps continuous glassOpacity [0.0..1.0] to fill alpha [minClearAlpha..maxOpaqueAlpha].
     * 0.0 = crystal-clear transparent glass; 1.0 = solid opaque surface (255).
     */
    public static int computeSurfaceAlpha(float glassOpacity, int minClearAlpha, int maxOpaqueAlpha)
    {
        float t = clamp(glassOpacity, 0.0f, 1.0f);
        int a = Math.round(minClearAlpha + (maxOpaqueAlpha - minClearAlpha) * t);
        return Math.max(0, Math.min(255, a));
    }

    /**
     * Computes specular / rim / caustic lighting alpha scaled by lightingIntensity [0.0..1.5].
     * At lower glassOpacity (more transparent glass), boosts rim brilliance slightly so
     * transparent glass edges stay crisp and optically legible.
     */
    public static int computeLightAlpha(int baseAlpha, float lightingIntensity, float glassOpacity)
    {
        float light = clamp(lightingIntensity, 0.0f, 1.5f);
        float op = clamp(glassOpacity, 0.0f, 1.0f);
        float clearBoost = 1.0f + (1.0f - op) * 0.25f;
        int a = Math.round(baseAlpha * light * clearBoost);
        return Math.max(0, Math.min(255, a));
    }

    public static int computeWindowBlurRadiusDp(float glassOpacity)
    {
        float op = clamp(glassOpacity, 0.0f, 1.0f);
        if (op >= 0.98f) return 6;
        return Math.round(38f - op * 14f);
    }

    public static int withAlpha(int rgbOrArgb, int alpha)
    {
        int a = Math.max(0, Math.min(255, alpha));
        return (rgbOrArgb & 0x00FFFFFF) | (a << 24);
    }

    public static int shiftLuminance(int rgbOrArgb, float factor)
    {
        int r = Math.max(0, Math.min(255, Math.round(((rgbOrArgb >> 16) & 0xFF) * factor)));
        int g = Math.max(0, Math.min(255, Math.round(((rgbOrArgb >> 8) & 0xFF) * factor)));
        int b = Math.max(0, Math.min(255, Math.round((rgbOrArgb & 0xFF) * factor)));
        return (rgbOrArgb & 0xFF000000) | (r << 16) | (g << 8) | b;
    }

    public static int resolveAccentColor(boolean dark)
    {
        int custom = Config.getUiColorAccent();
        if (custom != 0) return withAlpha(custom, 0xFF);
        PaletteSpec p = getActivePalette();
        return dark ? p.accentDark : p.accentLight;
    }

    public static int resolveComponentRgb(int customArgb, int fallbackRgb)
    {
        return customArgb != 0 ? (customArgb & 0x00FFFFFF) : (fallbackRgb & 0x00FFFFFF);
    }

    public static int resolveDockRgb(boolean dark)
    {
        PaletteSpec p = getActivePalette();
        return resolveComponentRgb(Config.getUiColorDock(), dark ? p.surfaceDarkRgb : p.surfaceLightRgb);
    }

    public static int resolveTopBarRgb(boolean dark)
    {
        PaletteSpec p = getActivePalette();
        return resolveComponentRgb(Config.getUiColorTopBar(), dark ? p.topBarDarkRgb : p.topBarLightRgb);
    }

    public static int resolveChatBarRgb(boolean dark)
    {
        PaletteSpec p = getActivePalette();
        return resolveComponentRgb(Config.getUiColorChatBar(), dark ? p.surfaceDarkRgb : p.surfaceLightRgb);
    }

    public static int resolveSheetRgb(boolean dark)
    {
        PaletteSpec p = getActivePalette();
        return resolveComponentRgb(Config.getUiColorSheet(), dark ? p.surfaceDarkRgb : p.surfaceLightRgb);
    }

    public static int resolveCardRgb(boolean dark)
    {
        PaletteSpec p = getActivePalette();
        return resolveComponentRgb(Config.getUiColorCard(), dark ? p.cardDarkRgb : p.cardLightRgb);
    }

    public static int resolveCausticRimRgb()
    {
        int customAccent = Config.getUiColorAccent();
        if (customAccent != 0)
            return shiftLuminance(customAccent, 1.25f) & 0x00FFFFFF;
        return getActivePalette().causticRimRgb;
    }

    // ==================== Context Helpers & Adaptive Palette ====================

    public static float dp(Context ctx, float val)
    {
        return val * ctx.getResources().getDisplayMetrics().density;
    }

    public static int dpInt(Context ctx, float val)
    {
        return Math.round(dp(ctx, val));
    }

    private static final ThreadLocal<TypedValue> TMP_TYPED_VALUE = ThreadLocal.withInitial(TypedValue::new);
    private static volatile int cachedPrimaryBgAttrId = 0;
    private static volatile int cachedDarkCtxHash = 0;
    private static volatile int cachedDarkUiMode = -1;
    private static volatile long cachedDarkTimestampMs = 0L;
    private static volatile boolean cachedDarkValue = false;

    /**
     * Perceptual luminance check (Rec. 601). Pure Java for deterministic unit tests.
     */
    public static boolean isDarkColor(int argb)
    {
        int r = (argb >> 16) & 0xFF;
        int g = (argb >> 8) & 0xFF;
        int b = argb & 0xFF;
        return ((r * 299 + g * 587 + b * 114) / 1000) < 128;
    }

    private static int resolveColorAttr(Context ctx, Resources.Theme theme, int attrId)
    {
        if (ctx == null || theme == null || attrId == 0) return 0;
        try
        {
            TypedValue tv = TMP_TYPED_VALUE.get();
            if (tv == null || !theme.resolveAttribute(attrId, tv, true)) return 0;
            if (tv.type >= TypedValue.TYPE_FIRST_COLOR_INT && tv.type <= TypedValue.TYPE_LAST_COLOR_INT)
            {
                return Color.alpha(tv.data) >= 128 ? tv.data : 0;
            }
            if (tv.resourceId != 0)
            {
                int col = ctx.getResources().getColor(tv.resourceId, theme);
                return Color.alpha(col) >= 128 ? col : 0;
            }
        }
        catch (Throwable ignored) {}
        return 0;
    }

    /**
     * Detects Zalo's REAL in-app Light/Dark theme first (attr/PrimaryBackgroundColor resolves to
     * #FFFFFF in Zalo Light mode and #1A1A1A in Zalo Dark mode regardless of Android system theme),
     * falling back cleanly to window background and Android UI_MODE_NIGHT_MASK.
     */
    public static boolean isDarkMode(Context ctx)
    {
        if (ctx == null) return false;
        Resources res = null;
        int uiMode = 0;
        try
        {
            res = ctx.getResources();
            if (res != null && res.getConfiguration() != null)
            {
                uiMode = res.getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
            }
        }
        catch (Throwable ignored) {}

        int ctxHash = System.identityHashCode(ctx);
        long nowMs = 0L;
        try { nowMs = SystemClock.uptimeMillis(); } catch (Throwable ignored) {}
        if (nowMs > 0L && ctxHash == cachedDarkCtxHash && uiMode == cachedDarkUiMode
            && (nowMs - cachedDarkTimestampMs) < 350L)
        {
            return cachedDarkValue;
        }

        boolean result = (uiMode == Configuration.UI_MODE_NIGHT_YES);
        try
        {
            if (res != null)
            {
                int attrId = cachedPrimaryBgAttrId;
                if (attrId == 0)
                {
                    String pkg = ctx.getPackageName();
                    if (pkg != null && !pkg.isEmpty())
                    {
                        int found = res.getIdentifier("PrimaryBackgroundColor", "attr", pkg);
                        if (found != 0)
                        {
                            cachedPrimaryBgAttrId = found;
                            attrId = found;
                        }
                    }
                }

                // 1. Prefer the passed Context's Theme (exact Zalo Activity theme on views/dialogs)
                int col = resolveColorAttr(ctx, ctx.getTheme(), attrId);
                if (col != 0)
                {
                    result = isDarkColor(col);
                    return storeDarkCache(ctxHash, uiMode, nowMs, result);
                }

                // 2. If called with ApplicationContext, check Zalo's live foreground Activity theme
                Activity top = ZaloXposedSettingsMenuHook.getTopActivity();
                if (top != null && top != ctx)
                {
                    col = resolveColorAttr(top, top.getTheme(), attrId);
                    if (col != 0)
                    {
                        result = isDarkColor(col);
                        return storeDarkCache(ctxHash, uiMode, nowMs, result);
                    }
                }

                // 3. Fallback to standard Android theme background attribute
                col = resolveColorAttr(ctx, ctx.getTheme(), android.R.attr.colorBackground);
                if (col != 0)
                {
                    result = isDarkColor(col);
                    return storeDarkCache(ctxHash, uiMode, nowMs, result);
                }
                col = resolveColorAttr(ctx, ctx.getTheme(), android.R.attr.windowBackground);
                if (col != 0)
                {
                    result = isDarkColor(col);
                    return storeDarkCache(ctxHash, uiMode, nowMs, result);
                }
            }
        }
        catch (Throwable ignored) {}

        return storeDarkCache(ctxHash, uiMode, nowMs, result);
    }

    private static boolean storeDarkCache(int ctxHash, int uiMode, long nowMs, boolean value)
    {
        if (nowMs > 0L)
        {
            cachedDarkCtxHash = ctxHash;
            cachedDarkUiMode = uiMode;
            cachedDarkValue = value;
            cachedDarkTimestampMs = nowMs;
        }
        return value;
    }

    public static int textPrimary(Context ctx)
    {
        return isDarkMode(ctx) ? 0xFFF5F8FF : 0xFF0E1320;
    }

    public static int textSecondary(Context ctx)
    {
        return isDarkMode(ctx) ? 0xB8E6EEFF : 0x991A2233;
    }

    public static int textTertiary(Context ctx)
    {
        return isDarkMode(ctx) ? 0x73DCE6FA : 0x661A2233;
    }

    public static int accent(Context ctx)
    {
        return resolveAccentColor(isDarkMode(ctx));
    }

    public static int destructive(Context ctx)
    {
        return isDarkMode(ctx) ? 0xFFFF453A : 0xFFFF3B30;
    }

    public static int handleColor(Context ctx)
    {
        return isDarkMode(ctx) ? 0x55FFFFFF : 0x380F1E3A;
    }

    // ==================== Pure-GPU Fresnel Liquid Glass Drawable ====================

    public static final class LiquidGlassDrawable extends Drawable
    {
        private final float cornerRadius;
        private final float strokeWidth;
        private final int fillTop;
        private final int fillBottom;
        private final int outerRimColor;
        private final int rimTopLeft;
        private final int rimMid;
        private final int rimBottomRight;
        private final int domeGlowColor;
        private final int topSpecularColor;
        private final int ambientEdgeColor;
        private final boolean drawDomeSheen;
        private final boolean useOpticalShader;
        private final int shaderTintRgb;
        private final int shaderAccentRgb;
        private final boolean shaderDark;

        private final Paint ambientPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint domePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint specularPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint outerRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint innerRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF boundsF = new RectF();
        private final RectF ambientF = new RectF();
        private final RectF outerRimF = new RectF();
        private final RectF innerRimF = new RectF();
        private final RectF specularF = new RectF();
        private final Path clipPath = new Path();
        private boolean hasAgslShader = false;

        public LiquidGlassDrawable(
            float cornerRadius,
            float strokeWidth,
            int fillTop,
            int fillBottom,
            int outerRimColor,
            int rimTopLeft,
            int rimMid,
            int rimBottomRight,
            int domeGlowColor,
            int ambientEdgeColor,
            boolean drawDomeSheen)
        {
            this(cornerRadius, strokeWidth, fillTop, fillBottom, outerRimColor,
                rimTopLeft, rimMid, rimBottomRight, domeGlowColor,
                drawDomeSheen ? withAlpha(0xFFFFFF, Math.min(255, Color.alpha(rimTopLeft))) : Color.TRANSPARENT,
                ambientEdgeColor, drawDomeSheen, false, fillTop, rimBottomRight, false);
        }

        public LiquidGlassDrawable(
            float cornerRadius,
            float strokeWidth,
            int fillTop,
            int fillBottom,
            int outerRimColor,
            int rimTopLeft,
            int rimMid,
            int rimBottomRight,
            int domeGlowColor,
            int topSpecularColor,
            int ambientEdgeColor,
            boolean drawDomeSheen)
        {
            this(cornerRadius, strokeWidth, fillTop, fillBottom, outerRimColor,
                rimTopLeft, rimMid, rimBottomRight, domeGlowColor, topSpecularColor,
                ambientEdgeColor, drawDomeSheen, true, fillTop, rimBottomRight,
                ((Color.red(fillTop) * 299 + Color.green(fillTop) * 587 + Color.blue(fillTop) * 114) / 1000) < 128);
        }

        public LiquidGlassDrawable(
            float cornerRadius,
            float strokeWidth,
            int fillTop,
            int fillBottom,
            int outerRimColor,
            int rimTopLeft,
            int rimMid,
            int rimBottomRight,
            int domeGlowColor,
            int topSpecularColor,
            int ambientEdgeColor,
            boolean drawDomeSheen,
            boolean useOpticalShader,
            int shaderTintRgb,
            int shaderAccentRgb,
            boolean shaderDark)
        {
            this.cornerRadius = cornerRadius;
            this.strokeWidth = strokeWidth;
            this.fillTop = fillTop;
            this.fillBottom = fillBottom;
            this.outerRimColor = outerRimColor;
            this.rimTopLeft = rimTopLeft;
            this.rimMid = rimMid;
            this.rimBottomRight = rimBottomRight;
            this.domeGlowColor = domeGlowColor;
            this.topSpecularColor = topSpecularColor;
            this.ambientEdgeColor = ambientEdgeColor;
            this.drawDomeSheen = drawDomeSheen;
            this.useOpticalShader = useOpticalShader;
            this.shaderTintRgb = shaderTintRgb;
            this.shaderAccentRgb = shaderAccentRgb;
            this.shaderDark = shaderDark;

            ambientPaint.setStyle(Paint.Style.FILL);
            ambientPaint.setColor(ambientEdgeColor);

            outerRimPaint.setStyle(Paint.Style.STROKE);
            outerRimPaint.setStrokeWidth(Math.max(1f, strokeWidth * 0.7f));
            outerRimPaint.setColor(outerRimColor);

            innerRimPaint.setStyle(Paint.Style.STROKE);
            innerRimPaint.setStrokeWidth(strokeWidth);
        }

        @Override
        protected void onBoundsChange(Rect bounds)
        {
            super.onBoundsChange(bounds);
            float w = bounds.width();
            float h = bounds.height();
            if (w <= 0 || h <= 0) return;

            boundsF.set(bounds);
            ambientF.set(bounds.left, bounds.top + 3f, bounds.right, bounds.bottom + 3f);

            float oHalf = outerRimPaint.getStrokeWidth() * 0.5f;
            outerRimF.set(bounds.left + oHalf, bounds.top + oHalf, bounds.right - oHalf, bounds.bottom - oHalf);

            float iInset = outerRimPaint.getStrokeWidth() + strokeWidth * 0.45f;
            innerRimF.set(bounds.left + iInset, bounds.top + iInset, bounds.right - iInset, bounds.bottom - iInset);

            float effR = Math.min(cornerRadius, Math.min(w, h) * 0.5f);
            Shader agsl = (useOpticalShader && drawDomeSheen)
                ? LiquidGlassShader.createGlassShader(
                    bounds.left, bounds.top, w, h, effR,
                    shaderTintRgb, shaderAccentRgb,
                    Config.getGlassOpacity(), Config.getGlassLightingIntensity(), shaderDark,
                    null, 0f, 0f, 0f, 0f)
                : null;
            if (agsl != null)
            {
                hasAgslShader = true;
                fillPaint.setShader(agsl);
            }
            else
            {
                hasAgslShader = false;
                fillPaint.setShader(new LinearGradient(
                    bounds.left, bounds.top,
                    bounds.left, bounds.bottom,
                    fillTop, fillBottom,
                    Shader.TileMode.CLAMP
                ));
            }

            if (!hasAgslShader)
            {
                // Neutral hairline Fresnel rim (zero painted rainbow stripes)
                innerRimPaint.setShader(new LinearGradient(
                    bounds.left, bounds.top,
                    bounds.right, bounds.bottom,
                    new int[]{rimTopLeft, rimMid, rimBottomRight},
                    new float[]{0f, 0.48f, 1f},
                    Shader.TileMode.CLAMP
                ));

                if (drawDomeSheen && Color.alpha(domeGlowColor) > 0)
                {
                    float cx = bounds.left + w * 0.38f;
                    float cy = bounds.top - h * 0.22f;
                    float rad = Math.max(w * 0.78f, h * 0.98f);
                    int midGlow = withAlpha(domeGlowColor, Color.alpha(domeGlowColor) / 3);
                    domePaint.setShader(new RadialGradient(
                        cx, cy, Math.max(1f, rad),
                        new int[]{domeGlowColor, midGlow, Color.TRANSPARENT},
                        new float[]{0f, 0.48f, 1f},
                        Shader.TileMode.CLAMP
                    ));
                }

                if (drawDomeSheen && Color.alpha(topSpecularColor) > 0)
                {
                    float specH = Math.max(2f, Math.min(h * 0.22f, strokeWidth * 2.4f));
                    specularF.set(bounds.left + w * 0.08f, bounds.top + iInset * 0.6f,
                        bounds.right - w * 0.08f, bounds.top + iInset * 0.6f + specH);
                    specularPaint.setShader(new LinearGradient(
                        specularF.left, specularF.top, specularF.right, specularF.top,
                        new int[]{Color.TRANSPARENT, topSpecularColor, Color.TRANSPARENT},
                        new float[]{0f, 0.5f, 1f},
                        Shader.TileMode.CLAMP
                    ));
                }
            }

            clipPath.reset();
            clipPath.addRoundRect(boundsF, effR, effR, Path.Direction.CW);
        }

        @Override
        public void draw(Canvas canvas)
        {
            if (boundsF.isEmpty()) return;
            float effR = Math.min(cornerRadius, Math.min(boundsF.width(), boundsF.height()) * 0.5f);

            if (Color.alpha(ambientEdgeColor) > 0)
            {
                canvas.drawRoundRect(ambientF, effR, effR, ambientPaint);
            }

            canvas.drawRoundRect(boundsF, effR, effR, fillPaint);

            if (drawDomeSheen && !hasAgslShader && (Color.alpha(domeGlowColor) > 0 || Color.alpha(topSpecularColor) > 0))
            {
                int save = canvas.save();
                canvas.clipPath(clipPath);
                if (Color.alpha(domeGlowColor) > 0)
                    canvas.drawRect(boundsF, domePaint);
                if (Color.alpha(topSpecularColor) > 0 && !specularF.isEmpty())
                    canvas.drawRoundRect(specularF, specularF.height() * 0.5f, specularF.height() * 0.5f, specularPaint);
                canvas.restoreToCount(save);
            }

            if (!hasAgslShader && Color.alpha(outerRimColor) > 0)
            {
                float oR = Math.max(0f, effR - outerRimPaint.getStrokeWidth() * 0.5f);
                canvas.drawRoundRect(outerRimF, oR, oR, outerRimPaint);
            }

            if (!hasAgslShader && (Color.alpha(rimTopLeft) > 0 || Color.alpha(rimBottomRight) > 0))
            {
                float iR = Math.max(0f, effR - strokeWidth);
                canvas.drawRoundRect(innerRimF, iR, iR, innerRimPaint);
            }
        }

        @Override
        public void setAlpha(int alpha)
        {
            fillPaint.setAlpha(alpha);
            domePaint.setAlpha(alpha);
            specularPaint.setAlpha(alpha);
            outerRimPaint.setAlpha(alpha);
            innerRimPaint.setAlpha(alpha);
            invalidateSelf();
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter)
        {
            fillPaint.setColorFilter(colorFilter);
            invalidateSelf();
        }

        @Override
        public int getOpacity()
        {
            return PixelFormat.TRANSLUCENT;
        }
    }

    // ==================== Zero-Allocation 120Hz Morphing Liquid Glass Bottom Dock ====================

    public static final class LiquidDockDrawable extends Drawable
    {
        private final Context ctx;
        private final View hostView;
        private final List<View> tabViews = new ArrayList<>();
        private final List<View> visibleBuf = new ArrayList<>(6);

        private float currentPos = 0f;
        private float targetPos = 0f;
        private float posVelocity = 0f;
        private float inflate = 0f;
        private float inflateTarget = 0f;
        private float inflateVel = 0f;
        private float stretchAmount = 0f;
        private float velocityStretch = 0f;
        private float specularShift = 0f;
        private boolean scrubbing = false;
        private float scrubX = -1f;
        private long scrubLockUntilMs = 0L;
        private boolean springRunning = false;
        private long lastFrameNs = 0L;

        private final android.view.Choreographer.FrameCallback springTick = this::onSpringFrame;

        private final RectF dockShadowRect = new RectF();
        private final RectF dockShadowCloseRect = new RectF();
        private final RectF dockRect = new RectF();
        private final RectF dockRimRect = new RectF();
        private final RectF dockSpecRect = new RectF();
        private final RectF pillShadowRect = new RectF();
        private final RectF pillRect = new RectF();
        private final RectF pillRimRect = new RectF();
        private final Path dockClip = new Path();
        private final Path pillClip = new Path();
        private final Matrix pillMatrix = new Matrix();

        private final Paint dockShadow = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dockShadowClose = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dockFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dockDome = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dockSpec = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dockOuterRim = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dockInnerRim = new Paint(Paint.ANTI_ALIAS_FLAG);

        private final Paint pillShadow = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pillFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pillSheen = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pillRim = new Paint(Paint.ANTI_ALIAS_FLAG);

        private Shader pillFillShader;
        private Shader pillSheenShader;
        private Shader pillRimShader;

        // Live GPU blurred backdrop behind floating dock (API 31+ RenderNode, zero full-screen copy)
        private WeakReference<View> backdropSourceRef = null;
        private RenderNode backdropNode = null;
        private boolean liveBlurActive = false;
        private boolean liveLensShaderActive = false;
        private boolean backdropDirty = true;
        private boolean capturingBackdrop = false;
        private long lastBackdropMarkMs = 0L;

        private float lastW = -1f, lastH = -1f;
        private boolean lastDark = false;
        private int lastRevision = -1;
        private boolean dockUsesAgsl = false;
        private final int[] hostLocBuf = new int[2];
        private final int[] srcLocBuf = new int[2];
        private final float marginH;
        private final float padVBase;
        private final float stretchMax;
        private final float pillPadV;
        private final float innerEdgePad;

        public LiquidDockDrawable(Context ctx, View hostView)
        {
            this.ctx = ctx;
            this.hostView = hostView;
            this.marginH = dp(ctx, 8f);
            this.padVBase = dp(ctx, 2.5f);
            this.stretchMax = dp(ctx, 20f);
            this.pillPadV = dp(ctx, 4f);
            this.innerEdgePad = dp(ctx, 3.5f);

            dockOuterRim.setStyle(Paint.Style.STROKE);
            dockOuterRim.setStrokeWidth(dp(ctx, 0.85f));
            dockInnerRim.setStyle(Paint.Style.STROKE);
            dockInnerRim.setStrokeWidth(dp(ctx, 1.25f));
            pillRim.setStyle(Paint.Style.STROKE);
            pillRim.setStrokeWidth(dp(ctx, 1.1f));
        }

        public void setBackdropSource(View source)
        {
            this.backdropSourceRef = source != null ? new WeakReference<>(source) : null;
            this.backdropDirty = false;
        }

        public void markBackdropDirty()
        {
            // No-op: live ViewPager.draw(RecordingCanvas) capture inside draw() is disabled
            // to prevent HWUI RenderThread deadlocks and main-screen freezes on Android 12-16.
        }

        public void setTabViews(List<View> tabs)
        {
            tabViews.clear();
            if (tabs != null) tabViews.addAll(tabs);
            invalidateSelf();
        }

        public void setPageScroll(int position, float offset)
        {
            this.backdropDirty = true;
            if (scrubbing || android.os.SystemClock.uptimeMillis() < scrubLockUntilMs)
            {
                invalidateSelf();
                return;
            }
            float nextPos = position + offset;
            float delta = nextPos - this.currentPos;
            this.currentPos = nextPos;
            this.targetPos = nextPos;
            this.posVelocity = delta * 36f;
            this.stretchAmount = (float) Math.sin(Math.max(0f, Math.min(1f, offset)) * Math.PI);
            this.specularShift = clamp(-delta * 120f, -1f, 1f);
            updateTabLifts();
            invalidateSelf();
        }

        public void snapToPage(int position)
        {
            this.backdropDirty = true;
            if (scrubbing) return;
            this.targetPos = position;
            this.inflateTarget = 0f;
            ensureSpringLoop();
        }

        private long lastScrubUptimeMs = 0L;

        public int onTouchBegin(float touchX)
        {
            this.scrubbing = true;
            this.lastScrubUptimeMs = android.os.SystemClock.uptimeMillis();
            this.scrubX = touchX;
            this.inflateTarget = 1f;
            this.targetPos = mapXToTabPos(touchX);
            ensureSpringLoop();
            return clampTabIndex(Math.round(this.targetPos));
        }

        public int onTouchMove(float touchX)
        {
            this.scrubbing = true;
            this.lastScrubUptimeMs = android.os.SystemClock.uptimeMillis();
            this.scrubX = touchX;
            this.inflateTarget = 1f;
            this.targetPos = mapXToTabPos(touchX);
            ensureSpringLoop();
            return clampTabIndex(Math.round(this.targetPos));
        }

        public int onTouchRelease(float touchX)
        {
            this.scrubbing = false;
            this.scrubLockUntilMs = android.os.SystemClock.uptimeMillis() + 520L;
            float mapped = mapXToTabPos(touchX);
            int snapped = clampTabIndex(Math.round(mapped));
            this.targetPos = snapped;
            this.inflateTarget = 0f;
            ensureSpringLoop();
            return snapped;
        }

        public void onTouchCancel(int activePage)
        {
            this.scrubbing = false;
            this.scrubLockUntilMs = android.os.SystemClock.uptimeMillis() + 260L;
            this.targetPos = clampTabIndex(activePage);
            this.inflateTarget = 0f;
            ensureSpringLoop();
        }

        private int clampTabIndex(int idx)
        {
            int maxIdx = Math.max(0, Math.max(visibleBuf.size(), tabViews.size()) - 1);
            return Math.max(0, Math.min(idx, maxIdx));
        }

        private float mapXToTabPos(float x)
        {
            visibleBuf.clear();
            for (int i = 0; i < tabViews.size(); i++)
            {
                View tv = tabViews.get(i);
                if (tv != null && tv.getVisibility() == View.VISIBLE && tv.getWidth() > 0)
                    visibleBuf.add(tv);
            }
            int n = visibleBuf.size();
            if (n >= 2)
            {
                float cFirst = getChildCenterXInHost(visibleBuf.get(0));
                if (x <= cFirst) return 0f;
                float cLast = getChildCenterXInHost(visibleBuf.get(n - 1));
                if (x >= cLast) return n - 1;
                for (int i = 0; i < n - 1; i++)
                {
                    float c0 = getChildCenterXInHost(visibleBuf.get(i));
                    float c1 = getChildCenterXInHost(visibleBuf.get(i + 1));
                    if (x >= c0 && x <= c1)
                    {
                        float span = Math.max(1f, c1 - c0);
                        return i + (x - c0) / span;
                    }
                }
            }
            int count = Math.max(tabViews.size(), 5);
            if (count >= 2 && dockRect.width() > 1f)
            {
                float slotW = dockRect.width() / count;
                return clamp((x - dockRect.left) / slotW - 0.5f, 0f, count - 1);
            }
            return targetPos;
        }

        private void ensureSpringLoop()
        {
            if (springRunning) return;
            springRunning = true;
            lastFrameNs = 0L;
            try
            {
                android.view.Choreographer.getInstance().postFrameCallback(springTick);
            }
            catch (Throwable ignored)
            {
                springRunning = false;
                currentPos = targetPos;
                inflate = inflateTarget;
                invalidateSelf();
            }
        }

        private void onSpringFrame(long frameTimeNanos)
        {
            if (hostView != null && !hostView.isAttachedToWindow())
            {
                scrubbing = false;
                springRunning = false;
                return;
            }
            if (scrubbing && (android.os.SystemClock.uptimeMillis() - lastScrubUptimeMs) > 2500L)
            {
                scrubbing = false;
                inflateTarget = 0f;
            }
            float dt = (lastFrameNs == 0L) ? 0.0083f : clamp((frameTimeNanos - lastFrameNs) / 1_000_000_000f, 0.002f, 0.033f);
            lastFrameNs = frameTimeNanos;

            // iOS 26 Liquid Glass damped harmonic oscillator for droplet glide + elastic overshoot
            float kPos = scrubbing ? 480f : 310f;
            float cPos = scrubbing ? 26f : 19.5f;
            float forcePos = -kPos * (currentPos - targetPos) - cPos * posVelocity;
            posVelocity += forcePos * dt;
            currentPos += posVelocity * dt;

            // Liquid droplet inflation spring on touch/release
            float kInf = 400f;
            float cInf = 21f;
            float forceInf = -kInf * (inflate - inflateTarget) - cInf * inflateVel;
            inflateVel += forceInf * dt;
            inflate += inflateVel * dt;

            // Gelatinous velocity-driven squash-and-stretch + dynamic specular shift
            float absV = Math.abs(posVelocity);
            velocityStretch = clamp(absV * 0.14f, 0f, 1.35f);
            stretchAmount *= 0.85f;
            specularShift = clamp(-posVelocity * 0.18f, -1f, 1f);

            updateTabLifts();
            invalidateSelf();

            boolean posSettled = Math.abs(currentPos - targetPos) < 0.0015f && Math.abs(posVelocity) < 0.008f;
            boolean infSettled = Math.abs(inflate - inflateTarget) < 0.002f && Math.abs(inflateVel) < 0.01f;
            if (!scrubbing && posSettled && infSettled)
            {
                currentPos = targetPos;
                posVelocity = 0f;
                inflate = inflateTarget;
                inflateVel = 0f;
                velocityStretch = 0f;
                stretchAmount = 0f;
                specularShift = 0f;
                springRunning = false;
                updateTabLifts();
                invalidateSelf();
            }
            else
            {
                android.view.Choreographer.getInstance().postFrameCallback(springTick);
            }
        }

        private void updateTabLifts()
        {
            if (!Config.getEnableFluidAnimations()) return;
            float infPos = Math.max(0f, inflate);
            float liftPx = dp(ctx, 2.2f);
            for (int i = 0; i < tabViews.size(); i++)
            {
                View tv = tabViews.get(i);
                if (tv == null || tv.getVisibility() != View.VISIBLE) continue;
                float dist = Math.abs(currentPos - i);
                float proximity = Math.max(0f, 1f - dist);
                // Smooth iOS 26 lens magnification + subtle float while droplet is inflated
                float liftScale = 1f + proximity * (0.05f + 0.09f * infPos);
                tv.setScaleX(liftScale);
                tv.setScaleY(liftScale);
                tv.setTranslationY(-liftPx * proximity * infPos);
            }
        }

        private void rebuildShaders(boolean dark)
        {
            float w = dockRect.width();
            float h = dockRect.height();
            if (w <= 0 || h <= 0) return;

            float opacity = Config.getGlassOpacity();
            float opCurve = opacity * opacity;
            float light = Config.getGlassLightingIntensity();
            int baseRgb = resolveDockRgb(dark);
            int accentCol = resolveAccentColor(dark);

            // Airy translucent wash for non-AGSL & blur-overlay paths so content glows cleanly through
            int fillTopA = computeSurfaceAlpha(opCurve, dark ? 34 : 52, dark ? 242 : 246);
            int fillBotA = computeSurfaceAlpha(opCurve, dark ? 44 : 40, dark ? 248 : 240);
            int fillTop = withAlpha(shiftLuminance(baseRgb, dark ? 1.08f : 1.02f), fillTopA);
            int fillBot = withAlpha(shiftLuminance(baseRgb, dark ? 0.88f : 0.96f), fillBotA);

            int rimTopA = computeLightAlpha(dark ? 0xA8 : 0xF2, light, opacity);
            int rimMidA = computeLightAlpha(dark ? 0x26 : 0x56, light, opacity);
            int rimBotA = computeLightAlpha(dark ? 0x5C : 0x90, light, opacity);
            int domeA = computeLightAlpha(dark ? 0x34 : 0x8E, light, opacity);
            int specA = computeLightAlpha(dark ? 0x72 : 0xCE, light, opacity);

            float pillH = Math.max(dp(ctx, 24f), h - pillPadV * 2f);
            float approxPillW = w / 5f;
            float dockR = h * 0.5f;

            // Two-layer soft iOS floating capsule shadow (ambient lift + close contact rim)
            dockShadow.setColor(withAlpha(dark ? 0x000000 : 0x0F1C36, dark ? 0x42 : 0x18));
            dockShadowClose.setColor(withAlpha(dark ? 0x000000 : 0x0F1C36, dark ? 0x2A : 0x10));

            // Keep live ViewPager RenderNode backdrop disabled: recording src.draw(RecordingCanvas)
            // from a sibling View's draw() with chained RuntimeShader+Blur deadlocks HWUI RenderThread
            // on Android 12-16 and freezes the main screen. Use pure-GPU AGSL / Fresnel glass instead.
            liveBlurActive = false;
            liveLensShaderActive = false;

            {
                Bitmap bgBmp = io.github.electroheavenvn.zaloxposed.hooks.ui.CustomBackgroundHook.getActiveWallpaperBitmap();
                float scrW = ctx.getResources().getDisplayMetrics().widthPixels;
                float scrH = ctx.getResources().getDisplayMetrics().heightPixels;
                float offX = dockRect.left;
                float offY = scrH - h - dp(ctx, 8f);
                if (hostView != null && hostView.isAttachedToWindow())
                {
                    hostView.getLocationInWindow(hostLocBuf);
                    offX = hostLocBuf[0] + dockRect.left;
                    offY = hostLocBuf[1] + dockRect.top;
                }
                Shader dockAgsl = LiquidGlassShader.createGlassShader(
                    dockRect.left, dockRect.top, w, h, dockR,
                    baseRgb, accentCol, opacity, light, dark,
                    bgBmp, offX, offY, scrW, scrH);
                if (dockAgsl != null)
                {
                    dockUsesAgsl = true;
                    dockFill.setShader(dockAgsl);
                }
                else
                {
                    dockUsesAgsl = false;
                    dockFill.setShader(new LinearGradient(
                        dockRect.left, dockRect.top, dockRect.left, dockRect.bottom,
                        fillTop, fillBot, Shader.TileMode.CLAMP));
                }
            }

            dockOuterRim.setColor(withAlpha(dark ? 0xFFFFFF : 0x0F172A,
                computeLightAlpha(dark ? 0x30 : 0x22, Math.max(0.4f, light), opacity)));
            dockInnerRim.setShader(new LinearGradient(
                dockRect.left, dockRect.top, dockRect.right, dockRect.bottom,
                new int[]{withAlpha(0xFFFFFF, rimTopA), withAlpha(0xFFFFFF, rimMidA), withAlpha(0xFFFFFF, Math.round(rimBotA * 0.72f))},
                new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP));
            dockDome.setShader(new RadialGradient(
                dockRect.centerX(), dockRect.top - h * 0.38f, Math.max(w * 0.65f, h * 1.45f),
                new int[]{withAlpha(0xFFFFFF, domeA), Color.TRANSPARENT}, null, Shader.TileMode.CLAMP));

            dockSpecRect.set(dockRect.left + w * 0.09f, dockRect.top + dp(ctx, 1.2f),
                dockRect.right - w * 0.09f, dockRect.top + dp(ctx, 3.2f));
            dockSpec.setShader(new LinearGradient(
                dockSpecRect.left, dockSpecRect.top, dockSpecRect.right, dockSpecRect.top,
                new int[]{Color.TRANSPARENT, withAlpha(0xFFFFFF, specA), Color.TRANSPARENT},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));

            // Active Liquid Glass Droplet: adapts cleanly to Light (frosted luminous white + soft depth shadow)
            // and Dark (illuminated crystal glass on smoked obsidian)
            pillShadow.setColor(dark ? Color.TRANSPARENT : withAlpha(0x0F172A, 0x16));
            int pTop = dark
                ? withAlpha(0xFFFFFF, computeSurfaceAlpha(opacity, 0x2A, 0x46))
                : withAlpha(0xFFFFFF, computeSurfaceAlpha(opacity, 0x84, 0xEE));
            int pBot = dark
                ? withAlpha(0xFFFFFF, computeSurfaceAlpha(opacity, 0x10, 0x22))
                : withAlpha(0xF1F5F9, computeSurfaceAlpha(opacity, 0x48, 0xA8));

            pillFillShader = new LinearGradient(0f, 0f, 0f, pillH, pTop, pBot, Shader.TileMode.CLAMP);
            pillSheenShader = new LinearGradient(0f, 0f, 0f, pillH * 0.55f,
                withAlpha(0xFFFFFF, computeLightAlpha(dark ? 0x4C : 0xDA, light, opacity)),
                Color.TRANSPARENT, Shader.TileMode.CLAMP);
            pillRimShader = new LinearGradient(0f, 0f, approxPillW, pillH,
                new int[]{
                    withAlpha(0xFFFFFF, computeLightAlpha(dark ? 0xA6 : 0xF8, light, opacity)),
                    withAlpha(0xFFFFFF, computeLightAlpha(dark ? 0x28 : 0x6C, light, opacity)),
                    withAlpha(0xFFFFFF, computeLightAlpha(dark ? 0x68 : 0xB2, light, opacity))
                }, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP);

            pillFill.setShader(pillFillShader);
            pillSheen.setShader(pillSheenShader);
            pillRim.setShader(pillRimShader);
        }

        private boolean recordBackdropIfNeeded(boolean dark)
        {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !liveBlurActive || backdropNode == null)
                return false;
            if (!backdropDirty && backdropNode.hasDisplayList())
                return true;
            if (capturingBackdrop || hostView == null || !hostView.isAttachedToWindow())
                return backdropNode.hasDisplayList();

            View src = backdropSourceRef != null ? backdropSourceRef.get() : null;
            if (src == null || src.getWidth() <= 0 || src.getHeight() <= 0 || !src.isAttachedToWindow())
                return false;

            int wInt = Math.round(dockRect.width());
            int hInt = Math.round(dockRect.height());
            if (wInt <= 1 || hInt <= 1) return false;

            capturingBackdrop = true;
            boolean recorded = false;
            try
            {
                hostView.getLocationInWindow(hostLocBuf);
                src.getLocationInWindow(srcLocBuf);
                float dx = (hostLocBuf[0] - srcLocBuf[0]) + dockRect.left;
                float dy = (hostLocBuf[1] - srcLocBuf[1]) + dockRect.top;

                backdropNode.setPosition(0, 0, wInt, hInt);
                RecordingCanvas rc = backdropNode.beginRecording(wInt, hInt);
                try
                {
                    // Paint adaptive base color first so transparent regions of pager never show black void
                    rc.drawColor(dark ? 0xFF14161B : 0xFFF4F6FA);
                    int saveSrc = rc.save();
                    rc.translate(-dx, -dy);
                    rc.clipRect(dx, dy, dx + wInt, dy + hInt);
                    src.draw(rc);
                    rc.restoreToCount(saveSrc);

                    // Composite optional custom wallpaper overlay behind dock so its light glows through too
                    View bgOverlay = io.github.electroheavenvn.zaloxposed.hooks.ui.CustomBackgroundHook.sBgView.get();
                    if (bgOverlay != null && bgOverlay.getVisibility() == View.VISIBLE && bgOverlay.isAttachedToWindow())
                    {
                        bgOverlay.getLocationInWindow(srcLocBuf);
                        float bdx = (hostLocBuf[0] - srcLocBuf[0]) + dockRect.left;
                        float bdy = (hostLocBuf[1] - srcLocBuf[1]) + dockRect.top;
                        int saveBg = rc.save();
                        rc.translate(-bdx, -bdy);
                        rc.clipRect(bdx, bdy, bdx + wInt, bdy + hInt);
                        bgOverlay.draw(rc);
                        rc.restoreToCount(saveBg);
                    }
                    recorded = true;
                }
                finally
                {
                    backdropNode.endRecording();
                }
                backdropDirty = false;
            }
            catch (Throwable ignored)
            {
                recorded = false;
            }
            finally
            {
                capturingBackdrop = false;
            }
            return recorded && backdropNode.hasDisplayList();
        }

        @Override
        public void draw(Canvas canvas)
        {
            Rect b = getBounds();
            if (b.isEmpty()) return;

            boolean dark = isDarkMode(ctx);
            int rev = getStyleRevision();
            int padTop = hostView != null ? hostView.getPaddingTop() : 0;
            int padBot = hostView != null ? hostView.getPaddingBottom() : 0;

            float top = b.top + padTop + padVBase;
            float bottom = b.bottom - padBot - padVBase;
            if (bottom - top < dp(ctx, 42f))
            {
                top = b.top + padVBase;
                bottom = b.bottom - padVBase;
            }

            dockRect.set(b.left + marginH, top, b.right - marginH, bottom);
            float dockR = dockRect.height() * 0.5f;

            if (dockRect.width() != lastW || dockRect.height() != lastH || dark != lastDark || rev != lastRevision)
            {
                lastW = dockRect.width();
                lastH = dockRect.height();
                lastDark = dark;
                lastRevision = rev;
                rebuildShaders(dark);
                dockClip.reset();
                dockClip.addRoundRect(dockRect, dockR, dockR, Path.Direction.CW);
            }

            // 1. Soft 2-layer iPhone floating drop shadow beneath the glass pill
            float liftY = dp(ctx, 3.2f);
            float spreadX = dp(ctx, 1.2f);
            dockShadowRect.set(dockRect.left - spreadX, dockRect.top + liftY, dockRect.right + spreadX, dockRect.bottom + liftY + dp(ctx, 1.2f));
            canvas.drawRoundRect(dockShadowRect, dockR, dockR, dockShadow);
            dockShadowCloseRect.set(dockRect.left, dockRect.top + dp(ctx, 1.2f), dockRect.right, dockRect.bottom + dp(ctx, 1.4f));
            canvas.drawRoundRect(dockShadowCloseRect, dockR, dockR, dockShadowClose);

            // 2. Live GPU blurred + backlight-transmitting glass OR translucent fallback
            boolean drewLiveBackdrop = false;
            if (liveBlurActive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                && canvas.isHardwareAccelerated() && recordBackdropIfNeeded(dark))
            {
                int saveBg = canvas.save();
                canvas.clipPath(dockClip);
                canvas.translate(dockRect.left, dockRect.top);
                canvas.drawRenderNode(backdropNode);
                canvas.restoreToCount(saveBg);
                drewLiveBackdrop = true;
            }

            if (!drewLiveBackdrop || !liveLensShaderActive)
            {
                canvas.drawRoundRect(dockRect, dockR, dockR, dockFill);
            }

            int saveDock = canvas.save();
            canvas.clipPath(dockClip);
            if ((!drewLiveBackdrop && !dockUsesAgsl) || (drewLiveBackdrop && !liveLensShaderActive))
            {
                canvas.drawRect(dockRect, dockDome);
                if (!dockSpecRect.isEmpty())
                    canvas.drawRoundRect(dockSpecRect, dockSpecRect.height() * 0.5f, dockSpecRect.height() * 0.5f, dockSpec);
            }

            drawActiveTabLens(canvas);
            canvas.restoreToCount(saveDock);

            // 3. Crisp neutral outer hairline & (when not drawn by AGSL) inner Fresnel glass rim
            float oInset = dockOuterRim.getStrokeWidth() * 0.5f;
            dockRimRect.set(dockRect.left + oInset, dockRect.top + oInset, dockRect.right - oInset, dockRect.bottom - oInset);
            canvas.drawRoundRect(dockRimRect, Math.max(0f, dockR - oInset), Math.max(0f, dockR - oInset), dockOuterRim);

            if (!liveLensShaderActive && !dockUsesAgsl)
            {
                float iInset = dp(ctx, 1.25f);
                dockRimRect.set(dockRect.left + iInset, dockRect.top + iInset, dockRect.right - iInset, dockRect.bottom - iInset);
                canvas.drawRoundRect(dockRimRect, Math.max(0f, dockR - iInset), Math.max(0f, dockR - iInset), dockInnerRim);
            }
        }

        private void drawActiveTabLens(Canvas canvas)
        {
            visibleBuf.clear();
            for (int i = 0; i < tabViews.size(); i++)
            {
                View tv = tabViews.get(i);
                if (tv != null && tv.getVisibility() == View.VISIBLE && tv.getWidth() > 0)
                    visibleBuf.add(tv);
            }

            int count = visibleBuf.size();
            float centerX;
            float basePillW;

            if (count >= 2)
            {
                int idx0 = Math.max(0, Math.min((int) Math.floor(currentPos), count - 1));
                int idx1 = Math.max(0, Math.min(idx0 + 1, count - 1));
                float frac = Math.max(0f, Math.min(1f, currentPos - idx0));

                float c0 = getChildCenterXInHost(visibleBuf.get(idx0));
                float c1 = getChildCenterXInHost(visibleBuf.get(idx1));
                centerX = c0 + (c1 - c0) * frac;

                float w0 = visibleBuf.get(idx0).getWidth();
                float w1 = visibleBuf.get(idx1).getWidth();
                basePillW = (w0 + (w1 - w0) * frac) * 0.80f;
            }
            else
            {
                int fallbackCount = 5;
                float slotW = dockRect.width() / fallbackCount;
                float clamped = Math.max(0f, Math.min(currentPos, fallbackCount - 1));
                centerX = dockRect.left + slotW * (clamped + 0.5f);
                basePillW = slotW * 0.80f;
            }

            float totalStretch = Math.min(1.5f, stretchAmount + velocityStretch);
            float inf = Math.max(-0.15f, inflate);
            float stretchedW = basePillW * (1f + inf * 0.13f) + totalStretch * stretchMax;
            float pLeft = Math.max(dockRect.left + innerEdgePad, centerX - stretchedW * 0.5f);
            float pRight = Math.min(dockRect.right - innerEdgePad, centerX + stretchedW * 0.5f);

            // Real liquid conservation of volume: stretches horizontally -> slightly pinches vertically;
            // inflates smoothly when touched down like iOS 26 magnifying lens droplet!
            float vSquish = totalStretch * dp(ctx, 2.4f) - inf * dp(ctx, 3.2f);
            float pTop = Math.max(dockRect.top + dp(ctx, 1.5f), dockRect.top + pillPadV + vSquish);
            float pBot = Math.min(dockRect.bottom - dp(ctx, 1.5f), dockRect.bottom - pillPadV - vSquish);
            if (pRight - pLeft < dp(ctx, 20f) || pBot - pTop < dp(ctx, 18f)) return;

            pillRect.set(pLeft, pTop, pRight, pBot);
            float pillR = pillRect.height() * 0.5f;

            // Dynamic specular light glides across the liquid droplet with velocity (0 allocations!)
            pillMatrix.setTranslate(pLeft + specularShift * dp(ctx, 14f), pTop);
            if (pillFillShader != null) pillFillShader.setLocalMatrix(pillMatrix);
            if (pillSheenShader != null) pillSheenShader.setLocalMatrix(pillMatrix);
            if (pillRimShader != null) pillRimShader.setLocalMatrix(pillMatrix);

            if (Color.alpha(pillShadow.getColor()) > 0)
            {
                float sOff = dp(ctx, 1.3f);
                pillShadowRect.set(pLeft, pTop + sOff, pRight, pBot + sOff);
                canvas.drawRoundRect(pillShadowRect, pillR, pillR, pillShadow);
            }
            canvas.drawRoundRect(pillRect, pillR, pillR, pillFill);

            pillClip.reset();
            pillClip.addRoundRect(pillRect, pillR, pillR, Path.Direction.CW);
            int savePill = canvas.save();
            canvas.clipPath(pillClip);
            canvas.drawRect(pillRect, pillSheen);
            canvas.restoreToCount(savePill);

            float rOff = pillRim.getStrokeWidth() * 0.5f;
            pillRimRect.set(pLeft + rOff, pTop + rOff, pRight - rOff, pBot - rOff);
            canvas.drawRoundRect(pillRimRect, Math.max(0f, pillR - rOff), Math.max(0f, pillR - rOff), pillRim);
        }

        private float getChildCenterXInHost(View child)
        {
            float x = child.getLeft() + child.getWidth() * 0.5f;
            View current = child;
            while (current != null && current.getParent() instanceof View parent && parent != hostView)
            {
                x += parent.getLeft();
                current = parent;
            }
            return x;
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter colorFilter) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    // ==================== Surface Factories (Continuous Opacity + Lighting + Custom Colors) ====================

    public static Drawable createSheetSurface(Context ctx, float cornerDp)
    {
        boolean dark = isDarkMode(ctx);
        float opacity = Config.getGlassOpacity();
        float light = Config.getGlassLightingIntensity();
        int baseRgb = resolveSheetRgb(dark);
        int causticRgb = resolveCausticRimRgb();
        float r = dp(ctx, cornerDp);
        float stroke = dp(ctx, 1.3f);

        int topA = computeSurfaceAlpha(opacity, dark ? 28 : 34, 255);
        int botA = computeSurfaceAlpha(opacity, dark ? 38 : 26, 255);
        int fillTop = withAlpha(shiftLuminance(baseRgb, dark ? 1.07f : 1.02f), topA);
        int fillBot = withAlpha(shiftLuminance(baseRgb, dark ? 0.90f : 0.95f), botA);

        int outerRim = withAlpha(dark ? 0xFFFFFF : 0x183258,
            computeLightAlpha(dark ? 0x2A : 0x28, Math.max(0.3f, light), opacity));
        int rimTL = withAlpha(0xFFFFFF, computeLightAlpha(dark ? 0x8C : 0xEE, light, opacity));
        int rimMid = withAlpha(0xFFFFFF, computeLightAlpha(dark ? 0x22 : 0x5E, light, opacity));
        int rimBR = withAlpha(causticRgb, computeLightAlpha(dark ? 0x56 : 0x72, light, opacity));
        int dome = withAlpha(0xFFFFFF, computeLightAlpha(dark ? 0x34 : 0x9C, light, opacity));
        int spec = withAlpha(0xFFFFFF, computeLightAlpha(dark ? 0x6C : 0xC8, light, opacity));
        int ambient = withAlpha(dark ? 0x000000 : 0x10254A, Math.round((dark ? 0x36 : 0x20) * (0.4f + 0.6f * opacity)));

        return new LiquidGlassDrawable(
            r, stroke, fillTop, fillBot, outerRim,
            rimTL, rimMid, rimBR, dome, spec, ambient, true
        );
    }

    public static Drawable createCardSurface(Context ctx, float cornerDp, boolean active)
    {
        boolean dark = isDarkMode(ctx);
        float opacity = Config.getGlassOpacity();
        float light = Config.getGlassLightingIntensity();
        int accentCol = resolveAccentColor(dark);
        int causticRgb = resolveCausticRimRgb();
        float r = dp(ctx, cornerDp);
        float stroke = dp(ctx, active ? 1.35f : 1.0f);

        if (active)
        {
            int fillTop = withAlpha(accentCol, computeSurfaceAlpha(opacity, dark ? 0x24 : 0x18, dark ? 0x68 : 0x42));
            int fillBot = withAlpha(shiftLuminance(accentCol, 0.78f), computeSurfaceAlpha(opacity, dark ? 0x14 : 0x0E, dark ? 0x46 : 0x28));
            int rimTop = withAlpha(accentCol, computeLightAlpha(0xCC, Math.max(0.5f, light), opacity));
            int rimMid = withAlpha(accentCol, computeLightAlpha(0x46, light, opacity));
            int rimBot = withAlpha(causticRgb, computeLightAlpha(0x88, light, opacity));
            int dome = withAlpha(0xFFFFFF, computeLightAlpha(dark ? 0x2A : 0x70, light, opacity));
            return new LiquidGlassDrawable(
                r, stroke, fillTop, fillBot, Color.TRANSPARENT,
                rimTop, rimMid, rimBot, dome,
                withAlpha(0xFFFFFF, computeLightAlpha(dark ? 0x4C : 0x88, light, opacity)),
                Color.TRANSPARENT, true
            );
        }

        int cardRgb = resolveCardRgb(dark);
        int topA = computeSurfaceAlpha(opacity, dark ? 14 : 24, dark ? 236 : 252);
        int botA = computeSurfaceAlpha(opacity, dark ? 10 : 18, dark ? 226 : 244);
        int fillTop = withAlpha(shiftLuminance(cardRgb, dark ? 1.06f : 1.01f), topA);
        int fillBot = withAlpha(shiftLuminance(cardRgb, dark ? 0.92f : 0.96f), botA);
        int outerRim = withAlpha(dark ? 0xFFFFFF : 0x183258,
            computeLightAlpha(dark ? 0x1A : 0x20, Math.max(0.3f, light), opacity));
        int rimTL = withAlpha(0xFFFFFF, computeLightAlpha(dark ? 0x58 : 0xD8, light, opacity));
        int rimMid = withAlpha(0xFFFFFF, computeLightAlpha(dark ? 0x1A : 0x42, light, opacity));
        int rimBR = withAlpha(causticRgb, computeLightAlpha(dark ? 0x3C : 0x52, light, opacity));
        int dome = withAlpha(0xFFFFFF, computeLightAlpha(dark ? 0x22 : 0x7A, light, opacity));
        int spec = withAlpha(0xFFFFFF, computeLightAlpha(dark ? 0x46 : 0xA0, light, opacity));

        return new LiquidGlassDrawable(
            r, stroke, fillTop, fillBot, outerRim,
            rimTL, rimMid, rimBR, dome, spec, Color.TRANSPARENT, true
        );
    }

    /**
     * Genuine Glassmorphism surface with frosted translucent depth, specular top-left rim,
     * prismatic caustic bottom-right edge, and optional elevation contact shadow.
     */
    public static Drawable createGlassmorphismSurface(Context ctx, float radiusDp, boolean elevated)
    {
        boolean dark = isDarkMode(ctx);
        float opacity = Config.getGlassOpacity();
        float light = Math.max(0.55f, Config.getGlassLightingIntensity());
        int cardRgb = resolveCardRgb(dark);
        int accentCol = resolveAccentColor(dark);
        int causticRgb = resolveCausticRimRgb();
        float r = dp(ctx, radiusDp);
        float stroke = dp(ctx, elevated ? 1.35f : 1.1f);

        int topA = computeSurfaceAlpha(opacity, dark ? (elevated ? 34 : 22) : (elevated ? 54 : 36), dark ? 238 : 248);
        int botA = computeSurfaceAlpha(opacity, dark ? (elevated ? 24 : 16) : (elevated ? 36 : 24), dark ? 228 : 238);
        int fillTop = withAlpha(shiftLuminance(cardRgb, dark ? 1.12f : 1.03f), topA);
        int fillBot = withAlpha(shiftLuminance(cardRgb, dark ? 0.88f : 0.95f), botA);

        int outerRim = withAlpha(dark ? 0xFFFFFF : 0x10254A,
            computeLightAlpha(dark ? (elevated ? 0x34 : 0x22) : (elevated ? 0x28 : 0x1E), light, opacity));
        int rimTL = withAlpha(0xFFFFFF, computeLightAlpha(dark ? 0x9C : 0xF2, light, opacity));
        int rimMid = withAlpha(0xFFFFFF, computeLightAlpha(dark ? 0x2A : 0x62, light, opacity));
        int rimBR = withAlpha(causticRgb, computeLightAlpha(dark ? 0x5E : 0x7A, light, opacity));
        int dome = withAlpha(0xFFFFFF, computeLightAlpha(dark ? 0x38 : 0x9A, light, opacity));
        int spec = withAlpha(0xFFFFFF, computeLightAlpha(dark ? 0x76 : 0xD2, light, opacity));
        int ambient = elevated
            ? withAlpha(dark ? 0x000000 : 0x0F2244, Math.round((dark ? 0x3A : 0x22) * (0.45f + 0.55f * opacity)))
            : Color.TRANSPARENT;

        return new LiquidGlassDrawable(
            r, stroke, fillTop, fillBot, outerRim,
            rimTL, rimMid, rimBR, dome, spec, ambient,
            true, true, cardRgb, accentCol, dark
        );
    }

    public static Drawable createPillSurface(Context ctx, boolean active)
    {
        return createCardSurface(ctx, 999f, active);
    }

    public static Drawable createAccentPill(Context ctx, float cornerDp)
    {
        return createTintedPill(ctx, cornerDp, resolveAccentColor(isDarkMode(ctx)));
    }

    public static Drawable createTintedPill(Context ctx, float cornerDp, int tintRgb)
    {
        boolean dark = isDarkMode(ctx);
        float light = Config.getGlassLightingIntensity();
        int rgb = tintRgb & 0x00FFFFFF;
        int causticRgb = shiftLuminance(rgb, 1.25f);
        float r = dp(ctx, cornerDp);
        return new LiquidGlassDrawable(
            r, dp(ctx, 1.15f),
            withAlpha(shiftLuminance(rgb, 1.06f), 0xF2),
            withAlpha(shiftLuminance(rgb, 0.80f), 0xEA),
            withAlpha(shiftLuminance(rgb, 0.35f), 0x28),
            withAlpha(0xFFFFFF, computeLightAlpha(0xA8, Math.max(0.4f, light), 0.7f)),
            withAlpha(0xFFFFFF, computeLightAlpha(0x36, light, 0.7f)),
            withAlpha(causticRgb, computeLightAlpha(0x74, light, 0.7f)),
            withAlpha(0xFFFFFF, computeLightAlpha(0x46, light, 0.7f)),
            withAlpha(0xFFFFFF, computeLightAlpha(0x78, light, 0.7f)),
            withAlpha(shiftLuminance(rgb, 0.6f), 0x22),
            true, false, rgb, causticRgb, dark
        );
    }

    public static Drawable createTintedCardSurface(Context ctx, float cornerDp, int tintRgb, boolean active)
    {
        boolean dark = isDarkMode(ctx);
        float opacity = Config.getGlassOpacity();
        float light = Config.getGlassLightingIntensity();
        int rgb = tintRgb & 0x00FFFFFF;
        float r = dp(ctx, cornerDp);
        float stroke = dp(ctx, active ? 1.45f : 1.05f);

        if (active)
        {
            int fillTop = withAlpha(rgb, computeSurfaceAlpha(opacity, dark ? 0x34 : 0x22, dark ? 0x7A : 0x4E));
            int fillBot = withAlpha(shiftLuminance(rgb, 0.72f), computeSurfaceAlpha(opacity, dark ? 0x1E : 0x14, dark ? 0x56 : 0x32));
            int rimTop = withAlpha(shiftLuminance(rgb, 1.18f), computeLightAlpha(0xE0, Math.max(0.55f, light), opacity));
            int rimMid = withAlpha(rgb, computeLightAlpha(0x5A, light, opacity));
            int rimBot = withAlpha(rgb, computeLightAlpha(0x9C, light, opacity));
            int dome = withAlpha(0xFFFFFF, computeLightAlpha(dark ? 0x30 : 0x78, light, opacity));
            return new LiquidGlassDrawable(
                r, stroke, fillTop, fillBot, Color.TRANSPARENT,
                rimTop, rimMid, rimBot, dome,
                withAlpha(0xFFFFFF, computeLightAlpha(dark ? 0x54 : 0x90, light, opacity)),
                withAlpha(rgb, dark ? 0x26 : 0x14), true
            );
        }

        int cardRgb = resolveCardRgb(dark);
        int topA = computeSurfaceAlpha(opacity, dark ? 16 : 26, dark ? 236 : 250);
        int botA = computeSurfaceAlpha(opacity, dark ? 12 : 20, dark ? 226 : 242);
        int fillTop = withAlpha(shiftLuminance(cardRgb, dark ? 1.05f : 1.01f), topA);
        int fillBot = withAlpha(shiftLuminance(cardRgb, dark ? 0.92f : 0.96f), botA);
        int outerRim = withAlpha(rgb, computeLightAlpha(dark ? 0x48 : 0x3A, Math.max(0.4f, light), opacity));
        int rimTL = withAlpha(0xFFFFFF, computeLightAlpha(dark ? 0x54 : 0xD0, light, opacity));
        int rimMid = withAlpha(rgb, computeLightAlpha(dark ? 0x24 : 0x32, light, opacity));
        int rimBR = withAlpha(rgb, computeLightAlpha(dark ? 0x4C : 0x58, light, opacity));
        int dome = withAlpha(0xFFFFFF, computeLightAlpha(dark ? 0x22 : 0x72, light, opacity));
        int spec = withAlpha(0xFFFFFF, computeLightAlpha(dark ? 0x44 : 0x98, light, opacity));

        return new LiquidGlassDrawable(
            r, stroke, fillTop, fillBot, outerRim,
            rimTL, rimMid, rimBR, dome, spec, Color.TRANSPARENT, true
        );
    }

    public static Drawable createInputSurface(Context ctx, float cornerDp)
    {
        boolean dark = isDarkMode(ctx);
        float opacity = Config.getGlassOpacity();
        float light = Config.getGlassLightingIntensity();
        return new LiquidGlassDrawable(
            dp(ctx, cornerDp), dp(ctx, 0.95f),
            withAlpha(dark ? 0x000000 : 0x0F2447, computeSurfaceAlpha(opacity, dark ? 0x1A : 0x0C, dark ? 0x52 : 0x1E)),
            withAlpha(dark ? 0x000000 : 0x0F2447, computeSurfaceAlpha(opacity, dark ? 0x22 : 0x08, dark ? 0x60 : 0x14)),
            Color.TRANSPARENT,
            withAlpha(dark ? 0xFFFFFF : 0x183258, computeLightAlpha(dark ? 0x34 : 0x28, Math.max(0.4f, light), opacity)),
            withAlpha(dark ? 0xFFFFFF : 0x183258, computeLightAlpha(0x14, light, opacity)),
            withAlpha(0xFFFFFF, computeLightAlpha(dark ? 0x40 : 0xBC, light, opacity)),
            Color.TRANSPARENT, Color.TRANSPARENT, Color.TRANSPARENT, false
        );
    }

    public static Drawable createFloatingCapsuleInset(
        Context ctx,
        int insetLeftDp, int insetTopDp, int insetRightDp, int insetBottomDp,
        float cornerDp)
    {
        final int inL = dpInt(ctx, insetLeftDp);
        final int inT = dpInt(ctx, insetTopDp);
        final int inR = dpInt(ctx, insetRightDp);
        final int inB = dpInt(ctx, insetBottomDp);
        final float r = dp(ctx, cornerDp);
        final float stroke = dp(ctx, 1.1f);

        return new Drawable()
        {
            private Drawable inner = null;
            private int lastW = -1, lastH = -1, lastRev = -1;
            private boolean lastDark = false;

            private void rebuild(Rect b, boolean dark)
            {
                float opacity = Config.getGlassOpacity();
                float light = Config.getGlassLightingIntensity();
                int baseRgb = resolveChatBarRgb(dark);
                int topA = computeSurfaceAlpha(opacity, dark ? 24 : 34, 250);
                int botA = computeSurfaceAlpha(opacity, dark ? 32 : 24, 246);

                Drawable glass = new LiquidGlassDrawable(
                    r, stroke,
                    withAlpha(shiftLuminance(baseRgb, dark ? 1.10f : 1.02f), topA),
                    withAlpha(shiftLuminance(baseRgb, dark ? 0.90f : 0.95f), botA),
                    withAlpha(dark ? 0xFFFFFF : 0x0F172A, computeLightAlpha(dark ? 0x2A : 0x20, Math.max(0.35f, light), opacity)),
                    withAlpha(0xFFFFFF, computeLightAlpha(dark ? 0x8C : 0xEE, light, opacity)),
                    withAlpha(0xFFFFFF, computeLightAlpha(dark ? 0x22 : 0x5C, light, opacity)),
                    withAlpha(0xFFFFFF, computeLightAlpha(dark ? 0x52 : 0x84, light, opacity)),
                    withAlpha(0xFFFFFF, computeLightAlpha(dark ? 0x2A : 0x90, light, opacity)),
                    withAlpha(0xFFFFFF, computeLightAlpha(dark ? 0x62 : 0xC0, light, opacity)),
                    withAlpha(dark ? 0x000000 : 0x0F1C36, Math.round((dark ? 0x28 : 0x16) * (0.4f + 0.6f * opacity))),
                    true, true, baseRgb, resolveAccentColor(dark), dark
                );
                inner = new InsetDrawable(glass, inL, inT, inR, inB);
                inner.setBounds(b);
            }

            @Override
            public void draw(Canvas canvas)
            {
                Rect b = getBounds();
                if (b.isEmpty()) return;
                boolean dark = isDarkMode(ctx);
                int rev = getStyleRevision();
                if (inner == null || b.width() != lastW || b.height() != lastH || dark != lastDark || rev != lastRev)
                {
                    lastW = b.width();
                    lastH = b.height();
                    lastDark = dark;
                    lastRev = rev;
                    rebuild(b, dark);
                }
                if (inner != null) inner.draw(canvas);
            }

            @Override
            protected void onBoundsChange(Rect bounds)
            {
                super.onBoundsChange(bounds);
                if (inner != null) inner.setBounds(bounds);
            }

            @Override public void setAlpha(int alpha) { if (inner != null) inner.setAlpha(alpha); }
            @Override public void setColorFilter(ColorFilter cf) { if (inner != null) inner.setColorFilter(cf); }
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };
    }

    public static Drawable createTopBarGlass(Context ctx)
    {
        return new Drawable()
        {
            private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
            private int lastW = -1, lastH = -1, lastRev = -1;
            private boolean lastDark = false;

            private void rebuild(Rect bounds, boolean dark)
            {
                if (bounds.height() <= 0) return;
                float opacity = Config.getGlassOpacity();
                float light = Config.getGlassLightingIntensity();
                int topRgb = resolveTopBarRgb(dark);
                int topA = computeSurfaceAlpha(opacity, dark ? 24 : 36, 255);
                int botA = computeSurfaceAlpha(opacity, dark ? 18 : 26, 255);

                fill.setShader(new LinearGradient(
                    0, bounds.top, 0, bounds.bottom,
                    withAlpha(shiftLuminance(topRgb, 1.04f), topA),
                    withAlpha(shiftLuminance(topRgb, 0.90f), botA),
                    Shader.TileMode.CLAMP));
                sheen.setShader(new LinearGradient(
                    0, bounds.top, bounds.right, bounds.bottom,
                    withAlpha(0xFFFFFF, computeLightAlpha(dark ? 0x24 : 0x38, light, opacity)),
                    Color.TRANSPARENT, Shader.TileMode.CLAMP));
                line.setColor(withAlpha(0xFFFFFF, computeLightAlpha(dark ? 0x3E : 0x5C, light, opacity)));
            }

            @Override
            public void draw(Canvas canvas)
            {
                Rect b = getBounds();
                if (b.isEmpty()) return;
                boolean dark = isDarkMode(ctx);
                int rev = getStyleRevision();
                if (b.width() != lastW || b.height() != lastH || dark != lastDark || rev != lastRev)
                {
                    lastW = b.width();
                    lastH = b.height();
                    lastDark = dark;
                    lastRev = rev;
                    rebuild(b, dark);
                }
                canvas.drawRect(b, fill);
                canvas.drawRect(b, sheen);
                float lineH = Math.max(1f, dp(ctx, 0.75f));
                canvas.drawRect(b.left, b.bottom - lineH, b.right, b.bottom, line);
            }

            @Override public void setAlpha(int alpha) { fill.setAlpha(alpha); }
            @Override public void setColorFilter(ColorFilter colorFilter) { fill.setColorFilter(colorFilter); }
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };
    }

    public static Drawable createChatBarGlass(Context ctx)
    {
        return new Drawable()
        {
            private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
            private int lastW = -1, lastH = -1, lastRev = -1;
            private boolean lastDark = false;

            private void rebuild(Rect b, boolean dark)
            {
                float opacity = Config.getGlassOpacity();
                float light = Config.getGlassLightingIntensity();
                int rgb = resolveChatBarRgb(dark);
                bg.setColor(withAlpha(rgb, computeSurfaceAlpha(opacity, dark ? 22 : 28, 255)));
                sheen.setShader(new LinearGradient(
                    0, b.top, b.right, b.bottom,
                    withAlpha(0xFFFFFF, computeLightAlpha(dark ? 0x16 : 0x30, light, opacity)),
                    Color.TRANSPARENT, Shader.TileMode.CLAMP));
                rim.setColor(withAlpha(dark ? 0xFFFFFF : 0x183258,
                    computeLightAlpha(dark ? 0x36 : 0x26, Math.max(0.3f, light), opacity)));
            }

            @Override
            public void draw(Canvas canvas)
            {
                Rect b = getBounds();
                if (b.isEmpty()) return;
                boolean dark = isDarkMode(ctx);
                int rev = getStyleRevision();
                if (b.width() != lastW || b.height() != lastH || dark != lastDark || rev != lastRev)
                {
                    lastW = b.width();
                    lastH = b.height();
                    lastDark = dark;
                    lastRev = rev;
                    rebuild(b, dark);
                }
                canvas.drawRect(b, bg);
                canvas.drawRect(b, sheen);
                float lineH = Math.max(1f, dp(ctx, 0.75f));
                canvas.drawRect(b.left, b.top, b.right, b.top + lineH, rim);
            }

            @Override public void setAlpha(int alpha) { bg.setAlpha(alpha); }
            @Override public void setColorFilter(ColorFilter colorFilter) { bg.setColorFilter(colorFilter); }
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };
    }

    public static boolean showFloatingGlassSheetSafely(Dialog dialog, View sheetRoot)
    {
        if (dialog == null || sheetRoot == null) return false;
        Context c = dialog.getContext();
        while (c instanceof android.content.ContextWrapper)
        {
            if (c instanceof android.app.Activity a)
            {
                if (a.isFinishing() || a.isDestroyed()) return false;
                break;
            }
            c = ((android.content.ContextWrapper) c).getBaseContext();
        }
        try
        {
            sheetRoot.setTag(MotionKit.TAG_CUSTOM_GLASS_SHEET, Boolean.TRUE);
            dialog.setContentView(sheetRoot);
            if (dialog.getWindow() != null && dialog.getWindow().getDecorView() != null)
            {
                dialog.getWindow().getDecorView().setTag(MotionKit.TAG_CUSTOM_GLASS_SHEET, Boolean.TRUE);
            }
            dialog.show();
            configureFloatingGlassSheet(dialog, sheetRoot);
            return true;
        }
        catch (Throwable t)
        {
            Logger.e("showFloatingGlassSheetSafely failed", t);
            return false;
        }
    }

    public static void configureFloatingGlassSheet(Dialog dialog, View sheetRoot)
    {
        Window window = dialog.getWindow();
        if (window == null) return;

        Context ctx = dialog.getContext();
        int screenWidth = ctx.getResources().getDisplayMetrics().widthPixels;
        int sideMargin = dpInt(ctx, 10);
        int bottomMargin = dpInt(ctx, 12);

        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        window.setDimAmount(isDarkMode(ctx) ? 0.44f : 0.24f);
        window.setWindowAnimations(0);

        int blurDp = computeWindowBlurRadiusDp(Config.getGlassOpacity());
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
        {
            try
            {
                window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
                window.setBackgroundBlurRadius(dpInt(ctx, blurDp));
            }
            catch (Throwable ignored) {}
        }

        WindowManager.LayoutParams lp = window.getAttributes();
        lp.width = screenWidth - (sideMargin * 2);
        lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
        lp.y = bottomMargin;
        window.setAttributes(lp);

        MotionKit.animateSheetEnter(dialog, sheetRoot, blurDp);
    }
}
