package io.github.electroheavenvn.zaloxposed.hooks.permanent;

import io.github.electroheavenvn.zaloxposed.hooks.BaseHook;
import io.github.electroheavenvn.zaloxposed.utilities.Logger;

import org.luckypray.dexkit.query.FindClass;
import org.luckypray.dexkit.query.FindMethod;
import org.luckypray.dexkit.query.enums.StringMatchType;
import org.luckypray.dexkit.query.matchers.ClassMatcher;
import org.luckypray.dexkit.query.matchers.MethodMatcher;
import org.luckypray.dexkit.result.ClassData;
import org.luckypray.dexkit.result.MethodData;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;

public class EnableLabelHook extends BaseHook
{
    @Override
    public void hook() throws Throwable
    {
        Class<?> targetClass = cachedClass("hook.enableLabel.cls", b -> b.findClass(FindClass.create()
            .matcher(ClassMatcher.create()
                .modifiers(Modifier.PUBLIC | Modifier.FINAL)
                .addUsingString("init with uid=", StringMatchType.Equals)
            )));
        if (targetClass == null)
        {
            Logger.e("Target class not found");
            return;
        }
        List<Method> targets = cachedMethods("hook.enableLabel.cfg", b -> b.findMethod(FindMethod.create()
            .matcher(MethodMatcher.create()
                .declaredClass(targetClass)
                .modifiers(Modifier.PUBLIC | Modifier.STATIC | Modifier.FINAL)
                .returnType("int")
                .paramCount(2)
                .paramTypes("java.lang.String", "int")
            )));
        if (targets.isEmpty())
        {
            Logger.e("Target method not found");
            return;
        }
        for (Method cfgMethod : targets)
        {
            Logger.i("Hooking: " + cfgMethod);
            module.hook(cfgMethod).intercept(chain ->
            {
                String key = (String) chain.getArg(0);
                if ("features@comm4work@chat_label@enable_chat_filter".equals(key))
                    return 2;
                if ("features@comm4work@chat_label@enable_manage_tag".equals(key))
                    return 1;
                return chain.proceed();
            });
        }
    }
}
