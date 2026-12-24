package io.github.electroheavenvn.zaloxposed.utilities;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Dialog;
import android.app.DownloadManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInstaller;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import io.github.electroheavenvn.zaloxposed.BuildConfig;
import io.github.electroheavenvn.zaloxposed.hooks.custommenu.ZaloXposedSettingsMenuHook;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * In-app OTA Auto-Updater backed by GitHub Releases
 * (https://github.com/CaLeb-Nguy3n/zaloXpose-releases).
 *
 * Shows a clean docked bottom sheet immediately on app launch whenever a newer release
 * is available, with inline PackageInstaller.Session streaming install across Android 8–16.
 */
@SuppressLint("SetTextI18n")
public final class ModUpdateChecker
{
    private ModUpdateChecker() {}

    public static final String CURRENT_VERSION = BuildConfig.VERSION_NAME;
    public static final String GITHUB_REPO = "CaLeb-Nguy3n/zaloXpose-releases";
    public static final String LATEST_API_URL = "https://api.github.com/repos/" + GITHUB_REPO + "/releases/latest";
    public static final String RELEASES_PAGE_URL = "https://github.com/" + GITHUB_REPO + "/releases/latest";

    private static final String ACTION_INSTALL_COMMIT = "io.github.electroheavenvn.zaloxposed.OTA_INSTALL_COMMIT";
    private static final int MAX_API_RESPONSE_BYTES = 1024 * 1024;
    private static final long MAX_APK_DOWNLOAD_BYTES = 350L * 1024L * 1024L;
    private static final int MAX_REDIRECTS = 6;
    private static final long AUTO_CHECK_COOLDOWN_MS = 5L * 60L * 1000L;
    private static final String GITHUB_REPO_PREFIX = "/" + GITHUB_REPO.toLowerCase(Locale.ROOT) + "/";
    // PendingIntent.FLAG_ALLOW_UNSAFE_IMPLICIT_INTENT (API 34+) for dynamic receiver broadcasts
    private static final int FLAG_ALLOW_UNSAFE_IMPLICIT_INTENT_COMPAT = 1 << 24;

    private static final AtomicBoolean checkInFlight = new AtomicBoolean(false);
    private static final AtomicBoolean manualCheckInFlight = new AtomicBoolean(false);
    private static final AtomicLong lastCheckSuccessMs = new AtomicLong(0L);
    private static final AtomicBoolean sheetOpen = new AtomicBoolean(false);
    private static volatile String lastPromptedTag = null;

    private static final String GITHUB_API_PREFIX = "/repos/" + GITHUB_REPO.toLowerCase(Locale.ROOT) + "/";

    public static boolean isAllowedApiUrl(String rawUrl)
    {
        if (rawUrl == null || rawUrl.trim().isEmpty())
            return false;
        String trimmed = rawUrl.trim();
        if (trimmed.contains("\\") || trimmed.contains("\r") || trimmed.contains("\n"))
            return false;
        try
        {
            URI rawUri = new URI(trimmed);
            String rawPath = rawUri.getRawPath();
            if (rawPath != null && (rawPath.contains("..") || rawPath.contains("%2e") || rawPath.contains("%2E")))
                return false;
            URI uri = rawUri.normalize();
            if (!"https".equalsIgnoreCase(uri.getScheme()))
                return false;
            if (uri.getUserInfo() != null)
                return false;
            int port = uri.getPort();
            if (port != -1 && port != 443)
                return false;
            String host = uri.getHost();
            if (host == null || !"api.github.com".equalsIgnoreCase(host))
                return false;
            String path = uri.getPath();
            return path != null && !path.contains("..")
                && path.toLowerCase(Locale.ROOT).startsWith(GITHUB_API_PREFIX);
        }
        catch (Throwable ignored)
        {
            return false;
        }
    }

    public static boolean isAllowedUpdateUrl(String rawUrl)
    {
        if (rawUrl == null || rawUrl.trim().isEmpty())
            return false;
        String trimmed = rawUrl.trim();
        if (trimmed.contains("\\") || trimmed.contains("\r") || trimmed.contains("\n"))
            return false;
        try
        {
            URI rawUri = new URI(trimmed);
            String rawPath = rawUri.getRawPath();
            if (rawPath != null && (rawPath.contains("..") || rawPath.contains("%2e") || rawPath.contains("%2E")))
                return false;
            URI uri = rawUri.normalize();
            if (!"https".equalsIgnoreCase(uri.getScheme()))
                return false;
            if (uri.getUserInfo() != null)
                return false;
            int port = uri.getPort();
            if (port != -1 && port != 443)
                return false;
            String host = uri.getHost();
            if (host == null)
                return false;
            String lowerHost = host.toLowerCase(Locale.ROOT);
            if ("github.com".equals(lowerHost))
            {
                String path = uri.getPath();
                return path != null && !path.contains("..")
                    && path.toLowerCase(Locale.ROOT).startsWith(GITHUB_REPO_PREFIX);
            }
            return "objects.githubusercontent.com".equals(lowerHost)
                || "release-assets.githubusercontent.com".equals(lowerHost)
                || "github-releases.githubusercontent.com".equals(lowerHost);
        }
        catch (Throwable ignored)
        {
            return false;
        }
    }

    public static String extractExpectedSha256(String assetDigest, String releaseBody)
    {
        if (assetDigest != null)
        {
            String d = assetDigest.trim().toLowerCase(Locale.ROOT);
            if (d.startsWith("sha256:")) d = d.substring(7).trim();
            if (d.matches("[0-9a-f]{64}")) return d;
        }
        if (releaseBody != null)
        {
            java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("(?i)sha-?256[^0-9a-f]{1,12}([0-9a-f]{64})")
                .matcher(releaseBody);
            if (m.find()) return m.group(1).toLowerCase(Locale.ROOT);
        }
        return "";
    }

    public static String sanitizeApkFileName(String rawName, String fallbackTag)
    {
        String name = rawName != null ? rawName.trim() : "";
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        if (slash >= 0)
            name = name.substring(slash + 1);
        name = name.replaceAll("[^a-zA-Z0-9._-]", "_").replaceAll("^\\.+", "");
        if (name.isEmpty() || ".apk".equalsIgnoreCase(name))
        {
            String safeTag = fallbackTag != null ? fallbackTag.replaceAll("[^a-zA-Z0-9._-]", "_") : "update";
            if (safeTag.isEmpty())
                safeTag = "update";
            name = "zaloXpose_" + safeTag + ".apk";
        }
        if (!name.toLowerCase(Locale.ROOT).endsWith(".apk"))
            name = name + ".apk";
        return name;
    }

    /**
     * Strips markdown noise from GitHub release notes and selects the matching language block
     * when bilingual sections exist, producing clean readable prose for the update card.
     */
    public static String cleanChangelogText(String rawBody, boolean english)
    {
        if (rawBody == null || rawBody.trim().isEmpty())
            return english ? "Bug fixes and performance improvements." : "Sửa lỗi và cải thiện độ ổn định.";

        String section = rawBody.replace("\r\n", "\n").trim();
        int viIdx = section.indexOf("### Tiếng Việt");
        int enIdx = section.indexOf("### English");
        int hrIdx = section.indexOf("\n---");

        if (viIdx >= 0 && enIdx > viIdx)
        {
            if (english)
            {
                int end = (hrIdx > enIdx) ? hrIdx : section.length();
                section = section.substring(enIdx + "### English".length(), end).trim();
            }
            else
            {
                section = section.substring(viIdx + "### Tiếng Việt".length(), enIdx).trim();
            }
        }
        else if (hrIdx > 0)
        {
            section = section.substring(0, hrIdx).trim();
        }

        StringBuilder out = new StringBuilder();
        for (String line : section.split("\n"))
        {
            String t = line.trim();
            if (t.isEmpty())
            {
                if (out.length() > 0 && out.charAt(out.length() - 1) != '\n')
                    out.append('\n');
                continue;
            }
            if (t.startsWith("##")) continue;
            t = t.replaceFirst("^[-*]\\s+", "• ");
            t = t.replace("**", "").replace("`", "");
            if (out.length() > 0) out.append('\n');
            out.append(t);
        }
        String cleaned = out.toString().trim();
        return cleaned.isEmpty()
            ? (english ? "Bug fixes and performance improvements." : "Sửa lỗi và cải thiện độ ổn định.")
            : cleaned;
    }

    public static String formatFileSizeMb(long bytes)
    {
        if (bytes <= 0L) return "";
        double mb = bytes / (1024.0 * 1024.0);
        return String.format(Locale.forLanguageTag("vi-VN"), "%.1f MB", mb);
    }

    /**
     * Zalo uses single-activity architecture: ZaloLauncherActivity IS the main UI activity,
     * so we allow it and only skip transient splash/startup/trampoline/call/popup screens.
     */
    public static boolean isEligibleStartupActivity(String simpleName)
    {
        if (simpleName == null || simpleName.isEmpty()) return false;
        return !simpleName.contains("Splash")
            && !simpleName.contains("Startup")
            && !simpleName.contains("Trampoline")
            && !simpleName.contains("Passcode")
            && !simpleName.contains("Call")
            && !simpleName.contains("Permission")
            && !simpleName.contains("Ad")
            && !simpleName.contains("Popup")
            && !simpleName.contains("Proxy")
            && !simpleName.contains("SignIn")
            && !simpleName.contains("GoogleApi")
            && !simpleName.contains("PlayCore")
            && !simpleName.contains("IntentHandler")
            && !simpleName.contains("NoWebview");
    }

    /**
     * Called automatically when Zalo resumes its foreground Activity (ZaloLauncherActivity).
     * Retries automatically if a previous check failed offline, and re-checks after 5 min on warm resume.
     */
    public static void checkOnStartup(Activity activity)
    {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        if (!isEligibleStartupActivity(activity.getClass().getSimpleName())) return;
        if (sheetOpen.get()) return;

        long lastOk = lastCheckSuccessMs.get();
        if (lastOk > 0L && (System.currentTimeMillis() - lastOk) < AUTO_CHECK_COOLDOWN_MS) return;
        if (!checkInFlight.compareAndSet(false, true)) return;

        // Wait past the 1550ms intro overlay on cold start so the update sheet appears cleanly on top
        long delayMs = (lastOk == 0L) ? 1700L : 400L;
        Context appCtx = activity.getApplicationContext();
        new Handler(Looper.getMainLooper()).postDelayed(() -> runCheckAsync(appCtx, false), delayMs);
    }

    private static Activity unwrapActivity(Context ctx)
    {
        Context c = ctx;
        while (c instanceof ContextWrapper)
        {
            if (c instanceof Activity a) return a;
            c = ((ContextWrapper) c).getBaseContext();
        }
        return null;
    }

    public static void checkManually(Context context)
    {
        if (context == null) return;
        if (!manualCheckInFlight.compareAndSet(false, true)) return;
        Toast.makeText(context.getApplicationContext(),
            Utils.IsEnglish() ? "Checking for updates..." : "Đang kiểm tra cập nhật...",
            Toast.LENGTH_SHORT).show();
        runCheckAsync(context.getApplicationContext(), true);
    }

    private static void runCheckAsync(Context context, boolean manual)
    {
        new Thread(() ->
        {
            HttpURLConnection conn = null;
            try
            {
                if (!isAllowedApiUrl(LATEST_API_URL)) return;
                URL url = new URL(LATEST_API_URL);
                conn = (HttpURLConnection) url.openConnection();
                conn.setInstanceFollowRedirects(false);
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(8000);
                conn.setReadTimeout(8000);
                conn.setRequestProperty("Accept", "application/vnd.github+json");
                conn.setRequestProperty("User-Agent", "zaloXpose/" + CURRENT_VERSION);

                int code = conn.getResponseCode();
                if (code != 200)
                {
                    if (manual)
                    {
                        postToast(context, Utils.IsEnglish()
                            ? "Could not check updates (HTTP " + code + ")"
                            : "Không kiểm tra được cập nhật (HTTP " + code + ")");
                    }
                    return;
                }

                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int total = 0;
                int read;
                try (InputStream is = conn.getInputStream())
                {
                    while ((read = is.read(buf)) != -1)
                    {
                        total += read;
                        if (total > MAX_API_RESPONSE_BYTES)
                            return;
                        baos.write(buf, 0, read);
                    }
                }

                JSONObject json = new JSONObject(baos.toString(StandardCharsets.UTF_8.name()));
                lastCheckSuccessMs.set(System.currentTimeMillis());
                String tagName = json.optString("tag_name", "").trim();
                String body = json.optString("body", "").trim();
                String htmlUrl = json.optString("html_url", RELEASES_PAGE_URL).trim();
                if (!isAllowedUpdateUrl(htmlUrl))
                    htmlUrl = RELEASES_PAGE_URL;

                String apkUrl = htmlUrl;
                String apkName = sanitizeApkFileName("zaloXpose_" + tagName + ".apk", tagName);
                long apkSizeBytes = 0L;
                String expectedSha256 = "";

                JSONArray assets = json.optJSONArray("assets");
                if (assets != null)
                {
                    for (int i = 0; i < assets.length(); i++)
                    {
                        JSONObject a = assets.optJSONObject(i);
                        if (a == null) continue;
                        String name = a.optString("name", "");
                        String dl = a.optString("browser_download_url", "").trim();
                        if (name.toLowerCase(Locale.ROOT).endsWith(".apk") && isAllowedUpdateUrl(dl))
                        {
                            apkUrl = dl;
                            apkName = sanitizeApkFileName(name, tagName);
                            apkSizeBytes = a.optLong("size", 0L);
                            expectedSha256 = extractExpectedSha256(a.optString("digest", ""), body);
                            break;
                        }
                    }
                }

                if (!isNewerVersion(tagName, CURRENT_VERSION))
                {
                    if (manual)
                    {
                        postToast(context, Utils.IsEnglish()
                            ? "You're already on the latest version (v" + CURRENT_VERSION + ")"
                            : "Bạn đang dùng bản mới nhất (v" + CURRENT_VERSION + ")");
                    }
                    return;
                }

                if (!manual && tagName.equals(lastPromptedTag))
                    return;

                final String fTag = tagName;
                final String fBody = body;
                final String fApkUrl = apkUrl;
                final String fApkName = apkName;
                final long fSize = apkSizeBytes;
                final String fExpectedSha = expectedSha256;

                new Handler(Looper.getMainLooper()).post(() ->
                {
                    Activity host = ZaloXposedSettingsMenuHook.getTopActivity();
                    Activity act = (host != null && !host.isFinishing() && !host.isDestroyed())
                        ? host : unwrapActivity(context);
                    if (act != null && !act.isFinishing() && !act.isDestroyed())
                    {
                        if (showUpdateSheet(act, fTag, fBody, fApkUrl, fApkName, fSize, fExpectedSha))
                        {
                            lastPromptedTag = fTag;
                        }
                        else if (!manual)
                        {
                            lastCheckSuccessMs.set(0L);
                        }
                    }
                    else if (!manual)
                    {
                        lastCheckSuccessMs.set(0L);
                    }
                });
            }
            catch (Throwable t)
            {
                Logger.e("ModUpdateChecker failed", t);
                if (manual)
                {
                    postToast(context, Utils.IsEnglish()
                        ? "Update check failed. Check your connection."
                        : "Không kết nối được máy chủ cập nhật.");
                }
            }
            finally
            {
                if (conn != null) conn.disconnect();
                if (manual) manualCheckInFlight.set(false);
                else checkInFlight.set(false);
            }
        }, "zaloXpose-Updater").start();
    }

    private static boolean isNewerVersion(String remoteTag, String currentVer)
    {
        if (remoteTag == null || remoteTag.isEmpty()) return false;
        String r = remoteTag.replaceFirst("^[vV]", "").split("-")[0].trim();
        String c = currentVer.replaceFirst("^[vV]", "").split("-")[0].trim();
        String[] rp = r.split("\\.");
        String[] cp = c.split("\\.");
        int len = Math.max(rp.length, cp.length);
        for (int i = 0; i < len; i++)
        {
            int rv = i < rp.length ? parseIntSafe(rp[i]) : 0;
            int cv = i < cp.length ? parseIntSafe(cp[i]) : 0;
            if (rv > cv) return true;
            if (rv < cv) return false;
        }
        return false;
    }

    private static int parseIntSafe(String s)
    {
        try { return Integer.parseInt(s.replaceAll("[^0-9]", "")); }
        catch (Throwable ignored) { return 0; }
    }

    // ==================== Minimal Docked Bottom Sheet (Matches Reference Layout) ====================

    private static boolean showUpdateSheet(
        Activity context,
        String tagName,
        String rawChangelog,
        String apkUrl,
        String apkName,
        long apkSizeBytes,
        String expectedSha256)
    {
        if (context == null || context.isFinishing() || context.isDestroyed()) return false;
        if (!sheetOpen.compareAndSet(false, true)) return false;
        try
        {
            boolean en = Utils.IsEnglish();
            boolean dark = LiquidGlassKit.isDarkMode(context);
            DisplayMetrics dm = context.getResources().getDisplayMetrics();

            int sheetBgColor = dark ? 0xFF111215 : 0xFFF5F6F8;
            int cardBgColor = dark ? 0xFF1C1D21 : 0xFFFFFFFF;
            int badgeBgColor = dark ? 0xFF222329 : 0xFFE9ECF2;
            int btnBgColor = dark ? 0xFF202228 : 0xFF16181D;
            int primaryText = dark ? 0xFFF5F6F8 : 0xFF111318;
            int secondaryText = dark ? 0xFF9EA2AE : 0xFF5D6270;
            int btnTextCol = 0xFFF5F6F8;
            int handleCol = dark ? 0xFFA2A6B0 : 0xFFC5C9D3;

            final Dialog dialog = new Dialog(context);
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
            final AtomicBoolean[] activeCancelToken = {new AtomicBoolean(false)};
            dialog.setOnDismissListener(d ->
            {
                activeCancelToken[0].set(true);
                sheetOpen.set(false);
            });

            final LinearLayout root = new LinearLayout(context);
            root.setOrientation(LinearLayout.VERTICAL);
            int padH = LiquidGlassKit.dpInt(context, 22);
            root.setPadding(padH, LiquidGlassKit.dpInt(context, 14), padH, LiquidGlassKit.dpInt(context, 22));
            root.setMinimumWidth(dm.widthPixels);

            GradientDrawable sheetBg = new GradientDrawable();
            sheetBg.setColor(sheetBgColor);
            float topR = LiquidGlassKit.dp(context, 28f);
            sheetBg.setCornerRadii(new float[]{topR, topR, topR, topR, 0f, 0f, 0f, 0f});
            root.setBackground(sheetBg);

            final Runnable dismissSheet = () ->
                MotionKit.animateSheetDismiss(dialog, root, 0);

            // 1. Top centered drag handle
            LinearLayout dragArea = new LinearLayout(context);
            dragArea.setOrientation(LinearLayout.VERTICAL);
            dragArea.setPadding(0, 0, 0, LiquidGlassKit.dpInt(context, 16));

            View handle = new View(context);
            LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(
                LiquidGlassKit.dpInt(context, 94), LiquidGlassKit.dpInt(context, 4.5f));
            hLp.gravity = Gravity.CENTER_HORIZONTAL;
            handle.setLayoutParams(hLp);
            GradientDrawable handleBg = new GradientDrawable();
            handleBg.setCornerRadius(LiquidGlassKit.dp(context, 10));
            handleBg.setColor(handleCol);
            handle.setBackground(handleBg);
            dragArea.addView(handle);
            MotionKit.attachSwipeToDismiss(dragArea, root, dismissSheet);
            root.addView(dragArea);

            // 2. Circular App Emblem (left-aligned)
            UpdateEmblemView bigIcon = new UpdateEmblemView(context, badgeBgColor, primaryText);
            int bigSz = LiquidGlassKit.dpInt(context, 68);
            LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(bigSz, bigSz);
            iconLp.bottomMargin = LiquidGlassKit.dpInt(context, 18);
            bigIcon.setLayoutParams(iconLp);
            root.addView(bigIcon);

            // 3. Bold Greeting Header
            TextView headerTv = new TextView(context);
            headerTv.setText(en ? "Update available!" : "Có bản cập nhật mới!");
            headerTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 21f);
            headerTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            headerTv.setTextColor(primaryText);
            headerTv.setLetterSpacing(-0.015f);
            LinearLayout.LayoutParams hdrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            hdrLp.bottomMargin = LiquidGlassKit.dpInt(context, 14);
            headerTv.setLayoutParams(hdrLp);
            root.addView(headerTv);

            // 4. Card 1 — Changelog Card ("What changed on X.Y.Z")
            LinearLayout changeCard = new LinearLayout(context);
            changeCard.setOrientation(LinearLayout.VERTICAL);
            int cPad = LiquidGlassKit.dpInt(context, 18);
            changeCard.setPadding(cPad, cPad, cPad, cPad);
            GradientDrawable cardBg1 = new GradientDrawable();
            cardBg1.setColor(cardBgColor);
            cardBg1.setCornerRadius(LiquidGlassKit.dp(context, 20f));
            changeCard.setBackground(cardBg1);

            String cleanVer = tagName.replaceFirst("^[vV]", "");
            TextView whatTitle = new TextView(context);
            whatTitle.setText(en ? ("What changed on " + cleanVer) : ("Có gì mới ở " + cleanVer));
            whatTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20.5f);
            whatTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            whatTitle.setTextColor(primaryText);
            whatTitle.setLetterSpacing(-0.015f);
            whatTitle.setPadding(0, 0, 0, LiquidGlassKit.dpInt(context, 8));
            changeCard.addView(whatTitle);

            ScrollView notesScroll = new ScrollView(context);
            notesScroll.setVerticalScrollBarEnabled(false);
            notesScroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                Math.min(LiquidGlassKit.dpInt(context, 165), (int) (dm.heightPixels * 0.24f))));

            TextView notesTv = new TextView(context);
            notesTv.setText(cleanChangelogText(rawChangelog, en));
            notesTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.8f);
            notesTv.setLineSpacing(LiquidGlassKit.dp(context, 3.5f), 1.0f);
            notesTv.setTextColor(secondaryText);
            notesScroll.addView(notesTv);
            changeCard.addView(notesScroll);
            root.addView(changeCard);

            // 5. Section Caption ("To Be Installed -")
            TextView installCap = new TextView(context);
            installCap.setText(en ? "To Be Installed -" : "Sẽ được cài đặt -");
            installCap.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            installCap.setTextColor(secondaryText);
            installCap.setPadding(
                LiquidGlassKit.dpInt(context, 2), LiquidGlassKit.dpInt(context, 18),
                0, LiquidGlassKit.dpInt(context, 8));
            root.addView(installCap);

            // 6. Card 2 — Package Card (APK filename, package name, exact MB + inline download progress)
            LinearLayout pkgCard = new LinearLayout(context);
            pkgCard.setOrientation(LinearLayout.VERTICAL);
            int pPad = LiquidGlassKit.dpInt(context, 14);
            pkgCard.setPadding(pPad, pPad, pPad, pPad);
            GradientDrawable cardBg2 = new GradientDrawable();
            cardBg2.setColor(cardBgColor);
            cardBg2.setCornerRadius(LiquidGlassKit.dp(context, 20f));
            pkgCard.setBackground(cardBg2);

            LinearLayout pkgRow = new LinearLayout(context);
            pkgRow.setOrientation(LinearLayout.HORIZONTAL);
            pkgRow.setGravity(Gravity.CENTER_VERTICAL);

            UpdateEmblemView smallIcon = new UpdateEmblemView(context, badgeBgColor, primaryText);
            int smSz = LiquidGlassKit.dpInt(context, 44);
            LinearLayout.LayoutParams smLp = new LinearLayout.LayoutParams(smSz, smSz);
            smLp.rightMargin = LiquidGlassKit.dpInt(context, 14);
            smallIcon.setLayoutParams(smLp);
            pkgRow.addView(smallIcon);

            LinearLayout pkgTextCol = new LinearLayout(context);
            pkgTextCol.setOrientation(LinearLayout.VERTICAL);
            pkgTextCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView apkNameTv = new TextView(context);
            apkNameTv.setText(apkName);
            apkNameTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.2f);
            apkNameTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            apkNameTv.setTextColor(primaryText);
            apkNameTv.setSingleLine(true);
            pkgTextCol.addView(apkNameTv);

            String sizeLabel = formatFileSizeMb(apkSizeBytes);
            String pkgSubBase = context.getPackageName() + (sizeLabel.isEmpty() ? "" : (" · " + sizeLabel));
            TextView pkgSubTv = new TextView(context);
            pkgSubTv.setText(pkgSubBase);
            pkgSubTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            pkgSubTv.setTextColor(secondaryText);
            pkgSubTv.setPadding(0, LiquidGlassKit.dpInt(context, 2), 0, 0);
            pkgTextCol.addView(pkgSubTv);

            pkgRow.addView(pkgTextCol);
            pkgCard.addView(pkgRow);

            ProgressBar inlineBar = new ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal);
            inlineBar.setMax(100);
            inlineBar.setProgress(0);
            inlineBar.setVisibility(View.GONE);
            LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, LiquidGlassKit.dpInt(context, 10));
            pbLp.topMargin = LiquidGlassKit.dpInt(context, 10);
            inlineBar.setLayoutParams(pbLp);
            pkgCard.addView(inlineBar);

            root.addView(pkgCard);

            // 7. Full-width Pill Primary Button ("Install here" / "Cài đặt ngay")
            final AtomicBoolean downloading = new AtomicBoolean(false);

            TextView installBtn = new TextView(context);
            installBtn.setText(en ? "Install here" : "Cài đặt ngay");
            installBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
            installBtn.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            installBtn.setTextColor(btnTextCol);
            installBtn.setGravity(Gravity.CENTER);
            installBtn.setClickable(true);
            GradientDrawable btnBg = new GradientDrawable();
            btnBg.setColor(btnBgColor);
            btnBg.setCornerRadius(LiquidGlassKit.dp(context, 27f));
            installBtn.setBackground(btnBg);
            LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, LiquidGlassKit.dpInt(context, 54));
            btnLp.topMargin = LiquidGlassKit.dpInt(context, 18);
            installBtn.setLayoutParams(btnLp);
            MotionKit.attachLiquidPress(installBtn, 0.96f, true);

            installBtn.setOnClickListener(v ->
            {
                if (downloading.get())
                {
                    activeCancelToken[0].set(true);
                    downloading.set(false);
                    dialog.setCanceledOnTouchOutside(true);
                    inlineBar.setVisibility(View.GONE);
                    pkgSubTv.setText(pkgSubBase);
                    installBtn.setText(en ? "Install here" : "Cài đặt ngay");
                    return;
                }

                String safeUrl = isAllowedUpdateUrl(apkUrl) ? apkUrl.trim() : RELEASES_PAGE_URL;
                String safeName = sanitizeApkFileName(apkName, tagName);
                if (!safeUrl.toLowerCase(Locale.ROOT).endsWith(".apk"))
                {
                    openInBrowser(context, safeUrl);
                    return;
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                {
                    try
                    {
                        if (!context.getPackageManager().canRequestPackageInstalls())
                        {
                            pkgSubTv.setText(en
                                ? "Enable \"Install unknown apps\" for Zalo, then tap again"
                                : "Bật quyền cài đặt cho Zalo rồi bấm lại Cài đặt ngay");
                            Intent permIntent = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:" + context.getPackageName()));
                            permIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                            context.startActivity(permIntent);
                            return;
                        }
                    }
                    catch (Throwable ignored) {}
                }

                // Fresh per-attempt cancel token prevents cancelled threads from resurrecting on retry
                AtomicBoolean attemptCancel = new AtomicBoolean(false);
                activeCancelToken[0] = attemptCancel;
                downloading.set(true);
                dialog.setCanceledOnTouchOutside(false);
                inlineBar.setVisibility(View.VISIBLE);
                inlineBar.setIndeterminate(true);
                pkgSubTv.setText(en ? "Connecting..." : "Đang kết nối...");
                installBtn.setText(en ? "Cancel" : "Huỷ tải");

                streamInstallInline(
                    context, safeUrl, safeName, tagName, expectedSha256,
                    inlineBar, pkgSubTv, installBtn, pkgSubBase,
                    downloading, attemptCancel, dialog, root, en);
            });
            root.addView(installBtn);

            dialog.setCanceledOnTouchOutside(true);
            dialog.setContentView(root);
            dialog.show();

            Window window = dialog.getWindow();
            if (window != null)
            {
                window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                window.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
                window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
                window.setDimAmount(dark ? 0.62f : 0.36f);
                window.setWindowAnimations(0);

                WindowManager.LayoutParams lp = window.getAttributes();
                lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
                lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                lp.y = 0;
                window.setAttributes(lp);
            }

            MotionKit.animateSheetEnter(dialog, root, 0);
            return true;
        }
        catch (Throwable t)
        {
            sheetOpen.set(false);
            Logger.e("showUpdateSheet failed", t);
            return false;
        }
    }

    // ==================== Inline PackageInstaller.Session Streaming Installer ====================

    private static void streamInstallInline(
        Context context,
        String apkUrl,
        String apkName,
        String tagName,
        String expectedSha256,
        ProgressBar inlineBar,
        TextView statusTv,
        TextView actionBtn,
        String baseSubText,
        AtomicBoolean downloading,
        AtomicBoolean cancelled,
        Dialog dialog,
        View sheetRoot,
        boolean en)
    {
        Handler mainHandler = new Handler(Looper.getMainLooper());
        Context appCtx = context.getApplicationContext();

        new Thread(() ->
        {
            PackageInstaller.Session session = null;
            HttpURLConnection conn = null;
            BroadcastReceiver registeredReceiver = null;
            try
            {
                conn = openValidatedRedirectConnection(apkUrl);
                if (conn == null)
                    throw new IllegalStateException("Redirect URL rejected");

                long totalBytes = conn.getContentLengthLong();
                if (totalBytes > MAX_APK_DOWNLOAD_BYTES)
                    throw new IllegalStateException("Update APK exceeds maximum allowed size");

                PackageInstaller installer = appCtx.getPackageManager().getPackageInstaller();
                PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(
                    PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                if (totalBytes > 0) params.setSize(totalBytes);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
                {
                    params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED);
                }

                int sessionId = installer.createSession(params);
                session = installer.openSession(sessionId);

                java.security.MessageDigest sha256 = java.security.MessageDigest.getInstance("SHA-256");
                try (InputStream in = conn.getInputStream();
                     OutputStream out = session.openWrite("zaloXpose_update.apk", 0, totalBytes > 0 ? totalBytes : -1))
                {
                    byte[] buf = new byte[32 * 1024];
                    long downloaded = 0;
                    int n;
                    long lastUi = 0;
                    while ((n = in.read(buf)) != -1)
                    {
                        if (cancelled.get())
                        {
                            session.abandon();
                            return;
                        }
                        downloaded += n;
                        if (downloaded > MAX_APK_DOWNLOAD_BYTES)
                        {
                            session.abandon();
                            throw new IllegalStateException("Update APK download exceeded size cap");
                        }
                        sha256.update(buf, 0, n);
                        out.write(buf, 0, n);

                        long now = System.currentTimeMillis();
                        if (now - lastUi >= 120)
                        {
                            lastUi = now;
                            final long dl = downloaded;
                            final long tot = totalBytes;
                            mainHandler.post(() ->
                            {
                                if (cancelled.get() || !dialog.isShowing()) return;
                                if (tot > 0)
                                {
                                    int pct = (int) Math.min(100L, (dl * 100L) / tot);
                                    inlineBar.setIndeterminate(false);
                                    inlineBar.setProgress(pct);
                                    statusTv.setText(String.format(Locale.forLanguageTag("vi-VN"),
                                        en ? "Downloading %d%% · %.1f / %.1f MB"
                                           : "Đang tải %d%% · %.1f / %.1f MB",
                                        pct, dl / (1024.0 * 1024.0), tot / (1024.0 * 1024.0)));
                                }
                                else
                                {
                                    statusTv.setText(String.format(Locale.forLanguageTag("vi-VN"),
                                        en ? "Downloading %.1f MB" : "Đang tải %.1f MB",
                                        dl / (1024.0 * 1024.0)));
                                }
                            });
                        }
                    }
                    session.fsync(out);
                }

                if (cancelled.get())
                {
                    session.abandon();
                    return;
                }

                if (expectedSha256 != null && !expectedSha256.isEmpty())
                {
                    byte[] digestBytes = sha256.digest();
                    StringBuilder hex = new StringBuilder(64);
                    for (byte b : digestBytes) hex.append(String.format(Locale.ROOT, "%02x", b & 0xff));
                    if (!expectedSha256.equalsIgnoreCase(hex.toString()))
                    {
                        session.abandon();
                        throw new SecurityException("Update APK SHA-256 verification failed");
                    }
                }

                mainHandler.post(() ->
                {
                    if (!dialog.isShowing()) return;
                    inlineBar.setIndeterminate(true);
                    statusTv.setText(en ? "Opening installer..." : "Đang mở trình cài đặt...");
                });

                String uniqueAction = ACTION_INSTALL_COMMIT + "." + sessionId + "." + System.nanoTime();
                Intent callbackIntent = new Intent(uniqueAction);
                callbackIntent.setPackage(appCtx.getPackageName());
                int piFlags = PendingIntent.FLAG_UPDATE_CURRENT;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
                    piFlags |= PendingIntent.FLAG_MUTABLE;
                if (Build.VERSION.SDK_INT >= 34)
                    piFlags |= FLAG_ALLOW_UNSAFE_IMPLICIT_INTENT_COMPAT;
                PendingIntent statusSender = PendingIntent.getBroadcast(appCtx, sessionId, callbackIntent, piFlags);

                registeredReceiver = registerCommitReceiver(appCtx, uniqueAction, mainHandler, dialog, sheetRoot, en);
                session.commit(statusSender.getIntentSender());
                session.close();
                session = null;
            }
            catch (Throwable t)
            {
                Logger.e("PackageInstaller OTA failed", t);
                if (registeredReceiver != null)
                {
                    try { appCtx.unregisterReceiver(registeredReceiver); } catch (Throwable ignored) {}
                }
                if (session != null)
                {
                    try { session.abandon(); } catch (Throwable ignored) {}
                }
                if (!cancelled.get())
                {
                    final boolean integrityErr = (t instanceof SecurityException);
                    mainHandler.post(() ->
                    {
                        downloading.set(false);
                        dialog.setCanceledOnTouchOutside(true);
                        inlineBar.setVisibility(View.GONE);
                        statusTv.setText(integrityErr
                            ? (en ? "Integrity check failed (SHA-256 mismatch)" : "Lỗi kiểm tra toàn vẹn APK (sai SHA-256)")
                            : baseSubText);
                        actionBtn.setText(en ? "Install here" : "Cài đặt ngay");
                        if (!integrityErr)
                        {
                            try { dialog.dismiss(); } catch (Throwable ignored) {}
                            openInBrowser(appCtx, RELEASES_PAGE_URL);
                        }
                    });
                }
            }
            finally
            {
                if (session != null)
                {
                    try { session.close(); } catch (Throwable ignored) {}
                }
                if (conn != null) conn.disconnect();
            }
        }, "zaloXpose-OTA-Install").start();
    }

    private static boolean isTrustedInstallerIntent(Context appCtx, Intent confirmIntent)
    {
        if (appCtx == null || confirmIntent == null) return false;
        try
        {
            android.content.pm.ResolveInfo ri = appCtx.getPackageManager().resolveActivity(confirmIntent, 0);
            if (ri == null || ri.activityInfo == null || ri.activityInfo.applicationInfo == null)
                return false;
            int flags = ri.activityInfo.applicationInfo.flags;
            boolean isSystem = (flags & android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
                || (flags & android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0;
            String pkg = ri.activityInfo.packageName != null ? ri.activityInfo.packageName.toLowerCase(Locale.ROOT) : "";
            return isSystem && (pkg.contains("packageinstaller") || pkg.contains("installer"));
        }
        catch (Throwable ignored)
        {
            return false;
        }
    }

    private static BroadcastReceiver registerCommitReceiver(
        Context appCtx, String action, Handler mainHandler,
        Dialog dialog, View sheetRoot, boolean en)
    {
        final AtomicBoolean unregistered = new AtomicBoolean(false);
        final java.lang.ref.WeakReference<Dialog> dialogRef = new java.lang.ref.WeakReference<>(dialog);
        final java.lang.ref.WeakReference<View> rootRef = new java.lang.ref.WeakReference<>(sheetRoot);

        BroadcastReceiver receiver = new BroadcastReceiver()
        {
            @Override
            public void onReceive(Context ctx, Intent intent)
            {
                int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
                if (status == PackageInstaller.STATUS_PENDING_USER_ACTION)
                {
                    Intent confirmIntent = intent.getParcelableExtra(Intent.EXTRA_INTENT);
                    if (!isTrustedInstallerIntent(appCtx, confirmIntent))
                    {
                        Logger.e("Rejected untrusted installer confirmIntent");
                        return;
                    }
                    mainHandler.post(() ->
                    {
                        Dialog d = dialogRef.get();
                        View r = rootRef.get();
                        if (d != null && r != null)
                        {
                            try { MotionKit.animateSheetDismiss(d, r, 0); }
                            catch (Throwable ignored) {}
                        }
                        try
                        {
                            confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                            appCtx.startActivity(confirmIntent);
                        }
                        catch (Throwable t)
                        {
                            Logger.e("start confirmIntent failed", t);
                        }
                    });
                    return;
                }

                if (unregistered.compareAndSet(false, true))
                {
                    try { appCtx.unregisterReceiver(this); } catch (Throwable ignored) {}
                }
                mainHandler.post(() ->
                {
                    Dialog d = dialogRef.get();
                    if (d != null) { try { d.dismiss(); } catch (Throwable ignored) {} }
                    if (status == PackageInstaller.STATUS_SUCCESS)
                    {
                        Toast.makeText(appCtx,
                            en ? "Update installed" : "Đã cài đè cập nhật xong",
                            Toast.LENGTH_LONG).show();
                    }
                    else if (status != PackageInstaller.STATUS_FAILURE_ABORTED)
                    {
                        String msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
                        Toast.makeText(appCtx,
                            (en ? "Install failed: " : "Cài đặt thất bại: ") + (msg != null ? msg : ("code " + status)),
                            Toast.LENGTH_LONG).show();
                    }
                });
            }
        };

        IntentFilter filter = new IntentFilter(action);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
            appCtx.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
        else
            appCtx.registerReceiver(receiver, filter);

        // Safety auto-cleanup so cancelled system prompts cannot leak the receiver forever
        mainHandler.postDelayed(() ->
        {
            if (unregistered.compareAndSet(false, true))
            {
                try { appCtx.unregisterReceiver(receiver); } catch (Throwable ignored) {}
            }
        }, 10L * 60L * 1000L);
        return receiver;
    }

    private static HttpURLConnection openValidatedRedirectConnection(String startUrl) throws Exception
    {
        String current = startUrl;
        for (int hop = 0; hop <= MAX_REDIRECTS; hop++)
        {
            if (!isAllowedUpdateUrl(current)) return null;
            HttpURLConnection conn = (HttpURLConnection) new URL(current).openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(12_000);
            conn.setReadTimeout(30_000);
            conn.setRequestProperty("User-Agent", "zaloXpose/" + CURRENT_VERSION);
            int code = conn.getResponseCode();
            if (code == HttpURLConnection.HTTP_MOVED_PERM
                || code == HttpURLConnection.HTTP_MOVED_TEMP
                || code == HttpURLConnection.HTTP_SEE_OTHER
                || code == 307 || code == 308)
            {
                String loc = conn.getHeaderField("Location");
                conn.disconnect();
                if (loc == null || loc.trim().isEmpty()) return null;
                String next = new URI(current).resolve(loc.trim()).toString();
                if (!isAllowedUpdateUrl(next)) return null;
                current = next;
                continue;
            }
            if (code == HttpURLConnection.HTTP_OK)
                return conn;
            conn.disconnect();
            return null;
        }
        return null;
    }

    private static void fallbackDownloadManagerInstall(Context context, String apkUrl, String apkName, String tagName)
    {
        if (!isAllowedUpdateUrl(apkUrl))
        {
            openInBrowser(context, RELEASES_PAGE_URL);
            return;
        }
        String safeApkName = sanitizeApkFileName(apkName, tagName);
        try
        {
            DownloadManager dm = (DownloadManager) context.getSystemService(Context.DOWNLOAD_SERVICE);
            if (dm != null)
            {
                DownloadManager.Request req = new DownloadManager.Request(Uri.parse(apkUrl.trim()));
                req.setTitle("zaloXpose " + tagName);
                req.setDescription(Utils.IsEnglish() ? "Downloading update..." : "Đang tải bản cập nhật...");
                req.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                req.setMimeType("application/vnd.android.package-archive");
                req.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, safeApkName);
                long downloadId = dm.enqueue(req);

                Context appCtx = context.getApplicationContext();
                BroadcastReceiver doneReceiver = new BroadcastReceiver()
                {
                    @Override
                    public void onReceive(Context c, Intent intent)
                    {
                        long id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L);
                        if (id != downloadId) return;
                        try { appCtx.unregisterReceiver(this); } catch (Throwable ignored) {}
                        try
                        {
                            Uri fileUri = dm.getUriForDownloadedFile(downloadId);
                            if (fileUri != null)
                            {
                                Intent installIntent = new Intent(Intent.ACTION_VIEW);
                                installIntent.setDataAndType(fileUri, "application/vnd.android.package-archive");
                                installIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
                                appCtx.startActivity(installIntent);
                            }
                        }
                        catch (Throwable t)
                        {
                            Logger.e("auto-open downloaded apk failed", t);
                        }
                    }
                };
                IntentFilter f = new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
                    appCtx.registerReceiver(doneReceiver, f, Context.RECEIVER_EXPORTED);
                else
                    appCtx.registerReceiver(doneReceiver, f);

                Toast.makeText(context,
                    Utils.IsEnglish() ? "Downloading update — installer will open automatically"
                                      : "Đang tải cập nhật — trình cài đặt sẽ tự mở khi tải xong",
                    Toast.LENGTH_LONG).show();
                return;
            }
        }
        catch (Throwable ignored) {}

        openInBrowser(context, apkUrl);
    }

    private static void openInBrowser(Context context, String url)
    {
        try
        {
            String safeUrl = isAllowedUpdateUrl(url) ? url.trim() : RELEASES_PAGE_URL;
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(i);
        }
        catch (Throwable t)
        {
            Logger.e("open update url failed", t);
        }
    }

    private static void postToast(Context ctx, String msg)
    {
        new Handler(Looper.getMainLooper()).post(() ->
            Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
        );
    }

    // ==================== Minimal Circular Vector Update Emblem ====================

    private static final class UpdateEmblemView extends View
    {
        private final Paint circlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glyphPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path zPath = new Path();

        UpdateEmblemView(Context ctx, int circleColor, int strokeColor)
        {
            super(ctx);
            circlePaint.setStyle(Paint.Style.FILL);
            circlePaint.setColor(circleColor);
            glyphPaint.setStyle(Paint.Style.STROKE);
            glyphPaint.setStrokeCap(Paint.Cap.ROUND);
            glyphPaint.setStrokeJoin(Paint.Join.ROUND);
            glyphPaint.setColor(strokeColor);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh)
        {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w <= 0 || h <= 0) return;
            glyphPaint.setStrokeWidth(Math.max(2f, w * 0.085f));
            zPath.reset();
            zPath.moveTo(w * 0.31f, h * 0.32f);
            zPath.lineTo(w * 0.69f, h * 0.32f);
            zPath.lineTo(w * 0.31f, h * 0.68f);
            zPath.lineTo(w * 0.69f, h * 0.68f);
        }

        @Override
        protected void onDraw(Canvas canvas)
        {
            float cx = getWidth() * 0.5f;
            float cy = getHeight() * 0.5f;
            float r = Math.min(cx, cy);
            canvas.drawCircle(cx, cy, r, circlePaint);
            canvas.drawPath(zPath, glyphPaint);
        }
    }
}
