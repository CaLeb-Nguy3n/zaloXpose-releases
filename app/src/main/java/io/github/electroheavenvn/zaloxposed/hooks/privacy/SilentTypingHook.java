package io.github.electroheavenvn.zaloxposed.hooks.privacy;

import io.github.electroheavenvn.zaloxposed.hooks.BaseHook;
import io.github.electroheavenvn.zaloxposed.utilities.Config;
import io.github.electroheavenvn.zaloxposed.utilities.HookDescriptorCache;
import io.github.electroheavenvn.zaloxposed.utilities.HookHealthRegistry;
import io.github.electroheavenvn.zaloxposed.utilities.Logger;

import org.luckypray.dexkit.query.FindMethod;
import org.luckypray.dexkit.query.enums.StringMatchType;
import org.luckypray.dexkit.query.matchers.MethodMatcher;
import org.luckypray.dexkit.result.MethodData;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

public class SilentTypingHook extends BaseHook
{
    @Override
    public void hook() throws Throwable
    {
        List<Method> targets = cachedMethods("hook.silentTyping", b -> b.findMethod(FindMethod.create()
            .matcher(MethodMatcher.create()
                .modifiers(Modifier.PUBLIC | Modifier.FINAL)
                .returnType("void")
                .paramCount(4)
                .paramTypes("java.lang.String", "int", "boolean", "boolean")
                .addUsingString("MessageRepository", StringMatchType.Equals)
                .addUsingNumber(10000)
                .addUsingNumber(3000)
                .addUsingNumber(3600001)
            )));
        if (targets.isEmpty())
        {
            Logger.e("Target method not found");
            HookHealthRegistry.report("silent_typing", "Ẩn trạng thái đang nhập", "Silent Typing", false, "Method not found");
            return;
        }
        int hooked = 0;
        for (Method method : targets)
        {
            Logger.i("Hooking: " + method);
            module.hook(method).intercept(chain ->
            {
                if (Config.getEnableSilentTyping())
                    return null;
                return chain.proceed();
            });
            hooked++;
        }
        HookHealthRegistry.report("silent_typing", "Ẩn trạng thái đang nhập", "Silent Typing", hooked > 0, hooked + " target(s)");
    }
}
