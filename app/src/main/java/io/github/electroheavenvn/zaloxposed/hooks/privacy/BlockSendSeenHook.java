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

public class BlockSendSeenHook extends BaseHook
{
    @Override
    public void hook() throws Throwable
    {
        List<Method> targets = cachedMethods("hook.blockSendSeen", b -> b.findMethod(FindMethod.create()
            .matcher(MethodMatcher.create()
                .modifiers(Modifier.PUBLIC | Modifier.FINAL)
                .returnType("void")
                .paramCount(2)
                .paramTypes("java.util.ArrayList", "boolean")
                .addUsingString("SendSeenManager", StringMatchType.Equals)
                .addUsingString("MessageRepository", StringMatchType.Equals)
                .addUsingString("MsgList:", StringMatchType.Contains)
                .addUsingNumber(203)
                .addUsingNumber(107)
            )));
        if (targets.isEmpty())
        {
            Logger.e("Target method not found");
            HookHealthRegistry.report("block_seen", "Ẩn trạng thái Đã xem", "Block Seen", false, "Method not found");
            return;
        }
        int hooked = 0;
        for (Method method : targets)
        {
            Logger.i("Hooking: " + method);
            module.hook(method).intercept(chain ->
            {
                if (Config.getBlockSendSeen())
                    return null;
                return chain.proceed();
            });
            hooked++;
        }
        HookHealthRegistry.report("block_seen", "Ẩn trạng thái Đã xem", "Block Seen", hooked > 0, hooked + " target(s)");
    }
}
