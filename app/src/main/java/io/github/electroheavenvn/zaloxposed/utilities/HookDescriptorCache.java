package io.github.electroheavenvn.zaloxposed.utilities;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Persistent DexKit descriptor cache keyed by target APK fingerprint + module version.
 * Eliminates repeated full-DEX scans across launches; automatically invalidates when
 * either Zalo or zaloXpose is updated.
 */
public final class HookDescriptorCache
{
    private HookDescriptorCache() {}

    private static final int CACHE_SCHEMA = 4;
    private static final String MISS_SENTINEL = "<none>";
    private static final int MAX_CACHE_BYTES = 512 * 1024;

    private static final Object IO_LOCK = new Object();
    private static final ConcurrentHashMap<String, String> classEntries = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, List<String>> classListEntries = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, String> methodEntries = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, List<String>> methodListEntries = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, String> stringEntries = new ConcurrentHashMap<>();
    private static final AtomicBoolean dirty = new AtomicBoolean(false);

    private static volatile File cacheFile = null;
    private static volatile String activeFingerprint = "";
    private static volatile boolean loadedFromDisk = false;

    public static String computeFingerprint(String apkPath, String moduleVersion)
    {
        String ver = moduleVersion != null ? moduleVersion : "0";
        if (apkPath == null || apkPath.isEmpty()) return "unknown|" + ver;
        File f = new File(apkPath);
        long len = f.isFile() ? f.length() : -1L;
        long mtime = f.isFile() ? f.lastModified() : -1L;
        return apkPath + "|" + len + "|" + mtime + "|" + ver;
    }

    public static void init(File file, String fingerprint)
    {
        synchronized (IO_LOCK)
        {
            clearMemoryLocked();
            cacheFile = file;
            activeFingerprint = fingerprint != null ? fingerprint : "";
            loadedFromDisk = false;
            if (file == null || !file.isFile() || Files.isSymbolicLink(file.toPath())
                || file.length() > MAX_CACHE_BYTES)
            {
                return;
            }
            try
            {
                Config.applyPrivatePermissions(file);
                String raw = readBoundedUtf8(file, MAX_CACHE_BYTES);
                if (raw == null || raw.trim().isEmpty()) return;
                JSONObject root = new JSONObject(raw);
                if (root.optInt("schema", -1) != CACHE_SCHEMA) return;
                if (!activeFingerprint.equals(root.optString("fp", ""))) return;

                loadStringMap(root.optJSONObject("classes"), classEntries);
                loadStringListMap(root.optJSONObject("classLists"), classListEntries);
                loadStringMap(root.optJSONObject("methods"), methodEntries);
                loadStringListMap(root.optJSONObject("methodLists"), methodListEntries);
                loadStringMap(root.optJSONObject("strings"), stringEntries);
                loadedFromDisk = true;
            }
            catch (Throwable t)
            {
                clearMemoryLocked();
                Logger.e("HookDescriptorCache.init failed, starting cold", t);
            }
        }
    }

    public static boolean wasLoadedFromDisk()
    {
        return loadedFromDisk;
    }

    public static int size()
    {
        return classEntries.size() + classListEntries.size()
            + methodEntries.size() + methodListEntries.size() + stringEntries.size();
    }

    public static String getString(String key)
    {
        if (key == null) return null;
        return stringEntries.get(key);
    }

    public static void putString(String key, String value)
    {
        if (key == null || value == null || value.isEmpty()) return;
        String prev = stringEntries.put(key, value);
        if (!value.equals(prev)) dirty.set(true);
    }

    public static boolean isKnownMiss(String key)
    {
        if (key == null) return false;
        return MISS_SENTINEL.equals(stringEntries.get("miss:" + key));
    }

    public static void markMiss(String key)
    {
        if (key == null || key.isEmpty()) return;
        putString("miss:" + key, MISS_SENTINEL);
    }

    public static Class<?> getCachedClass(String key, ClassLoader cl)
    {
        if (key == null || cl == null) return null;
        String name = classEntries.get(key);
        if (name == null || name.isEmpty()) return null;
        return loadClassOrPrimitive(name, cl);
    }

    public static void putClass(String key, Class<?> cls)
    {
        if (key == null || cls == null) return;
        String prev = classEntries.put(key, cls.getName());
        if (!cls.getName().equals(prev)) dirty.set(true);
    }

    public static List<Class<?>> getCachedClasses(String key, ClassLoader cl)
    {
        if (key == null || cl == null) return null;
        List<String> names = classListEntries.get(key);
        if (names == null || names.isEmpty()) return null;
        List<Class<?>> out = new ArrayList<>(names.size());
        for (String name : names)
        {
            Class<?> c = loadClassOrPrimitive(name, cl);
            if (c == null) return null;
            out.add(c);
        }
        return out;
    }

    public static void putClasses(String key, List<Class<?>> classes)
    {
        if (key == null || classes == null || classes.isEmpty()) return;
        List<String> names = new ArrayList<>(classes.size());
        for (Class<?> c : classes)
        {
            if (c != null) names.add(c.getName());
        }
        if (names.isEmpty()) return;
        List<String> prev = classListEntries.put(key, names);
        if (!names.equals(prev)) dirty.set(true);
    }

    public static Method getCachedMethod(String key, ClassLoader cl)
    {
        if (key == null || cl == null) return null;
        String desc = methodEntries.get(key);
        if (desc == null || desc.isEmpty()) return null;
        return resolveMethodDescriptor(desc, cl);
    }

    public static void putMethod(String key, Method method)
    {
        if (key == null || method == null) return;
        String desc = encodeMethodDescriptor(method);
        String prev = methodEntries.put(key, desc);
        if (!desc.equals(prev)) dirty.set(true);
    }

    public static List<Method> getCachedMethods(String key, ClassLoader cl)
    {
        if (key == null || cl == null) return null;
        List<String> descs = methodListEntries.get(key);
        if (descs == null || descs.isEmpty()) return null;
        List<Method> out = new ArrayList<>(descs.size());
        for (String d : descs)
        {
            Method m = resolveMethodDescriptor(d, cl);
            if (m == null) return null;
            out.add(m);
        }
        return out;
    }

    public static void putMethods(String key, List<Method> methods)
    {
        if (key == null || methods == null || methods.isEmpty()) return;
        List<String> descs = new ArrayList<>(methods.size());
        for (Method m : methods)
        {
            if (m != null) descs.add(encodeMethodDescriptor(m));
        }
        if (descs.isEmpty()) return;
        List<String> prev = methodListEntries.put(key, descs);
        if (!descs.equals(prev)) dirty.set(true);
    }

    @SuppressWarnings("ResultOfMethodCallIgnored")
    public static boolean flushIfDirty()
    {
        if (!dirty.get()) return false;
        synchronized (IO_LOCK)
        {
            File target = cacheFile;
            if (target == null || !dirty.get()) return false;
            if (Files.isSymbolicLink(target.toPath()))
            {
                Logger.e("HookDescriptorCache: refusing to write to symbolic link");
                return false;
            }
            File tmp = null;
            try
            {
                JSONObject root = new JSONObject();
                root.put("schema", CACHE_SCHEMA);
                root.put("fp", activeFingerprint);
                root.put("classes", toJsonMap(classEntries));
                root.put("classLists", toJsonListMap(classListEntries));
                root.put("methods", toJsonMap(methodEntries));
                root.put("methodLists", toJsonListMap(methodListEntries));
                root.put("strings", toJsonMap(stringEntries));

                byte[] payload = root.toString().getBytes(StandardCharsets.UTF_8);
                if (payload.length > MAX_CACHE_BYTES)
                {
                    Logger.e("HookDescriptorCache: payload exceeds size cap (" + payload.length + " bytes)");
                    return false;
                }

                File parent = target.getParentFile();
                if (parent != null && !parent.exists()) parent.mkdirs();
                int pid = 0;
                try { pid = android.os.Process.myPid(); } catch (Throwable ignored) {}
                tmp = new File(parent, target.getName() + "." + pid + ".tmp");
                if (tmp.exists()) tmp.delete();
                try
                {
                    Files.createFile(tmp.toPath(),
                        java.nio.file.attribute.PosixFilePermissions.asFileAttribute(
                            java.nio.file.attribute.PosixFilePermissions.fromString("rw-------")));
                }
                catch (Throwable ignored) {}
                try (FileOutputStream fos = new FileOutputStream(tmp, false))
                {
                    fos.write(payload);
                    fos.flush();
                }
                Config.applyPrivatePermissions(tmp);
                try
                {
                    Files.move(tmp.toPath(), target.toPath(),
                        StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                }
                catch (AtomicMoveNotSupportedException ignored)
                {
                    Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
                }
                Config.applyPrivatePermissions(target);
                dirty.set(false);
                return true;
            }
            catch (Throwable t)
            {
                Logger.e("HookDescriptorCache.flushIfDirty failed", t);
                return false;
            }
            finally
            {
                if (tmp != null && tmp.exists())
                {
                    try { tmp.delete(); } catch (Throwable ignored) {}
                }
            }
        }
    }

    public static void flushAsyncIfDirty()
    {
        if (!dirty.get()) return;
        Thread t = new Thread(HookDescriptorCache::flushIfDirty, "zxp-cache-flush");
        t.setDaemon(true);
        t.start();
    }

    public static void clearForTest()
    {
        synchronized (IO_LOCK)
        {
            clearMemoryLocked();
            cacheFile = null;
            activeFingerprint = "";
            loadedFromDisk = false;
        }
    }

    private static void clearMemoryLocked()
    {
        classEntries.clear();
        classListEntries.clear();
        methodEntries.clear();
        methodListEntries.clear();
        stringEntries.clear();
        dirty.set(false);
    }

    static String encodeMethodDescriptor(Method m)
    {
        StringBuilder sb = new StringBuilder();
        sb.append(m.getDeclaringClass().getName()).append('#').append(m.getName()).append('(');
        Class<?>[] pts = m.getParameterTypes();
        for (int i = 0; i < pts.length; i++)
        {
            if (i > 0) sb.append(',');
            sb.append(pts[i].getName());
        }
        sb.append(')');
        return sb.toString();
    }

    static Method resolveMethodDescriptor(String desc, ClassLoader cl)
    {
        if (desc == null || desc.length() > 1024 || cl == null) return null;
        try
        {
            int hash = desc.indexOf('#');
            int open = desc.indexOf('(', hash + 1);
            int close = desc.lastIndexOf(')');
            if (hash <= 0 || open <= hash + 1 || close < open) return null;

            String clsName = desc.substring(0, hash);
            String mName = desc.substring(hash + 1, open);
            String paramsStr = desc.substring(open + 1, close);
            if (clsName.length() > 512 || mName.length() > 256) return null;

            Class<?> owner = loadClassOrPrimitive(clsName, cl);
            if (owner == null) return null;

            Class<?>[] paramTypes;
            if (paramsStr.isEmpty())
            {
                paramTypes = new Class<?>[0];
            }
            else
            {
                String[] parts = paramsStr.split(",");
                if (parts.length > 32) return null;
                paramTypes = new Class<?>[parts.length];
                for (int i = 0; i < parts.length; i++)
                {
                    Class<?> pt = loadClassOrPrimitive(parts[i], cl);
                    if (pt == null) return null;
                    paramTypes[i] = pt;
                }
            }
            Method m = owner.getDeclaredMethod(mName, paramTypes);
            m.setAccessible(true);
            return m;
        }
        catch (Throwable ignored)
        {
            return null;
        }
    }

    private static Class<?> loadClassOrPrimitive(String name, ClassLoader cl)
    {
        switch (name)
        {
            case "boolean": return boolean.class;
            case "byte": return byte.class;
            case "short": return short.class;
            case "char": return char.class;
            case "int": return int.class;
            case "long": return long.class;
            case "float": return float.class;
            case "double": return double.class;
            case "void": return void.class;
            default:
                try { return Class.forName(name, false, cl); }
                catch (Throwable ignored) { return null; }
        }
    }

    private static String readBoundedUtf8(File file, int maxBytes) throws IOException
    {
        try (FileInputStream fis = new FileInputStream(file))
        {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int total = 0;
            int n;
            while ((n = fis.read(buf)) != -1)
            {
                total += n;
                if (total > maxBytes) return null;
                baos.write(buf, 0, n);
            }
            return baos.toString(StandardCharsets.UTF_8.name());
        }
    }

    private static void loadStringMap(JSONObject obj, ConcurrentHashMap<String, String> dest)
    {
        if (obj == null) return;
        java.util.Iterator<String> it = obj.keys();
        while (it.hasNext())
        {
            String k = it.next();
            String v = obj.optString(k, "");
            if (!v.isEmpty()) dest.put(k, v);
        }
    }

    private static void loadStringListMap(JSONObject obj, ConcurrentHashMap<String, List<String>> dest)
    {
        if (obj == null) return;
        java.util.Iterator<String> it = obj.keys();
        while (it.hasNext())
        {
            String k = it.next();
            JSONArray arr = obj.optJSONArray(k);
            if (arr == null || arr.length() == 0) continue;
            List<String> list = new ArrayList<>(arr.length());
            for (int i = 0; i < arr.length(); i++)
            {
                String s = arr.optString(i, "");
                if (!s.isEmpty()) list.add(s);
            }
            if (!list.isEmpty()) dest.put(k, list);
        }
    }

    private static JSONObject toJsonMap(ConcurrentHashMap<String, String> map)
    {
        JSONObject obj = new JSONObject();
        for (var e : map.entrySet())
        {
            try { obj.put(e.getKey(), e.getValue()); } catch (Exception ignored) {}
        }
        return obj;
    }

    private static JSONObject toJsonListMap(ConcurrentHashMap<String, List<String>> map)
    {
        JSONObject obj = new JSONObject();
        for (var e : map.entrySet())
        {
            JSONArray arr = new JSONArray();
            for (String s : e.getValue()) arr.put(s);
            try { obj.put(e.getKey(), arr); } catch (Exception ignored) {}
        }
        return obj;
    }
}
