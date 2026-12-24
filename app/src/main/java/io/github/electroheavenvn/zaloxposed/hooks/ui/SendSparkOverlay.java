package io.github.electroheavenvn.zaloxposed.hooks.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import io.github.electroheavenvn.zaloxposed.utilities.Config;
import io.github.electroheavenvn.zaloxposed.utilities.LiquidGlassKit;
import io.github.electroheavenvn.zaloxposed.utilities.MotionKit;

/**
 * Zero-allocation 120Hz GPU Liquid Glass Spark & Ripple burst overlay.
 * Triggered from the Send button when sending a message for tactile delight.
 */
public final class SendSparkOverlay extends View
{
    private static final int PARTICLE_COUNT = 14;
    private static final int MAX_CONCURRENT_OVERLAYS = 4;

    private final float originX;
    private final float originY;
    private final float maxRadius;
    private final float ringMaxRadius;
    private final float innerRingMaxRadius;
    private final float upwardDriftPx;
    private final float ringStrokeBasePx;
    private final float[] angles = new float[PARTICLE_COUNT];
    private final float[] speeds = new float[PARTICLE_COUNT];
    private final float[] sizes = new float[PARTICLE_COUNT];
    private final boolean[] isPrism = new boolean[PARTICLE_COUNT];
    private final int[] colors = {
        0xFF389BFF, 0xFF7DD3FC, 0xFFFFFFFF, 0xFFA78BFA,
        0xFF60A5FA, 0xFF34D399, 0xFFFFFFFF, 0xFF38BDF8,
        0xFF818CF8, 0xFF93C5FD, 0xFFFFFFFF, 0xFF389BFF,
        0xFFE0F2FE, 0xFFC4B5FD
    };

    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint specPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint flashPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path prismPath = new Path();
    private float progress = 0f;
    private ValueAnimator activeAnimator = null;
    private boolean detached = false;

    public static void burstFromView(View anchor)
    {
        if (anchor == null || !Config.getEnableFluidAnimations() || !Config.getEnableSendSpark())
            return;
        try
        {
            View root = anchor.getRootView();
            if (!(root instanceof ViewGroup decor)) return;

            int activeCount = 0;
            SendSparkOverlay oldest = null;
            for (int i = 0; i < decor.getChildCount(); i++)
            {
                View child = decor.getChildAt(i);
                if (child instanceof SendSparkOverlay existing)
                {
                    activeCount++;
                    if (oldest == null) oldest = existing;
                }
            }
            if (activeCount >= MAX_CONCURRENT_OVERLAYS && oldest != null)
            {
                oldest.stopAndDetach();
            }

            int[] anchorLoc = new int[2];
            int[] rootLoc = new int[2];
            anchor.getLocationInWindow(anchorLoc);
            decor.getLocationInWindow(rootLoc);

            float cx = (anchorLoc[0] - rootLoc[0]) + anchor.getWidth() * 0.5f;
            float cy = (anchorLoc[1] - rootLoc[1]) + anchor.getHeight() * 0.5f;

            SendSparkOverlay overlay = new SendSparkOverlay(anchor.getContext(), cx, cy);
            overlay.setClickable(false);
            overlay.setFocusable(false);
            overlay.setElevation(LiquidGlassKit.dp(anchor.getContext(), 28f));

            decor.addView(overlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            overlay.start();
        }
        catch (Throwable ignored) {}
    }

    private SendSparkOverlay(Context context, float cx, float cy)
    {
        super(context);
        this.originX = cx;
        this.originY = cy;
        float k = MotionKit.intensityScale();
        this.maxRadius = LiquidGlassKit.dp(context, 62f * k);
        this.ringMaxRadius = LiquidGlassKit.dp(context, 48f * k);
        this.innerRingMaxRadius = LiquidGlassKit.dp(context, 30f * k);
        this.upwardDriftPx = LiquidGlassKit.dp(context, 12f * k);
        this.ringStrokeBasePx = LiquidGlassKit.dp(context, 2.4f);

        ringPaint.setStyle(Paint.Style.STROKE);
        specPaint.setStyle(Paint.Style.FILL);
        flashPaint.setStyle(Paint.Style.FILL);

        for (int i = 0; i < PARTICLE_COUNT; i++)
        {
            angles[i] = (float) ((Math.PI * 2.0 * i) / PARTICLE_COUNT + (i % 2 == 0 ? 0.14 : -0.14));
            speeds[i] = (i % 3 == 0) ? 1.04f : ((i % 3 == 1) ? 0.80f : 0.60f);
            sizes[i] = LiquidGlassKit.dp(context, (i % 3 == 0) ? 4.4f : ((i % 2 == 0) ? 3.2f : 2.3f));
            isPrism[i] = (i % 3 == 0);
        }
    }

    private void start()
    {
        ValueAnimator anim = ValueAnimator.ofFloat(0f, 1f);
        activeAnimator = anim;
        anim.setDuration(420);
        anim.setInterpolator(MotionKit.FLUID_DECEL);
        anim.addUpdateListener(a ->
        {
            progress = (float) a.getAnimatedValue();
            invalidate();
        });
        anim.addListener(new AnimatorListenerAdapter()
        {
            @Override
            public void onAnimationEnd(Animator animation)
            {
                activeAnimator = null;
                detachFromParent();
            }
        });
        anim.start();
    }

    private void stopAndDetach()
    {
        ValueAnimator anim = activeAnimator;
        activeAnimator = null;
        if (anim != null)
        {
            try
            {
                anim.removeAllListeners();
                anim.cancel();
            }
            catch (Throwable ignored) {}
        }
        detachFromParent();
    }

    private void detachFromParent()
    {
        if (detached) return;
        detached = true;
        try
        {
            if (getParent() instanceof ViewGroup vg) vg.removeView(SendSparkOverlay.this);
        }
        catch (Throwable ignored) {}
    }

    @Override
    protected void onDetachedFromWindow()
    {
        super.onDetachedFromWindow();
        detached = true;
        ValueAnimator anim = activeAnimator;
        activeAnimator = null;
        if (anim != null)
        {
            try
            {
                anim.removeAllListeners();
                anim.cancel();
            }
            catch (Throwable ignored) {}
        }
    }

    @Override
    protected void onDraw(Canvas canvas)
    {
        float inv = 1f - progress;
        if (inv <= 0.01f) return;

        // 1. Subtle central glass flash on launch (first 28% of burst)
        if (progress < 0.28f)
        {
            float flashT = 1f - (progress / 0.28f);
            int flashA = Math.round(flashT * flashT * 115f);
            flashPaint.setColor((flashA << 24) | 0xFFFFFF);
            canvas.drawCircle(originX, originY, innerRingMaxRadius * (0.28f + 0.55f * progress), flashPaint);
        }

        // 2. Dual-layer expanding specular glass rings (outer prismatic rim + inner caustic white ring)
        int outerAlpha = Math.round(inv * inv * 175f);
        ringPaint.setColor((outerAlpha << 24) | 0x7DD3FC);
        ringPaint.setStrokeWidth(ringStrokeBasePx * inv + 0.6f);
        canvas.drawCircle(originX, originY, ringMaxRadius * progress, ringPaint);

        int innerAlpha = Math.round(inv * inv * 140f);
        ringPaint.setColor((innerAlpha << 24) | 0xFFFFFF);
        ringPaint.setStrokeWidth(Math.max(0.6f, ringStrokeBasePx * 0.58f * inv));
        canvas.drawCircle(originX, originY, innerRingMaxRadius * (0.25f + 0.75f * progress), ringPaint);

        // 3. Luminous glass droplets & rotating 4-point crystal prism sparks
        int dotAlpha = Math.round(inv * 238f);
        int specAlpha = Math.round(inv * 200f);
        specPaint.setColor((specAlpha << 24) | 0xFFFFFF);
        float scale = 0.38f + 0.62f * inv;

        for (int i = 0; i < PARTICLE_COUNT; i++)
        {
            float dist = maxRadius * speeds[i] * progress;
            float px = originX + (float) Math.cos(angles[i]) * dist;
            float py = originY + (float) Math.sin(angles[i]) * dist - upwardDriftPx * progress;
            float r = sizes[i] * scale;
            dotPaint.setColor((dotAlpha << 24) | (colors[i] & 0x00FFFFFF));

            if (isPrism[i])
            {
                // 4-point luminous crystal prism star
                float inner = r * 0.34f;
                prismPath.rewind();
                prismPath.moveTo(px, py - r);
                prismPath.lineTo(px + inner, py - inner);
                prismPath.lineTo(px + r, py);
                prismPath.lineTo(px + inner, py + inner);
                prismPath.lineTo(px, py + r);
                prismPath.lineTo(px - inner, py + inner);
                prismPath.lineTo(px - r, py);
                prismPath.lineTo(px - inner, py - inner);
                prismPath.close();
                canvas.save();
                canvas.rotate(progress * 55f + (i * 17f), px, py);
                canvas.drawPath(prismPath, dotPaint);
                canvas.restore();
            }
            else
            {
                // Glass droplet with tiny top-left specular glint
                canvas.drawCircle(px, py, r, dotPaint);
                canvas.drawCircle(px - r * 0.30f, py - r * 0.30f, r * 0.32f, specPaint);
            }
        }
    }
}
