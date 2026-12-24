package io.github.electroheavenvn.zaloxposed.utilities;

import android.annotation.SuppressLint;
import android.app.Dialog;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.InputType;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Google Drive OAuth2 Bridge + 1-Tap Local Backup for Zalo v26.10.02 mod.
 *
 * Why needed: Play Services rejects GoogleAuthUtil.getToken() out-of-process when the
 * modded APK is signed with debug.keystore instead of VNG's release key, causing Zalo's
 * backup screen to dead-end with "Có lỗi xảy ra".
 *
 * Fix:
 * 1) Stores user-authorized OAuth2 Bearer/Refresh credentials in a 0600 private file
 *    (separate from config.json so tokens are never exported), verifies live against
 *    Google Drive REST v3, and injects a valid token directly into Zalo's Drive client.
 * 2) Provides 1-tap local backup bundling Zalo's zdb.backup (when present), redacted
 *    zaloXpose settings, and member notes to Downloads/zaloXpose_Backups/.
 */
@SuppressLint("SetTextI18n")
public final class DriveBackupHelper
{
    private DriveBackupHelper() {}

    public static final String DRIVE_ABOUT_URL =
        "https://www.googleapis.com/drive/v3/about?fields=user(emailAddress,displayName),storageQuota";
    public static final String OAUTH_TOKEN_URL = "https://oauth2.googleapis.com/token";
    public static final String OAUTH_PLAYGROUND_URL =
        "https://developers.google.com/oauthplayground/?scope=https://www.googleapis.com/auth/drive.appdata%20https://www.googleapis.com/auth/drive.file";

    private static final int MAX_AUTH_FILE_BYTES = 64 * 1024;
    private static final int MAX_HTTP_BYTES = 256 * 1024;
    private static final Object LOCK = new Object();
    private static final AtomicBoolean sheetShowing = new AtomicBoolean(false);

    private static File authFileOverride = null;

    public static void setAuthFileForTest(File file)
    {
        synchronized (LOCK)
        {
            authFileOverride = file;
        }
    }

    public static File getAuthFile()
    {
        synchronized (LOCK)
        {
            if (authFileOverride != null) return authFileOverride;
            String dir = Utils.GetZaloXposedDir();
            if (dir == null || dir.isEmpty()) return null;
            return new File(dir, "drive_auth.json");
        }
    }

    // ==================== Private 0600 Credential Store ====================

    public static boolean saveOAuthCredentials(
        String email,
        String accessToken,
        String refreshToken,
        String clientId,
        String clientSecret,
        long expiresInSec)
    {
        String cleanToken = normalizeTokenInput(accessToken);
        if (cleanToken.isEmpty() && (refreshToken == null || refreshToken.trim().isEmpty()))
            return false;

        synchronized (LOCK)
        {
            try
            {
                JSONObject root = loadAuthJsonLocked();
                String key = normalizeEmailKey(email);
                JSONObject entry = new JSONObject();
                entry.put("email", email != null ? email.trim() : "");
                entry.put("access_token", cleanToken);
                if (refreshToken != null && !refreshToken.trim().isEmpty())
                    entry.put("refresh_token", refreshToken.trim());
                if (clientId != null && !clientId.trim().isEmpty())
                    entry.put("client_id", clientId.trim());
                if (clientSecret != null && !clientSecret.trim().isEmpty())
                    entry.put("client_secret", clientSecret.trim());
                long ttlMs = (expiresInSec > 60 ? expiresInSec : 3500L) * 1000L;
                entry.put("expires_at_ms", System.currentTimeMillis() + ttlMs);
                entry.put("updated_at_ms", System.currentTimeMillis());

                root.put(key, entry);
                root.put("_default", entry);
                saveAuthJsonLocked(root);
                return true;
            }
            catch (Throwable t)
            {
                Logger.e("DriveBackupHelper.saveOAuthCredentials failed", t);
                return false;
            }
        }
    }

    public static void clearCredentials()
    {
        synchronized (LOCK)
        {
            try
            {
                File f = getAuthFile();
                if (f != null && f.exists()) f.delete();
            }
            catch (Throwable ignored) {}
        }
    }

    public static boolean hasSavedToken(String email)
    {
        synchronized (LOCK)
        {
            JSONObject entry = resolveEntryLocked(email);
            if (entry == null) return false;
            String tok = entry.optString("access_token", "");
            String ref = entry.optString("refresh_token", "");
            return !tok.isEmpty() || !ref.isEmpty();
        }
    }

    public static String getConnectedEmail()
    {
        synchronized (LOCK)
        {
            JSONObject entry = resolveEntryLocked(null);
            if (entry == null) return "";
            String email = entry.optString("email", "");
            if (!email.isEmpty()) return email;
            return !entry.optString("access_token", "").isEmpty() ? "Google Drive (OAuth2)" : "";
        }
    }

    /**
     * Returns a live OAuth2 access token for the given Google email (or default entry),
     * refreshing automatically via refresh_token if configured and expired.
     */
    public static String getValidAccessToken(String email)
    {
        String accessToken;
        String refreshToken;
        String clientId;
        String clientSecret;
        long expiresAt;

        synchronized (LOCK)
        {
            JSONObject entry = resolveEntryLocked(email);
            if (entry == null) return null;
            accessToken = entry.optString("access_token", "").trim();
            refreshToken = entry.optString("refresh_token", "").trim();
            clientId = entry.optString("client_id", "").trim();
            clientSecret = entry.optString("client_secret", "").trim();
            expiresAt = entry.optLong("expires_at_ms", 0L);
        }

        long now = System.currentTimeMillis();
        if (!accessToken.isEmpty() && (expiresAt == 0L || now < expiresAt - 60_000L || refreshToken.isEmpty()))
        {
            return accessToken;
        }

        if (!refreshToken.isEmpty() && !clientId.isEmpty())
        {
            String refreshed = refreshAccessTokenSync(email, refreshToken, clientId, clientSecret);
            if (refreshed != null && !refreshed.isEmpty())
                return refreshed;
        }

        return !accessToken.isEmpty() ? accessToken : null;
    }

    public static String deriveStableAccountId(String email)
    {
        String src = (email != null && !email.trim().isEmpty())
            ? email.trim().toLowerCase(Locale.ROOT)
            : "zaloxpose_drive_default";
        try
        {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(("zxp-drive:" + src).getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(21);
            // Match Google's 21-digit numeric Gaia ID shape
            sb.append('1');
            for (int i = 0; i < 20; i++)
            {
                int digit = (digest[i] & 0xFF) % 10;
                sb.append(digit);
            }
            return sb.toString();
        }
        catch (Throwable ignored)
        {
            return "100000000000000000001";
        }
    }

    /**
     * Accepts a raw Bearer token ("ya29...."), "Bearer ya29....", or a pasted JSON block
     * containing {"access_token":"..."}.
     */
    public static String normalizeTokenInput(String raw)
    {
        if (raw == null) return "";
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) return "";
        if (trimmed.startsWith("{"))
        {
            try
            {
                JSONObject obj = new JSONObject(trimmed);
                String t = obj.optString("access_token", "").trim();
                if (!t.isEmpty()) trimmed = t;
            }
            catch (Throwable ignored) {}
        }
        if (trimmed.regionMatches(true, 0, "Bearer ", 0, 7))
            trimmed = trimmed.substring(7).trim();
        if (trimmed.contains("\n") || trimmed.contains("\r") || trimmed.contains(" "))
            trimmed = trimmed.split("\\s+")[0].trim();
        // Strip any ASCII control / non-printable characters to prevent HTTP header CRLF injection
        StringBuilder clean = new StringBuilder(trimmed.length());
        for (int i = 0; i < trimmed.length(); i++)
        {
            char c = trimmed.charAt(i);
            if (c >= 0x21 && c <= 0x7E)
                clean.append(c);
        }
        return clean.toString();
    }

    private static String normalizeEmailKey(String email)
    {
        if (email == null || email.trim().isEmpty()) return "_default";
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private static JSONObject resolveEntryLocked(String email)
    {
        JSONObject root = loadAuthJsonLocked();
        String key = normalizeEmailKey(email);
        JSONObject entry = root.optJSONObject(key);
        if (entry != null) return entry;
        // Prevent cross-account OAuth token leakage: only fall back to _default when no specific email was requested or _default matches
        JSONObject def = root.optJSONObject("_default");
        if (def == null) return null;
        if ("_default".equals(key)) return def;
        String defEmail = def.optString("email", "").trim().toLowerCase(Locale.ROOT);
        return (defEmail.isEmpty() || defEmail.equals(key)) ? def : null;
    }

    private static JSONObject loadAuthJsonLocked()
    {
        try
        {
            File f = getAuthFile();
            if (f == null || !f.exists() || !f.isFile() || Files.isSymbolicLink(f.toPath())
                || f.length() > MAX_AUTH_FILE_BYTES)
                return new JSONObject();
            Config.applyPrivatePermissions(f);
            byte[] bytes = readBounded(new FileInputStream(f), MAX_AUTH_FILE_BYTES);
            if (bytes == null || bytes.length == 0) return new JSONObject();
            try
            {
                return new JSONObject(new String(bytes, StandardCharsets.UTF_8));
            }
            finally
            {
                java.util.Arrays.fill(bytes, (byte) 0);
            }
        }
        catch (Throwable ignored)
        {
            return new JSONObject();
        }
    }

    @SuppressWarnings("ResultOfMethodCallIgnored")
    private static void saveAuthJsonLocked(JSONObject root) throws IOException
    {
        File target = getAuthFile();
        if (target == null) throw new IOException("Auth directory unavailable");
        if (Files.isSymbolicLink(target.toPath()))
            throw new IOException("Refusing to write OAuth credentials to symbolic link");
        File parent = target.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        int pid = 0;
        try { pid = android.os.Process.myPid(); } catch (Throwable ignored) {}
        File tmp = new File(parent, target.getName() + "." + pid + ".tmp");
        byte[] data = null;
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
            data = root.toString().getBytes(StandardCharsets.UTF_8);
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
            if (data != null) java.util.Arrays.fill(data, (byte) 0);
            if (tmp.exists()) { try { tmp.delete(); } catch (Throwable ignored) {} }
        }
    }

    // ==================== Live Google Drive v3 Verification & Refresh ====================

    public static final class VerificationResult
    {
        public final boolean ok;
        public final String email;
        public final String message;

        public VerificationResult(boolean ok, String email, String message)
        {
            this.ok = ok;
            this.email = email != null ? email : "";
            this.message = message != null ? message : "";
        }
    }

    public static VerificationResult verifyTokenLive(String rawToken)
    {
        String token = normalizeTokenInput(rawToken);
        if (token.length() < 16)
            return new VerificationResult(false, "", "Token không hợp lệ (quá ngắn).");

        HttpURLConnection conn = null;
        try
        {
            conn = (HttpURLConnection) new URL(DRIVE_ABOUT_URL).openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(10_000);
            conn.setReadTimeout(10_000);
            conn.setRequestProperty("Authorization", "Bearer " + token);
            conn.setRequestProperty("Accept", "application/json");

            int code = conn.getResponseCode();
            if (code == 200)
            {
                byte[] body = readBounded(conn.getInputStream(), MAX_HTTP_BYTES);
                String email = "";
                if (body != null)
                {
                    JSONObject obj = new JSONObject(new String(body, StandardCharsets.UTF_8));
                    JSONObject user = obj.optJSONObject("user");
                    if (user != null)
                        email = user.optString("emailAddress", "");
                }
                return new VerificationResult(true, email, "OK");
            }
            return new VerificationResult(false, "", "Google Drive từ chối token (HTTP " + code + ").");
        }
        catch (Throwable t)
        {
            Logger.e("verifyTokenLive failed", t);
            return new VerificationResult(false, "", "Lỗi kết nối mạng khi xác thực Google Drive.");
        }
        finally
        {
            if (conn != null) conn.disconnect();
        }
    }

    private static String refreshAccessTokenSync(
        String email, String refreshToken, String clientId, String clientSecret)
    {
        HttpURLConnection conn = null;
        try
        {
            StringBuilder form = new StringBuilder();
            form.append("grant_type=refresh_token");
            form.append("&refresh_token=").append(URLEncoder.encode(refreshToken, "UTF-8"));
            form.append("&client_id=").append(URLEncoder.encode(clientId, "UTF-8"));
            if (clientSecret != null && !clientSecret.isEmpty())
                form.append("&client_secret=").append(URLEncoder.encode(clientSecret, "UTF-8"));

            byte[] payload = form.toString().getBytes(StandardCharsets.UTF_8);
            try
            {
                conn = (HttpURLConnection) new URL(OAUTH_TOKEN_URL).openConnection();
                conn.setInstanceFollowRedirects(false);
                conn.setRequestMethod("POST");
                conn.setDoOutput(true);
                conn.setConnectTimeout(10_000);
                conn.setReadTimeout(10_000);
                conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
                try (OutputStream os = conn.getOutputStream())
                {
                    os.write(payload);
                }
            }
            finally
            {
                java.util.Arrays.fill(payload, (byte) 0);
            }

            if (conn.getResponseCode() == 200)
            {
                byte[] body = readBounded(conn.getInputStream(), MAX_HTTP_BYTES);
                if (body != null)
                {
                    JSONObject json = new JSONObject(new String(body, StandardCharsets.UTF_8));
                    String newToken = json.optString("access_token", "").trim();
                    long exp = json.optLong("expires_in", 3500L);
                    if (!newToken.isEmpty())
                    {
                        saveOAuthCredentials(email, newToken, refreshToken, clientId, clientSecret, exp);
                        return newToken;
                    }
                }
            }
        }
        catch (Throwable t)
        {
            Logger.e("refreshAccessTokenSync failed", t);
        }
        finally
        {
            if (conn != null) conn.disconnect();
        }
        return null;
    }

    private static byte[] readBounded(InputStream is, int maxBytes) throws IOException
    {
        if (is == null) return null;
        try (InputStream in = is)
        {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int total = 0;
            int n;
            while ((n = in.read(buf)) != -1)
            {
                total += n;
                if (total > maxBytes) return null;
                baos.write(buf, 0, n);
            }
            return baos.toByteArray();
        }
    }

    // ==================== 1-Tap Local Backup Archive ====================

    public static final class LocalBackupResult
    {
        public final boolean ok;
        public final String location;
        public final int fileCount;
        public final long totalBytes;

        public LocalBackupResult(boolean ok, String location, int fileCount, long totalBytes)
        {
            this.ok = ok;
            this.location = location;
            this.fileCount = fileCount;
            this.totalBytes = totalBytes;
        }
    }

    private static final class CountingOutputStream extends OutputStream
    {
        private final OutputStream delegate;
        long count = 0L;

        CountingOutputStream(OutputStream delegate) { this.delegate = delegate; }

        @Override public void write(int b) throws IOException { delegate.write(b); count++; }
        @Override public void write(byte[] b, int off, int len) throws IOException { delegate.write(b, off, len); count += len; }
        @Override public void flush() throws IOException { delegate.flush(); }
        @Override public void close() throws IOException { delegate.close(); }
    }

    @SuppressWarnings("ResultOfMethodCallIgnored")
    public static LocalBackupResult createLocalBackupZip(Context context)
    {
        if (context == null) return new LocalBackupResult(false, "", 0, 0);
        Uri pendingMediaUri = null;
        ContentResolver resolver = context.getContentResolver();
        try
        {
            String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
            String fileName = "zaloXpose_backup_" + stamp + ".zip";
            String savedPath;
            OutputStream rawOut;

            // Stream directly to disk/MediaStore instead of buffering up to 64MB+ in heap (prevents OOM)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            {
                ContentValues values = new ContentValues();
                values.put(MediaStore.MediaColumns.DISPLAY_NAME, fileName);
                values.put(MediaStore.MediaColumns.MIME_TYPE, "application/zip");
                values.put(MediaStore.MediaColumns.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS + "/zaloXpose_Backups");
                values.put(MediaStore.MediaColumns.IS_PENDING, 1);
                pendingMediaUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                if (pendingMediaUri == null)
                    return new LocalBackupResult(false, "", 0, 0);
                rawOut = resolver.openOutputStream(pendingMediaUri);
                if (rawOut == null)
                {
                    try { resolver.delete(pendingMediaUri, null, null); } catch (Throwable ignored) {}
                    return new LocalBackupResult(false, "", 0, 0);
                }
                savedPath = "Downloads/zaloXpose_Backups/" + fileName;
            }
            else
            {
                File dir = new File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "zaloXpose_Backups");
                if (!dir.exists()) dir.mkdirs();
                File out = new File(dir, fileName);
                rawOut = new FileOutputStream(out, false);
                savedPath = "Downloads/zaloXpose_Backups/" + fileName;
            }

            int count = 0;
            CountingOutputStream counter = new CountingOutputStream(new java.io.BufferedOutputStream(rawOut, 32 * 1024));
            try (ZipOutputStream zos = new ZipOutputStream(counter))
            {
                // 1. Redacted zaloXpose config (never includes PIN hash or Drive OAuth token)
                byte[] cfgBytes = Config.exportJsonRedacted().getBytes(StandardCharsets.UTF_8);
                zos.putNextEntry(new ZipEntry("zaloxpose_config.json"));
                zos.write(cfgBytes);
                zos.closeEntry();
                count++;

                // 2. Member notes store (if present)
                String zDir = Utils.GetZaloXposedDir();
                if (zDir != null && !zDir.isEmpty())
                {
                    File notesFile = new File(zDir, "member_notes.json");
                    if (notesFile.isFile() && !Files.isSymbolicLink(notesFile.toPath())
                        && notesFile.length() > 0 && notesFile.length() <= 2 * 1024 * 1024)
                    {
                        if (addFileToZip(zos, notesFile, "member_notes.json", 2L * 1024L * 1024L)) count++;
                    }
                }

                // 3. Existing Zalo local backup DB (zdb.backup) if present in private/app-owned storage
                File zdb = findZaloLocalDbBackup(context);
                if (zdb != null && zdb.isFile() && !Files.isSymbolicLink(zdb.toPath())
                    && zdb.length() > 0 && zdb.length() <= 64 * 1024 * 1024)
                {
                    if (addFileToZip(zos, zdb, "zalo_db/" + zdb.getName(), 64L * 1024L * 1024L)) count++;
                }
            }

            if (pendingMediaUri != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            {
                ContentValues done = new ContentValues();
                done.put(MediaStore.MediaColumns.IS_PENDING, 0);
                resolver.update(pendingMediaUri, done, null, null);
                pendingMediaUri = null;
            }
            return new LocalBackupResult(true, savedPath, count, counter.count);
        }
        catch (Throwable t)
        {
            if (pendingMediaUri != null)
            {
                try { resolver.delete(pendingMediaUri, null, null); } catch (Throwable ignored) {}
            }
            Logger.e("createLocalBackupZip failed", t);
            return new LocalBackupResult(false, "", 0, 0);
        }
    }

    private static File findZaloLocalDbBackup(Context context)
    {
        File[] roots = new File[]{
            context.getExternalFilesDir(null),
            context.getFilesDir(),
            new File(Environment.getExternalStorageDirectory(), "zalo/backup")
        };
        for (File root : roots)
        {
            if (root == null) continue;
            File direct = new File(root, "zdb.backup");
            if (isSafeRegularChild(root, direct)) return direct;
            File nested = new File(root, "zalo/backup/zdb.backup");
            if (isSafeRegularChild(root, nested)) return nested;
        }
        return null;
    }

    public static boolean isSafeRegularChild(File root, File candidate)
    {
        if (root == null || candidate == null) return false;
        try
        {
            if (!candidate.isFile() || Files.isSymbolicLink(candidate.toPath())) return false;
            String rootCanon = root.getCanonicalPath();
            String candCanon = candidate.getCanonicalPath();
            String prefix = rootCanon.endsWith(File.separator) ? rootCanon : (rootCanon + File.separator);
            return candCanon.startsWith(prefix);
        }
        catch (Throwable ignored)
        {
            return false;
        }
    }

    private static boolean addFileToZip(ZipOutputStream zos, File file, String entryName, long maxBytes)
    {
        if (file == null || !file.isFile() || Files.isSymbolicLink(file.toPath())) return false;
        try (FileInputStream fis = new FileInputStream(file))
        {
            zos.putNextEntry(new ZipEntry(entryName));
            byte[] buf = new byte[8192];
            long written = 0L;
            int n;
            while ((n = fis.read(buf)) != -1)
            {
                written += n;
                if (written > maxBytes)
                {
                    zos.closeEntry();
                    return false;
                }
                zos.write(buf, 0, n);
            }
            zos.closeEntry();
            return true;
        }
        catch (Throwable ignored)
        {
            return false;
        }
    }

    @SuppressWarnings("ResultOfMethodCallIgnored")
    private static String saveBytesToDownloads(Context context, String fileName, byte[] data)
    {
        try
        {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            {
                ContentResolver resolver = context.getContentResolver();
                ContentValues values = new ContentValues();
                values.put(MediaStore.MediaColumns.DISPLAY_NAME, fileName);
                values.put(MediaStore.MediaColumns.MIME_TYPE, "application/zip");
                values.put(MediaStore.MediaColumns.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS + "/zaloXpose_Backups");
                Uri uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                if (uri != null)
                {
                    try (OutputStream os = resolver.openOutputStream(uri))
                    {
                        if (os != null)
                        {
                            os.write(data);
                            os.flush();
                            return "Downloads/zaloXpose_Backups/" + fileName;
                        }
                    }
                }
            }
            File dir = new File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "zaloXpose_Backups");
            if (!dir.exists()) dir.mkdirs();
            File out = new File(dir, fileName);
            try (FileOutputStream fos = new FileOutputStream(out, false))
            {
                fos.write(data);
                fos.flush();
            }
            return "Downloads/zaloXpose_Backups/" + fileName;
        }
        catch (Throwable t)
        {
            Logger.e("saveBytesToDownloads failed", t);
            return null;
        }
    }

    // ==================== Liquid Glass Backup Bridge Sheet ====================

    public static void showDriveBackupBridgeSheet(Context context, String email, Runnable onConnectedRetry)
    {
        if (context == null) return;
        if (!sheetShowing.compareAndSet(false, true)) return;

        new Handler(Looper.getMainLooper()).post(() ->
        {
            try
            {
                boolean en = Utils.IsEnglish();
                DisplayMetrics dm = context.getResources().getDisplayMetrics();
                int sheetWidth = dm.widthPixels - LiquidGlassKit.dpInt(context, 20);

                Dialog dialog = new Dialog(context);
                dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
                if (dialog.getWindow() != null)
                    dialog.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
                dialog.setOnDismissListener(d -> sheetShowing.set(false));

                LinearLayout root = new LinearLayout(context);
                root.setOrientation(LinearLayout.VERTICAL);
                int padH = LiquidGlassKit.dpInt(context, 16);
                root.setPadding(padH, LiquidGlassKit.dpInt(context, 10), padH, LiquidGlassKit.dpInt(context, 16));
                root.setMinimumWidth(sheetWidth);
                root.setBackground(LiquidGlassKit.createSheetSurface(context, 28f));

                Runnable dismissSheet = () ->
                    MotionKit.animateSheetDismiss(dialog, root, LiquidGlassKit.DEFAULT_SHEET_BLUR_RADIUS);

                // Drag handle
                View handle = new View(context);
                LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(
                    LiquidGlassKit.dpInt(context, 38), LiquidGlassKit.dpInt(context, 4));
                hLp.gravity = Gravity.CENTER_HORIZONTAL;
                hLp.bottomMargin = LiquidGlassKit.dpInt(context, 10);
                handle.setLayoutParams(hLp);
                GradientDrawable hBg = new GradientDrawable();
                hBg.setCornerRadius(LiquidGlassKit.dp(context, 10));
                hBg.setColor(LiquidGlassKit.handleColor(context));
                handle.setBackground(hBg);
                root.addView(handle);

                // Header
                LinearLayout header = new LinearLayout(context);
                header.setOrientation(LinearLayout.HORIZONTAL);
                header.setGravity(Gravity.CENTER_VERTICAL);
                header.setPadding(0, 0, 0, LiquidGlassKit.dpInt(context, 8));

                LinearLayout titleCol = new LinearLayout(context);
                titleCol.setOrientation(LinearLayout.VERTICAL);
                titleCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                TextView titleTv = new TextView(context);
                titleTv.setText(en ? "Google Drive Backup Bridge" : "Cầu nối sao lưu Google Drive");
                titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17.5f);
                titleTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                titleTv.setTextColor(LiquidGlassKit.textPrimary(context));
                titleCol.addView(titleTv);

                String connected = getConnectedEmail();
                TextView statusTv = new TextView(context);
                statusTv.setText(!connected.isEmpty()
                    ? (en ? "Connected: " + connected : "Đã kết nối: " + connected)
                    : (email != null && !email.isEmpty()
                        ? (en ? "Target account: " + email : "Tài khoản: " + email)
                        : (en ? "Not connected yet" : "Chưa kết nối Google Drive OAuth2")));
                statusTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
                statusTv.setTextColor(!connected.isEmpty()
                    ? LiquidGlassKit.accent(context) : LiquidGlassKit.textSecondary(context));
                titleCol.addView(statusTv);
                header.addView(titleCol);

                TextView closeBtn = new TextView(context);
                closeBtn.setText("✕");
                closeBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
                closeBtn.setTypeface(Typeface.DEFAULT_BOLD);
                closeBtn.setTextColor(LiquidGlassKit.textSecondary(context));
                closeBtn.setGravity(Gravity.CENTER);
                int cSz = LiquidGlassKit.dpInt(context, 30);
                closeBtn.setLayoutParams(new LinearLayout.LayoutParams(cSz, cSz));
                closeBtn.setBackground(LiquidGlassKit.createPillSurface(context, false));
                MotionKit.attachLiquidPress(closeBtn, 0.88f, true);
                closeBtn.setOnClickListener(v -> dismissSheet.run());
                header.addView(closeBtn);
                MotionKit.attachSwipeToDismiss(header, root, dismissSheet);
                root.addView(header);

                ScrollView scroll = new ScrollView(context);
                scroll.setVerticalScrollBarEnabled(false);
                scroll.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    Math.min(LiquidGlassKit.dpInt(context, 430), (int) (dm.heightPixels * 0.62f))));

                LinearLayout body = new LinearLayout(context);
                body.setOrientation(LinearLayout.VERTICAL);
                scroll.addView(body);
                root.addView(scroll);

                // Honest explanation card
                TextView infoTv = new TextView(context);
                infoTv.setText(en
                    ? "Play Services blocks stock Google sign-in on modded APKs because the signing key differs from VNG's release key. Authorize via browser OAuth2 below to use real Google Drive backup, or run a 1-tap local backup."
                    : "Google Play Services chặn đăng nhập mặc định do chữ ký bản mod khác chữ ký gốc của Zalo. Kết nối bằng OAuth2 qua trình duyệt bên dưới để dùng sao lưu Google Drive thật, hoặc sao lưu cục bộ 1 chạm.");
                infoTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.2f);
                infoTv.setTextColor(LiquidGlassKit.textSecondary(context));
                infoTv.setLineSpacing(LiquidGlassKit.dp(context, 2f), 1f);
                infoTv.setPadding(
                    LiquidGlassKit.dpInt(context, 12), LiquidGlassKit.dpInt(context, 10),
                    LiquidGlassKit.dpInt(context, 12), LiquidGlassKit.dpInt(context, 10));
                infoTv.setBackground(LiquidGlassKit.createCardSurface(context, 14f, false));
                body.addView(infoTv);

                // Step 1: Open OAuth2 browser button
                TextView openOAuthBtn = makeButton(context,
                    en ? "1. Open Google OAuth2 in Browser" : "1. Mở trang lấy mã Google OAuth2",
                    false);
                LinearLayout.LayoutParams b1Lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, LiquidGlassKit.dpInt(context, 42));
                b1Lp.topMargin = LiquidGlassKit.dpInt(context, 10);
                openOAuthBtn.setLayoutParams(b1Lp);
                openOAuthBtn.setOnClickListener(v ->
                {
                    try
                    {
                        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(OAUTH_PLAYGROUND_URL));
                        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        context.startActivity(i);
                        Toast.makeText(context,
                            en ? "Authorize Drive scope -> Exchange -> Copy Access token"
                               : "Chọn quyền Drive -> Authorize -> Exchange -> Copy Access token",
                            Toast.LENGTH_LONG).show();
                    }
                    catch (Throwable t)
                    {
                        Logger.e("open OAuth URL failed", t);
                    }
                });
                body.addView(openOAuthBtn);

                // Step 2: Paste Access Token input
                EditText tokenEt = makeInput(context,
                    en ? "2. Paste OAuth2 Access Token (ya29....)" : "2. Dán mã Access Token (ya29....)");
                LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                tLp.topMargin = LiquidGlassKit.dpInt(context, 10);
                tokenEt.setLayoutParams(tLp);
                body.addView(tokenEt);

                // Optional Refresh Token + Client ID for auto-renewal
                EditText refreshEt = makeInput(context,
                    en ? "Optional: Refresh Token (auto-renew)" : "Tuỳ chọn: Refresh Token (tự gia hạn)");
                LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rLp.topMargin = LiquidGlassKit.dpInt(context, 8);
                refreshEt.setLayoutParams(rLp);
                body.addView(refreshEt);

                EditText clientIdEt = makeInput(context,
                    en ? "Optional: OAuth Client ID (for refresh)" : "Tuỳ chọn: OAuth Client ID (khi dùng refresh)");
                LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                cLp.topMargin = LiquidGlassKit.dpInt(context, 8);
                clientIdEt.setLayoutParams(cLp);
                body.addView(clientIdEt);

                TextView feedbackTv = new TextView(context);
                feedbackTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
                feedbackTv.setPadding(LiquidGlassKit.dpInt(context, 2), LiquidGlassKit.dpInt(context, 8), 0, 0);
                feedbackTv.setVisibility(View.GONE);
                body.addView(feedbackTv);

                // Connect & Verify Drive button
                TextView verifyBtn = makeButton(context,
                    en ? "Verify & Connect Google Drive" : "Xác thực & Kết nối Google Drive",
                    true);
                LinearLayout.LayoutParams vLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, LiquidGlassKit.dpInt(context, 44));
                vLp.topMargin = LiquidGlassKit.dpInt(context, 10);
                verifyBtn.setLayoutParams(vLp);
                verifyBtn.setOnClickListener(v ->
                {
                    String rawTok = tokenEt.getText() != null ? tokenEt.getText().toString() : "";
                    String cleanTok = normalizeTokenInput(rawTok);
                    String refTok = refreshEt.getText() != null ? refreshEt.getText().toString().trim() : "";
                    String cid = clientIdEt.getText() != null ? clientIdEt.getText().toString().trim() : "";

                    if (cleanTok.isEmpty())
                    {
                        feedbackTv.setTextColor(LiquidGlassKit.destructive(context));
                        feedbackTv.setText(en ? "Please paste a valid Access Token first." : "Vui lòng dán Access Token trước.");
                        feedbackTv.setVisibility(View.VISIBLE);
                        return;
                    }

                    verifyBtn.setEnabled(false);
                    feedbackTv.setTextColor(LiquidGlassKit.accent(context));
                    feedbackTv.setText(en ? "Verifying with Google Drive..." : "Đang xác thực với Google Drive...");
                    feedbackTv.setVisibility(View.VISIBLE);

                    new Thread(() ->
                    {
                        VerificationResult res = verifyTokenLive(cleanTok);
                        new Handler(Looper.getMainLooper()).post(() ->
                        {
                            verifyBtn.setEnabled(true);
                            if (res.ok)
                            {
                                String effectiveEmail = !res.email.isEmpty() ? res.email : (email != null ? email : "");
                                saveOAuthCredentials(effectiveEmail, cleanTok, refTok, cid, "", 3500L);
                                if (email != null && !email.isEmpty() && !email.equalsIgnoreCase(effectiveEmail))
                                    saveOAuthCredentials(email, cleanTok, refTok, cid, "", 3500L);

                                Toast.makeText(context,
                                    en ? "Google Drive connected (" + effectiveEmail + ")"
                                       : "Đã kết nối Google Drive (" + effectiveEmail + ")",
                                    Toast.LENGTH_LONG).show();
                                dismissSheet.run();
                                if (onConnectedRetry != null)
                                    new Handler(Looper.getMainLooper()).postDelayed(onConnectedRetry, 260);
                            }
                            else
                            {
                                feedbackTv.setTextColor(LiquidGlassKit.destructive(context));
                                feedbackTv.setText(res.message);
                                feedbackTv.setVisibility(View.VISIBLE);
                            }
                        });
                    }, "zxp-drive-verify").start();
                });
                body.addView(verifyBtn);

                // Divider + 1-Tap Local Backup Fallback
                TextView localTitle = new TextView(context);
                localTitle.setText(en ? "OR 1-TAP LOCAL BACKUP" : "HOẶC SAO LƯU CỤC BỘ 1 CHẠM");
                localTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
                localTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                localTitle.setTextColor(LiquidGlassKit.textSecondary(context));
                localTitle.setPadding(LiquidGlassKit.dpInt(context, 4), LiquidGlassKit.dpInt(context, 14), 0, LiquidGlassKit.dpInt(context, 6));
                body.addView(localTitle);

                TextView localBackupBtn = makeButton(context,
                    en ? "Backup Locally Now (Downloads/zaloXpose_Backups)"
                       : "Sao lưu cục bộ ngay (Downloads/zaloXpose_Backups)",
                    false);
                LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, LiquidGlassKit.dpInt(context, 42));
                localBackupBtn.setLayoutParams(lLp);
                localBackupBtn.setOnClickListener(v ->
                {
                    localBackupBtn.setEnabled(false);
                    new Thread(() ->
                    {
                        LocalBackupResult r = createLocalBackupZip(context);
                        new Handler(Looper.getMainLooper()).post(() ->
                        {
                            localBackupBtn.setEnabled(true);
                            if (r.ok)
                            {
                                long kb = Math.max(1L, r.totalBytes / 1024L);
                                feedbackTv.setTextColor(LiquidGlassKit.accent(context));
                                feedbackTv.setText((en ? "Saved: " : "Đã lưu: ") + r.location + " (" + r.fileCount + " tệp, " + kb + " KB)");
                                feedbackTv.setVisibility(View.VISIBLE);
                                Toast.makeText(context,
                                    en ? "Local backup saved!" : "Đã sao lưu cục bộ thành công!",
                                    Toast.LENGTH_SHORT).show();
                            }
                            else
                            {
                                feedbackTv.setTextColor(LiquidGlassKit.destructive(context));
                                feedbackTv.setText(en ? "Local backup failed." : "Sao lưu cục bộ thất bại.");
                                feedbackTv.setVisibility(View.VISIBLE);
                            }
                        });
                    }, "zxp-local-backup").start();
                });
                body.addView(localBackupBtn);

                if (!connected.isEmpty())
                {
                    TextView disconnectBtn = new TextView(context);
                    disconnectBtn.setText(en ? "Disconnect Google Drive token" : "Ngắt kết nối token Google Drive");
                    disconnectBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.8f);
                    disconnectBtn.setTextColor(LiquidGlassKit.destructive(context));
                    disconnectBtn.setGravity(Gravity.CENTER);
                    disconnectBtn.setClickable(true);
                    disconnectBtn.setPadding(0, LiquidGlassKit.dpInt(context, 12), 0, LiquidGlassKit.dpInt(context, 2));
                    MotionKit.attachLiquidPress(disconnectBtn, 0.94f, true);
                    disconnectBtn.setOnClickListener(v ->
                    {
                        clearCredentials();
                        statusTv.setText(en ? "Disconnected" : "Đã ngắt kết nối");
                        Toast.makeText(context,
                            en ? "Google Drive token cleared" : "Đã xoá token Google Drive",
                            Toast.LENGTH_SHORT).show();
                    });
                    body.addView(disconnectBtn);
                }

                dialog.setCanceledOnTouchOutside(true);
                dialog.setContentView(root);
                dialog.show();
                LiquidGlassKit.configureFloatingGlassSheet(dialog, root);
            }
            catch (Throwable t)
            {
                sheetShowing.set(false);
                Logger.e("showDriveBackupBridgeSheet failed", t);
            }
        });
    }

    private static EditText makeInput(Context ctx, String hint)
    {
        EditText et = new EditText(ctx);
        et.setHint(hint);
        et.setHintTextColor(LiquidGlassKit.textTertiary(ctx));
        et.setTextColor(LiquidGlassKit.textPrimary(ctx));
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        et.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        et.setSingleLine(true);
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        et.setPadding(
            LiquidGlassKit.dpInt(ctx, 12), LiquidGlassKit.dpInt(ctx, 10),
            LiquidGlassKit.dpInt(ctx, 12), LiquidGlassKit.dpInt(ctx, 10));
        et.setBackground(LiquidGlassKit.createInputSurface(ctx, 12f));
        return et;
    }

    private static TextView makeButton(Context ctx, String text, boolean primary)
    {
        TextView btn = new TextView(ctx);
        btn.setText(text);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        btn.setTypeface(Typeface.create("sans-serif-medium", primary ? Typeface.BOLD : Typeface.NORMAL));
        btn.setTextColor(primary ? Color.WHITE : LiquidGlassKit.textPrimary(ctx));
        btn.setGravity(Gravity.CENTER);
        btn.setClickable(true);
        btn.setBackground(primary
            ? LiquidGlassKit.createAccentPill(ctx, 14f)
            : LiquidGlassKit.createCardSurface(ctx, 14f, false));
        MotionKit.attachLiquidPress(btn, 0.95f, true);
        return btn;
    }
}
