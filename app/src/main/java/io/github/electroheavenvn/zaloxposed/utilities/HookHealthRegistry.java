package io.github.electroheavenvn.zaloxposed.utilities;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lock-free runtime diagnostics registry tracking whether critical privacy and
 * feature hooks resolved cleanly on the installed Zalo version (prevents silent fail-open).
 */
public final class HookHealthRegistry
{
    private HookHealthRegistry() {}

    public static final class HookStatus
    {
        public final String id;
        public final String nameVi;
        public final String nameEn;
        public final boolean healthy;
        public final String detail;
        public final long recordedAtMs;

        public HookStatus(String id, String nameVi, String nameEn, boolean healthy, String detail, long recordedAtMs)
        {
            this.id = id;
            this.nameVi = nameVi;
            this.nameEn = nameEn;
            this.healthy = healthy;
            this.detail = detail != null ? detail : "";
            this.recordedAtMs = recordedAtMs;
        }
    }

    private static final ConcurrentHashMap<String, HookStatus> statuses = new ConcurrentHashMap<>();

    public static void report(String id, String nameVi, String nameEn, boolean healthy, String detail)
    {
        if (id == null || id.trim().isEmpty()) return;
        String key = id.trim();
        statuses.put(key, new HookStatus(
            key,
            nameVi != null ? nameVi : key,
            nameEn != null ? nameEn : key,
            healthy,
            detail,
            System.currentTimeMillis()));
    }

    public static HookStatus get(String id)
    {
        return id == null ? null : statuses.get(id.trim());
    }

    public static List<HookStatus> getAll()
    {
        List<HookStatus> list = new ArrayList<>(statuses.values());
        list.sort(Comparator.comparing((HookStatus s) -> s.healthy).thenComparing(s -> s.id));
        return Collections.unmodifiableList(list);
    }

    public static int getTotalCount()
    {
        return statuses.size();
    }

    public static int getHealthyCount()
    {
        int ok = 0;
        for (HookStatus s : statuses.values())
        {
            if (s.healthy) ok++;
        }
        return ok;
    }

    public static int getFailedCount()
    {
        int fail = 0;
        for (HookStatus s : statuses.values())
        {
            if (!s.healthy) fail++;
        }
        return fail;
    }

    public static void clearForTest()
    {
        statuses.clear();
    }
}
