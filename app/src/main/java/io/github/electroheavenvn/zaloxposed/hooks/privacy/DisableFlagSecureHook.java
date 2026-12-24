package io.github.electroheavenvn.zaloxposed.hooks.privacy;

import android.view.SurfaceView;
import android.view.Window;
import android.view.WindowManager;

import io.github.electroheavenvn.zaloxposed.hooks.BaseHook;
import io.github.electroheavenvn.zaloxposed.hooks.ui.PrivacyShieldHook;
import io.github.electroheavenvn.zaloxposed.ui.SecurityLockHelper;
import io.github.electroheavenvn.zaloxposed.utilities.Config;
import io.github.electroheavenvn.zaloxposed.utilities.Logger;

import java.lang.reflect.Method;

/**
 * Strips FLAG_SECURE from Zalo windows and SurfaceViews so screenshots and screen
 * recordings work in hidden chats, E2EE chats, and protected media viewers.
 */
public class DisableFlagSecureHook extends BaseHook
{
    @Override
    public void hook() throws Throwable
    {
        try
        {
            Method setFlags = Window.class.getDeclaredMethod("setFlags", int.class, int.class);
            Logger.i("DisableFlagSecureHook: Hooking Window.setFlags");
            module.hook(setFlags).intercept(chain ->
            {
                if (!Config.getDisableFlagSecure() || PrivacyShieldHook.isShieldActive() || SecurityLockHelper.isPinDialogActive() || SecurityLockHelper.isProtectedWindow(chain.getThisObject()))
                    return chain.proceed();
                int flags = (int) chain.getArg(0);
                int mask = (int) chain.getArg(1);
                if ((flags & WindowManager.LayoutParams.FLAG_SECURE) != 0)
                {
                    flags &= ~WindowManager.LayoutParams.FLAG_SECURE;
                    return chain.proceed(new Object[]{flags, mask});
                }
                return chain.proceed();
            });
        }
        catch (Throwable t)
        {
            Logger.e(t);
        }

        try
        {
            Method addFlags = Window.class.getDeclaredMethod("addFlags", int.class);
            module.hook(addFlags).intercept(chain ->
            {
                if (!Config.getDisableFlagSecure() || PrivacyShieldHook.isShieldActive() || SecurityLockHelper.isPinDialogActive() || SecurityLockHelper.isProtectedWindow(chain.getThisObject()))
                    return chain.proceed();
                int flags = (int) chain.getArg(0);
                if ((flags & WindowManager.LayoutParams.FLAG_SECURE) != 0)
                {
                    flags &= ~WindowManager.LayoutParams.FLAG_SECURE;
                    return chain.proceed(new Object[]{flags});
                }
                return chain.proceed();
            });
        }
        catch (Throwable t)
        {
            Logger.e(t);
        }

        try
        {
            Method setSecure = SurfaceView.class.getDeclaredMethod("setSecure", boolean.class);
            module.hook(setSecure).intercept(chain ->
            {
                if (Config.getDisableFlagSecure() && !PrivacyShieldHook.isShieldActive() && !SecurityLockHelper.isPinDialogActive() && Boolean.TRUE.equals(chain.getArg(0)))
                {
                    return chain.proceed(new Object[]{false});
                }
                return chain.proceed();
            });
        }
        catch (Throwable t)
        {
            Logger.e(t);
        }
    }
}
