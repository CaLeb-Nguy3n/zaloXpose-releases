package io.github.electroheavenvn.zaloxposed.hooks;

import android.content.res.AssetManager;

import io.github.electroheavenvn.zaloxposed.utilities.HookDescriptorCache;

import org.luckypray.dexkit.DexKitBridge;
import org.luckypray.dexkit.result.ClassData;
import org.luckypray.dexkit.result.MethodData;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModuleInterface;

public abstract class BaseHook
{
    private static volatile XposedInterface sNoopInterface;
    private static volatile XposedInterface.HookBuilder sNoopHookBuilder;

    protected XposedInterface module;
    protected DexKitBridge bridge;
    private Supplier<DexKitBridge> bridgeSupplier;
    protected ClassLoader classLoader;
    protected AssetManager assetManager;

    public static XposedInterface.HookBuilder noopHookBuilder()
    {
        XposedInterface.HookBuilder b = sNoopHookBuilder;
        if (b == null)
        {
            b = (XposedInterface.HookBuilder) Proxy.newProxyInstance(
                XposedInterface.HookBuilder.class.getClassLoader(),
                new Class<?>[]{XposedInterface.HookBuilder.class},
                (proxy, method, args) ->
                {
                    String name = method.getName();
                    if ("equals".equals(name) && args != null && args.length == 1) return proxy == args[0];
                    if ("hashCode".equals(name)) return System.identityHashCode(proxy);
                    if ("toString".equals(name)) return "NoopHookBuilder";
                    if ("intercept".equals(name)) return null;
                    if (XposedInterface.HookBuilder.class.isAssignableFrom(method.getReturnType())) return proxy;
                    return defaultPrimitiveReturn(method.getReturnType());
                });
            sNoopHookBuilder = b;
        }
        return b;
    }

    public static XposedInterface noopInterface()
    {
        XposedInterface iface = sNoopInterface;
        if (iface == null)
        {
            final XposedInterface.HookBuilder builder = noopHookBuilder();
            iface = (XposedInterface) Proxy.newProxyInstance(
                XposedInterface.class.getClassLoader(),
                new Class<?>[]{XposedInterface.class},
                (proxy, method, args) ->
                {
                    String name = method.getName();
                    if ("equals".equals(name) && args != null && args.length == 1) return proxy == args[0];
                    if ("hashCode".equals(name)) return System.identityHashCode(proxy);
                    if ("toString".equals(name)) return "NoopXposedInterface";
                    if ("hook".equals(name) || "hookClassInitializer".equals(name)) return builder;
                    return defaultPrimitiveReturn(method.getReturnType());
                });
            sNoopInterface = iface;
        }
        return iface;
    }

    /**
     * Wraps a real XposedInterface so a single hook class can never install duplicate hooks
     * on the same Executable/Class if it is re-run after a partial cache miss.
     */
    public static XposedInterface dedupInterface(XposedInterface delegate, String ownerKey, Set<String> installedKeys)
    {
        if (delegate == null || installedKeys == null) return delegate;
        final XposedInterface.HookBuilder noopBuilder = noopHookBuilder();
        return (XposedInterface) Proxy.newProxyInstance(
            XposedInterface.class.getClassLoader(),
            new Class<?>[]{XposedInterface.class},
            (proxy, method, args) ->
            {
                String name = method.getName();
                if ("equals".equals(name) && args != null && args.length == 1) return proxy == args[0];
                if ("hashCode".equals(name)) return System.identityHashCode(proxy);
                if ("toString".equals(name)) return "DedupXposedInterface(" + ownerKey + ")";
                if (("hook".equals(name) || "hookClassInitializer".equals(name)) && args != null && args.length == 1 && args[0] != null)
                {
                    String k = ownerKey + "|" + name + "|" + args[0].toString();
                    if (!installedKeys.add(k))
                    {
                        return noopBuilder;
                    }
                }
                return method.invoke(delegate, args);
            });
    }

    private static Object defaultPrimitiveReturn(Class<?> rt)
    {
        if (rt == boolean.class) return Boolean.FALSE;
        if (rt == int.class) return 0;
        if (rt == long.class) return 0L;
        if (rt == float.class) return 0f;
        if (rt == double.class) return 0d;
        if (rt == short.class) return (short) 0;
        if (rt == byte.class) return (byte) 0;
        if (rt == char.class) return '\0';
        return null;
    }

    protected boolean isDryRun()
    {
        return module != null && module == sNoopInterface;
    }

    public void init(XposedInterface module, DexKitBridge bridge, XposedModuleInterface.PackageReadyParam param, AssetManager assetManager)
    {
        init(module, bridge, param != null ? param.getClassLoader() : null, assetManager);
    }

    public void init(XposedInterface module, DexKitBridge bridge, ClassLoader classLoader, AssetManager assetManager)
    {
        this.module = module;
        this.bridge = bridge;
        this.bridgeSupplier = null;
        this.classLoader = classLoader;
        this.assetManager = assetManager;
    }

    public void init(XposedInterface module, Supplier<DexKitBridge> bridgeSupplier, XposedModuleInterface.PackageReadyParam param, AssetManager assetManager)
    {
        init(module, bridgeSupplier, param != null ? param.getClassLoader() : null, assetManager);
    }

    public void init(XposedInterface module, Supplier<DexKitBridge> bridgeSupplier, ClassLoader classLoader, AssetManager assetManager)
    {
        this.module = module;
        this.bridge = null;
        this.bridgeSupplier = bridgeSupplier;
        this.classLoader = classLoader;
        this.assetManager = assetManager;
    }

    protected DexKitBridge requireBridge()
    {
        if (bridge == null && bridgeSupplier != null)
        {
            bridge = bridgeSupplier.get();
        }
        return bridge;
    }

    protected List<Method> cachedMethods(String cacheKey, Function<DexKitBridge, List<MethodData>> finder)
    {
        List<Method> cached = HookDescriptorCache.getCachedMethods(cacheKey, classLoader);
        if (cached != null) return cached;
        if (HookDescriptorCache.isKnownMiss(cacheKey)) return Collections.emptyList();
        DexKitBridge b = requireBridge();
        if (b == null) return Collections.emptyList();
        List<MethodData> found = finder.apply(b);
        if (found == null || found.isEmpty())
        {
            HookDescriptorCache.markMiss(cacheKey);
            return Collections.emptyList();
        }
        List<Method> resolved = new ArrayList<>(found.size());
        for (MethodData md : found)
        {
            try { resolved.add(md.getMethodInstance(classLoader)); }
            catch (Throwable ignored) {}
        }
        if (!resolved.isEmpty()) HookDescriptorCache.putMethods(cacheKey, resolved);
        else HookDescriptorCache.markMiss(cacheKey);
        return resolved;
    }

    protected Class<?> cachedClass(String cacheKey, Function<DexKitBridge, List<ClassData>> finder)
    {
        Class<?> cached = HookDescriptorCache.getCachedClass(cacheKey, classLoader);
        if (cached != null) return cached;
        if (HookDescriptorCache.isKnownMiss(cacheKey)) return null;
        DexKitBridge b = requireBridge();
        if (b == null) return null;
        List<ClassData> found = finder.apply(b);
        if (found == null || found.isEmpty())
        {
            HookDescriptorCache.markMiss(cacheKey);
            return null;
        }
        try
        {
            Class<?> cls = found.get(0).getInstance(classLoader);
            if (cls != null) HookDescriptorCache.putClass(cacheKey, cls);
            else HookDescriptorCache.markMiss(cacheKey);
            return cls;
        }
        catch (Throwable ignored)
        {
            HookDescriptorCache.markMiss(cacheKey);
            return null;
        }
    }

    public void clearBridge()
    {
        this.bridge = null;
        this.bridgeSupplier = null;
    }

    public abstract void hook() throws Throwable;
}