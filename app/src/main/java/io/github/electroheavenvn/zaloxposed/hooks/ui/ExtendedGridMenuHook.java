package io.github.electroheavenvn.zaloxposed.hooks.ui;

import android.util.SparseArray;

import io.github.electroheavenvn.zaloxposed.hooks.BaseHook;
import io.github.electroheavenvn.zaloxposed.utilities.Config;
import io.github.electroheavenvn.zaloxposed.utilities.Logger;

import org.json.JSONArray;
import org.json.JSONObject;
import org.luckypray.dexkit.query.FindMethod;
import org.luckypray.dexkit.query.enums.StringMatchType;
import org.luckypray.dexkit.query.matchers.MethodMatcher;
import org.luckypray.dexkit.result.MethodData;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

public class ExtendedGridMenuHook extends BaseHook
{
    @Override
    public void hook() throws Throwable
    {
        // Avoid installing a global bootclasspath JSONObject.optJSONObject hook unless enabled
        if (!Config.getEnableExtendedGridMenu())
            return;
        List<Method> targetMethods = cachedMethods("hook.extGrid.main", b -> b.findMethod(FindMethod.create()
            .matcher(MethodMatcher.create()
                .modifiers(Modifier.PUBLIC | Modifier.FINAL)
                .paramCount(8)
                .addUsingString("CHAT_TYPO_FEATURE_ENABLE", StringMatchType.Equals)
            )));
        if (targetMethods.isEmpty())
        {
            Logger.e("ExtendedGridMenuHook target method not found");
            return;
        }
        Class<?> clazz = targetMethods.get(0).getDeclaringClass();
        final List<Method> resolvedSparseMethods = new ArrayList<>();
        for (Method m : cachedMethods("hook.extGrid.sparse", b -> b.findMethod(FindMethod.create()
            .matcher(MethodMatcher.create()
                .modifiers(Modifier.PUBLIC | Modifier.FINAL)
                .paramCount(0)
                .returnType("android.util.SparseArray")
                .declaredClass(clazz)
            ))))
        {
            try
            {
                m.setAccessible(true);
                resolvedSparseMethods.add(m);
            }
            catch (Throwable ignored) {}
        }
        for (Method method : targetMethods)
        {
            Logger.i("Hooking: " + method);
            module.hook(method).intercept(chain ->
            {
                if (!Config.getEnableExtendedGridMenu())
                    return chain.proceed();
                Object result = chain.proceed();
                if (result != null)
                    return result;
                int num = (int) chain.getArg(0);
                for (Method spareArrM : resolvedSparseMethods)
                {
                    SparseArray<?> arr = (SparseArray<?>) spareArrM.invoke(chain.getThisObject());
                    if (arr == null) continue;
                    Object elem = arr.get(num, null);
                    if (elem != null)
                        return elem;
                }
                return null;
            });
        }
        Method method = JSONObject.class.getMethod("optJSONObject", String.class);
        Logger.i("Hooking: " + method);
        module.hook(method).intercept(chain ->
        {
            String key = (String) chain.getArg(0);
            if (!"chat_1_1".equals(key) && !"chat_group".equals(key) && !"community".equals(key))
                return chain.proceed();
            if (!Config.getEnableExtendedGridMenu())
                return chain.proceed();
            StackTraceElement[] stackTrace = Thread.currentThread().getStackTrace();
            boolean calledFromClazz = false;
            String targetClsName = clazz.getName();
            for (StackTraceElement element : stackTrace)
            {
                if (targetClsName.equals(element.getClassName()))
                {
                    calledFromClazz = true;
                    break;
                }
            }
            if (!calledFromClazz)
                return chain.proceed();
            JSONObject obj = (JSONObject) chain.proceed();
            if (obj == null)
                obj = new JSONObject();
            JSONObject attach = obj.optJSONObject("attach");
            if (attach == null)
                attach = new JSONObject();
            JSONArray sectionMore = attach.optJSONArray("section_more");
            if (sectionMore == null)
                sectionMore = new JSONArray();
            java.util.HashSet<Integer> existing = new java.util.HashSet<>();
            for (int i = 0; i < sectionMore.length(); i++)
            {
                int v = sectionMore.optInt(i, Integer.MIN_VALUE);
                if (v != Integer.MIN_VALUE) existing.add(v);
            }
            for (int i = 1; i <= 50; i++)
            {
                if (existing.add(i)) sectionMore.put(i);
            }
            boolean isChatDirect = "chat_1_1".equals(key);
            if (existing.add(101)) sectionMore.put(101);
            if (isChatDirect)
            {
                if (existing.add(102)) sectionMore.put(102);
            }
            else
            {
                if (existing.add(104)) sectionMore.put(104);
                if (existing.add(105)) sectionMore.put(105);
            }
            attach.put("section_more", sectionMore);
            obj.put("attach", attach);
            return obj;
        });
    }
}