package io.github.electroheavenvn.zaloxposed.utilities;

import org.luckypray.dexkit.DexKitBridge;
import org.luckypray.dexkit.query.FindClass;
import org.luckypray.dexkit.query.matchers.ClassMatcher;
import org.luckypray.dexkit.result.ClassDataList;

/**
 * Centralized cross-version Zalo R8 class resolver (26.10.x / 26.11.x / 26.12+).
 * Eliminates duplicated hardcoded class lookups across hooks and caches discovered classes.
 */
public final class ZaloResolver
{
    private ZaloResolver() {}

    public static final String[] MESSAGE_MODEL_CANDIDATES = {"ry3", "j20.q"};
    public static final String[] GROUP_REPO_CANDIDATES = {"u6x", "rv.b"};

    private static volatile Class<?> cachedMsgClass = null;
    private static volatile Class<?> cachedGroupRepoClass = null;

    public static Class<?> loadFirstClass(ClassLoader cl, String... names)
    {
        if (cl == null || names == null) return null;
        for (String name : names)
        {
            if (name == null || name.isEmpty()) continue;
            try
            {
                return Class.forName(name, false, cl);
            }
            catch (ClassNotFoundException ignored) {}
        }
        return null;
    }

    public static void registerMessageClass(Class<?> cls)
    {
        if (cls != null && !cls.isPrimitive())
        {
            cachedMsgClass = cls;
        }
    }

    public static Class<?> getCachedMessageClass()
    {
        return cachedMsgClass;
    }

    public static boolean isMessageClass(Class<?> type)
    {
        if (type == null || type.isPrimitive()) return false;
        Class<?> cached = cachedMsgClass;
        if (cached != null && type.equals(cached)) return true;
        String name = type.getName();
        for (String cand : MESSAGE_MODEL_CANDIDATES)
        {
            if (cand.equals(name)) return true;
        }
        return false;
    }

    public static Class<?> resolveMessageClass(ClassLoader cl, DexKitBridge bridge)
    {
        Class<?> cached = cachedMsgClass;
        if (cached != null) return cached;

        Class<?> fromDisk = HookDescriptorCache.getCachedClass("resolver.msgClass", cl);
        if (fromDisk != null)
        {
            cachedMsgClass = fromDisk;
            return fromDisk;
        }

        Class<?> direct = loadFirstClass(cl, MESSAGE_MODEL_CANDIDATES);
        if (direct != null)
        {
            cachedMsgClass = direct;
            HookDescriptorCache.putClass("resolver.msgClass", direct);
            return direct;
        }

        if (bridge != null && cl != null)
        {
            try
            {
                ClassDataList list = bridge.findClass(
                    FindClass.create().matcher(ClassMatcher.create().usingStrings("ChatContent{msg=")));
                if (!list.isEmpty())
                {
                    Class<?> found = list.get(0).getInstance(cl);
                    if (found != null)
                    {
                        cachedMsgClass = found;
                        HookDescriptorCache.putClass("resolver.msgClass", found);
                        return found;
                    }
                }
            }
            catch (Throwable ignored) {}
        }
        return null;
    }

    public static Class<?> resolveGroupRepoClass(ClassLoader cl)
    {
        Class<?> cached = cachedGroupRepoClass;
        if (cached != null) return cached;

        Class<?> found = loadFirstClass(cl, GROUP_REPO_CANDIDATES);
        if (found != null)
        {
            cachedGroupRepoClass = found;
        }
        return found;
    }

    public static void clearCacheForTest()
    {
        cachedMsgClass = null;
        cachedGroupRepoClass = null;
    }
}
