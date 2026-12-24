package io.github.electroheavenvn.zaloxposed.hooks.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import io.github.electroheavenvn.zaloxposed.utilities.LiquidGlassKit;
import io.github.electroheavenvn.zaloxposed.utilities.MotionKit;

/**
 * Zero-allocation 120Hz Liquid Glass app launch intro ("zaloXpose by Cale Nguy3n").
 * All Paints, Shaders, Paths, and Matrices are pre-allocated in onSizeChanged so
 * every animation frame runs purely on the GPU with zero GC pauses.
 */
@SuppressLint("SetTextI18n")
public final class AppIntroOverlay extends FrameLayout
{
    private final ValueAnimator ambientAnimator;
    private final ValueAnimator sheenAnimator;
    private final ValueAnimator rippleAnimator;
    private float ambientPhase = 0f;
    private float sheenProgress = -0.6f;
    private float rippleProgress = 0f;
    private boolean dismissed = false;
    private boolean cleanedUp = false;
    private final Runnable cleanupRunnable = this::cleanup;

    public AppIntroOverlay(Context context)
    {
        super(context);
        // Never intercept or block touches/focus on the host Activity even if dismissal is delayed
        setClickable(false);
        setFocusable(false);
        setFocusableInTouchMode(false);
        setElevation(LiquidGlassKit.dp(context, 40f));

        AmbientGlassCanvas ambientBg = new AmbientGlassCanvas(context);
        addView(ambientBg, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout centerStack = new LinearLayout(context);
        centerStack.setOrientation(LinearLayout.VERTICAL);
        centerStack.setGravity(Gravity.CENTER_HORIZONTAL);
        LayoutParams stackLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stackLp.gravity = Gravity.CENTER;
        addView(centerStack, stackLp);

        int emblemSize = LiquidGlassKit.dpInt(context, 96);
        final LiquidEmblemView emblem = new LiquidEmblemView(context);
        LinearLayout.LayoutParams emLp = new LinearLayout.LayoutParams(emblemSize, emblemSize);
        emLp.bottomMargin = LiquidGlassKit.dpInt(context, 22);
        emblem.setLayoutParams(emLp);
        centerStack.addView(emblem);

        final TextView titleTv = new TextView(context);
        titleTv.setText("zaloXpose");
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f);
        titleTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        titleTv.setLetterSpacing(0.03f);
        titleTv.setTextColor(Color.WHITE);
        titleTv.setGravity(Gravity.CENTER);
        centerStack.addView(titleTv);

        final TextView subTv = new TextView(context);
        subTv.setText("by Cale Nguy3n");
        subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        subTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        subTv.setLetterSpacing(0.04f);
        subTv.setTextColor(0xE6EAF4FF);
        subTv.setGravity(Gravity.CENTER);
        subTv.setPadding(
            LiquidGlassKit.dpInt(context, 16),
            LiquidGlassKit.dpInt(context, 6),
            LiquidGlassKit.dpInt(context, 16),
            LiquidGlassKit.dpInt(context, 6));
        subTv.setBackground(new LiquidGlassKit.LiquidGlassDrawable(
            LiquidGlassKit.dp(context, 999f),
            LiquidGlassKit.dp(context, 1.0f),
            0x2AFFFFFF, 0x14FFFFFF,
            0x18FFFFFF,
            0x78FFFFFF, 0x20FFFFFF, 0x5588CCFF,
            0x28FFFFFF,
            Color.TRANSPARENT,
            true));
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = LiquidGlassKit.dpInt(context, 10);
        subTv.setLayoutParams(subLp);
        centerStack.addView(subTv);

        ambientAnimator = ValueAnimator.ofFloat(0f, (float) (Math.PI * 2.0));
        ambientAnimator.setDuration(4200);
        ambientAnimator.setRepeatCount(ValueAnimator.INFINITE);
        ambientAnimator.setInterpolator(new LinearInterpolator());
        ambientAnimator.addUpdateListener(anim ->
        {
            ambientPhase = (float) anim.getAnimatedValue();
            ambientBg.invalidate();
        });
        ambientAnimator.start();

        sheenAnimator = ValueAnimator.ofFloat(-0.6f, 1.6f);
        sheenAnimator.setStartDelay(200);
        sheenAnimator.setDuration(700);
        sheenAnimator.setInterpolator(MotionKit.FLUID_DECEL);
        sheenAnimator.addUpdateListener(anim ->
        {
            sheenProgress = (float) anim.getAnimatedValue();
            emblem.invalidate();
        });
        sheenAnimator.start();

        rippleAnimator = ValueAnimator.ofFloat(0f, 1f);
        rippleAnimator.setStartDelay(120);
        rippleAnimator.setDuration(980);
        rippleAnimator.setInterpolator(MotionKit.FLUID_DECEL);
        rippleAnimator.addUpdateListener(anim ->
        {
            rippleProgress = (float) anim.getAnimatedValue();
            ambientBg.invalidate();
        });
        rippleAnimator.start();

        emblem.setScaleX(0.62f);
        emblem.setScaleY(0.62f);
        emblem.setRotation(-6f);
        emblem.setAlpha(0f);
        emblem.animate()
            .scaleX(1f)
            .scaleY(1f)
            .rotation(0f)
            .alpha(1f)
            .setDuration(480)
            .setInterpolator(MotionKit.SPRING_BOUNCY)
            .withLayer()
            .start();

        MotionKit.animateSpringIn(titleTv, 20f, 0.94f, 420, 150);
        MotionKit.animateSpringIn(subTv, 16f, 0.94f, 420, 260);
        // Hard failsafe: guarantee self-removal even if system animator scale is 0 or host callback drops
        postDelayed(cleanupRunnable, 2600L);
    }

    @Override
    protected void onDetachedFromWindow()
    {
        super.onDetachedFromWindow();
        // NEVER call vg.removeView(this) from onDetachedFromWindow(): ViewGroup.removeViewInternal()
        // dispatches detach BEFORE clearing mParent/removing from children array, causing infinite
        // recursion + IndexOutOfBoundsException storms that ANR SplashActivity.
        cleanedUp = true;
        stopAnimators();
    }

    public void dismissSmoothly()
    {
        if (dismissed || cleanedUp) return;
        dismissed = true;
        setClickable(false);
        if (!isAttachedToWindow())
        {
            cleanup();
            return;
        }

        postDelayed(cleanupRunnable, 480L);
        animate()
            .alpha(0f)
            .scaleX(1.06f)
            .scaleY(1.06f)
            .setDuration(320)
            .setInterpolator(MotionKit.FLUID_DECEL)
            .setListener(new AnimatorListenerAdapter()
            {
                @Override
                public void onAnimationEnd(Animator animation)
                {
                    animate().setListener(null);
                    cleanup();
                }

                @Override
                public void onAnimationCancel(Animator animation)
                {
                    animate().setListener(null);
                    cleanup();
                }
            })
            .start();
    }

    private void stopAnimators()
    {
        removeCallbacks(cleanupRunnable);
        try
        {
            animate().setListener(null).cancel();
            ambientAnimator.cancel();
            sheenAnimator.cancel();
            rippleAnimator.cancel();
        }
        catch (Throwable ignored) {}
    }

    private void cleanup()
    {
        if (cleanedUp) return;
        cleanedUp = true;
        stopAnimators();
        try
        {
            if (getParent() instanceof ViewGroup vg) vg.removeView(this);
        }
        catch (Throwable ignored) {}
    }

    private final class AmbientGlassCanvas extends View
    {
        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint orb1Paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint orb2Paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Matrix orbMatrix1 = new Matrix();
        private final Matrix orbMatrix2 = new Matrix();
        private Shader orb1Shader;
        private Shader orb2Shader;
        private float orb1R, orb2R, baseRingR, maxRingR;

        AmbientGlassCanvas(Context context)
        {
            super(context);
            ringPaint.setStyle(Paint.Style.STROKE);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh)
        {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w <= 0 || h <= 0) return;
            bgPaint.setShader(new LinearGradient(
                0f, 0f, w * 0.7f, h,
                new int[]{0xFF071B3E, 0xFF0A47A6, 0xFF061630},
                new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP));

            orb1R = w * 0.62f;
            orb2R = w * 0.58f;
            orb1Shader = new RadialGradient(0f, 0f, orb1R, 0x6640B8FF, Color.TRANSPARENT, Shader.TileMode.CLAMP);
            orb2Shader = new RadialGradient(0f, 0f, orb2R, 0x557B61FF, Color.TRANSPARENT, Shader.TileMode.CLAMP);
            orb1Paint.setShader(orb1Shader);
            orb2Paint.setShader(orb2Shader);

            baseRingR = LiquidGlassKit.dp(getContext(), 48f);
            maxRingR = w * 0.46f;
        }

        @Override
        protected void onDraw(Canvas canvas)
        {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            canvas.drawRect(0, 0, w, h, bgPaint);

            float cx1 = w * (0.28f + 0.14f * (float) Math.cos(ambientPhase));
            float cy1 = h * (0.26f + 0.08f * (float) Math.sin(ambientPhase));
            orbMatrix1.setTranslate(cx1, cy1);
            if (orb1Shader != null) orb1Shader.setLocalMatrix(orbMatrix1);
            canvas.drawCircle(cx1, cy1, orb1R, orb1Paint);

            float cx2 = w * (0.76f + 0.12f * (float) Math.sin(ambientPhase * 1.1f));
            float cy2 = h * (0.72f + 0.09f * (float) Math.cos(ambientPhase));
            orbMatrix2.setTranslate(cx2, cy2);
            if (orb2Shader != null) orb2Shader.setLocalMatrix(orbMatrix2);
            canvas.drawCircle(cx2, cy2, orb2R, orb2Paint);

            if (rippleProgress > 0f && rippleProgress < 1f)
            {
                ringPaint.setStrokeWidth(LiquidGlassKit.dp(getContext(), 2.1f * (1f - rippleProgress * 0.6f)));
                int alpha = Math.round((1f - rippleProgress) * 145f);
                ringPaint.setColor((alpha << 24) | 0x90DCFF);
                float r = baseRingR + (maxRingR - baseRingR) * rippleProgress;
                canvas.drawCircle(w * 0.5f, h * 0.45f, r, ringPaint);

                // Secondary trailing specular harmonic ring
                float p2 = Math.max(0f, rippleProgress - 0.16f) / 0.84f;
                if (p2 > 0f && p2 < 1f)
                {
                    ringPaint.setStrokeWidth(LiquidGlassKit.dp(getContext(), 1.3f * (1f - p2 * 0.6f)));
                    int alpha2 = Math.round((1f - p2) * 95f);
                    ringPaint.setColor((alpha2 << 24) | 0xE2F4FF);
                    float r2 = baseRingR + (maxRingR - baseRingR) * p2 * 0.86f;
                    canvas.drawCircle(w * 0.5f, h * 0.45f, r2, ringPaint);
                }
            }
        }
    }

    private final class LiquidEmblemView extends View
    {
        private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bodyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint domePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint zShadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint zPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final RectF shadowRect = new RectF();
        private final Path clip = new Path();
        private final Path zPath = new Path();
        private final Matrix sheenMatrix = new Matrix();
        private Shader sheenShader;
        private float rad, dotX, dotY, dotR;

        LiquidEmblemView(Context context)
        {
            super(context);
            shadowPaint.setColor(0x36001233);
            rimPaint.setStyle(Paint.Style.STROKE);
            rimPaint.setStrokeWidth(LiquidGlassKit.dp(context, 1.8f));

            zShadowPaint.setStyle(Paint.Style.STROKE);
            zShadowPaint.setStrokeCap(Paint.Cap.ROUND);
            zShadowPaint.setStrokeJoin(Paint.Join.ROUND);
            zShadowPaint.setColor(0x38001A4D);

            zPaint.setStyle(Paint.Style.STROKE);
            zPaint.setStrokeCap(Paint.Cap.ROUND);
            zPaint.setStrokeJoin(Paint.Join.ROUND);
            zPaint.setColor(0xFAFFFFFF);

            dotPaint.setColor(0xE09EEBFF);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh)
        {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w <= 0 || h <= 0) return;

            float inset = LiquidGlassKit.dp(getContext(), 4f);
            rect.set(inset, inset, w - inset, h - inset);
            shadowRect.set(rect.left, rect.top + LiquidGlassKit.dp(getContext(), 4f), rect.right, rect.bottom + LiquidGlassKit.dp(getContext(), 4f));
            rad = rect.width() * 0.28f;

            bodyPaint.setShader(new LinearGradient(
                rect.left, rect.top, rect.right, rect.bottom,
                0x58FFFFFF, 0x1E80C8FF, Shader.TileMode.CLAMP));
            domePaint.setShader(new RadialGradient(
                rect.left + rect.width() * 0.35f, rect.top, rect.width() * 0.85f,
                0x52FFFFFF, Color.TRANSPARENT, Shader.TileMode.CLAMP));
            rimPaint.setShader(new LinearGradient(
                rect.left, rect.top, rect.right, rect.bottom,
                new int[]{0xEEFFFFFF, 0x36FFFFFF, 0xA88ED8FF},
                new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));

            float band = rect.width() * 0.35f;
            sheenShader = new LinearGradient(
                -band, rect.top, band, rect.bottom,
                new int[]{Color.TRANSPARENT, 0x7AFFFFFF, Color.TRANSPARENT},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
            sheenPaint.setShader(sheenShader);

            clip.reset();
            clip.addRoundRect(rect, rad, rad, Path.Direction.CW);

            float pad = rect.width() * 0.28f;
            float stroke = rect.width() * 0.115f;
            zPaint.setStrokeWidth(stroke);
            zShadowPaint.setStrokeWidth(stroke);
            zPath.reset();
            zPath.moveTo(rect.left + pad, rect.top + pad);
            zPath.lineTo(rect.right - pad, rect.top + pad);
            zPath.lineTo(rect.left + pad, rect.bottom - pad);
            zPath.lineTo(rect.right - pad, rect.bottom - pad);

            dotR = rect.width() * 0.048f;
            dotX = rect.right - rect.width() * 0.17f;
            dotY = rect.top + rect.height() * 0.17f;
        }

        @Override
        protected void onDraw(Canvas canvas)
        {
            if (rect.isEmpty()) return;

            canvas.drawRoundRect(shadowRect, rad, rad, shadowPaint);
            canvas.drawRoundRect(rect, rad, rad, bodyPaint);

            int save = canvas.save();
            canvas.clipPath(clip);
            canvas.drawRect(rect, domePaint);

            float sx = rect.left + rect.width() * sheenProgress;
            sheenMatrix.setTranslate(sx, 0f);
            if (sheenShader != null) sheenShader.setLocalMatrix(sheenMatrix);
            canvas.drawRect(rect, sheenPaint);
            canvas.restoreToCount(save);

            canvas.drawRoundRect(rect, rad, rad, rimPaint);

            canvas.save();
            canvas.translate(0f, LiquidGlassKit.dp(getContext(), 2f));
            canvas.drawPath(zPath, zShadowPaint);
            canvas.restore();
            canvas.drawPath(zPath, zPaint);

            canvas.drawCircle(dotX, dotY, dotR, dotPaint);
        }
    }
}
