package io.github.electroheavenvn.zaloxposed.utilities;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

/**
 * Private 0600 JSON store for per-group member management metadata:
 * - Member notes (local moderator notes)
 * - Member tags (e.g. "VIP", "Cảnh báo", "Mod")
 * - Local per-member message mute flag (client-side only, clearly labeled in UI)
 */
public final class MemberNotesStore
{
    private MemberNotesStore() {}

    private static final int MAX_STORE_BYTES = 2 * 1024 * 1024;
    private static final int MAX_ID_LENGTH = 128;
    private static final int MAX_TAG_LENGTH = 64;
    private static final int MAX_NOTE_LENGTH = 2000;
    private static final Object LOCK = new Object();

    private static File fileOverride = null;
    private static JSONObject cache = null;
    private static boolean loadFailed = false;

    public static void setFileForTest(File testFile)
    {
        synchronized (LOCK)
        {
            fileOverride = testFile;
            cache = null;
            loadFailed = false;
        }
    }

    public static File getStoreFile()
    {
        synchronized (LOCK)
        {
            if (fileOverride != null) return fileOverride;
            String dir = Utils.GetZaloXposedDir();
            if (dir == null || dir.isEmpty()) return null;
            return new File(dir, "member_notes.json");
        }
    }

    public static boolean matchesQuery(String text, String query)
    {
        if (query == null || query.trim().isEmpty()) return true;
        if (text == null || text.isEmpty()) return false;
        Locale vi = Locale.forLanguageTag("vi-VN");
        return text.toLowerCase(vi).contains(query.trim().toLowerCase(vi));
    }

    private static String clampText(String s, int maxLen)
    {
        if (s == null) return "";
        String t = s.trim();
        if (t.length() <= maxLen) return t;
        int end = maxLen;
        if (end > 0 && Character.isHighSurrogate(t.charAt(end - 1))) end--;
        return t.substring(0, end);
    }

    public static void setNote(String groupId, String uid, String note)
    {
        if (isBlank(groupId) || isBlank(uid)) return;
        String gid = clampText(groupId, MAX_ID_LENGTH);
        String u = clampText(uid, MAX_ID_LENGTH);
        synchronized (LOCK)
        {
            JSONObject entry = getOrCreateEntryLocked(gid, u);
            String clean = clampText(note, MAX_NOTE_LENGTH);
            try
            {
                if (clean.isEmpty())
                    entry.remove("note");
                else
                    entry.put("note", clean);
                cleanupIfEmptyLocked(gid, u, entry);
                saveLocked();
            }
            catch (Throwable t)
            {
                Logger.e("MemberNotesStore.setNote failed", t);
            }
        }
    }

    public static String getNote(String groupId, String uid)
    {
        if (isBlank(groupId) || isBlank(uid)) return "";
        synchronized (LOCK)
        {
            JSONObject entry = getEntryLocked(clampText(groupId, MAX_ID_LENGTH), clampText(uid, MAX_ID_LENGTH));
            return entry != null ? entry.optString("note", "") : "";
        }
    }

    public static void setTag(String groupId, String uid, String tag)
    {
        if (isBlank(groupId) || isBlank(uid)) return;
        String gid = clampText(groupId, MAX_ID_LENGTH);
        String u = clampText(uid, MAX_ID_LENGTH);
        synchronized (LOCK)
        {
            JSONObject entry = getOrCreateEntryLocked(gid, u);
            String clean = clampText(tag, MAX_TAG_LENGTH);
            try
            {
                if (clean.isEmpty())
                    entry.remove("tag");
                else
                    entry.put("tag", clean);
                cleanupIfEmptyLocked(gid, u, entry);
                saveLocked();
            }
            catch (Throwable t)
            {
                Logger.e("MemberNotesStore.setTag failed", t);
            }
        }
    }

    public static String getTag(String groupId, String uid)
    {
        if (isBlank(groupId) || isBlank(uid)) return "";
        synchronized (LOCK)
        {
            JSONObject entry = getEntryLocked(groupId.trim(), uid.trim());
            return entry != null ? entry.optString("tag", "") : "";
        }
    }

    public static void setLocallyMuted(String groupId, String uid, boolean muted)
    {
        if (isBlank(groupId) || isBlank(uid)) return;
        synchronized (LOCK)
        {
            JSONObject entry = getOrCreateEntryLocked(groupId.trim(), uid.trim());
            try
            {
                if (muted)
                    entry.put("muted", true);
                else
                    entry.remove("muted");
                cleanupIfEmptyLocked(groupId.trim(), uid.trim(), entry);
                saveLocked();
            }
            catch (Throwable t)
            {
                Logger.e("MemberNotesStore.setLocallyMuted failed", t);
            }
        }
    }

    public static boolean isLocallyMuted(String groupId, String uid)
    {
        if (isBlank(groupId) || isBlank(uid)) return false;
        synchronized (LOCK)
        {
            JSONObject entry = getEntryLocked(groupId.trim(), uid.trim());
            return entry != null && entry.optBoolean("muted", false);
        }
    }

    public static boolean isMutedAnywhere(String uid)
    {
        if (isBlank(uid)) return false;
        String cleanUid = uid.trim();
        synchronized (LOCK)
        {
            JSONObject root = ensureLoadedLocked();
            Iterator<String> it = root.keys();
            while (it.hasNext())
            {
                JSONObject grp = root.optJSONObject(it.next());
                if (grp == null) continue;
                JSONObject entry = grp.optJSONObject(cleanUid);
                if (entry != null && entry.optBoolean("muted", false))
                    return true;
            }
            return false;
        }
    }

    public static List<String> getAnnotatedUids(String groupId)
    {
        List<String> out = new ArrayList<>();
        if (isBlank(groupId)) return out;
        synchronized (LOCK)
        {
            JSONObject root = ensureLoadedLocked();
            JSONObject grp = root.optJSONObject(groupId.trim());
            if (grp == null) return out;
            Iterator<String> it = grp.keys();
            while (it.hasNext())
            {
                out.add(it.next());
            }
        }
        return out;
    }

    private static boolean isBlank(String s)
    {
        return s == null || s.trim().isEmpty();
    }

    private static JSONObject ensureLoadedLocked()
    {
        if (cache != null) return cache;
        try
        {
            File f = getStoreFile();
            if (f == null || !f.exists())
            {
                loadFailed = false;
                cache = new JSONObject();
                return cache;
            }
            if (!f.isFile() || Files.isSymbolicLink(f.toPath()) || f.length() > MAX_STORE_BYTES)
            {
                loadFailed = true;
                cache = new JSONObject();
                return cache;
            }
            Config.applyPrivatePermissions(f);
            try (InputStream is = new FileInputStream(f))
            {
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int total = 0;
                int n;
                while ((n = is.read(buf)) != -1)
                {
                    total += n;
                    if (total > MAX_STORE_BYTES)
                    {
                        loadFailed = true;
                        cache = new JSONObject();
                        return cache;
                    }
                    baos.write(buf, 0, n);
                }
                String raw = baos.toString(StandardCharsets.UTF_8.name()).trim();
                cache = raw.isEmpty() ? new JSONObject() : new JSONObject(raw);
                loadFailed = false;
            }
        }
        catch (Throwable ignored)
        {
            loadFailed = true;
            cache = new JSONObject();
        }
        return cache;
    }

    private static JSONObject getEntryLocked(String groupId, String uid)
    {
        JSONObject root = ensureLoadedLocked();
        JSONObject grp = root.optJSONObject(groupId);
        return grp != null ? grp.optJSONObject(uid) : null;
    }

    private static JSONObject getOrCreateEntryLocked(String groupId, String uid)
    {
        JSONObject root = ensureLoadedLocked();
        JSONObject grp = root.optJSONObject(groupId);
        if (grp == null)
        {
            grp = new JSONObject();
            try { root.put(groupId, grp); } catch (Throwable ignored) {}
        }
        JSONObject entry = grp.optJSONObject(uid);
        if (entry == null)
        {
            entry = new JSONObject();
            try { grp.put(uid, entry); } catch (Throwable ignored) {}
        }
        return entry;
    }

    private static void cleanupIfEmptyLocked(String groupId, String uid, JSONObject entry)
    {
        if (entry.length() == 0)
        {
            JSONObject root = ensureLoadedLocked();
            JSONObject grp = root.optJSONObject(groupId);
            if (grp != null)
            {
                grp.remove(uid);
                if (grp.length() == 0)
                    root.remove(groupId);
            }
        }
    }

    @SuppressWarnings("ResultOfMethodCallIgnored")
    private static void saveLocked() throws IOException
    {
        JSONObject root = ensureLoadedLocked();
        if (loadFailed)
            throw new IOException("Refusing to overwrite member_notes.json after prior load failure");
        File target = getStoreFile();
        if (target == null) throw new IOException("MemberNotesStore directory unavailable");
        if (Files.isSymbolicLink(target.toPath()))
            throw new IOException("Refusing to write member_notes.json to symbolic link");
        byte[] data = root.toString().getBytes(StandardCharsets.UTF_8);
        if (data.length > MAX_STORE_BYTES)
            throw new IOException("MemberNotesStore exceeds 2MB size cap");
        File parent = target.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        int pid = 0;
        try { pid = android.os.Process.myPid(); } catch (Throwable ignored) {}
        File tmp = new File(parent, target.getName() + "." + pid + ".tmp");
        try
        {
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
                fos.write(data);
                fos.flush();
                try { fos.getFD().sync(); } catch (IOException ignored) {}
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
        }
        finally
        {
            if (tmp.exists()) { try { tmp.delete(); } catch (Throwable ignored) {} }
        }
    }
}
