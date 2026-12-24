package io.github.electroheavenvn.zaloxposed;

import io.github.electroheavenvn.zaloxposed.utilities.Config;

import org.json.JSONObject;
import org.junit.Assert;
import org.junit.Assume;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

public final class TestContracts {
    private TestContracts() {}

    public static boolean isStrictM5() {
        return "m5".equalsIgnoreCase(System.getProperty("e2e.milestone", "current"));
    }

    public static void requireOrAssume(boolean condition, String message) {
        if (!condition) {
            if (isStrictM5()) {
                Assert.fail(message);
            } else {
                Assume.assumeTrue(message, false);
            }
        }
    }

    public static Class<?> loadClassNoInit(String fqcn) {
        try {
            return Class.forName(fqcn, false, TestContracts.class.getClassLoader());
        } catch (ClassNotFoundException e) {
            return null;
        }
    }

    public static Class<?> requireClass(String... candidateFqcns) {
        for (String fqcn : candidateFqcns) {
            Class<?> c = loadClassNoInit(fqcn);
            if (c != null) return c;
        }
        requireOrAssume(false, "Missing target class: " + String.join(" or ", candidateFqcns));
        return null;
    }

    public static boolean hasMethod(Class<?> cls, String name, Class<?>... paramTypes) {
        if (cls == null) return false;
        try {
            cls.getDeclaredMethod(name, paramTypes);
            return true;
        } catch (NoSuchMethodException e) {
            return false;
        }
    }

    public static Object invokeStatic(Class<?> cls, String name, Class<?>[] paramTypes, Object... args) {
        try {
            Method m = cls.getDeclaredMethod(name, paramTypes);
            m.setAccessible(true);
            return m.invoke(null, args);
        } catch (NoSuchMethodException e) {
            requireOrAssume(false, cls.getSimpleName() + "." + name + " missing");
            return null;
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            throw new AssertionError(cls.getSimpleName() + "." + name + " threw: " + cause, cause);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    public static void bindConfigToFile(File targetFile) {
        try {
            if (hasMethod(Config.class, "setConfigFileForTest", File.class)) {
                invokeStatic(Config.class, "setConfigFileForTest", new Class<?>[]{File.class}, targetFile);
            } else {
                Field fileField = Config.class.getDeclaredField("file");
                fileField.setAccessible(true);
                fileField.set(null, targetFile);
                Field cfgField = Config.class.getDeclaredField("config");
                cfgField.setAccessible(true);
                cfgField.set(null, new JSONObject());
            }
            Config.Load();
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Failed binding Config file for test", e);
        }
    }

    public static Path findRepoRoot() {
        Path cur = Paths.get(System.getProperty("user.dir", ".")).toAbsolutePath();
        while (cur != null) {
            if (Files.isRegularFile(cur.resolve("settings.gradle")) && Files.isDirectory(cur.resolve("app/src/main"))) {
                return cur;
            }
            cur = cur.getParent();
        }
        throw new AssertionError("Could not locate repository root from " + System.getProperty("user.dir"));
    }
}
