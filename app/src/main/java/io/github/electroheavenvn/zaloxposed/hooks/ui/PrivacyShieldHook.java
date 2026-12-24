package io.github.electroheavenvn.zaloxposed.hooks.ui;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import io.github.electroheavenvn.zaloxposed.hooks.BaseHook;
import io.github.electroheavenvn.zaloxposed.ui.SecurityLockHelper;
import io.github.electroheavenvn.zaloxposed.utilities.Config;
import io.github.electroheavenvn.zaloxposed.utilities.LiquidGlassKit;
import io.github.electroheavenvn.zaloxposed.utilities.Logger;
import io.github.electroheavenvn.zaloxposed.utilities.MotionKit;

import java.lang.reflect.Method;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Hardware-accelerated Privacy Shield for Zalo.
 * - Long-press the top ActionBar to toggle Privacy Shield on/off.
 * - Blurs visible chat messages and conversation list previews via Android 12+ RenderEffect.
 * - Touch and hold any blurred row to peek at just that message, re-blurring on release.
 */
public class PrivacyShieldHook extends BaseHook
{
    private static final int ID_PRIVACY_PILL = 0x7F0A9930;
    private static final int TAG_ACTIONBAR_WIRED = 0x7F0A9931;
    private static final int TAG_ROW_WIRED = 0x7F0A9932;

    private static volatile boolean shieldActive = false;
    private static final Set<View> trackedRows = Collections.newSetFromMap(new WeakHashMap<>());

    public static boolean isShieldActive()
    {
        return shieldActive;
    }

    public static void toggleFromUi(Context context, Runnable onToggled)
    {
        if (!shieldActive)
        {
            setShieldState(null, context, true);
            if (onToggled != null) onToggled.run();
            return;
        }
        if (Config.getAppLockEnabled() && Config.getAppLockProtectPrivacyShield())
        {
            Activity act = unwrapActivity(context);
            if (act == null || act.isFinishing() || act.isDestroyed()) return;
            SecurityLockHelper.requireUnlock(act, () ->
            {
                setShieldState(null, act, false);
                if (onToggled != null) onToggled.run();
            });
            return;
        }
        setShieldState(null, context, false);
        if (onToggled != null) onToggled.run();
    }

    @Override
    public void hook() throws Throwable
    {
        if (Config.getEnablePrivacyShield() && Config.getPrivacyShieldPersist())
        {
            shieldActive = Config.getPrivacyShieldActive();
        }
        hookActionBarToggle();
        hookChatRowBlur();
        hookConversationListBlur();
    }

    private void hookActionBarToggle()
    {
        try
        {
            Class<?> actionBarClass = Class.forName("com.zing.zalo.zview.actionbar.ActionBar", false, classLoader);
            Method target = null;
            try
            {
                target = actionBarClass.getDeclaredMethod("onAttachedToWindow");
            }
            catch (NoSuchMethodException ignored)
            {
                for (Method m : actionBarClass.getDeclaredMethods())
                {
                    if (m.getName().equals("onLayout") && m.getParameterCount() == 5)
                    {
                        target = m;
                        break;
                    }
                }
            }
            if (target == null) return;

            Logger.i("PrivacyShieldHook: Hooking ActionBar toggle -> " + target);
            module.hook(target).intercept(chain ->
            {
                Object res = chain.proceed();
                if (!Config.getEnablePrivacyShield()) return res;

                Object self = chain.getThisObject();
                if (self instanceof View bar && bar.getTag(TAG_ACTIONBAR_WIRED) == null)
                {
                    bar.setTag(TAG_ACTIONBAR_WIRED, Boolean.TRUE);
                    bar.setLongClickable(true);
                    bar.setOnLongClickListener(v ->
                    {
                        if (!Config.getEnablePrivacyShield()) return false;
                        try { v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); } catch (Throwable ignored) {}
                        toggleShield(v);
                        return true;
                    });
                    if (shieldActive)
                    {
                        bar.post(() -> updateFloatingIndicator(bar));
                    }
                }
                return res;
            });
        }
        catch (Throwable t)
        {
            Logger.e(t);
        }
    }

    private void hookChatRowBlur()
    {
        try
        {
            Class<?> chatRowClass = Class.forName("com.zing.zalo.ui.chat.chatrow.ChatRow", false, classLoader);
            boolean hookedBinder = false;
            // Zalo 26.11.02 binds rows via setMessage(Lry3;) / f2(Lry3;Ldx3;Z); q2 is only download-retry status!
            for (Method m : chatRowClass.getDeclaredMethods())
            {
                String name = m.getName();
                int pc = m.getParameterCount();
                if (("setMessage".equals(name) && pc == 1)
                    || ("f2".equals(name) && pc == 3 && m.getParameterTypes()[2].equals(boolean.class))
                    || ("q2".equals(name) && pc == 2 && m.getParameterTypes()[1].equals(boolean.class)))
                {
                    module.hook(m).intercept(chain ->
                    {
                        Object res = chain.proceed();
                        if (chain.getThisObject() instanceof View row)
                        {
                            registerRow(row);
                        }
                        return res;
                    });
                    hookedBinder = true;
                }
            }
            if (!hookedBinder)
            {
                Logger.e("PrivacyShieldHook: no ChatRow binder found");
            }

            Method dispatchTouch = chatRowClass.getDeclaredMethod("dispatchTouchEvent", MotionEvent.class);
            module.hook(dispatchTouch).setPriority(20).intercept(chain ->
            {
                if (shieldActive && chain.getThisObject() instanceof View row)
                {
                    registerRow(row);
                    MotionEvent ev = (MotionEvent) chain.getArg(0);
                    handlePeekTouch(row, ev);
                }
                return chain.proceed();
            });
        }
        catch (Throwable t)
        {
            Logger.e(t);
        }
    }

    private void hookConversationListBlur()
    {
        try
        {
            Class<?> msgModuleClass = Class.forName("com.zing.zalo.ui.moduleview.message.NormalMsgModuleView", false, classLoader);
            Method target = null;
            for (Method m : msgModuleClass.getDeclaredMethods())
            {
                if (m.getName().equals("onDraw") && m.getParameterCount() == 1)
                {
                    target = m;
                    break;
                }
            }
            if (target == null)
            {
                for (Method m : msgModuleClass.getDeclaredMethods())
                {
                    if (m.getName().equals("onLayout") && m.getParameterCount() == 5)
                    {
                        target = m;
                        break;
                    }
                }
            }
            if (target != null)
            {
                Logger.i("PrivacyShieldHook: Hooking NormalMsgModuleView -> " + target);
                module.hook(target).intercept(chain ->
                {
                    if (chain.getThisObject() instanceof View row && row.getTag(TAG_ROW_WIRED) == null)
                    {
                        row.setTag(TAG_ROW_WIRED, Boolean.TRUE);
                        registerRow(row);
                    }
                    return chain.proceed();
                });
            }
        }
        catch (Throwable t)
        {
            Logger.e(t);
        }
    }

    private static void registerRow(View row)
    {
        synchronized (trackedRows)
        {
            trackedRows.add(row);
        }
        if (shieldActive)
        {
            applyBlurState(row, true);
        }
    }

    private static void handlePeekTouch(View row, MotionEvent ev)
    {
        if (ev == null) return;
        if (Config.getAppLockEnabled() && Config.getAppLockProtectPrivacyShield())
        {
            // Fail closed: block peek whenever App Lock protects Privacy Shield
            Context ctx = row != null ? row.getContext() : null;
            if (ctx == null || SecurityLockHelper.isLockActive(ctx))
            {
                return;
            }
        }
        int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN)
        {
            applyBlurState(row, false);
            row.animate().scaleX(1.015f).scaleY(1.015f).setDuration(140).setInterpolator(MotionKit.FLUID_DECEL).start();
        }
        else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL)
        {
            applyBlurState(row, shieldActive);
            row.animate().scaleX(1f).scaleY(1f).setDuration(220).setInterpolator(MotionKit.SPRING_SNAPPY).start();
        }
    }

    private static void toggleShield(View anchorView)
    {
        Context ctx = anchorView != null ? anchorView.getContext() : null;
        if (!shieldActive)
        {
            setShieldState(anchorView, ctx, true);
            return;
        }
        if (Config.getAppLockEnabled() && Config.getAppLockProtectPrivacyShield())
        {
            Activity activity = unwrapActivity(ctx);
            if (activity == null || activity.isFinishing() || activity.isDestroyed())
                return;
            SecurityLockHelper.requireUnlock(activity, () -> setShieldState(anchorView, activity, false));
            return;
        }
        setShieldState(anchorView, ctx, false);
    }

    private static void setShieldState(View anchorView, Context context, boolean active)
    {
        shieldActive = active;
        synchronized (trackedRows)
        {
            for (View row : trackedRows)
            {
                if (row != null) applyBlurState(row, shieldActive);
            }
        }
        Activity host = unwrapActivity(context != null ? context : (anchorView != null ? anchorView.getContext() : null));
        if (host != null && !host.isFinishing() && !host.isDestroyed() && host.getWindow() != null)
        {
            try
            {
                if (active)
                    host.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
                else if (Config.getDisableFlagSecure())
                    host.getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
            }
            catch (Throwable ignored) {}
        }
        if (anchorView != null)
            updateFloatingIndicator(anchorView);
        if (Config.getPrivacyShieldPersist())
            Config.setPrivacyShieldActive(active);
    }

    private static Activity unwrapActivity(Context context)
    {
        Context ctx = context;
        while (ctx instanceof ContextWrapper)
        {
            if (ctx instanceof Activity act)
                return act;
            ctx = ((ContextWrapper) ctx).getBaseContext();
        }
        return null;
    }

    private static void applyBlurState(View view, boolean blur)
    {
        if (view == null) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
        {
            try
            {
                view.setRenderEffect(blur
                    ? RenderEffect.createBlurEffect(22f, 22f, Shader.TileMode.CLAMP)
                    : null);
            }
            catch (Throwable ignored) {}
        }
        else
        {
            view.setAlpha(blur ? 0.08f : 1f);
        }
    }

    @SuppressLint("SetTextI18n")
    private static void updateFloatingIndicator(View anchorView)
    {
        try
        {
            View rootView = anchorView.getRootView();
            if (!(rootView instanceof ViewGroup decor)) return;

            View existing = decor.findViewById(ID_PRIVACY_PILL);
            if (!shieldActive)
            {
                if (existing != null)
                {
                    existing.animate()
                        .translationY(-LiquidGlassKit.dp(anchorView.getContext(), 20f))
                        .alpha(0f)
                        .setDuration(180)
                        .setInterpolator(MotionKit.FLUID_EXIT)
                        .withEndAction(() ->
                        {
                            try
                            {
                                if (existing.getParent() instanceof ViewGroup p) p.removeView(existing);
                            }
                            catch (Throwable ignored) {}
                        })
                        .start();
                }
                return;
            }

            if (existing != null) return;

            Context ctx = anchorView.getContext();
            TextView pill = new TextView(ctx);
            pill.setId(ID_PRIVACY_PILL);
            pill.setText("Chế độ riêng tư · Chạm để tắt");
            pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            pill.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            pill.setTextColor(LiquidGlassKit.textPrimary(ctx));
            pill.setGravity(Gravity.CENTER);
            pill.setPadding(
                LiquidGlassKit.dpInt(ctx, 16),
                LiquidGlassKit.dpInt(ctx, 8),
                LiquidGlassKit.dpInt(ctx, 16),
                LiquidGlassKit.dpInt(ctx, 8));
            pill.setBackground(LiquidGlassKit.createPillSurface(ctx, true));
            pill.setClickable(true);

            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            lp.topMargin = LiquidGlassKit.dpInt(ctx, 42);
            pill.setLayoutParams(lp);

            MotionKit.attachLiquidPress(pill, 0.93f, true);
            pill.setOnClickListener(v -> toggleShield(v));

            decor.addView(pill);
            MotionKit.animateSpringIn(pill, -18f, 0.90f, 320, 0);
        }
        catch (Throwable t)
        {
            Logger.e(t);
        }
    }
}
