package io.github.electroheavenvn.zaloxposed.hooks;

import android.annotation.SuppressLint;
import android.content.res.AssetManager;
import android.content.res.Resources;
import android.graphics.drawable.Drawable;
import android.widget.ImageView;

import io.github.electroheavenvn.zaloxposed.utilities.Logger;
import io.github.electroheavenvn.zaloxposed.utilities.Utils;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import io.github.libxposed.api.XposedInterface;

public class ResourceHook extends BaseHook
{
    private static final Map<Integer, String> sDrawableMap = new ConcurrentHashMap<>();
    private static final Map<Integer, Integer> sResolvedIds = new ConcurrentHashMap<>();
    private static final Map<Integer, Integer> sFallbackIds = new ConcurrentHashMap<>();
    private static final Map<Integer, String> sFallbackNames = new ConcurrentHashMap<>();
    private static Resources sModResources = null;
    private static AssetManager sAssetManager = null;
    private static volatile boolean sInstalled = false;
    private static volatile boolean sHasPositiveMappedIds = false;
    private static final ThreadLocal<Boolean> sInHook = new ThreadLocal<>();

    public static void map(int customId, String moduleDrawableName, int fallbackId)
    {
        if (moduleDrawableName != null)
        {
            sDrawableMap.put(customId, moduleDrawableName);
            if (customId > 0) sHasPositiveMappedIds = true;
        }
        if (fallbackId != 0) sFallbackIds.put(customId, fallbackId);
    }

    public static void map(int customId, String moduleDrawableName, String fallbackName)
    {
        if (moduleDrawableName != null)
        {
            sDrawableMap.put(customId, moduleDrawableName);
            if (customId > 0) sHasPositiveMappedIds = true;
        }
        if (fallbackName != null && !fallbackName.isEmpty()) sFallbackNames.put(customId, fallbackName);
    }

    public static void replace(int targetResId, String moduleDrawableName)
    {
        if (moduleDrawableName != null)
        {
            sDrawableMap.put(targetResId, moduleDrawableName);
            if (targetResId > 0) sHasPositiveMappedIds = true;
        }
    }

    public static void replace(String targetDrawableName, String moduleDrawableName)
    {
        if (targetDrawableName == null || targetDrawableName.isEmpty())
            return;
        int targetId = Utils.GetDrawableResourceIdByName(targetDrawableName);
        if (targetId != 0)
        {
            replace(targetId, moduleDrawableName);
        }
        else
        {
            Logger.e("Cannot resolve target drawable ID for name: " + targetDrawableName);
        }
    }

    public static void unmap(String targetDrawableName)
    {
        if (targetDrawableName == null || targetDrawableName.isEmpty())
            return;
        int targetId = Utils.GetDrawableResourceIdByName(targetDrawableName);
        if (targetId != 0)
        {
            unmap(targetId);
        }
    }

    public static void unmap(int customId)
    {
        sDrawableMap.remove(customId);
        sResolvedIds.remove(customId);
        sFallbackIds.remove(customId);
        sFallbackNames.remove(customId);
    }

    private static boolean isMapped(int resId)
    {
        // Fast path: 99.9999% of Android resource IDs are positive; skip map lookup & boxing
        // whenever only negative custom IDs (e.g. -6767) are registered.
        if (resId > 0 && !sHasPositiveMappedIds)
            return false;
        if (Boolean.TRUE.equals(sInHook.get()))
            return false;
        return !sDrawableMap.isEmpty() && sDrawableMap.containsKey(resId);
    }

    @Override
    public void hook() throws Throwable
    {
        if (sInstalled)
            return;
        sInstalled = true;
        sAssetManager = assetManager;
        // Hook ONLY ImageView.setImageResource + Resources.getDrawable/getDrawableForDensity.
        // Avoid hooking Resources.getValue*, ResourcesImpl.*, and AssetManager.getResourceValue,
        // which execute 200k+ times during startup and force ART bootclasspath deoptimization.
        hookImageView();
        hookResources();
    }

    private void hookImageView() throws Throwable
    {
        Method method = ImageView.class.getDeclaredMethod("setImageResource", int.class);
        Logger.i("Hooking: " + method);
        module.hook(method).setPriority(5).intercept(chain ->
        {
            int resId = (int)chain.getArg(0);
            if (!isMapped(resId))
                return chain.proceed();
            try
            {
                ImageView iv = (ImageView)chain.getThisObject();
                Drawable d = getMappedDrawable(iv.getContext().getResources(), iv.getContext().getTheme(), resId);
                if (d != null)
                {
                    iv.setImageDrawable(d);
                    return null;
                }
            }
            catch (Throwable t)
            {
                Logger.e(t);
            }
            return redirectImageViewToFallback(chain, resId);
        });
    }

    private void hookResources()
    {
        for (Method method : Resources.class.getDeclaredMethods())
        {
            String name = method.getName();
            if (!name.equals("getDrawable") && !name.equals("getDrawableForDensity"))
                continue;
            Class<?>[] params = method.getParameterTypes();
            if (params.length == 0 || params[0] != int.class)
                continue;
            Logger.i("Hooking: " + method);
            module.hook(method).setPriority(5).intercept(chain ->
            {
                int resId = (int)chain.getArg(0);
                if (!isMapped(resId))
                    return chain.proceed();
                try
                {
                    Resources zaloRes = (Resources)chain.getThisObject();
                    Resources.Theme theme = findTheme(chain);
                    Drawable d = getMappedDrawable(zaloRes, theme, resId);
                    if (d != null)
                        return d;
                }
                catch (Throwable t)
                {
                    Logger.e(t);
                }
                return redirectToFallbackDrawable(chain, resId);
            });
        }
    }

    private static Resources.Theme findTheme(XposedInterface.Chain chain)
    {
        for (Object arg : chain.getArgs().toArray())
        {
            if (arg instanceof Resources.Theme)
                return (Resources.Theme)arg;
        }
        return null;
    }

    private static Object redirectToFallbackDrawable(XposedInterface.Chain chain, int customId) throws Throwable
    {
        try
        {
            int fallbackId = getFallbackId(customId);
            if (fallbackId == 0)
                return chain.proceed();
            Resources zaloRes = (Resources)chain.getThisObject();
            Resources.Theme theme = findTheme(chain);
            return zaloRes.getDrawable(fallbackId, theme);
        }
        catch (Throwable t)
        {
            Logger.e(t);
        }
        return chain.proceed();
    }

    private static Object redirectImageViewToFallback(XposedInterface.Chain chain, int resId) throws Throwable
    {
        try
        {
            int fallbackId = getFallbackId(resId);
            if (fallbackId != 0)
            {
                ImageView iv = (ImageView)chain.getThisObject();
                iv.setImageResource(fallbackId);
                return null;
            }
        }
        catch (Throwable t)
        {
            Logger.e(t);
        }
        return chain.proceed();
    }

    private static int getFallbackId(int customId)
    {
        Integer cached = sFallbackIds.get(customId);
        if (cached != null && cached != 0)
            return cached;
        String name = sFallbackNames.get(customId);
        if (name != null && !name.isEmpty())
        {
            try
            {
                int id = Utils.GetDrawableResourceIdByName(name);
                if (id != 0)
                {
                    sFallbackIds.put(customId, id);
                    return id;
                }
            }
            catch (Throwable t)
            {
                Logger.e(t);
            }
        }
        return 0;
    }

    @SuppressWarnings("deprecation")
    private static synchronized Resources getModResources(Resources zaloRes)
    {
        if (sModResources == null)
            sModResources = new Resources(sAssetManager, zaloRes.getDisplayMetrics(), zaloRes.getConfiguration());
        return sModResources;
    }

    @SuppressLint("DiscouragedApi")
    private static Drawable getMappedDrawable(Resources zaloRes, Resources.Theme theme, int customId)
    {
        String name = sDrawableMap.get(customId);
        if (name == null || name.isEmpty())
            return null;
        sInHook.set(Boolean.TRUE);
        try
        {
            Resources modRes = getModResources(zaloRes);
            Integer cached = sResolvedIds.get(customId);
            int modId;
            if (cached == null)
            {
                modId = modRes.getIdentifier(name, "drawable", "io.github.electroheavenvn.zaloxposed");
                sResolvedIds.put(customId, modId);
            }
            else
            {
                modId = cached;
            }
            if (modId == 0)
                return null;
            return modRes.getDrawable(modId, null);
        }
        catch (Throwable t)
        {
            Logger.e(t);
            return null;
        }
        finally
        {
            sInHook.remove();
        }
    }
}
