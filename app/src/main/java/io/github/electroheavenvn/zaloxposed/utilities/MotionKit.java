package io.github.electroheavenvn.zaloxposed.utilities;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Dialog;
import android.content.Context;
import android.os.Build;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;

/**
 * 120Hz GPU-accelerated spring physics engine (every animation uses hardware layers
 * cleanly and restores exact transforms on end to guarantee zero jitter/blur).
 */
public final class MotionKit
{
    private MotionKit() {}

    public static final int TAG_CUSTOM_GLASS_SHEET = 0x7F0A9902;

    public static final Interpolator FLUID_DECEL = new PathInterpolator(0.22f, 1.0f, 0.36f, 1.0f);
    public static final Interpolator FLUID_STANDARD = new PathInterpolator(0.2f, 0.0f, 0.0f, 1.0f);
    public static final Interpolator FLUID_EXIT = new PathInterpolator(0.4f, 0.0f, 1.0f, 1.0f);

    public static final Interpolator SPRING_GENTLE = new SpringInterpolator(7.6f, 6.2f);
    public static final Interpolator SPRING_SNAPPY = new SpringInterpolator(8.2f, 8.8f);
    public static final Interpolator SPRING_BOUNCY = new SpringInterpolator(5.6f, 10.6f);
    public static final Interpolator SPRING_LIQUID_JELLY = new SpringInterpolator(5.0f, 12.2f);
    public static final Interpolator SPRING_SILKY = new SpringInterpolator(9.2f, 5.4f);
    public static final Interpolator SPRING_POP = new SpringInterpolator(4.8f, 11.4f);

    public static float intensityScale()
    {
        int level = Config.getAnimationIntensity();
        if (level <= 0) return 0.72f;
        if (level >= 2) return 1.32f;
        return 1.0f;
    }

    public static final class SpringInterpolator implements Interpolator
    {
        private final float damping;
        private final float frequency;
        private final float endValue;

        public SpringInterpolator(float damping, float frequency)
        {
            this.damping = damping;
            this.frequency = frequency;
            this.endValue = raw(1.0f);
        }

        private float raw(float t)
        {
            return (float) (1.0 - Math.exp(-damping * t) * Math.cos(frequency * t));
        }

        @Override
        public float getInterpolation(float input)
        {
            if (input <= 0f) return 0f;
            if (input >= 1f) return 1f;
            float val = raw(input);
            if (input > 0.9f)
            {
                float blend = (input - 0.9f) / 0.1f;
                return val * (1f - blend) + 1.0f * blend;
            }
            return endValue != 0f ? (val / endValue) * (1f - (1f - endValue) * (1f - input)) : val;
        }
    }

    private static float dp(Context ctx, float v)
    {
        return v * ctx.getResources().getDisplayMetrics().density;
    }

    public static void attachLiquidPress(View view)
    {
        attachLiquidPress(view, 0.94f, true);
    }

    public static void attachLiquidPress(View view, float pressedScale, boolean haptic)
    {
        if (view == null) return;
        view.setOnTouchListener((v, event) ->
        {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN)
            {
                v.animate().cancel();
                // iOS 26 liquid-glass squish: slightly wider horizontally while compressing vertically
                float squishX = Math.min(1.035f, pressedScale + 0.055f);
                float squishY = Math.max(0.84f, pressedScale - 0.015f);
                v.animate()
                    .scaleX(squishX)
                    .scaleY(squishY)
                    .alpha(0.92f)
                    .setDuration(110)
                    .setInterpolator(FLUID_DECEL)
                    .start();
                if (haptic)
                {
                    try { v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); } catch (Throwable ignored) {}
                }
            }
            else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL)
            {
                v.animate().cancel();
                v.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .alpha(1f)
                    .setDuration(420)
                    .setInterpolator(SPRING_LIQUID_JELLY)
                    .start();
            }
            return false;
        });
    }

    public static void animatePopShow(View view)
    {
        if (view == null) return;
        if (view.getVisibility() == View.VISIBLE && view.getAlpha() > 0.95f && view.getScaleX() > 0.95f)
            return;

        view.animate().cancel();
        view.setVisibility(View.VISIBLE);
        view.setScaleX(0.62f);
        view.setScaleY(0.62f);
        view.setAlpha(0f);
        view.animate()
            .scaleX(1f)
            .scaleY(1f)
            .alpha(1f)
            .setDuration(290)
            .setInterpolator(SPRING_BOUNCY)
            .withLayer()
            .setListener(null)
            .start();
    }

    public static void animatePopHide(View view)
    {
        if (view == null || view.getVisibility() == View.GONE) return;

        view.animate().cancel();
        view.animate()
            .scaleX(0.65f)
            .scaleY(0.65f)
            .alpha(0f)
            .setDuration(140)
            .setInterpolator(FLUID_EXIT)
            .withLayer()
            .setListener(new AnimatorListenerAdapter()
            {
                private boolean cancelled = false;

                @Override
                public void onAnimationCancel(Animator animation)
                {
                    cancelled = true;
                    view.animate().setListener(null);
                }

                @Override
                public void onAnimationEnd(Animator animation)
                {
                    view.animate().setListener(null);
                    if (!cancelled)
                    {
                        view.setVisibility(View.GONE);
                        view.setScaleX(1f);
                        view.setScaleY(1f);
                        view.setAlpha(1f);
                    }
                }
            })
            .start();
    }

    public static void animateSendButtonPop(View btn)
    {
        if (btn == null) return;
        float k = intensityScale();
        btn.animate().cancel();
        btn.setScaleX(0.70f);
        btn.setScaleY(0.70f);
        btn.setRotation(-12f * k);
        btn.animate()
            .scaleX(1f)
            .scaleY(1f)
            .rotation(0f)
            .setDuration(310)
            .setInterpolator(SPRING_BOUNCY)
            .withLayer()
            .setListener(null)
            .start();
    }

    public static void animateTabBounce(View view)
    {
        if (view == null) return;
        float k = intensityScale();
        view.animate().cancel();
        view.setScaleX(0.80f);
        view.setScaleY(0.80f);
        view.setTranslationY(-dp(view.getContext(), 5f * k));
        view.animate()
            .scaleX(1f)
            .scaleY(1f)
            .translationY(0f)
            .setDuration(380)
            .setInterpolator(SPRING_BOUNCY)
            .withLayer()
            .setListener(null)
            .start();
    }

    /**
     * Expressive iOS-style pivot-anchored spring bubble launch for brand-new messages
     * (directional slide + scale + micro-tilt settling to 0 deg, never flashes to 0 alpha).
     */
    public static void animateChatBubbleLaunch(View row, boolean isOutgoing)
    {
        if (row == null) return;
        float k = intensityScale();
        float startX = dp(row.getContext(), (isOutgoing ? 24f : -24f) * k);
        float startY = dp(row.getContext(), 26f * k);
        float startScale = Math.max(0.82f, 1f - 0.12f * k);
        float startRot = (isOutgoing ? 1.8f : -1.8f) * k;

        row.animate().cancel();
        if (row.getWidth() > 0 && row.getHeight() > 0)
        {
            row.setPivotX(isOutgoing ? row.getWidth() * 0.88f : row.getWidth() * 0.12f);
            row.setPivotY(row.getHeight() * 0.85f);
        }
        row.setTranslationX(startX);
        row.setTranslationY(startY);
        row.setScaleX(startScale);
        row.setScaleY(startScale);
        row.setRotation(startRot);
        row.setAlpha(0.32f);
        row.animate()
            .translationX(0f)
            .translationY(0f)
            .scaleX(1f)
            .scaleY(1f)
            .rotation(0f)
            .alpha(1f)
            .setDuration(350)
            .setInterpolator(SPRING_BOUNCY)
            .withLayer()
            .setListener(new AnimatorListenerAdapter()
            {
                @Override
                public void onAnimationCancel(Animator animation)
                {
                    resetTransformClean(row);
                    row.animate().setListener(null);
                }

                @Override
                public void onAnimationEnd(Animator animation)
                {
                    resetTransformClean(row);
                    row.animate().setListener(null);
                }
            })
            .start();
    }

    /**
     * Visibly fluid 120Hz spring scroll wave — triggered strictly during active scrolling
     * (scrollState != 0) with GPU hardware layer and exact transform cleanup on end/cancel.
     */
    public static void animateListRowScroll(View row, boolean fromTop)
    {
        if (row == null) return;
        float k = intensityScale();
        float dist = (fromTop ? -26f : 30f) * k;
        float startScale = Math.max(0.91f, 1f - 0.055f * k);

        row.animate().cancel();
        row.setTranslationY(dp(row.getContext(), dist));
        row.setScaleX(startScale);
        row.setScaleY(startScale);
        row.setAlpha(0.68f);
        row.animate()
            .translationY(0f)
            .scaleX(1f)
            .scaleY(1f)
            .alpha(1f)
            .setDuration(290)
            .setInterpolator(SPRING_GENTLE)
            .withLayer()
            .setListener(new AnimatorListenerAdapter()
            {
                @Override
                public void onAnimationCancel(Animator animation)
                {
                    resetTransformClean(row);
                    row.animate().setListener(null);
                }

                @Override
                public void onAnimationEnd(Animator animation)
                {
                    resetTransformClean(row);
                    row.animate().setListener(null);
                }
            })
            .start();
    }

    /**
     * Silky spring pop-enter for native Zalo dialogs & bottom sheets.
     */
    public static void animateDialogPopEnter(View decorOrContent)
    {
        if (decorOrContent == null) return;
        if (Boolean.TRUE.equals(decorOrContent.getTag(TAG_CUSTOM_GLASS_SHEET))) return;
        float k = intensityScale();
        float startScale = Math.max(0.88f, 1f - 0.08f * k);
        float startY = dp(decorOrContent.getContext(), 18f * k);

        decorOrContent.animate().cancel();
        decorOrContent.setScaleX(startScale);
        decorOrContent.setScaleY(startScale);
        decorOrContent.setTranslationY(startY);
        decorOrContent.setAlpha(0f);
        decorOrContent.animate()
            .scaleX(1f)
            .scaleY(1f)
            .translationY(0f)
            .alpha(1f)
            .setDuration(300)
            .setInterpolator(SPRING_SNAPPY)
            .withLayer()
            .setListener(new AnimatorListenerAdapter()
            {
                @Override
                public void onAnimationCancel(Animator animation)
                {
                    resetTransformClean(decorOrContent);
                    decorOrContent.animate().setListener(null);
                }

                @Override
                public void onAnimationEnd(Animator animation)
                {
                    resetTransformClean(decorOrContent);
                    decorOrContent.animate().setListener(null);
                }
            })
            .start();
    }

    /**
     * Elastic morph + micro-lift for bottom navigation tab selection.
     */
    public static void animateTabIconMorph(View tab, boolean selected)
    {
        if (tab == null) return;
        float k = intensityScale();
        tab.animate().cancel();
        if (selected)
        {
            tab.setScaleX(0.84f);
            tab.setScaleY(0.84f);
            tab.setTranslationY(-dp(tab.getContext(), 4.5f * k));
            tab.animate()
                .scaleX(1.04f)
                .scaleY(1.04f)
                .translationY(0f)
                .setDuration(360)
                .setInterpolator(SPRING_BOUNCY)
                .withLayer()
                .setListener(new AnimatorListenerAdapter()
                {
                    @Override
                    public void onAnimationEnd(Animator animation)
                    {
                        tab.animate().setListener(null);
                        tab.animate()
                            .scaleX(1f)
                            .scaleY(1f)
                            .setDuration(140)
                            .setInterpolator(FLUID_DECEL)
                            .start();
                    }
                })
                .start();
        }
        else
        {
            tab.animate()
                .scaleX(1f)
                .scaleY(1f)
                .translationY(0f)
                .setDuration(200)
                .setInterpolator(SPRING_SILKY)
                .setListener(null)
                .start();
        }
    }

    /**
     * Playful jelly pop + micro-wiggle for reactions, badges, and sticker picks.
     */
    public static void animateMessageReactionPop(View view)
    {
        if (view == null) return;
        float k = intensityScale();
        view.animate().cancel();
        view.setScaleX(0.45f);
        view.setScaleY(0.45f);
        view.setRotation(-10f * k);
        view.setAlpha(0.2f);
        view.animate()
            .scaleX(1f)
            .scaleY(1f)
            .rotation(0f)
            .alpha(1f)
            .setDuration(360)
            .setInterpolator(SPRING_POP)
            .withLayer()
            .setListener(new AnimatorListenerAdapter()
            {
                @Override
                public void onAnimationCancel(Animator animation)
                {
                    resetTransformClean(view);
                    view.animate().setListener(null);
                }

                @Override
                public void onAnimationEnd(Animator animation)
                {
                    resetTransformClean(view);
                    view.animate().setListener(null);
                }
            })
            .start();
    }

    /**
     * Tactile spring press highlight pulse without replacing an existing OnTouchListener.
     */
    public static void animatePressHighlight(View view)
    {
        if (view == null) return;
        float k = intensityScale();
        float dip = Math.max(0.91f, 1f - 0.05f * k);
        view.animate().cancel();
        view.animate()
            .scaleX(dip)
            .scaleY(dip)
            .alpha(0.88f)
            .setDuration(85)
            .setInterpolator(FLUID_DECEL)
            .withLayer()
            .setListener(new AnimatorListenerAdapter()
            {
                @Override
                public void onAnimationEnd(Animator animation)
                {
                    view.animate().setListener(null);
                    view.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .alpha(1f)
                        .setDuration(300)
                        .setInterpolator(SPRING_LIQUID_JELLY)
                        .start();
                }

                @Override
                public void onAnimationCancel(Animator animation)
                {
                    resetTransformClean(view);
                    view.animate().setListener(null);
                }
            })
            .start();
    }

    /**
     * Subtle specular shimmer pulse on glass surfaces & accent pills.
     */
    public static void animateGlassShimmer(View view)
    {
        if (view == null) return;
        float k = intensityScale();
        view.animate().cancel();
        view.animate()
            .alpha(Math.max(0.76f, 1f - 0.16f * k))
            .scaleX(1f + 0.015f * k)
            .scaleY(1f + 0.015f * k)
            .setDuration(150)
            .setInterpolator(FLUID_DECEL)
            .withLayer()
            .setListener(new AnimatorListenerAdapter()
            {
                @Override
                public void onAnimationEnd(Animator animation)
                {
                    view.animate().setListener(null);
                    view.animate()
                        .alpha(1f)
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(320)
                        .setInterpolator(SPRING_SILKY)
                        .start();
                }

                @Override
                public void onAnimationCancel(Animator animation)
                {
                    resetTransformClean(view);
                    view.animate().setListener(null);
                }
            })
            .start();
    }

    /**
     * Smooth GPU-layered horizontal slide + micro-scale entrance for pushed Zalo screens.
     */
    public static void animateScreenSlideEnter(View view)
    {
        if (view == null) return;
        float k = intensityScale();
        view.animate().cancel();
        view.setTranslationX(dp(view.getContext(), 32f * k));
        view.setScaleX(0.985f);
        view.setScaleY(0.985f);
        view.setAlpha(0.80f);
        view.animate()
            .translationX(0f)
            .scaleX(1f)
            .scaleY(1f)
            .alpha(1f)
            .setDuration(260)
            .setInterpolator(FLUID_DECEL)
            .withLayer()
            .setListener(new AnimatorListenerAdapter()
            {
                @Override
                public void onAnimationCancel(Animator animation)
                {
                    resetTransformClean(view);
                    view.animate().setListener(null);
                }

                @Override
                public void onAnimationEnd(Animator animation)
                {
                    resetTransformClean(view);
                    view.animate().setListener(null);
                }
            })
            .start();
    }

    private static void resetTransformClean(View v)
    {
        if (v == null) return;
        v.setTranslationX(0f);
        v.setTranslationY(0f);
        v.setScaleX(1f);
        v.setScaleY(1f);
        v.setRotation(0f);
        v.setAlpha(1f);
    }

    /**
     * Safe one-shot staggered wave cascade when opening the main conversation list.
     */
    public static void animateInitialCascade(View row, int index)
    {
        if (row == null) return;
        float k = intensityScale();
        long delay = Math.min(index, 9) * 28L;
        row.animate().cancel();
        row.setTranslationY(dp(row.getContext(), 24f * k));
        row.setScaleX(0.94f);
        row.setScaleY(0.94f);
        row.setAlpha(0.25f);
        row.animate()
            .translationY(0f)
            .scaleX(1f)
            .scaleY(1f)
            .alpha(1f)
            .setStartDelay(delay)
            .setDuration(330)
            .setInterpolator(SPRING_GENTLE)
            .withLayer()
            .setListener(null)
            .start();
    }

    public static void animateSpringIn(View view, float fromTranslateYDp, float fromScale, long durationMs, long delayMs)
    {
        if (view == null) return;
        float k = intensityScale();
        view.animate().cancel();
        view.setTranslationY(dp(view.getContext(), fromTranslateYDp * k));
        view.setScaleX(fromScale);
        view.setScaleY(fromScale);
        view.setAlpha(0f);
        view.animate()
            .translationY(0f)
            .scaleX(1f)
            .scaleY(1f)
            .alpha(1f)
            .setStartDelay(delayMs)
            .setDuration(durationMs)
            .setInterpolator(SPRING_GENTLE)
            .withLayer()
            .setListener(null)
            .start();
    }

    public static void animateSheetEnter(Dialog dialog, View sheetRoot, int targetBlurRadius)
    {
        if (sheetRoot == null) return;
        sheetRoot.setTag(TAG_CUSTOM_GLASS_SHEET, Boolean.TRUE);
        if (dialog != null && dialog.getWindow() != null && dialog.getWindow().getDecorView() != null)
        {
            dialog.getWindow().getDecorView().setTag(TAG_CUSTOM_GLASS_SHEET, Boolean.TRUE);
        }

        Context ctx = sheetRoot.getContext();
        float startY = dp(ctx, 56f * intensityScale());

        sheetRoot.setTranslationY(startY);
        sheetRoot.setScaleX(0.95f);
        sheetRoot.setScaleY(0.95f);
        sheetRoot.setAlpha(0f);

        sheetRoot.animate()
            .translationY(0f)
            .scaleX(1f)
            .scaleY(1f)
            .alpha(1f)
            .setDuration(360)
            .setInterpolator(SPRING_GENTLE)
            .withLayer()
            .start();

        if (dialog != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && targetBlurRadius > 0)
        {
            Window w = dialog.getWindow();
            if (w != null)
            {
                ValueAnimator blurAnim = ValueAnimator.ofInt(0, targetBlurRadius);
                blurAnim.setDuration(240);
                blurAnim.setInterpolator(FLUID_DECEL);
                blurAnim.addUpdateListener(anim ->
                {
                    try
                    {
                        if (!dialog.isShowing()) return;
                        WindowManager.LayoutParams lp = w.getAttributes();
                        lp.setBlurBehindRadius((int) anim.getAnimatedValue());
                        w.setAttributes(lp);
                    }
                    catch (Throwable ignored) {}
                });
                blurAnim.start();
            }
        }
    }

    public static void animateSheetDismiss(Dialog dialog, View sheetRoot, int currentBlurRadius)
    {
        if (dialog == null || !dialog.isShowing()) return;
        if (sheetRoot == null)
        {
            dialog.dismiss();
            return;
        }

        if (Boolean.TRUE.equals(sheetRoot.getTag(0x7F0A9901))) return;
        sheetRoot.setTag(0x7F0A9901, Boolean.TRUE);

        Context ctx = sheetRoot.getContext();
        float endY = dp(ctx, 48f);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && currentBlurRadius > 0)
        {
            Window w = dialog.getWindow();
            if (w != null)
            {
                ValueAnimator blurAnim = ValueAnimator.ofInt(currentBlurRadius, 0);
                blurAnim.setDuration(160);
                blurAnim.setInterpolator(FLUID_EXIT);
                blurAnim.addUpdateListener(anim ->
                {
                    try
                    {
                        if (!dialog.isShowing()) return;
                        WindowManager.LayoutParams lp = w.getAttributes();
                        lp.setBlurBehindRadius((int) anim.getAnimatedValue());
                        w.setAttributes(lp);
                    }
                    catch (Throwable ignored) {}
                });
                blurAnim.start();
            }
        }

        sheetRoot.animate().cancel();
        sheetRoot.animate()
            .translationY(endY)
            .scaleX(0.96f)
            .scaleY(0.96f)
            .alpha(0f)
            .setDuration(180)
            .setInterpolator(FLUID_EXIT)
            .withLayer()
            .setListener(new AnimatorListenerAdapter()
            {
                @Override
                public void onAnimationEnd(Animator animation)
                {
                    try
                    {
                        if (dialog.isShowing()) dialog.dismiss();
                    }
                    catch (Throwable ignored) {}
                }
            })
            .start();
    }

    public static void attachSwipeToDismiss(View dragZone, View sheetRoot, Runnable onDismiss)
    {
        if (dragZone == null || sheetRoot == null) return;
        final float dismissThreshold = dp(sheetRoot.getContext(), 72f);

        final VelocityTracker[] trackerRef = {null};
        dragZone.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener()
        {
            @Override public void onViewAttachedToWindow(View v) {}
            @Override
            public void onViewDetachedFromWindow(View v)
            {
                if (trackerRef[0] != null)
                {
                    trackerRef[0].recycle();
                    trackerRef[0] = null;
                }
            }
        });

        dragZone.setOnTouchListener(new View.OnTouchListener()
        {
            private float startRawY = 0f;
            private float currentDy = 0f;

            @Override
            public boolean onTouch(View v, MotionEvent event)
            {
                switch (event.getActionMasked())
                {
                    case MotionEvent.ACTION_DOWN:
                        startRawY = event.getRawY();
                        currentDy = 0f;
                        if (trackerRef[0] != null) trackerRef[0].recycle();
                        trackerRef[0] = VelocityTracker.obtain();
                        trackerRef[0].addMovement(event);
                        sheetRoot.animate().cancel();
                        return true;

                    case MotionEvent.ACTION_MOVE:
                        if (trackerRef[0] != null) trackerRef[0].addMovement(event);
                        float dy = event.getRawY() - startRawY;
                        currentDy = dy;
                        if (dy >= 0f)
                        {
                            sheetRoot.setTranslationY(dy);
                            float progress = Math.min(1f, dy / (dismissThreshold * 3.2f));
                            sheetRoot.setAlpha(1f - progress * 0.35f);
                        }
                        else
                        {
                            float damped = (float) (-Math.pow(-dy, 0.72));
                            sheetRoot.setTranslationY(damped);
                        }
                        return true;

                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        float velY = 0f;
                        if (trackerRef[0] != null)
                        {
                            trackerRef[0].computeCurrentVelocity(1000);
                            velY = trackerRef[0].getYVelocity();
                            trackerRef[0].recycle();
                            trackerRef[0] = null;
                        }
                        if (currentDy > dismissThreshold || velY > 900f)
                        {
                            if (onDismiss != null) onDismiss.run();
                        }
                        else
                        {
                            sheetRoot.animate()
                                .translationY(0f)
                                .alpha(1f)
                                .setDuration(280)
                                .setInterpolator(SPRING_SNAPPY)
                                .setListener(null)
                                .start();
                        }
                        return true;
                }
                return false;
            }
        });
    }
}
