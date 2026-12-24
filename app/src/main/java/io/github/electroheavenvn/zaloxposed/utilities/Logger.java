package io.github.electroheavenvn.zaloxposed.utilities;

import java.util.regex.Pattern;

import io.github.libxposed.api.XposedModule;

public final class Logger
{
    private Logger() { }

    private static XposedModule module;

    private static final String TAG = "zaloXpose";
    private static final int LEVEL_VERBOSE = 2;
    private static final int LEVEL_DEBUG = 3;
    private static final int LEVEL_INFO = 4;
    private static final int LEVEL_WARN = 5;
    private static final int LEVEL_ERROR = 6;

    private static volatile boolean verboseEnabled = false;

    private static final Pattern PATH_PATTERN = Pattern.compile("(?:(?:/data|/storage)/[^\\s\"'\\)\\]]+)");
    private static final Pattern SECRET_PATTERN = Pattern.compile("(?i)\\b(token|secret|pin_hash|password)\\s*([=:])\\s*[^\\s,;\"']+");

    public static void Init(XposedModule xposedModule)
    {
        module = xposedModule;
    }

    public static void setVerboseEnabled(boolean enabled)
    {
        verboseEnabled = enabled;
    }

    public static boolean isVerboseEnabled()
    {
        return verboseEnabled;
    }

    public static String sanitize(String msg)
    {
        if (msg == null) return "";
        String cleaned = msg.replace('\r', ' ').replace('\n', ' ').trim();
        cleaned = PATH_PATTERN.matcher(cleaned).replaceAll("[redacted-path]");
        cleaned = SECRET_PATTERN.matcher(cleaned).replaceAll("$1$2[redacted]");
        return cleaned;
    }

    private static String getCallerInfo()
    {
        StackTraceElement[] stackTrace = Thread.currentThread().getStackTrace();
        for (int i = 3; i < stackTrace.length; i++)
        {
            StackTraceElement element = stackTrace[i];
            String className = element.getClassName();
            if (!className.equals(Logger.class.getName()))
            {
                String simpleName = className.substring(className.lastIndexOf('.') + 1);
                return "[" + simpleName + "] ";
            }
        }
        return "";
    }

    public static void v(String msg)
    {
        if (!verboseEnabled || module == null) return;
        module.log(LEVEL_VERBOSE, TAG, getCallerInfo() + sanitize(msg));
    }

    public static void d(String msg)
    {
        if (!verboseEnabled || module == null) return;
        module.log(LEVEL_DEBUG, TAG, getCallerInfo() + sanitize(msg));
    }

    public static void i(String msg)
    {
        if (!verboseEnabled || module == null) return;
        module.log(LEVEL_INFO, TAG, getCallerInfo() + sanitize(msg));
    }

    public static void w(String msg)
    {
        if (!verboseEnabled || module == null) return;
        module.log(LEVEL_WARN, TAG, getCallerInfo() + sanitize(msg));
    }

    public static void e(String msg)
    {
        if (module == null) return;
        module.log(LEVEL_ERROR, TAG, getCallerInfo() + sanitize(msg));
    }

    public static void e(String msg, Throwable t)
    {
        if (module == null) return;
        String safeMsg = sanitize(msg);
        if (verboseEnabled && t != null)
        {
            module.log(LEVEL_ERROR, TAG, getCallerInfo() + safeMsg, t);
            return;
        }
        String errType = t != null ? " (" + t.getClass().getSimpleName() + ")" : "";
        module.log(LEVEL_ERROR, TAG, getCallerInfo() + safeMsg + errType);
    }

    public static void e(Throwable t)
    {
        if (module == null || t == null) return;
        if (verboseEnabled)
        {
            module.log(LEVEL_ERROR, TAG, getCallerInfo(), t);
            return;
        }
        module.log(LEVEL_ERROR, TAG, getCallerInfo() + t.getClass().getSimpleName());
    }
}
