package io.github.electroheavenvn.zaloxposed.utilities;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public final class Config 
{
    private Config() { }

    public interface OnConfigChangedListener 
    {
        void onConfigChanged(String key, Object oldValue, Object newValue);
    }

    public static final int MAX_CONFIG_BYTES = 512 * 1024;
    private static final long SAVE_DEBOUNCE_MS = 150L;

    private static final String[] IMPORT_PROTECTED_SECURITY_KEYS = {
        "app_lock_enabled",
        "app_lock_pin_hash",
        "app_lock_biometric",
        "app_lock_protect_control_center",
        "app_lock_protect_privacy_shield",
        "privacy_shield_persist",
        "privacy_shield_active",
        "disable_flag_secure"
    };

    private static final Object LOCK = new Object();
    private static final Object IO_LOCK = new Object();
    private static final List<OnConfigChangedListener> listeners = new ArrayList<>();
    private static final AtomicInteger voiceDspRevision = new AtomicInteger(1);

    private static File file = null;
    private static JSONObject config = new JSONObject();
    private static volatile ConcurrentHashMap<String, Object> snapshot = new ConcurrentHashMap<>();

    private static volatile boolean asyncPersistenceEnabled = false;
    private static ScheduledExecutorService saveExecutor = null;
    private static ScheduledFuture<?> pendingSave = null;

    public static int getVoiceDspRevision()
    {
        return voiceDspRevision.get();
    }

    public static void enableAsyncPersistence()
    {
        asyncPersistenceEnabled = true;
    }

    public static void setAsyncPersistenceForTest(boolean enabled)
    {
        asyncPersistenceEnabled = enabled;
        if (!enabled)
        {
            flushSync();
        }
    }

    private static void rebuildSnapshotLocked()
    {
        ConcurrentHashMap<String, Object> fresh = new ConcurrentHashMap<>();
        Iterator<String> keys = config.keys();
        while (keys.hasNext())
        {
            String k = keys.next();
            Object v = config.opt(k);
            if (v != null && v != JSONObject.NULL)
            {
                fresh.put(k, v);
            }
        }
        snapshot = fresh;
        voiceDspRevision.incrementAndGet();
    }

    public static File getConfigFile()
    {
        synchronized (LOCK)
        {
            if (file == null)
                file = new File(Utils.GetZaloXposedDir(), "config.json");
            return file;
        }
    }

    public static void setConfigFileForTest(File testFile)
    {
        synchronized (LOCK)
        {
            if (pendingSave != null)
            {
                pendingSave.cancel(false);
                pendingSave = null;
            }
            file = testFile;
            config = new JSONObject();
            rebuildSnapshotLocked();
        }
    }

    @SuppressWarnings("ResultOfMethodCallIgnored")
    public static void applyPrivatePermissions(File target)
    {
        if (target == null) return;
        try
        {
            target.setReadable(false, false);
            target.setWritable(false, false);
            target.setExecutable(false, false);
            target.setReadable(true, true);
            target.setWritable(true, true);
        }
        catch (Throwable ignored) { }
        try
        {
            android.system.Os.chmod(target.getAbsolutePath(), 0600);
        }
        catch (Throwable ignored) { }
    }

    public static void addOnConfigChangedListener(OnConfigChangedListener listener)
    {
        if (listener == null) return;
        synchronized (LOCK)
        {
            listeners.add(listener);
        }
    }

    public static void removeOnConfigChangedListener(OnConfigChangedListener listener)
    {
        synchronized (LOCK)
        {
            listeners.remove(listener);
        }
    }

    private static void notifyConfigChanged(String key, Object oldValue, Object newValue)
    {
        List<OnConfigChangedListener> snapshot;
        synchronized (LOCK)
        {
            if (listeners.isEmpty()) return;
            snapshot = new ArrayList<>(listeners);
        }
        for (OnConfigChangedListener listener : snapshot)
        {
            try
            {
                listener.onConfigChanged(key, oldValue, newValue);
            }
            catch (Exception e)
            {
                Logger.e(e);
            }
        }
    }

    private static String readBoundedUtf8(InputStream is, int maxBytes) throws IOException
    {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int total = 0;
        int n;
        while ((n = is.read(buf)) != -1)
        {
            total += n;
            if (total > maxBytes)
                return null;
            baos.write(buf, 0, n);
        }
        return baos.toString(StandardCharsets.UTF_8.name());
    }

    private static void clampNumericField(JSONObject obj, String key, double min, double max)
    {
        Object val = obj.opt(key);
        if (val instanceof Number n)
        {
            double d = n.doubleValue();
            if (Double.isNaN(d) || Double.isInfinite(d))
                obj.remove(key);
            else
            {
                double clamped = Math.max(min, Math.min(max, d));
                if (clamped != d)
                {
                    try { obj.put(key, clamped); } catch (Exception ignored) { }
                }
            }
        }
    }

    private static void clampIntField(JSONObject obj, String key, int min, int max)
    {
        Object val = obj.opt(key);
        if (val instanceof Number n)
        {
            int iv = n.intValue();
            int clamped = Math.max(min, Math.min(max, iv));
            if (clamped != iv)
            {
                try { obj.put(key, clamped); } catch (Exception ignored) { }
            }
        }
    }

    private static void clampLongMin(JSONObject obj, String key, long min)
    {
        Object val = obj.opt(key);
        if (val instanceof Number n)
        {
            long lv = n.longValue();
            if (lv < min)
            {
                try { obj.put(key, min); } catch (Exception ignored) { }
            }
        }
    }

    private static JSONObject sanitizeConfig(JSONObject raw, String preservePinHash)
    {
        JSONObject clean = raw != null ? raw : new JSONObject();
        clean.remove("enable_fake_group_role");
        clean.remove("fake_group_role_level");

        if (clean.has(KEY_APP_LOCK_PIN_HASH) && !(clean.opt(KEY_APP_LOCK_PIN_HASH) instanceof String))
            clean.remove(KEY_APP_LOCK_PIN_HASH);
        if (preservePinHash != null && !preservePinHash.isEmpty() && !clean.has(KEY_APP_LOCK_PIN_HASH))
        {
            try { clean.put(KEY_APP_LOCK_PIN_HASH, preservePinHash); } catch (Exception ignored) { }
        }

        clampIntField(clean, KEY_ANIMATION_INTENSITY, 0, 2);
        clampNumericField(clean, KEY_BG_OPACITY, 0.0, 1.0);
        clampNumericField(clean, KEY_GLASS_OPACITY, 0.0, 1.0);
        clampNumericField(clean, KEY_GLASS_LIGHTING_INTENSITY, 0.0, 1.5);
        clampNumericField(clean, KEY_CHAT_FONT_SCALE, 0.7, 2.0);
        clampIntField(clean, KEY_DEFAULT_RTF_SIZE, 0, 64);
        clampLongMin(clean, KEY_MSG_TTL, 0L);

        // Voice DSP bounds
        clampNumericField(clean, KEY_VOICE_DSP_GAIN_DB, -12.0, 18.0);
        clampNumericField(clean, KEY_VOICE_DSP_NOISE_GATE_DB, -60.0, -20.0);
        clampNumericField(clean, KEY_VOICE_DSP_EQ_BASS_DB, -12.0, 12.0);
        clampNumericField(clean, KEY_VOICE_DSP_EQ_MID_DB, -12.0, 12.0);
        clampNumericField(clean, KEY_VOICE_DSP_EQ_TREBLE_DB, -12.0, 12.0);
        clampNumericField(clean, KEY_VOICE_DSP_PITCH, 0.65, 1.55);
        clampNumericField(clean, KEY_VOICE_DSP_MORPH_STRENGTH, 0.0, 1.0);
        clampNumericField(clean, KEY_VOICE_DSP_NUKE_INTENSITY, 0.0, 1.0);
        clampIntField(clean, KEY_STICKER_GLASS_STYLE, 0, 4);
        if (clean.has(KEY_FONT_INJECT_CUSTOM_FILE))
        {
            Object fObj = clean.opt(KEY_FONT_INJECT_CUSTOM_FILE);
            if (!(fObj instanceof String s) || s.contains("/") || s.contains("\\") || s.contains(".."))
                clean.remove(KEY_FONT_INJECT_CUSTOM_FILE);
        }
        return clean;
    }

    @SuppressWarnings("ResultOfMethodCallIgnored")
    public static void Load() 
    {
        synchronized (LOCK)
        {
            try 
            {
                File configFile = getConfigFile();
                if (!configFile.exists())
                {
                    config = new JSONObject();
                    rebuildSnapshotLocked();
                    if (asyncPersistenceEnabled)
                        save();
                    else
                        writePayloadToDisk(config.toString(), configFile);
                    return;
                }
                applyPrivatePermissions(configFile);
                if (!configFile.isFile() || configFile.length() > MAX_CONFIG_BYTES)
                {
                    config = new JSONObject();
                    rebuildSnapshotLocked();
                    if (asyncPersistenceEnabled)
                        save();
                    else
                        writePayloadToDisk(config.toString(), configFile);
                    return;
                }
                String content;
                try (FileInputStream fis = new FileInputStream(configFile))
                {
                    content = readBoundedUtf8(fis, MAX_CONFIG_BYTES);
                }
                if (content == null || content.trim().isEmpty())
                {
                    config = new JSONObject();
                    rebuildSnapshotLocked();
                    return;
                }
                config = sanitizeConfig(new JSONObject(content), null);
                rebuildSnapshotLocked();
            } 
            catch (Exception e)
            {
                Logger.e("Config.Load failed", e);
                config = new JSONObject();
                rebuildSnapshotLocked();
            }
        }
    }

    private static ScheduledExecutorService ensureSaveExecutorLocked()
    {
        if (saveExecutor == null || saveExecutor.isShutdown())
        {
            saveExecutor = Executors.newSingleThreadScheduledExecutor(r ->
            {
                Thread t = new Thread(r, "zaloXpose-config-io");
                t.setDaemon(true);
                return t;
            });
        }
        return saveExecutor;
    }

    private static void save()
    {
        String payloadToWrite = null;
        File targetFile = null;
        synchronized (LOCK)
        {
            if (asyncPersistenceEnabled)
            {
                if (pendingSave != null)
                {
                    pendingSave.cancel(false);
                }
                pendingSave = ensureSaveExecutorLocked().schedule(Config::flushAsyncTask, SAVE_DEBOUNCE_MS, TimeUnit.MILLISECONDS);
                return;
            }
            payloadToWrite = config.toString();
            targetFile = getConfigFile();
        }
        writePayloadToDisk(payloadToWrite, targetFile);
    }

    private static void flushAsyncTask()
    {
        String payload;
        File target;
        synchronized (LOCK)
        {
            pendingSave = null;
            payload = config.toString();
            target = getConfigFile();
        }
        writePayloadToDisk(payload, target);
    }

    public static void flushSync()
    {
        String payload;
        File target;
        synchronized (LOCK)
        {
            if (pendingSave != null)
            {
                pendingSave.cancel(false);
                pendingSave = null;
            }
            if (file == null)
            {
                return;
            }
            payload = config.toString();
            target = file;
        }
        writePayloadToDisk(payload, target);
    }

    @SuppressWarnings("ResultOfMethodCallIgnored")
    private static void writePayloadToDisk(String jsonPayload, File configFile)
    {
        if (jsonPayload == null || configFile == null) return;
        synchronized (IO_LOCK)
        {
            File tmp = null;
            try 
            {
                File parent = configFile.getParentFile();
                if (parent != null && !parent.exists())
                    parent.mkdirs();
                int pid = 0;
                try { pid = android.os.Process.myPid(); } catch (Throwable ignored) { }
                tmp = new File(parent, configFile.getName() + "." + pid + "." + Thread.currentThread().getId() + ".tmp");
                byte[] bytes = jsonPayload.getBytes(StandardCharsets.UTF_8);
                if (tmp.exists()) tmp.delete();
                try
                {
                    Files.createFile(tmp.toPath(),
                        java.nio.file.attribute.PosixFilePermissions.asFileAttribute(
                            java.nio.file.attribute.PosixFilePermissions.fromString("rw-------")));
                }
                catch (Throwable ignored) { }
                try (FileOutputStream fos = new FileOutputStream(tmp, false))
                {
                    fos.write(bytes);
                    fos.flush();
                    try { fos.getFD().sync(); } catch (IOException ignored) { }
                }
                applyPrivatePermissions(tmp);
                try
                {
                    Files.move(tmp.toPath(), configFile.toPath(),
                        StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                }
                catch (AtomicMoveNotSupportedException ignored)
                {
                    Files.move(tmp.toPath(), configFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
                }
                applyPrivatePermissions(configFile);
            }
            catch (Exception e)
            {
                Logger.e("Config.save failed", e);
            }
            finally
            {
                if (tmp != null && tmp.exists())
                {
                    try { tmp.delete(); } catch (Throwable ignored) { }
                }
            }
        }
    }

    public static final String SCOPE_ALL = "all";
    public static final String SCOPE_APPEARANCE = "appearance";
    public static final String SCOPE_VOICE_DSP = "voice_dsp";
    public static final String SCOPE_PRIVACY_CHAT = "privacy_chat";
    private static final String KEY_EXPORT_SCOPE = "_export_scope";

    public static boolean keyMatchesScope(String key, String scope)
    {
        if (key == null || key.isEmpty() || KEY_EXPORT_SCOPE.equals(key)) return false;
        String s = (scope == null || scope.trim().isEmpty()) ? SCOPE_ALL : scope.trim().toLowerCase(Locale.ROOT);
        if (SCOPE_ALL.equals(s)) return true;
        if (SCOPE_VOICE_DSP.equals(s))
        {
            return key.startsWith("voice_dsp_");
        }
        if (SCOPE_APPEARANCE.equals(s))
        {
            return key.startsWith("enable_liquid_glass")
                || key.startsWith("glass_")
                || key.startsWith("ui_palette_")
                || key.startsWith("ui_color_")
                || key.startsWith("enable_fluid_")
                || key.startsWith("enable_send_spark")
                || key.startsWith("enable_list_scroll_motion")
                || key.startsWith("enable_dialog_motion")
                || key.startsWith("animation_")
                || key.startsWith("enable_bg")
                || key.startsWith("bg_opacity")
                || key.startsWith("chat_font_")
                || key.startsWith("chat_text_color")
                || key.startsWith("default_font_")
                || key.startsWith("default_rtf_")
                || key.startsWith("font_inject_")
                || key.startsWith("sticker_glass_")
                || key.startsWith("enable_customize_bottom_row")
                || key.startsWith("hide_discovery_")
                || key.startsWith("hide_newsfeed_")
                || key.startsWith("show_groups_")
                || key.startsWith("show_more_");
        }
        if (SCOPE_PRIVACY_CHAT.equals(s))
        {
            return key.startsWith("enable_anti_")
                || key.startsWith("anti_recall_")
                || key.startsWith("anti_delete_")
                || key.equals("enable_silent_typing")
                || key.equals("block_send_seen")
                || key.startsWith("enable_ttl")
                || key.startsWith("msg_ttl")
                || key.equals("enable_client_message_editor")
                || key.equals("enable_troll_reply")
                || key.equals(KEY_RECENT_CUSTOM_REACTIONS)
                || key.startsWith("hide_media_")
                || key.startsWith("hide_biz_")
                || key.startsWith("hide_zinstant_")
                || key.startsWith("hide_feed_item_")
                || key.startsWith("block_ads_")
                || key.startsWith("disable_firebase_")
                || key.equals("disable_zalo_tracking")
                || key.startsWith("block_qos_");
        }
        return true;
    }

    public static String exportJsonRedacted()
    {
        return exportJsonRedacted(SCOPE_ALL);
    }

    public static String exportJsonRedacted(String scope)
    {
        String normalizedScope = (scope == null || scope.trim().isEmpty()) ? SCOPE_ALL : scope.trim().toLowerCase(Locale.ROOT);
        synchronized (LOCK)
        {
            try
            {
                JSONObject redacted = new JSONObject(config.toString());
                List<String> keysToRemove = new ArrayList<>();
                Iterator<String> it = redacted.keys();
                while (it.hasNext())
                {
                    String k = it.next();
                    String low = k.toLowerCase(Locale.ROOT);
                    if (KEY_APP_LOCK_PIN_HASH.equals(k)
                        || "enable_fake_group_role".equals(k)
                        || "fake_group_role_level".equals(k)
                        || low.contains("pin_hash")
                        || low.contains("token")
                        || low.contains("secret")
                        || !keyMatchesScope(k, normalizedScope))
                    {
                        keysToRemove.add(k);
                    }
                }
                for (String k : keysToRemove)
                    redacted.remove(k);
                if (!SCOPE_ALL.equals(normalizedScope))
                {
                    redacted.put(KEY_EXPORT_SCOPE, normalizedScope);
                }
                return redacted.toString(4);
            }
            catch (Exception e)
            {
                return "{}";
            }
        }
    }

    public static String getConfigJsonString()
    {
        return exportJsonRedacted(SCOPE_ALL);
    }

    public static boolean exportEncryptedToStream(OutputStream outputStream, char[] passphrase, String scope)
    {
        if (outputStream == null || passphrase == null || passphrase.length < EncryptedBackupHelper.MIN_PASSPHRASE_LENGTH)
            return false;
        try (outputStream)
        {
            String json = exportJsonRedacted(scope);
            String env = EncryptedBackupHelper.encryptToEnvelope(json, passphrase);
            if (env == null) return false;
            outputStream.write(env.getBytes(StandardCharsets.UTF_8));
            outputStream.flush();
            return true;
        }
        catch (Exception e)
        {
            Logger.e("Config.exportEncryptedToStream failed", e);
            return false;
        }
    }

    public static boolean importEncryptedFromStream(InputStream inputStream, char[] passphrase, String scope)
    {
        if (inputStream == null || passphrase == null || passphrase.length < EncryptedBackupHelper.MIN_PASSPHRASE_LENGTH)
            return false;
        try (inputStream)
        {
            String raw = readBoundedUtf8(inputStream, MAX_CONFIG_BYTES);
            if (raw == null) return false;
            String plain = EncryptedBackupHelper.decryptEnvelope(raw, passphrase);
            if (plain == null) return false;
            return importFromJsonString(plain, scope);
        }
        catch (Exception e)
        {
            Logger.e("Config.importEncryptedFromStream failed", e);
            return false;
        }
    }

    @SuppressWarnings("ResultOfMethodCallIgnored")
    public static boolean exportToFile(File targetFile)
    {
        if (targetFile == null) return false;
        try
        {
            File parent = targetFile.getParentFile();
            if (parent != null && !parent.exists())
                parent.mkdirs();
            try (FileOutputStream fos = new FileOutputStream(targetFile, false))
            {
                fos.write(exportJsonRedacted().getBytes(StandardCharsets.UTF_8));
                fos.flush();
            }
            return true;
        }
        catch (Exception e)
        {
            Logger.e("Config.exportToFile failed", e);
            return false;
        }
    }

    public static boolean importFromFile(File sourceFile)
    {
        try
        {
            if (sourceFile == null || !sourceFile.exists() || !sourceFile.isFile())
                return false;
            if (sourceFile.length() > MAX_CONFIG_BYTES)
                return false;
            try (FileInputStream fis = new FileInputStream(sourceFile))
            {
                return importFromStream(fis);
            }
        }
        catch (Exception e)
        {
            Logger.e("Config.importFromFile failed", e);
            return false;
        }
    }

    public static boolean exportToStream(OutputStream outputStream)
    {
        if (outputStream == null) return false;
        try (outputStream)
        {
            outputStream.write(exportJsonRedacted().getBytes(StandardCharsets.UTF_8));
            outputStream.flush();
            return true;
        }
        catch (Exception e)
        {
            Logger.e("Config.exportToStream failed", e);
            return false;
        }
    }

    public static boolean importFromStream(InputStream inputStream)
    {
        if (inputStream == null) return false;
        try (inputStream)
        {
            String raw = readBoundedUtf8(inputStream, MAX_CONFIG_BYTES);
            if (raw == null)
                return false;
            return importFromJsonString(raw, null);
        }
        catch (Exception e)
        {
            Logger.e("Config.importFromStream failed", e);
            return false;
        }
    }

    public static boolean importFromJsonString(String raw, String requestedScope)
    {
        if (raw == null || raw.trim().isEmpty()) return false;
        try
        {
            JSONObject parsed = new JSONObject(raw);
            String effectiveScope = (requestedScope != null && !requestedScope.trim().isEmpty())
                ? requestedScope.trim().toLowerCase(Locale.ROOT)
                : parsed.optString(KEY_EXPORT_SCOPE, SCOPE_ALL).trim().toLowerCase(Locale.ROOT);
            parsed.remove(KEY_EXPORT_SCOPE);

            synchronized (LOCK)
            {
                // Never allow imported JSON to overwrite, wipe, or disable local security/lock state.
                for (String secKey : IMPORT_PROTECTED_SECURITY_KEYS)
                {
                    parsed.remove(secKey);
                }

                JSONObject target;
                if (SCOPE_ALL.equals(effectiveScope))
                {
                    target = parsed;
                    for (String secKey : IMPORT_PROTECTED_SECURITY_KEYS)
                    {
                        if (config.has(secKey))
                        {
                            try { target.put(secKey, config.opt(secKey)); } catch (Exception ignored) { }
                        }
                    }
                }
                else
                {
                    // Selective merge: preserve everything outside effectiveScope untouched
                    target = new JSONObject(config.toString());
                    Iterator<String> it = parsed.keys();
                    while (it.hasNext())
                    {
                        String k = it.next();
                        if (keyMatchesScope(k, effectiveScope))
                        {
                            try { target.put(k, parsed.opt(k)); } catch (Exception ignored) { }
                        }
                    }
                }
                String existingPin = getString(KEY_APP_LOCK_PIN_HASH, "");
                config = sanitizeConfig(target, existingPin);
                rebuildSnapshotLocked();
            }
            save();
            notifyConfigChanged("*", null, null);
            return true;
        }
        catch (Exception e)
        {
            Logger.e("Config.importFromJsonString failed", e);
            return false;
        }
    }

    private static boolean getBoolean(String key, boolean defaultValue)
    {
        Object val = snapshot.get(key);
        return (val instanceof Boolean b) ? b : defaultValue;
    }

    private static int getInt(String key, int defaultValue)
    {
        Object val = snapshot.get(key);
        return (val instanceof Number n) ? n.intValue() : defaultValue;
    }

    private static int getIntClamped(String key, int defaultValue, int min, int max)
    {
        int val = getInt(key, defaultValue);
        return Math.max(min, Math.min(max, val));
    }

    private static long getLong(String key, long defaultValue)
    {
        Object val = snapshot.get(key);
        return (val instanceof Number n) ? n.longValue() : defaultValue;
    }

    private static float getFloat(String key, float defaultValue)
    {
        Object val = snapshot.get(key);
        if (val instanceof Number n)
        {
            float f = n.floatValue();
            if (!Float.isNaN(f) && !Float.isInfinite(f))
                return f;
        }
        return defaultValue;
    }

    private static float getFloatClamped(String key, float defaultValue, float min, float max)
    {
        float val = getFloat(key, defaultValue);
        return Math.max(min, Math.min(max, val));
    }

    private static String getString(String key, String defaultValue)
    {
        Object val = snapshot.get(key);
        return (val instanceof String s) ? s : defaultValue;
    }

    private static void set(String key, Object value)
    {
        Object oldValue;
        synchronized (LOCK)
        {
            try
            {
                oldValue = config.opt(key);
                config.putOpt(key, value);
                if (value == null || value == JSONObject.NULL)
                {
                    snapshot.remove(key);
                }
                else
                {
                    snapshot.put(key, value);
                }
                if (key != null && key.startsWith("voice_dsp_"))
                {
                    voiceDspRevision.incrementAndGet();
                }
            }
            catch (Exception e)
            {
                Logger.e("Config.set failed", e);
                return;
            }
        }
        save();
        notifyConfigChanged(key, oldValue, value);
    }

    public static final String KEY_ENABLE_LIQUID_GLASS = "enable_liquid_glass";

    public static boolean getEnableLiquidGlass()
    {
        return getBoolean(KEY_ENABLE_LIQUID_GLASS, true);
    }

    public static void setEnableLiquidGlass(boolean value)
    {
        set(KEY_ENABLE_LIQUID_GLASS, value);
    }

    public static final String KEY_ENABLE_FLUID_ANIMATIONS = "enable_fluid_animations";

    public static boolean getEnableFluidAnimations()
    {
        return getBoolean(KEY_ENABLE_FLUID_ANIMATIONS, true);
    }

    public static void setEnableFluidAnimations(boolean value)
    {
        set(KEY_ENABLE_FLUID_ANIMATIONS, value);
    }

    public static final String KEY_ANIMATION_INTENSITY = "animation_intensity";

    public static int getAnimationIntensity()
    {
        return getIntClamped(KEY_ANIMATION_INTENSITY, 1, 0, 2);
    }

    public static void setAnimationIntensity(int value)
    {
        set(KEY_ANIMATION_INTENSITY, Math.max(0, Math.min(2, value)));
    }

    public static final String KEY_UNLOCK_HIDDEN_FEATURES = "unlock_hidden_features";

    public static boolean getUnlockHiddenFeatures()
    {
        return getBoolean(KEY_UNLOCK_HIDDEN_FEATURES, true);
    }

    public static void setUnlockHiddenFeatures(boolean value)
    {
        set(KEY_UNLOCK_HIDDEN_FEATURES, value);
    }

    public static final String KEY_UNLIMITED_PIN = "unlimited_pin_chats";

    public static boolean getUnlimitedPin()
    {
        return getBoolean(KEY_UNLIMITED_PIN, true);
    }

    public static void setUnlimitedPin(boolean value)
    {
        set(KEY_UNLIMITED_PIN, value);
    }

    public static final String KEY_UNLIMITED_COMMUNITY = "unlimited_community";

    public static boolean getUnlimitedCommunity()
    {
        return getBoolean(KEY_UNLIMITED_COMMUNITY, true);
    }

    public static void setUnlimitedCommunity(boolean value)
    {
        set(KEY_UNLIMITED_COMMUNITY, value);
    }

    public static final String KEY_ENABLE_SEND_SPARK = "enable_send_spark";

    public static boolean getEnableSendSpark()
    {
        return getBoolean(KEY_ENABLE_SEND_SPARK, true);
    }

    public static void setEnableSendSpark(boolean value)
    {
        set(KEY_ENABLE_SEND_SPARK, value);
    }

    public static final String KEY_CHAT_TEXT_COLOR = "chat_text_color";

    public static int getChatTextColor()
    {
        return getInt(KEY_CHAT_TEXT_COLOR, 0);
    }

    public static void setChatTextColor(int value)
    {
        set(KEY_CHAT_TEXT_COLOR, value);
    }

    public static final String KEY_CHAT_FONT_SCALE = "chat_font_scale";

    public static float getChatFontScale()
    {
        return getFloatClamped(KEY_CHAT_FONT_SCALE, 1.0f, 0.7f, 2.0f);
    }

    public static void setChatFontScale(float value)
    {
        double clamped = Math.max(0.7, Math.min(2.0, (Float.isNaN(value) || Float.isInfinite(value)) ? 1.0 : value));
        set(KEY_CHAT_FONT_SCALE, clamped);
    }

    public static final String KEY_CHAT_FONT_FAMILY = "chat_font_family";

    public static int getChatFontFamily()
    {
        return getInt(KEY_CHAT_FONT_FAMILY, 0);
    }

    public static void setChatFontFamily(int value)
    {
        set(KEY_CHAT_FONT_FAMILY, value);
    }

    public static final String KEY_DEFAULT_RTF_COLOR = "default_rtf_color";

    public static String getDefaultRtfColor()
    {
        return getString(KEY_DEFAULT_RTF_COLOR, "");
    }

    public static void setDefaultRtfColor(String value)
    {
        set(KEY_DEFAULT_RTF_COLOR, value != null ? value : "");
    }

    public static final String KEY_DEFAULT_RTF_SIZE = "default_rtf_size";

    public static int getDefaultRtfSize()
    {
        return getInt(KEY_DEFAULT_RTF_SIZE, 0);
    }

    public static void setDefaultRtfSize(int value)
    {
        set(KEY_DEFAULT_RTF_SIZE, value);
    }

    public static final String KEY_DISABLE_FLAG_SECURE = "disable_flag_secure";

    public static boolean getDisableFlagSecure()
    {
        return getBoolean(KEY_DISABLE_FLAG_SECURE, false);
    }

    public static void setDisableFlagSecure(boolean value)
    {
        set(KEY_DISABLE_FLAG_SECURE, value);
    }

    public static final String KEY_ENABLE_PRIVACY_SHIELD = "enable_privacy_shield";

    public static boolean getEnablePrivacyShield()
    {
        return getBoolean(KEY_ENABLE_PRIVACY_SHIELD, true);
    }

    public static void setEnablePrivacyShield(boolean value)
    {
        set(KEY_ENABLE_PRIVACY_SHIELD, value);
    }

    public static final String KEY_QUICK_REPLIES = "quick_reply_snippets";

    public static List<String> getQuickReplies()
    {
        List<String> list = new ArrayList<>();
        synchronized (LOCK)
        {
            try
            {
                JSONArray arr = config.optJSONArray(KEY_QUICK_REPLIES);
                if (arr != null)
                {
                    for (int i = 0; i < arr.length(); i++)
                    {
                        String s = arr.optString(i, "");
                        if (!s.isEmpty()) list.add(s);
                    }
                    return list;
                }
            }
            catch (Throwable ignored) {}
        }

        // Clean initial defaults if never customized
        list.add("Đang bận chút, lát nhắn lại nha.");
        list.add("Ok chốt vậy đi.");
        list.add("Đợi xíu đang ra tới nơi.");
        return list;
    }

    public static void setQuickReplies(List<String> items)
    {
        try
        {
            JSONArray arr = new JSONArray();
            if (items != null)
            {
                for (String s : items)
                {
                    if (s != null && !s.trim().isEmpty()) arr.put(s.trim());
                }
            }
            set(KEY_QUICK_REPLIES, arr);
        }
        catch (Throwable e)
        {
            Logger.e(e);
        }
    }

    public static final String KEY_ENABLE_BACKGROUND = "enable_bg";

    public static boolean getEnableBackground()
    {
        return getBoolean(KEY_ENABLE_BACKGROUND, false);
    }

    public static void setEnableBackground(boolean value)
    {
        set(KEY_ENABLE_BACKGROUND, value);
    }

    public static final String KEY_BG_OPACITY = "bg_opacity";

    public static float getBackgroundOpacity()
    {
        return getFloatClamped(KEY_BG_OPACITY, 0.25f, 0.0f, 1.0f);
    }

    public static void setBackgroundOpacity(float value)
    {
        double clamped = Math.max(0.0, Math.min(1.0, Float.isNaN(value) ? 0.25 : value));
        set(KEY_BG_OPACITY, clamped);
    }

    public static final String KEY_ENABLE_CLIENT_MESSAGE_EDITOR = "enable_client_message_editor";

    public static boolean getEnableClientMessageEditor()
    {
        return getBoolean(KEY_ENABLE_CLIENT_MESSAGE_EDITOR, true);
    }

    public static void setEnableClientMessageEditor(boolean value)
    {
        set(KEY_ENABLE_CLIENT_MESSAGE_EDITOR, value);
    }

    public static final String KEY_ENABLE_TROLL_REPLY = "enable_troll_reply";

    public static boolean getEnableTrollReply()
    {
        return getBoolean(KEY_ENABLE_TROLL_REPLY, true);
    }

    public static void setEnableTrollReply(boolean value)
    {
        set(KEY_ENABLE_TROLL_REPLY, value);
    }

    public static final String KEY_DEFAULT_FONT_STYLE = "default_font_style";

    public static String getDefaultFontStyle()
    {
        return getString(KEY_DEFAULT_FONT_STYLE, "none");
    }

    public static void setDefaultFontStyle(String value)
    {
        set(KEY_DEFAULT_FONT_STYLE, value != null ? value : "none");
    }

    public static final String KEY_ENABLE_EXTENDED_GRID_MENU = "enable_extended_grid_menu";

    public static boolean getEnableExtendedGridMenu()
    {
        return getBoolean(KEY_ENABLE_EXTENDED_GRID_MENU, false);
    }

    public static void setEnableExtendedGridMenu(boolean value)
    {
        set(KEY_ENABLE_EXTENDED_GRID_MENU, value);
    }

    public static final String KEY_ENABLE_EXTENDED_GROUP_RIGHT_MENU = "enable_extended_group_right_menu";

    public static boolean getEnableExtendedGroupRightMenu()
    {
        return getBoolean(KEY_ENABLE_EXTENDED_GROUP_RIGHT_MENU, false);
    }

    public static void setEnableExtendedGroupRightMenu(boolean value)
    {
        set(KEY_ENABLE_EXTENDED_GROUP_RIGHT_MENU, value);
    }

    public static final String KEY_ENABLE_CHAT_HEAD = "enable_chat_head";

    public static boolean getEnableChatHead()
    {
        return getBoolean(KEY_ENABLE_CHAT_HEAD, false);
    }

    public static void setEnableChatHead(boolean value)
    {
        set(KEY_ENABLE_CHAT_HEAD, value);
    }

    public static final String KEY_UNLOCK_Z_CLOUD = "unlock_z_cloud";

    public static boolean getUnlockZCloud()
    {
        return getBoolean(KEY_UNLOCK_Z_CLOUD, false);
    }

    public static void setUnlockZCloud(boolean value)
    {
        set(KEY_UNLOCK_Z_CLOUD, value);
    }

    public static final String KEY_ENABLE_TTL_OVERRIDE = "enable_msg_ttl_override";

    public static boolean getEnableTTLOverride()
    {
        return getBoolean(KEY_ENABLE_TTL_OVERRIDE, false);
    }

    public static void setEnableTTLOverride(boolean value)
    {
        set(KEY_ENABLE_TTL_OVERRIDE, value);
    }

    public static final String KEY_MSG_TTL = "msg_ttl_value";

    public static long getTTL()
    {
        return Math.max(0L, getLong(KEY_MSG_TTL, 0L));
    }

    public static void setTTL(long value)
    {
        set(KEY_MSG_TTL, Math.max(0L, value));
    }

    public static final String KEY_ENABLE_SHARE_HIDDEN_STICKER_PACK = "enable_share_hidden_sticker_pack";

    public static boolean getEnableShareHiddenStickerPack()
    {
        return getBoolean(KEY_ENABLE_SHARE_HIDDEN_STICKER_PACK, false);
    }

    public static void setEnableShareHiddenStickerPack(boolean value)
    {
        set(KEY_ENABLE_SHARE_HIDDEN_STICKER_PACK, value);
    }

    public static final String KEY_ENABLE_EXTENDED_GROUP_SETTING_MENU = "enable_extended_group_setting_menu";

    public static boolean getEnableExtendedGroupSettingMenu()
    {
        return getBoolean(KEY_ENABLE_EXTENDED_GROUP_SETTING_MENU, false);
    }

    public static void setEnableExtendedGroupSettingMenu(boolean value)
    {
        set(KEY_ENABLE_EXTENDED_GROUP_SETTING_MENU, value);
    }

    public static final String KEY_HIDE_MEDIA_BOX = "ads_hide_media_box";

    public static boolean getHideMediaBox()
    {
        return getBoolean(KEY_HIDE_MEDIA_BOX, false);
    }

    public static void setHideMediaBox(boolean value)
    {
        set(KEY_HIDE_MEDIA_BOX, value);
    }

    public static final String KEY_HIDE_BIZ_BOX = "ads_hide_business_box";

    public static boolean getHideBizBox()
    {
        return getBoolean(KEY_HIDE_BIZ_BOX, false);
    }

    public static void setHideBizBox(boolean value)
    {
        set(KEY_HIDE_BIZ_BOX, value);
    }

    public static final String KEY_ENABLE_CUSTOMIZE_BOTTOM_ROW = "enable_customize_bottom_row";

    public static boolean getEnableCustomizeBottomRow()
    {
        return getBoolean(KEY_ENABLE_CUSTOMIZE_BOTTOM_ROW, false);
    }

    public static void setEnableCustomizeBottomRow(boolean value)
    {
        set(KEY_ENABLE_CUSTOMIZE_BOTTOM_ROW, value);
    }

    public static final String KEY_HIDE_DISCOVERY_TAB = "ads_hide_discovery_tab";

    public static boolean getHideDiscoveryTab()
    {
        return getBoolean(KEY_HIDE_DISCOVERY_TAB, false);
    }

    public static void setHideDiscoveryTab(boolean value)
    {
        set(KEY_HIDE_DISCOVERY_TAB, value);
    }

    public static final String KEY_HIDE_NEWS_FEED_TAB = "ads_hide_news_feed_tab";

    public static boolean getHideNewsFeedTab()
    {
        return getBoolean(KEY_HIDE_NEWS_FEED_TAB, false);
    }

    public static void setHideNewsFeedTab(boolean value)
    {
        set(KEY_HIDE_NEWS_FEED_TAB, value);
    }

    public static final String KEY_SHOW_MORE_TAB = "ads_show_more_tab";

    public static boolean getShowMoreTab()
    {
        return getBoolean(KEY_SHOW_MORE_TAB, false);
    }

    public static void setShowMoreTab(boolean value)
    {
        set(KEY_SHOW_MORE_TAB, value);
    }

    public static final String KEY_SHOW_GROUPS_TAB = "ads_show_groups_tab";

    public static boolean getShowGroupsTab()
    {
        return getBoolean(KEY_SHOW_GROUPS_TAB, false);
    }

    public static void setShowGroupsTab(boolean value)
    {
        set(KEY_SHOW_GROUPS_TAB, value);
    }

    public static final String KEY_ENABLE_ANTI_RECALL = "enable_anti_recall";

    public static boolean getEnableAntiRecall()
    {
        return getBoolean(KEY_ENABLE_ANTI_RECALL, false);
    }

    public static void setEnableAntiRecall(boolean value)
    {
        set(KEY_ENABLE_ANTI_RECALL, value);
    }

    public static final String KEY_ENABLE_ANTI_DELETE = "enable_anti_delete";

    public static boolean getEnableAntiDelete()
    {
        return getBoolean(KEY_ENABLE_ANTI_DELETE, false);
    }

    public static void setEnableAntiDelete(boolean value)
    {
        set(KEY_ENABLE_ANTI_DELETE, value);
    }

    public static final String KEY_ANTI_RECALL_INCLUDE_ME = "anti_recall_include_me";

    public static boolean getAntiRecallIncludeMe()
    {
        return getBoolean(KEY_ANTI_RECALL_INCLUDE_ME, false);
    }

    public static void setAntiRecallIncludeMe(boolean value)
    {
        set(KEY_ANTI_RECALL_INCLUDE_ME, value);
    }

    public static final String KEY_ANTI_DELETE_INCLUDE_MY_DELETION = "anti_delete_include_my_deletion";

    public static boolean getAntiDeleteIncludeMyDeletion()
    {
        return getBoolean(KEY_ANTI_DELETE_INCLUDE_MY_DELETION, false);
    }

    public static void setAntiDeleteIncludeMyDeletion(boolean value)
    {
        set(KEY_ANTI_DELETE_INCLUDE_MY_DELETION, value);
    }

    public static final String KEY_HIDE_Z_INSTANT_ADS = "ads_hide_z_instant";

    public static boolean getHideZInstantAds()
    {
        return getBoolean(KEY_HIDE_Z_INSTANT_ADS, false);
    }

    public static void setHideZInstantAds(boolean value)
    {
        set(KEY_HIDE_Z_INSTANT_ADS, value);
    }

    public static final String KEY_HIDE_FEED_ITEM_Z_INSTANT_ADS = "ads_hide_feed_item_z_instant";

    public static boolean getHideFeedItemZInstantAds()
    {
        return getBoolean(KEY_HIDE_FEED_ITEM_Z_INSTANT_ADS, false);
    }

    public static void setHideFeedItemZInstantAds(boolean value)
    {
        set(KEY_HIDE_FEED_ITEM_Z_INSTANT_ADS, value);
    }

    public static final String KEY_BLOCK_ADS_ENDPOINTS = "block_ads_endpoints";

    public static boolean getBlockAdsEndpoints()
    {
        return getBoolean(KEY_BLOCK_ADS_ENDPOINTS, false);
    }

    public static void setBlockAdsEndpoints(boolean value)
    {
        set(KEY_BLOCK_ADS_ENDPOINTS, value);
    }

    public static final String KEY_DISABLE_FIREBASE_LOGGING = "logging_disable_firebase";

    public static boolean getDisableFirebaseLogging()
    {
        return getBoolean(KEY_DISABLE_FIREBASE_LOGGING, true);
    }

    public static void setDisableFirebaseLogging(boolean value)
    {
        set(KEY_DISABLE_FIREBASE_LOGGING, value);
    }

    public static final String KEY_DISABLE_ZALO_TRACKING = "logging_disable_zalo_tracking";

    public static boolean getDisableZaloTracking()
    {
        return getBoolean(KEY_DISABLE_ZALO_TRACKING, true);
    }

    public static void setDisableZaloTracking(boolean value)
    {
        set(KEY_DISABLE_ZALO_TRACKING, value);
    }

    public static final String KEY_BLOCK_ZALO_QOS = "logging_block_zalo_qos";

    public static boolean getBlockQoSEndpoints()
    {
        return getBoolean(KEY_BLOCK_ZALO_QOS, true);
    }

    public static void setBlockQoSEndpoints(boolean value)
    {
        set(KEY_BLOCK_ZALO_QOS, value);
    }

    public static final String KEY_ENABLE_SILENT_TYPING = "enable_silent_typing";

    public static boolean getEnableSilentTyping()
    {
        return getBoolean(KEY_ENABLE_SILENT_TYPING, false);
    }

    public static void setEnableSilentTyping(boolean value)
    {
        set(KEY_ENABLE_SILENT_TYPING, value);
    }

    public static final String KEY_BLOCK_SEND_SEEN = "block_send_seen";

    public static boolean getBlockSendSeen()
    {
        return getBoolean(KEY_BLOCK_SEND_SEEN, false);
    }

    public static void setBlockSendSeen(boolean value)
    {
        set(KEY_BLOCK_SEND_SEEN, value);
    }

    public static final String KEY_RESTORE_PROFILE_MUSIC = "restore_profile_music";

    public static boolean getRestoreProfileMusic()
    {
        return getBoolean(KEY_RESTORE_PROFILE_MUSIC, false);
    }

    public static void setRestoreProfileMusic(boolean value)
    {
        set(KEY_RESTORE_PROFILE_MUSIC, value);
    }

    public static final String KEY_RESTORE_GOOGLE_DRIVE_BACKUP = "restore_google_drive_backup";

    public static boolean getRestoreGoogleDriveBackup()
    {
        return getBoolean(KEY_RESTORE_GOOGLE_DRIVE_BACKUP, false);
    }

    public static void setRestoreGoogleDriveBackup(boolean value)
    {
        set(KEY_RESTORE_GOOGLE_DRIVE_BACKUP, value);
    }

    // ==================== R4 Liquid Glass & Deep Color Schema ====================

    public static final String KEY_GLASS_OPACITY = "glass_opacity";

    public static float getGlassOpacity()
    {
        return getFloatClamped(KEY_GLASS_OPACITY, 0.72f, 0.0f, 1.0f);
    }

    public static void setGlassOpacity(float value)
    {
        double clamped = Math.max(0.0, Math.min(1.0, Float.isNaN(value) ? 0.72 : value));
        set(KEY_GLASS_OPACITY, clamped);
    }

    public static final String KEY_GLASS_LIGHTING_INTENSITY = "glass_lighting_intensity";

    public static float getGlassLightingIntensity()
    {
        return getFloatClamped(KEY_GLASS_LIGHTING_INTENSITY, 1.0f, 0.0f, 1.5f);
    }

    public static void setGlassLightingIntensity(float value)
    {
        double clamped = Math.max(0.0, Math.min(1.5, Float.isNaN(value) ? 1.0 : value));
        set(KEY_GLASS_LIGHTING_INTENSITY, clamped);
    }

    public static final String KEY_UI_PALETTE_ID = "ui_palette_id";

    public static String getUiPaletteId()
    {
        return getString(KEY_UI_PALETTE_ID, "ios_ice");
    }

    public static void setUiPaletteId(String value)
    {
        set(KEY_UI_PALETTE_ID, (value != null && !value.trim().isEmpty()) ? value.trim() : "ios_ice");
    }

    public static final String KEY_UI_COLOR_ACCENT = "ui_color_accent";

    public static int getUiColorAccent()
    {
        return getInt(KEY_UI_COLOR_ACCENT, 0);
    }

    public static void setUiColorAccent(int value)
    {
        set(KEY_UI_COLOR_ACCENT, value);
    }

    public static final String KEY_UI_COLOR_DOCK = "ui_color_dock";

    public static int getUiColorDock()
    {
        return getInt(KEY_UI_COLOR_DOCK, 0);
    }

    public static void setUiColorDock(int value)
    {
        set(KEY_UI_COLOR_DOCK, value);
    }

    public static final String KEY_UI_COLOR_TOP_BAR = "ui_color_top_bar";

    public static int getUiColorTopBar()
    {
        return getInt(KEY_UI_COLOR_TOP_BAR, 0);
    }

    public static void setUiColorTopBar(int value)
    {
        set(KEY_UI_COLOR_TOP_BAR, value);
    }

    public static final String KEY_UI_COLOR_CHAT_BAR = "ui_color_chat_bar";

    public static int getUiColorChatBar()
    {
        return getInt(KEY_UI_COLOR_CHAT_BAR, 0);
    }

    public static void setUiColorChatBar(int value)
    {
        set(KEY_UI_COLOR_CHAT_BAR, value);
    }

    public static final String KEY_UI_COLOR_SHEET = "ui_color_sheet";

    public static int getUiColorSheet()
    {
        return getInt(KEY_UI_COLOR_SHEET, 0);
    }

    public static void setUiColorSheet(int value)
    {
        set(KEY_UI_COLOR_SHEET, value);
    }

    public static final String KEY_UI_COLOR_CARD = "ui_color_card";

    public static int getUiColorCard()
    {
        return getInt(KEY_UI_COLOR_CARD, 0);
    }

    public static void setUiColorCard(int value)
    {
        set(KEY_UI_COLOR_CARD, value);
    }

    // ==================== R2 Security & App-Lock Schema ====================

    public static final String KEY_APP_LOCK_ENABLED = "app_lock_enabled";

    public static boolean getAppLockEnabled()
    {
        return getBoolean(KEY_APP_LOCK_ENABLED, false);
    }

    public static void setAppLockEnabled(boolean value)
    {
        set(KEY_APP_LOCK_ENABLED, value);
    }

    public static final String KEY_APP_LOCK_PIN_HASH = "app_lock_pin_hash";

    public static String getAppLockPinHash()
    {
        return getString(KEY_APP_LOCK_PIN_HASH, "");
    }

    public static void setAppLockPinHash(String value)
    {
        set(KEY_APP_LOCK_PIN_HASH, value != null ? value : "");
    }

    public static final String KEY_APP_LOCK_BIOMETRIC = "app_lock_biometric";

    public static boolean getAppLockBiometric()
    {
        return getBoolean(KEY_APP_LOCK_BIOMETRIC, true);
    }

    public static void setAppLockBiometric(boolean value)
    {
        set(KEY_APP_LOCK_BIOMETRIC, value);
    }

    public static final String KEY_APP_LOCK_PROTECT_CONTROL_CENTER = "app_lock_protect_control_center";

    public static boolean getAppLockProtectControlCenter()
    {
        return getBoolean(KEY_APP_LOCK_PROTECT_CONTROL_CENTER, true);
    }

    public static void setAppLockProtectControlCenter(boolean value)
    {
        set(KEY_APP_LOCK_PROTECT_CONTROL_CENTER, value);
    }

    public static final String KEY_APP_LOCK_PROTECT_PRIVACY_SHIELD = "app_lock_protect_privacy_shield";

    public static boolean getAppLockProtectPrivacyShield()
    {
        return getBoolean(KEY_APP_LOCK_PROTECT_PRIVACY_SHIELD, true);
    }

    public static void setAppLockProtectPrivacyShield(boolean value)
    {
        set(KEY_APP_LOCK_PROTECT_PRIVACY_SHIELD, value);
    }

    public static final String KEY_PRIVACY_SHIELD_PERSIST = "privacy_shield_persist";

    public static boolean getPrivacyShieldPersist()
    {
        return getBoolean(KEY_PRIVACY_SHIELD_PERSIST, false);
    }

    public static void setPrivacyShieldPersist(boolean value)
    {
        set(KEY_PRIVACY_SHIELD_PERSIST, value);
    }

    public static final String KEY_PRIVACY_SHIELD_ACTIVE = "privacy_shield_active";

    public static boolean getPrivacyShieldActive()
    {
        return getBoolean(KEY_PRIVACY_SHIELD_ACTIVE, false);
    }

    public static void setPrivacyShieldActive(boolean value)
    {
        set(KEY_PRIVACY_SHIELD_ACTIVE, value);
    }

    public static final String KEY_ENABLE_DOH = "enable_doh";

    public static boolean getEnableDoh()
    {
        return getBoolean(KEY_ENABLE_DOH, false);
    }

    public static void setEnableDoh(boolean value)
    {
        set(KEY_ENABLE_DOH, value);
    }

    public static final String KEY_RECENT_CUSTOM_REACTIONS = "recent_custom_reactions";

    public static List<String> getRecentCustomReactions()
    {
        List<String> list = new ArrayList<>();
        synchronized (LOCK)
        {
            try
            {
                JSONArray arr = config.optJSONArray(KEY_RECENT_CUSTOM_REACTIONS);
                if (arr != null && arr.length() > 0)
                {
                    for (int i = 0; i < arr.length(); i++)
                    {
                        String s = arr.optString(i, "").trim();
                        if (!s.isEmpty()) list.add(s);
                    }
                    if (!list.isEmpty()) return list;
                }
            }
            catch (Throwable ignored) {}
        }
        list.add("OK");
        list.add("Đỉnh");
        list.add("10đ");
        list.add("Chốt");
        list.add("🫡");
        list.add("❤️‍🔥");
        list.add("👏");
        list.add("💀");
        return list;
    }

    public static void addRecentCustomReaction(String reaction)
    {
        if (reaction == null) return;
        String clean = reaction.trim();
        if (clean.isEmpty()) return;
        List<String> current = getRecentCustomReactions();
        List<String> next = new ArrayList<>();
        next.add(clean);
        for (String item : current)
        {
            if (!clean.equals(item) && next.size() < 12)
                next.add(item);
        }
        JSONArray arr = new JSONArray();
        for (String item : next) arr.put(item);
        set(KEY_RECENT_CUSTOM_REACTIONS, arr);
    }

    // ==================== Voice DSP Settings Schema (v1.2.0) ====================

    public static final String KEY_VOICE_DSP_ENABLED = "voice_dsp_enabled";
    public static final String KEY_VOICE_DSP_PRESET = "voice_dsp_preset";
    public static final String KEY_VOICE_DSP_GAIN_DB = "voice_dsp_gain_db";
    public static final String KEY_VOICE_DSP_NOISE_GATE_DB = "voice_dsp_noise_gate_db";
    public static final String KEY_VOICE_DSP_EQ_BASS_DB = "voice_dsp_eq_bass_db";
    public static final String KEY_VOICE_DSP_EQ_MID_DB = "voice_dsp_eq_mid_db";
    public static final String KEY_VOICE_DSP_EQ_TREBLE_DB = "voice_dsp_eq_treble_db";
    public static final String KEY_VOICE_DSP_PITCH = "voice_dsp_pitch";
    public static final String KEY_VOICE_DSP_MODE = "voice_dsp_mode";
    public static final String KEY_VOICE_DSP_MORPH_STRENGTH = "voice_dsp_morph_strength";
    public static final String KEY_VOICE_DSP_NUKE_ENABLED = "voice_dsp_nuke_enabled";
    public static final String KEY_VOICE_DSP_NUKE_INTENSITY = "voice_dsp_nuke_intensity";
    public static final String KEY_VOICE_DSP_HW_NS = "voice_dsp_hw_ns";
    public static final String KEY_VOICE_DSP_HW_AEC = "voice_dsp_hw_aec";
    public static final String KEY_VOICE_DSP_HW_AGC = "voice_dsp_hw_agc";

    public static boolean getVoiceDspEnabled()
    {
        return getBoolean(KEY_VOICE_DSP_ENABLED, false);
    }

    public static void setVoiceDspEnabled(boolean value)
    {
        set(KEY_VOICE_DSP_ENABLED, value);
    }

    public static String getVoiceDspPreset()
    {
        String p = getString(KEY_VOICE_DSP_PRESET, "studio");
        return (p == null || p.trim().isEmpty()) ? "studio" : p.trim();
    }

    public static void setVoiceDspPreset(String value)
    {
        set(KEY_VOICE_DSP_PRESET, (value == null || value.trim().isEmpty()) ? "studio" : value.trim());
    }

    public static float getVoiceDspGainDb()
    {
        return getFloatClamped(KEY_VOICE_DSP_GAIN_DB, 0.0f, -12.0f, 18.0f);
    }

    public static void setVoiceDspGainDb(float value)
    {
        if (Float.isNaN(value) || Float.isInfinite(value)) value = 0.0f;
        set(KEY_VOICE_DSP_GAIN_DB, Math.max(-12.0f, Math.min(18.0f, value)));
    }

    public static float getVoiceDspNoiseGateDb()
    {
        return getFloatClamped(KEY_VOICE_DSP_NOISE_GATE_DB, -45.0f, -60.0f, -20.0f);
    }

    public static void setVoiceDspNoiseGateDb(float value)
    {
        if (Float.isNaN(value) || Float.isInfinite(value)) value = -45.0f;
        set(KEY_VOICE_DSP_NOISE_GATE_DB, Math.max(-60.0f, Math.min(-20.0f, value)));
    }

    public static float getVoiceDspEqBassDb()
    {
        return getFloatClamped(KEY_VOICE_DSP_EQ_BASS_DB, 0.0f, -12.0f, 12.0f);
    }

    public static void setVoiceDspEqBassDb(float value)
    {
        if (Float.isNaN(value) || Float.isInfinite(value)) value = 0.0f;
        set(KEY_VOICE_DSP_EQ_BASS_DB, Math.max(-12.0f, Math.min(12.0f, value)));
    }

    public static float getVoiceDspEqMidDb()
    {
        return getFloatClamped(KEY_VOICE_DSP_EQ_MID_DB, 0.0f, -12.0f, 12.0f);
    }

    public static void setVoiceDspEqMidDb(float value)
    {
        if (Float.isNaN(value) || Float.isInfinite(value)) value = 0.0f;
        set(KEY_VOICE_DSP_EQ_MID_DB, Math.max(-12.0f, Math.min(12.0f, value)));
    }

    public static float getVoiceDspEqTrebleDb()
    {
        return getFloatClamped(KEY_VOICE_DSP_EQ_TREBLE_DB, 0.0f, -12.0f, 12.0f);
    }

    public static void setVoiceDspEqTrebleDb(float value)
    {
        if (Float.isNaN(value) || Float.isInfinite(value)) value = 0.0f;
        set(KEY_VOICE_DSP_EQ_TREBLE_DB, Math.max(-12.0f, Math.min(12.0f, value)));
    }

    public static float getVoiceDspPitch()
    {
        return getFloatClamped(KEY_VOICE_DSP_PITCH, 1.0f, 0.65f, 1.55f);
    }

    public static void setVoiceDspPitch(float value)
    {
        if (Float.isNaN(value) || Float.isInfinite(value)) value = 1.0f;
        set(KEY_VOICE_DSP_PITCH, Math.max(0.65f, Math.min(1.55f, value)));
    }

    public static String getVoiceDspMode()
    {
        String m = getString(KEY_VOICE_DSP_MODE, "normal");
        return (m == null || m.trim().isEmpty()) ? "normal" : m.trim().toLowerCase(Locale.ROOT);
    }

    public static void setVoiceDspMode(String value)
    {
        String clean = (value == null || value.trim().isEmpty()) ? "normal" : value.trim().toLowerCase(Locale.ROOT);
        set(KEY_VOICE_DSP_MODE, clean);
    }

    public static float getVoiceDspMorphStrength()
    {
        return getFloatClamped(KEY_VOICE_DSP_MORPH_STRENGTH, 0.85f, 0.0f, 1.0f);
    }

    public static void setVoiceDspMorphStrength(float value)
    {
        if (Float.isNaN(value) || Float.isInfinite(value)) value = 0.85f;
        set(KEY_VOICE_DSP_MORPH_STRENGTH, Math.max(0.0f, Math.min(1.0f, value)));
    }

    public static boolean getVoiceDspNukeEnabled()
    {
        return getBoolean(KEY_VOICE_DSP_NUKE_ENABLED, false);
    }

    public static void setVoiceDspNukeEnabled(boolean value)
    {
        set(KEY_VOICE_DSP_NUKE_ENABLED, value);
    }

    public static float getVoiceDspNukeIntensity()
    {
        return getFloatClamped(KEY_VOICE_DSP_NUKE_INTENSITY, 0.82f, 0.0f, 1.0f);
    }

    public static void setVoiceDspNukeIntensity(float value)
    {
        if (Float.isNaN(value) || Float.isInfinite(value)) value = 0.82f;
        set(KEY_VOICE_DSP_NUKE_INTENSITY, Math.max(0.0f, Math.min(1.0f, value)));
    }

    public static boolean getVoiceDspHwNs()
    {
        return getBoolean(KEY_VOICE_DSP_HW_NS, true);
    }

    public static void setVoiceDspHwNs(boolean value)
    {
        set(KEY_VOICE_DSP_HW_NS, value);
    }

    public static boolean getVoiceDspHwAec()
    {
        return getBoolean(KEY_VOICE_DSP_HW_AEC, true);
    }

    public static void setVoiceDspHwAec(boolean value)
    {
        set(KEY_VOICE_DSP_HW_AEC, value);
    }

    public static boolean getVoiceDspHwAgc()
    {
        return getBoolean(KEY_VOICE_DSP_HW_AGC, false);
    }

    public static void setVoiceDspHwAgc(boolean value)
    {
        set(KEY_VOICE_DSP_HW_AGC, value);
    }

    // ==================== Font Injection, Video Sticker Glass & Motion Upgrades ====================

    public static final String KEY_FONT_INJECT_ENABLED = "font_inject_enabled";
    public static final String KEY_FONT_INJECT_PRESET = "font_inject_preset";
    public static final String KEY_FONT_INJECT_CUSTOM_FILE = "font_inject_custom_file";
    public static final String KEY_FONT_INJECT_SCOPE = "font_inject_scope";
    public static final String KEY_STICKER_GLASS_STYLE = "sticker_glass_style";
    public static final String KEY_STICKER_GLASS_SHEEN = "sticker_glass_sheen";
    public static final String KEY_ENABLE_LIST_SCROLL_MOTION = "enable_list_scroll_motion";
    public static final String KEY_ENABLE_DIALOG_MOTION = "enable_dialog_motion";

    public static boolean getFontInjectEnabled()
    {
        return getBoolean(KEY_FONT_INJECT_ENABLED, false);
    }

    public static void setFontInjectEnabled(boolean value)
    {
        set(KEY_FONT_INJECT_ENABLED, value);
    }

    public static String getFontInjectPreset()
    {
        String p = getString(KEY_FONT_INJECT_PRESET, "system");
        return (p == null || p.trim().isEmpty()) ? "system" : p.trim().toLowerCase(Locale.ROOT);
    }

    public static void setFontInjectPreset(String value)
    {
        String clean = (value == null || value.trim().isEmpty()) ? "system" : value.trim().toLowerCase(Locale.ROOT);
        set(KEY_FONT_INJECT_PRESET, clean);
    }

    public static String getFontInjectCustomFile()
    {
        String f = getString(KEY_FONT_INJECT_CUSTOM_FILE, "");
        if (f == null || f.contains("/") || f.contains("\\") || f.contains("..")) return "";
        return f.trim();
    }

    public static void setFontInjectCustomFile(String basename)
    {
        if (basename == null)
        {
            set(KEY_FONT_INJECT_CUSTOM_FILE, "");
            return;
        }
        String clean = basename.trim();
        if (clean.contains("/") || clean.contains("\\") || clean.contains(".."))
            clean = "";
        set(KEY_FONT_INJECT_CUSTOM_FILE, clean);
    }

    public static String getFontInjectScope()
    {
        String s = getString(KEY_FONT_INJECT_SCOPE, "all");
        return "chat".equalsIgnoreCase(s) ? "chat" : "all";
    }

    public static void setFontInjectScope(String scope)
    {
        set(KEY_FONT_INJECT_SCOPE, "chat".equalsIgnoreCase(scope) ? "chat" : "all");
    }

    public static int getStickerGlassStyle()
    {
        return getIntClamped(KEY_STICKER_GLASS_STYLE, 1, 0, 4);
    }

    public static void setStickerGlassStyle(int style)
    {
        set(KEY_STICKER_GLASS_STYLE, Math.max(0, Math.min(4, style)));
    }

    public static boolean getStickerGlassSheen()
    {
        return getBoolean(KEY_STICKER_GLASS_SHEEN, true);
    }

    public static void setStickerGlassSheen(boolean value)
    {
        set(KEY_STICKER_GLASS_SHEEN, value);
    }

    public static boolean getEnableListScrollMotion()
    {
        return getBoolean(KEY_ENABLE_LIST_SCROLL_MOTION, true);
    }

    public static void setEnableListScrollMotion(boolean value)
    {
        set(KEY_ENABLE_LIST_SCROLL_MOTION, value);
    }

    public static boolean getEnableDialogMotion()
    {
        return getBoolean(KEY_ENABLE_DIALOG_MOTION, true);
    }

    public static void setEnableDialogMotion(boolean value)
    {
        set(KEY_ENABLE_DIALOG_MOTION, value);
    }
}