package io.github.electroheavenvn.zaloxposed.hooks.permanent;

import io.github.electroheavenvn.zaloxposed.hooks.BaseHook;
import io.github.electroheavenvn.zaloxposed.utilities.Logger;
import io.github.electroheavenvn.zaloxposed.utilities.Utils;

import org.luckypray.dexkit.query.FindMethod;
import org.luckypray.dexkit.query.enums.StringMatchType;
import org.luckypray.dexkit.query.matchers.MethodMatcher;
import org.luckypray.dexkit.result.MethodData;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;

public class EnableSetNicknameInGroupHook extends BaseHook
{
    @Override
    public void hook() throws Throwable
    {
        Class<?> cfgClass = Utils.GetConfigClass();
        if (cfgClass == null)
        {
            Logger.e("EnableSetNicknameInGroupHook: config class unavailable");
            return;
        }
        List<Method> targets = cachedMethods("hook.enableNickname", b -> b.findMethod(FindMethod.create()
            .matcher(MethodMatcher.create()
                .declaredClass(cfgClass)
                .modifiers(Modifier.PUBLIC | Modifier.STATIC)
                .returnType("int")
                .paramCount(0)
                .addUsingString("ENABLE_NICKNAME_IN_GROUP", StringMatchType.Equals)
            )));
        for (Method method : targets)
        {
            Logger.i("Hooking: " + method);
            module.hook(method).intercept(chain -> 1);
        }
    }
}