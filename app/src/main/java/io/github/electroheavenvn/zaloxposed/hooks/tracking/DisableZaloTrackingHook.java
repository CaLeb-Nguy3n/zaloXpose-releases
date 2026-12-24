package io.github.electroheavenvn.zaloxposed.hooks.tracking;

import io.github.electroheavenvn.zaloxposed.hooks.BaseHook;
import io.github.electroheavenvn.zaloxposed.utilities.Config;
import io.github.electroheavenvn.zaloxposed.utilities.Logger;

import org.luckypray.dexkit.query.FindMethod;
import org.luckypray.dexkit.query.enums.StringMatchType;
import org.luckypray.dexkit.query.matchers.MethodMatcher;
import org.luckypray.dexkit.result.MethodData;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;

public class DisableZaloTrackingHook extends BaseHook
{
    @Override
    public void hook() throws Throwable
    {
        List<Method> targets = cachedMethods("hook.tracking.serviceMap", b -> b.findMethod(FindMethod.create()
            .matcher(MethodMatcher.create()
                .modifiers(Modifier.PUBLIC | Modifier.STATIC)
                .returnType("java.lang.String")
                .paramCount(1)
                .addUsingString("service_map", StringMatchType.Equals)
                .addUsingString("type=?", StringMatchType.Equals)
                .addUsingString("last_used ASC", StringMatchType.Equals)
                .addUsingString("http://", StringMatchType.Equals)
                .addUsingString("_id=?", StringMatchType.Equals)
            )));
        if (targets.isEmpty())
        {
            Logger.e("Target method not found");
            return;
        }
        for (Method m : targets)
        {
            Logger.i("Hooking: " + m);
            module.hook(m).intercept(chain ->
            {
                if (Config.getDisableZaloTracking())
                {
                    Object enumValue = chain.getArg(0);
                    if (enumValue instanceof Enum<?> e && "ZALO_LOG".equals(e.name()))
                        return "";
                }
                return chain.proceed();
            });
        }

        targets = cachedMethods("hook.tracking.multipartRun", b -> b.findMethod(FindMethod.create()
            .matcher(MethodMatcher.create()
                .modifiers(Modifier.PUBLIC | Modifier.FINAL)
                .returnType("void")
                .name("run")
                .paramCount(0)
                .addUsingString("\r\n--ZiNgMeEmAiL--\r\n", StringMatchType.Equals)
                .addUsingString("MIME-version", StringMatchType.Equals)
                .addUsingString("multipart/form-data; boundary=ZiNgMeEmAiL", StringMatchType.Equals)
                .addUsingString("--ZiNgMeEmAiL--\r\n", StringMatchType.Equals)
                .addUsingString("error_message", StringMatchType.Equals)
            )));
        if (targets.isEmpty())
        {
            Logger.e("Target method not found 2");
            return;
        }
        for (Method m : targets)
        {
            Logger.i("Hooking: " + m);
            module.hook(m).intercept(chain ->
            {
                if (Config.getDisableZaloTracking())
                {
                    Object thisObj = chain.getThisObject();
                    if (thisObj != null)
                    {
                        for (Field field : thisObj.getClass().getDeclaredFields())
                        {
                            if (Modifier.isStatic(field.getModifiers()))
                                continue;
                            field.setAccessible(true);
                            Object fv = field.get(thisObj);
                            if (fv != null && fv.toString().contains("/tracking-v3"))
                                return null;
                        }
                    }
                }
                return chain.proceed();
            });
        }
        targets = cachedMethods("hook.tracking.upload", b -> b.findMethod(FindMethod.create()
        .matcher(MethodMatcher.create()
            .modifiers(Modifier.PUBLIC | Modifier.FINAL)
            .returnType("void")
            .paramCount(4)
            .paramTypes(int.class, byte[].class, int.class, null)
            .addUsingString("/tracking", StringMatchType.Equals)
            .addUsingString("STR_URL_UPLOAD_ZALO_TRACKING_BY_TYPE_%d", StringMatchType.Equals)
        )));
        if (targets.isEmpty())
        {
            Logger.e("Target method not found 3");
            return;
        }
        for (Method m : targets)
        {
            Logger.i("Hooking: " + m);
            module.hook(m).intercept(chain ->
            {
                if (Config.getDisableZaloTracking())
                    return null;
                return chain.proceed();
            });
        }
        targets = cachedMethods("hook.tracking.qosUrl", b -> b.findMethod(FindMethod.create()
            .matcher(MethodMatcher.create()
                .modifiers(Modifier.PUBLIC | Modifier.STATIC)
                .returnType("java.lang.String")
                .paramCount(1)
                .addUsingString("/group/ads", StringMatchType.Equals)
                .addUsingString("/api/qos/uploadcalllog", StringMatchType.Equals)
                .addUsingString("/zpads/inboxnative/getads", StringMatchType.Equals)
                .addUsingString("/api/qos/zinstant", StringMatchType.Equals)
                .addUsingString("/api/qos/uploaddetaillog", StringMatchType.Equals)
                .addUsingString("/api/qos/uploadactionlog", StringMatchType.Equals)
                .addUsingString("/api/qos/uploadv3", StringMatchType.Equals)
                .addUsingString("/api/qos/uploadv2", StringMatchType.Equals)
                .addUsingString("/zalocloudqos", StringMatchType.Equals)
                .addUsingString("/uploadservicepublic", StringMatchType.Equals)
                .addUsingString("/tracking", StringMatchType.Equals)
            )));
        if (targets.isEmpty())
        {
            Logger.e("Target method not found 4");
            return;
        }
        for (Method method : targets)
        {
            Logger.i("Hooking: " + method);
            module.hook(method).intercept(chain ->
            {
                Object res = chain.proceed();
                if (!Config.getBlockQoSEndpoints())
                    return res;
                if (res instanceof String url && (
                    url.contains("/api/qos/")
                    || url.contains("/zalocloudqos")
                    || url.contains("/uploadservicepublic")
                    || url.contains("/tracking")))
                    return "";
                return res;
            });
        }
    }
}
