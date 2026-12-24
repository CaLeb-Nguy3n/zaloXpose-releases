package io.github.electroheavenvn.zaloxposed.hooks.permanent;

import io.github.electroheavenvn.zaloxposed.hooks.BaseHook;
import io.github.electroheavenvn.zaloxposed.utilities.Config;
import io.github.electroheavenvn.zaloxposed.utilities.Logger;

import java.lang.reflect.Method;

public class DisableDohHook extends BaseHook
{
    @Override
    public void hook() throws Throwable
    {
        Class<?> clazz = Class.forName("com.zing.zalocore.connection.socket.NativeSocket", false, classLoader);
        Method method = clazz.getDeclaredMethod("nativeSetDohUrl", String.class);
        Logger.i("Hooking: " + method);
        module.hook(method).intercept(chain ->
        {
            if (Config.getEnableDoh())
                return chain.proceed();
            return null;
        });
    }
}