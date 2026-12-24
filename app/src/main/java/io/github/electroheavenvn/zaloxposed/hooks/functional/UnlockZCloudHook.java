package io.github.electroheavenvn.zaloxposed.hooks.functional;

import io.github.electroheavenvn.zaloxposed.hooks.BaseHook;
import io.github.electroheavenvn.zaloxposed.utilities.Config;
import io.github.electroheavenvn.zaloxposed.utilities.Logger;

import org.luckypray.dexkit.query.FindMethod;
import org.luckypray.dexkit.query.enums.StringMatchType;
import org.luckypray.dexkit.query.matchers.FieldMatcher;
import org.luckypray.dexkit.query.matchers.MethodMatcher;
import org.luckypray.dexkit.result.MethodData;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;

public class UnlockZCloudHook extends BaseHook
{
    @Override
    public void hook() throws Throwable
    {
        List<Method> m1List = cachedMethods("hook.zcloud.plan", b -> b.findMethod(FindMethod.create()
            .matcher(MethodMatcher.create()
                .modifiers(Modifier.PUBLIC | Modifier.STATIC)
                .returnType("int")
                .paramCount(0)
                .addUsingString("ZALO_CLOUD_SUBSCRIPTION_PLAN_", StringMatchType.Equals)
            )));
        if (m1List.isEmpty())
        {
            Logger.e("Target method not found 1");
            return;
        }
        Method method = m1List.get(0);
        Class<?> clazz = method.getDeclaringClass();
        Logger.i("Hooking: " + method);
        module.hook(method).intercept(chain ->
        {
            if (!Config.getUnlockZCloud())
                return chain.proceed();
            return 0;
        });

        List<Method> m2List = cachedMethods("hook.zcloud.daysInt", b ->
        {
            List<MethodData> list = b.findMethod(FindMethod.create()
                .matcher(MethodMatcher.create()
                    .modifiers(Modifier.PUBLIC | Modifier.FINAL)
                    .returnType("int")
                    .paramCount(0)
                    .addUsingField(FieldMatcher.create().name("MILLISECONDS"))
                    .addInvoke(MethodMatcher.create().name("toDays"))
                    .declaredClass(clazz)
                ));
            if (list.isEmpty())
            {
                list = b.findMethod(FindMethod.create()
                    .matcher(MethodMatcher.create()
                        .modifiers(Modifier.PUBLIC | Modifier.FINAL)
                        .returnType("int")
                        .paramCount(0)
                        .addUsingNumber(86400000L)
                        .declaredClass(clazz)
                    ));
            }
            return list;
        });
        if (m2List.isEmpty())
        {
            Logger.e("Target method not found 2");
            return;
        }
        method = m2List.get(0);
        Logger.i("Hooking: " + method);
        module.hook(method).intercept(chain ->
        {
            if (!Config.getUnlockZCloud())
                return chain.proceed();
            return Integer.MAX_VALUE;
        });

        List<Method> m3List = cachedMethods("hook.zcloud.daysLong", b ->
        {
            List<MethodData> list = b.findMethod(FindMethod.create()
                .matcher(MethodMatcher.create()
                    .modifiers(Modifier.PUBLIC | Modifier.STATIC)
                    .returnType("long")
                    .paramCount(1)
                    .addUsingField(FieldMatcher.create().name("MILLISECONDS"))
                    .addUsingField(FieldMatcher.create().name("DAYS"))
                    .addInvoke(MethodMatcher.create().name("toDays"))
                    .declaredClass(clazz)
                ));
            if (list.isEmpty())
            {
                list = b.findMethod(FindMethod.create()
                    .matcher(MethodMatcher.create()
                        .modifiers(Modifier.PUBLIC | Modifier.STATIC)
                        .returnType("long")
                        .paramCount(1)
                        .paramTypes("boolean")
                        .addUsingNumber(86400000L)
                        .declaredClass(clazz)
                    ));
            }
            return list;
        });
        if (m3List.isEmpty())
        {
            Logger.e("Target method not found 3");
            return;
        }
        method = m3List.get(0);
        Logger.i("Hooking: " + method);
        module.hook(method).intercept(chain ->
        {
            if (!Config.getUnlockZCloud())
                return chain.proceed();
            return (long)Integer.MAX_VALUE;
        });

        List<Method> m4List = cachedMethods("hook.zcloud.bool1", b -> b.findMethod(FindMethod.create()
            .matcher(MethodMatcher.create()
                .modifiers(Modifier.PUBLIC | Modifier.FINAL)
                .returnType("boolean")
                .paramCount(0)
                .addUsingNumber(-1)
                .declaredClass(clazz)
            )));
        if (m4List.isEmpty())
        {
            Logger.e("Target method not found 4");
            return;
        }
        Method m4 = m4List.get(0);
        Logger.i("Hooking: " + m4);
        module.hook(m4).intercept(chain ->
        {
            if (!Config.getUnlockZCloud())
                return chain.proceed();
            return true;
        });

        final String m4Desc = io.github.electroheavenvn.zaloxposed.utilities.Utils.GetDescriptor(m4);
        List<Method> m5List = cachedMethods("hook.zcloud.bool2", b -> b.findMethod(FindMethod.create()
            .matcher(MethodMatcher.create()
                .modifiers(Modifier.PUBLIC | Modifier.FINAL)
                .returnType("boolean")
                .paramCount(0)
                .addCaller(m4Desc)
                .declaredClass(clazz)
            )));
        if (m5List.isEmpty())
        {
            Logger.e("Target method not found 5");
            return;
        }
        method = m5List.get(0);
        Logger.i("Hooking: " + method);
        module.hook(method).intercept(chain ->
        {
            if (!Config.getUnlockZCloud())
                return chain.proceed();
            return true;
        });

        List<Method> m6List = cachedMethods("hook.zcloud.setPlan", b -> b.findMethod(FindMethod.create()
            .matcher(MethodMatcher.create()
                .modifiers(Modifier.PUBLIC | Modifier.STATIC)
                .returnType("void")
                .paramCount(3)
                .paramTypes(null, "int", "int")
                .addUsingString("ZALO_CLOUD_SUBSCRIPTION_PLAN_", StringMatchType.Equals)
                .declaredClass(clazz)
            )));
        if (m6List.isEmpty())
        {
            Logger.e("Target method not found 6");
            return;
        }
        method = m6List.get(0);
        Logger.i("Hooking: " + method);
        module.hook(method).intercept(chain ->
        {
            if (!Config.getUnlockZCloud())
                return chain.proceed();
            return null;
        });

        List<Method> m7List = cachedMethods("hook.zcloud.objQuota", b -> b.findMethod(FindMethod.create()
            .matcher(MethodMatcher.create()
                .modifiers(Modifier.PUBLIC | Modifier.FINAL)
                .returnType("java.lang.Object")
                .paramCount(1)
                .declaredClass(clazz)
            )));
        if (m7List.isEmpty())
        {
            Logger.e("Target method not found 7");
            return;
        }
        for (Method method2 : m7List)
        {
            // Skip Kotlin suspend functions (Object fn(Continuation)) — returning Integer.MAX_VALUE causes ClassCastException
            Class<?>[] pt = method2.getParameterTypes();
            if (pt.length == 1 && pt[0].getName().contains("Continuation"))
                continue;
            Logger.i("Hooking: " + method2);
            module.hook(method2).intercept(chain ->
            {
                if (!Config.getUnlockZCloud())
                    return chain.proceed();
                return Integer.MAX_VALUE;
            });
        }
    }
}