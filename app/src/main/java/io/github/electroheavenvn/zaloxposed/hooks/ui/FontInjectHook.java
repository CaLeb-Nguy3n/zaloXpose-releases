package io.github.electroheavenvn.zaloxposed.hooks.ui;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.util.AttributeSet;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.Window;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import io.github.electroheavenvn.zaloxposed.hooks.BaseHook;
import io.github.electroheavenvn.zaloxposed.hooks.custommenu.ZaloXposedSettingsMenuHook;
import io.github.electroheavenvn.zaloxposed.utilities.Config;
import io.github.electroheavenvn.zaloxposed.utilities.HookHealthRegistry;
import io.github.electroheavenvn.zaloxposed.utilities.LiquidGlassKit;
import io.github.electroheavenvn.zaloxposed.utilities.Logger;
import io.github.electroheavenvn.zaloxposed.utilities.MotionKit;
import io.github.electroheavenvn.zaloxposed.utilities.Utils;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * True System & Chat Font Injection Engine for zaloXpose.
 * - Supports curated built-in typography presets (System, Rounded, Serif, Mono, Bold, Condensed, Light)
 *   AND custom user-imported .ttf / .otf / .ttc font files stored privately under files/ZaloXposed/fonts/.
 * - Scope selectable between App-Wide ("all") and Chat-Only ("chat").
 * - ThreadLocal re-entrancy guard + per-style Typeface cache guarantees zero recursion and negligible overhead.
 */
@SuppressLint("SetTextI18n")
public class FontInjectHook extends BaseHook
{
    public static final int REQUEST_CODE_PICK_CUSTOM_FONT = 4295;
    public static final long MAX_FONT_BYTES = 15L * 1024L * 1024L;

    public static final String PRESET_SYSTEM = "system";
    public static final String PRESET_ROUNDED = "rounded";
    public static final String PRESET_SERIF = "serif";
    public static final String PRESET_MONO = "mono";
    public static final String PRESET_BOLD = "bold";
    public static final String PRESET_CONDENSED = "condensed";
    public static final String PRESET_LIGHT = "light";
    public static final String PRESET_CUSTOM = "custom";

    private static final int TAG_SKIP_FONT_INJECT = 0x7F0A9940;
    private static final ThreadLocal<Boolean> IN_FONT_HOOK = ThreadLocal.withInitial(() -> Boolean.FALSE);
    private static final ConcurrentHashMap<Integer, Typeface> TYPEFACE_CACHE = new ConcurrentHashMap<>();
    private static final AtomicBoolean CONFIG_LISTENER_ATTACHED = new AtomicBoolean(false);
    private static volatile Typeface cachedCustomBase = null;
    private static volatile String cachedCustomBasePath = "";
    private static volatile Context cachedAppContext = null;

    @Override
    public void hook() throws Throwable
    {
        ensureConfigListener();
        int installed = 0;

        // 1. TextView.setTypeface(Typeface)
        try
        {
            Method setTf1 = TextView.class.getDeclaredMethod("setTypeface", Typeface.class);
            module.hook(setTf1).setPriority(12).intercept(chain ->
            {
                if (Boolean.TRUE.equals(IN_FONT_HOOK.get()) || !Config.getFontInjectEnabled())
                    return chain.proceed();
                Object self = chain.getThisObject();
                if (self instanceof TextView tv && shouldInjectForTextView(tv))
                {
                    Typeface orig = (Typeface) chain.getArg(0);
                    int style = orig != null ? orig.getStyle() : Typeface.NORMAL;
                    Typeface injected = resolveActiveTypeface(tv.getContext(), style);
                    if (injected != null)
                    {
                        IN_FONT_HOOK.set(Boolean.TRUE);
                        try
                        {
                            return chain.proceed(new Object[]{injected});
                        }
                        finally
                        {
                            IN_FONT_HOOK.set(Boolean.FALSE);
                        }
                    }
                }
                return chain.proceed();
            });
            installed++;
        }
        catch (Throwable t)
        {
            Logger.e("FontInjectHook TextView.setTypeface(Typeface) failed", t);
        }

        // 2. TextView.setTypeface(Typeface, int)
        try
        {
            Method setTf2 = TextView.class.getDeclaredMethod("setTypeface", Typeface.class, int.class);
            module.hook(setTf2).setPriority(12).intercept(chain ->
            {
                if (Boolean.TRUE.equals(IN_FONT_HOOK.get()) || !Config.getFontInjectEnabled())
                    return chain.proceed();
                Object self = chain.getThisObject();
                if (self instanceof TextView tv && shouldInjectForTextView(tv))
                {
                    int style = (int) chain.getArg(1);
                    Typeface injected = resolveActiveTypeface(tv.getContext(), style);
                    if (injected != null)
                    {
                        IN_FONT_HOOK.set(Boolean.TRUE);
                        try
                        {
                            return chain.proceed(new Object[]{injected, style});
                        }
                        finally
                        {
                            IN_FONT_HOOK.set(Boolean.FALSE);
                        }
                    }
                }
                return chain.proceed();
            });
            installed++;
        }
        catch (Throwable t)
        {
            Logger.e("FontInjectHook TextView.setTypeface(Typeface, int) failed", t);
        }

        // 3. TextView 4-arg constructor (all TextView constructors delegate here on Android API 26+)
        try
        {
            Constructor<TextView> ctor = TextView.class.getDeclaredConstructor(
                Context.class, AttributeSet.class, int.class, int.class);
            module.hook(ctor).setPriority(12).intercept(chain ->
            {
                Object res = chain.proceed();
                if (Boolean.TRUE.equals(IN_FONT_HOOK.get()) || !Config.getFontInjectEnabled())
                    return res;
                Object self = chain.getThisObject();
                if (self instanceof TextView tv)
                {
                    rememberContext(tv.getContext());
                    if (shouldInjectForTextView(tv))
                    {
                        Typeface cur = tv.getTypeface();
                        int style = cur != null ? cur.getStyle() : Typeface.NORMAL;
                        Typeface injected = resolveActiveTypeface(tv.getContext(), style);
                        if (injected != null && injected != cur)
                        {
                            IN_FONT_HOOK.set(Boolean.TRUE);
                            try
                            {
                                tv.setTypeface(injected);
                            }
                            finally
                            {
                                IN_FONT_HOOK.set(Boolean.FALSE);
                            }
                        }
                    }
                }
                return res;
            });
            installed++;
        }
        catch (Throwable t)
        {
            Logger.e("FontInjectHook TextView.<init> failed", t);
        }

        // 4. Paint.setTypeface(Typeface) — strictly when app-wide scope ("all") is enabled
        // so canvas-drawn Zalo text (StaticLayout / TextPaint / custom views) also renders with the injected font!
        try
        {
            Method paintSetTf = Paint.class.getDeclaredMethod("setTypeface", Typeface.class);
            module.hook(paintSetTf).setPriority(10).intercept(chain ->
            {
                if (Boolean.TRUE.equals(IN_FONT_HOOK.get()) || !Config.getFontInjectEnabled())
                    return chain.proceed();
                if (!"all".equals(Config.getFontInjectScope()))
                    return chain.proceed();

                Typeface orig = (Typeface) chain.getArg(0);
                int style = orig != null ? orig.getStyle() : Typeface.NORMAL;
                Typeface injected = resolveActiveTypeface(cachedAppContext, style);
                if (injected != null && injected != orig)
                {
                    IN_FONT_HOOK.set(Boolean.TRUE);
                    try
                    {
                        return chain.proceed(new Object[]{injected});
                    }
                    finally
                    {
                        IN_FONT_HOOK.set(Boolean.FALSE);
                    }
                }
                return chain.proceed();
            });
            installed++;
        }
        catch (Throwable t)
        {
            Logger.e("FontInjectHook Paint.setTypeface failed", t);
        }

        HookHealthRegistry.report(
            "font_inject",
            "Inject Font (.ttf/.otf)",
            "Font Injection Engine",
            installed >= 3,
            "hooks=" + installed + "/4"
        );
    }

    /**
     * Applies a Typeface directly to a Paint bypassing the Paint.setTypeface re-entrancy hook.
     */
    public static void applyTypefaceDirect(Paint paint, Typeface tf)
    {
        if (paint == null || tf == null) return;
        Boolean prev = IN_FONT_HOOK.get();
        IN_FONT_HOOK.set(Boolean.TRUE);
        try
        {
            paint.setTypeface(tf);
        }
        finally
        {
            IN_FONT_HOOK.set(prev != null ? prev : Boolean.FALSE);
        }
    }

    private static boolean shouldInjectForTextView(TextView tv)
    {
        if (tv == null) return false;
        if (Boolean.TRUE.equals(tv.getTag(TAG_SKIP_FONT_INJECT))) return false;
        String scope = Config.getFontInjectScope();
        if ("all".equals(scope)) return true;

        // "chat" scope: target ActionEditText, ChatInputBar, and ChatRow descendants
        String clsName = tv.getClass().getName();
        if (clsName.contains("ActionEditText") || clsName.contains("ChatRow") || clsName.contains("ChatMessage"))
            return true;
        ViewParent p = tv.getParent();
        for (int hops = 0; hops < 8 && p != null; hops++)
        {
            String pName = p.getClass().getName();
            if (pName.contains("ChatRow") || pName.contains("ChatInputBar") || pName.contains("ChatView"))
                return true;
            p = p.getParent();
        }
        return false;
    }

    private static void rememberContext(Context ctx)
    {
        if (cachedAppContext == null && ctx != null)
        {
            Context app = ctx.getApplicationContext();
            cachedAppContext = app != null ? app : ctx;
        }
    }

    private static void ensureConfigListener()
    {
        if (!CONFIG_LISTENER_ATTACHED.compareAndSet(false, true)) return;
        Config.addOnConfigChangedListener((key, oldVal, newVal) ->
        {
            if (key == null || "*".equals(key) || key.startsWith("font_inject_"))
            {
                invalidateCache();
            }
        });
    }

    public static void invalidateCache()
    {
        TYPEFACE_CACHE.clear();
        cachedCustomBase = null;
        cachedCustomBasePath = "";
    }

    // ==================== Pure-Java Validation & Sanitization Helpers ====================

    /**
     * Validates TrueType / OpenType / TTC magic bytes:
     * - 00 01 00 00 (TrueType SFNT)
     * - 'OTTO' (4F 54 54 4F, OpenType CFF)
     * - 'true' (74 72 75 65, Apple TrueType)
     * - 'ttcf' (74 74 63 66, TrueType Collection)
     */
    public static boolean isValidFontHeader(byte[] bytes)
    {
        if (bytes == null || bytes.length < 4) return false;
        int b0 = bytes[0] & 0xFF;
        int b1 = bytes[1] & 0xFF;
        int b2 = bytes[2] & 0xFF;
        int b3 = bytes[3] & 0xFF;
        // 00 01 00 00 (TrueType)
        if (b0 == 0x00 && b1 == 0x01 && b2 == 0x00 && b3 == 0x00) return true;
        // OTTO (OpenType CFF)
        if (b0 == 'O' && b1 == 'T' && b2 == 'T' && b3 == 'O') return true;
        // true (Apple TrueType)
        if (b0 == 't' && b1 == 'r' && b2 == 'u' && b3 == 'e') return true;
        // ttcf (TrueType Collection)
        if (b0 == 't' && b1 == 't' && b2 == 'c' && b3 == 'f') return true;
        return false;
    }

    /**
     * Sanitizes a font filename to a safe single-segment basename ending in .ttf, .otf, or .ttc.
     * Rejects path traversal ("..", "/", "\"), control chars, and non-font extensions.
     */
    public static String sanitizeFontFilename(String rawName)
    {
        if (rawName == null) return null;
        String trimmed = rawName.trim();
        if (trimmed.isEmpty()) return null;
        if (trimmed.contains("..") || trimmed.contains("/") || trimmed.contains("\\") || trimmed.indexOf('\0') >= 0)
            return null;

        String lower = trimmed.toLowerCase(Locale.ROOT);
        String ext;
        if (lower.endsWith(".ttf")) ext = ".ttf";
        else if (lower.endsWith(".otf")) ext = ".otf";
        else if (lower.endsWith(".ttc")) ext = ".ttc";
        else return null;

        String stem = trimmed.substring(0, trimmed.length() - ext.length());
        StringBuilder clean = new StringBuilder(stem.length());
        for (int i = 0; i < stem.length(); i++)
        {
            char c = stem.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')
                || c == '_' || c == '-' || c == '.')
            {
                clean.append(c);
            }
            else if (c == ' ')
            {
                clean.append('_');
            }
        }
        String safeStem = clean.toString().replaceAll("\\.+", ".").replaceAll("^[._-]+|[._-]+$", "");
        if (safeStem.isEmpty()) return null;
        if (safeStem.length() > 56) safeStem = safeStem.substring(0, 56);
        return safeStem + ext;
    }

    // ==================== Font Storage & Custom .ttf/.otf Import ====================

    public static File getFontsDir(Context ctx)
    {
        File base = (ctx != null && ctx.getFilesDir() != null)
            ? new File(ctx.getFilesDir(), "ZaloXposed/fonts")
            : new File(Utils.GetZaloXposedDir(), "fonts");
        if (!base.exists()) base.mkdirs();
        return base;
    }

    public static List<File> listInstalledFonts(Context ctx)
    {
        List<File> out = new ArrayList<>();
        File dir = getFontsDir(ctx);
        File[] files = dir.listFiles((d, name) ->
        {
            String low = name.toLowerCase(Locale.ROOT);
            return low.endsWith(".ttf") || low.endsWith(".otf") || low.endsWith(".ttc");
        });
        if (files == null || files.length == 0) return out;
        Arrays.sort(files, Comparator.comparingLong(File::lastModified).reversed());
        out.addAll(Arrays.asList(files));
        return out;
    }

    public static boolean deleteInstalledFont(Context ctx, File fontFile)
    {
        if (fontFile == null || !fontFile.isFile()) return false;
        String name = fontFile.getName();
        boolean ok = fontFile.delete();
        if (ok && name.equals(Config.getFontInjectCustomFile()))
        {
            Config.setFontInjectCustomFile("");
            if (PRESET_CUSTOM.equals(Config.getFontInjectPreset()))
            {
                Config.setFontInjectPreset(PRESET_SYSTEM);
            }
            invalidateCache();
        }
        return ok;
    }

    /**
     * Safely imports a .ttf / .otf / .ttc font file from a ContentResolver Uri:
     * - Bounded read (<= 15 MB)
     * - Magic-byte validation (SFNT / OTTO / true / ttcf)
     * - Filename sanitization (zero path traversal)
     * - Private file permissions (0600)
     * - Verifies Typeface.createFromFile() succeeds before activating
     */
    @SuppressWarnings("ResultOfMethodCallIgnored")
    public static File importFontFromUri(Context ctx, Uri uri)
    {
        if (ctx == null || uri == null) return null;
        rememberContext(ctx);
        File tmp = null;
        try
        {
            String displayName = queryDisplayName(ctx, uri);
            String safeName = sanitizeFontFilename(displayName);
            if (safeName == null)
            {
                safeName = "custom_font_" + System.currentTimeMillis() + ".ttf";
            }

            byte[] data;
            try (InputStream is = ctx.getContentResolver().openInputStream(uri))
            {
                if (is == null) return null;
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                byte[] buf = new byte[16 * 1024];
                long total = 0L;
                int n;
                while ((n = is.read(buf)) != -1)
                {
                    total += n;
                    if (total > MAX_FONT_BYTES)
                    {
                        Logger.w("FontInjectHook: font exceeds max size (" + MAX_FONT_BYTES + " bytes)");
                        return null;
                    }
                    baos.write(buf, 0, n);
                }
                data = baos.toByteArray();
            }

            if (data.length < 16 || !isValidFontHeader(data))
            {
                Logger.w("FontInjectHook: invalid font magic header");
                return null;
            }

            File dir = getFontsDir(ctx);
            tmp = new File(dir, ".import_" + System.currentTimeMillis() + ".tmp");
            try (FileOutputStream fos = new FileOutputStream(tmp, false))
            {
                fos.write(data);
                fos.flush();
            }
            Config.applyPrivatePermissions(tmp);

            // Verify Android's native FreeType/Skia engine can actually parse this font
            Typeface verified = Typeface.createFromFile(tmp);
            if (verified == null)
            {
                tmp.delete();
                return null;
            }

            File dest = new File(dir, safeName);
            try
            {
                Files.move(tmp.toPath(), dest.toPath(),
                    StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            }
            catch (AtomicMoveNotSupportedException ignored)
            {
                Files.move(tmp.toPath(), dest.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
            Config.applyPrivatePermissions(dest);

            Config.setFontInjectCustomFile(safeName);
            Config.setFontInjectPreset(PRESET_CUSTOM);
            Config.setFontInjectEnabled(true);
            invalidateCache();
            return dest;
        }
        catch (Throwable t)
        {
            Logger.e("FontInjectHook.importFontFromUri failed", t);
            return null;
        }
        finally
        {
            if (tmp != null && tmp.exists())
            {
                try { tmp.delete(); } catch (Throwable ignored) {}
            }
        }
    }

    public static void handlePickedFont(Context ctx, Uri uri)
    {
        if (ctx == null || uri == null) return;
        boolean en = Utils.IsEnglish();
        Toast.makeText(ctx, en ? "Importing font..." : "Đang nhập phông chữ...", Toast.LENGTH_SHORT).show();
        Context appCtx = ctx.getApplicationContext() != null ? ctx.getApplicationContext() : ctx;
        new Thread(() ->
        {
            File imported = importFontFromUri(appCtx, uri);
            new Handler(Looper.getMainLooper()).post(() ->
            {
                if (imported != null)
                {
                    Toast.makeText(ctx,
                        en ? ("Font active: " + imported.getName() + " (reopen screen or restart to refresh all views)")
                            : ("Đã áp dụng font: " + imported.getName() + " (mở lại màn hình để thấy toàn bộ)"),
                        Toast.LENGTH_LONG).show();
                    Activity top = ZaloXposedSettingsMenuHook.getTopActivity();
                    if (top != null) showFontManagerSheet(top);
                }
                else
                {
                    Toast.makeText(ctx,
                        en ? "Invalid font file. Please choose a .ttf or .otf file (max 15 MB)."
                            : "Tệp font không hợp lệ. Vui lòng chọn tệp .ttf hoặc .otf (tối đa 15 MB).",
                        Toast.LENGTH_LONG).show();
                }
            });
        }, "zxp-font-import").start();
    }

    private static String queryDisplayName(Context ctx, Uri uri)
    {
        try (Cursor c = ctx.getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null))
        {
            if (c != null && c.moveToFirst())
            {
                int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) return c.getString(idx);
            }
        }
        catch (Throwable ignored) {}
        String last = uri.getLastPathSegment();
        if (last != null)
        {
            int slash = last.lastIndexOf('/');
            return slash >= 0 ? last.substring(slash + 1) : last;
        }
        return null;
    }

    // ==================== Cached Typeface Resolver ====================

    public static Typeface resolveActiveTypeface(Context ctx, int style)
    {
        ensureConfigListener();
        if (!Config.getFontInjectEnabled()) return null;
        if (ctx != null) rememberContext(ctx);

        int normStyle = style & 3;
        Typeface cached = TYPEFACE_CACHE.get(normStyle);
        if (cached != null) return cached;

        String preset = Config.getFontInjectPreset();
        Typeface resolved = resolvePresetTypeface(ctx != null ? ctx : cachedAppContext, preset, normStyle);
        if (resolved != null)
        {
            TYPEFACE_CACHE.put(normStyle, resolved);
        }
        return resolved;
    }

    public static Typeface resolvePresetTypeface(Context ctx, String preset, int style)
    {
        int normStyle = style & 3;
        if (preset == null || PRESET_SYSTEM.equals(preset)) return null;

        try
        {
            switch (preset)
            {
                case PRESET_CUSTOM:
                {
                    String customName = Config.getFontInjectCustomFile();
                    if (customName == null || customName.isEmpty()) return null;
                    File f = new File(getFontsDir(ctx), customName);
                    if (!f.isFile()) return null;
                    String path = f.getAbsolutePath();
                    Typeface base = cachedCustomBase;
                    if (base == null || !path.equals(cachedCustomBasePath))
                    {
                        base = Typeface.createFromFile(f);
                        cachedCustomBase = base;
                        cachedCustomBasePath = path;
                    }
                    return normStyle == Typeface.NORMAL ? base : Typeface.create(base, normStyle);
                }
                case PRESET_ROUNDED:
                    return Typeface.create("casual", normStyle);
                case PRESET_SERIF:
                    return Typeface.create(Typeface.SERIF, normStyle);
                case PRESET_MONO:
                    return Typeface.create(Typeface.MONOSPACE, normStyle);
                case PRESET_BOLD:
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
                    {
                        return Typeface.create(Typeface.SANS_SERIF, 700, (normStyle & Typeface.ITALIC) != 0);
                    }
                    return Typeface.create("sans-serif-black", normStyle | Typeface.BOLD);
                case PRESET_CONDENSED:
                    return Typeface.create("sans-serif-condensed", normStyle);
                case PRESET_LIGHT:
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
                    {
                        return Typeface.create(Typeface.SANS_SERIF, 300, (normStyle & Typeface.ITALIC) != 0);
                    }
                    return Typeface.create("sans-serif-light", normStyle);
                default:
                    return null;
            }
        }
        catch (Throwable t)
        {
            Logger.e("resolvePresetTypeface failed for " + preset, t);
            return null;
        }
    }

    public static String getActiveFontSummary(boolean en)
    {
        if (!Config.getFontInjectEnabled()) return en ? "Off" : "Đang tắt";
        String preset = Config.getFontInjectPreset();
        if (PRESET_CUSTOM.equals(preset))
        {
            String f = Config.getFontInjectCustomFile();
            return (f != null && !f.isEmpty()) ? f : (en ? "Custom" : "Tuỳ chỉnh");
        }
        return presetDisplayName(preset, en);
    }

    private static String presetDisplayName(String preset, boolean en)
    {
        switch (preset)
        {
            case PRESET_ROUNDED: return en ? "Rounded / Casual" : "Bo tròn mềm";
            case PRESET_SERIF: return en ? "Editorial Serif" : "Serif cổ điển";
            case PRESET_MONO: return en ? "Monospace Code" : "Đơn cách (Mono)";
            case PRESET_BOLD: return en ? "Bold Heavy" : "Đậm nổi bật";
            case PRESET_CONDENSED: return en ? "Condensed Pro" : "Gọn (Condensed)";
            case PRESET_LIGHT: return en ? "Ultra Light" : "Mảnh tinh tế";
            case PRESET_CUSTOM: return en ? "Custom .ttf/.otf" : "Tệp .ttf/.otf";
            default: return en ? "System Default" : "Mặc định hệ thống";
        }
    }

    // ==================== Liquid Glass Font Manager Sheet ====================

    public static void showFontManagerSheet(Context context)
    {
        if (context == null) return;
        rememberContext(context);
        try
        {
            boolean en = Utils.IsEnglish();
            DisplayMetrics dm = context.getResources().getDisplayMetrics();
            int sheetWidth = dm.widthPixels - LiquidGlassKit.dpInt(context, 20);

            Dialog dialog = new Dialog(context);
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

            LinearLayout root = new LinearLayout(context);
            root.setOrientation(LinearLayout.VERTICAL);
            int padH = LiquidGlassKit.dpInt(context, 16);
            root.setPadding(padH, LiquidGlassKit.dpInt(context, 10), padH, LiquidGlassKit.dpInt(context, 16));
            root.setMinimumWidth(sheetWidth);
            root.setBackground(LiquidGlassKit.createSheetSurface(context, 28f));

            Runnable dismissSheet = () ->
                MotionKit.animateSheetDismiss(dialog, root, LiquidGlassKit.DEFAULT_SHEET_BLUR_RADIUS);

            // Handle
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
            header.setPadding(LiquidGlassKit.dpInt(context, 2), 0, 0, LiquidGlassKit.dpInt(context, 10));

            LinearLayout titleCol = new LinearLayout(context);
            titleCol.setOrientation(LinearLayout.VERTICAL);
            titleCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView titleTv = new TextView(context);
            titleTv.setText(en ? "Font Injection Studio" : "Inject Font Chữ (.ttf / .otf)");
            titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17.5f);
            titleTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            titleTv.setTextColor(LiquidGlassKit.textPrimary(context));
            titleCol.addView(titleTv);

            TextView subTv = new TextView(context);
            subTv.setText(en
                ? "Replace Zalo typeface app-wide or chat-only with built-in or .ttf/.otf fonts"
                : "Thay phông chữ thật cho toàn bộ Zalo hoặc riêng khung chat từ preset hoặc tệp .ttf/.otf");
            subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.8f);
            subTv.setTextColor(LiquidGlassKit.textSecondary(context));
            titleCol.addView(subTv);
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

            // Live Typography Preview Box
            final TextView livePreview = new TextView(context);
            livePreview.setTag(TAG_SKIP_FONT_INJECT, Boolean.TRUE);
            livePreview.setText(en
                ? "The quick brown fox · Xin chào 0123456789"
                : "Xin chào Việt Nam · 0123456789 · AaBbCc");
            livePreview.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
            livePreview.setTextColor(LiquidGlassKit.textPrimary(context));
            livePreview.setGravity(Gravity.CENTER);
            livePreview.setPadding(
                LiquidGlassKit.dpInt(context, 14), LiquidGlassKit.dpInt(context, 12),
                LiquidGlassKit.dpInt(context, 14), LiquidGlassKit.dpInt(context, 12));
            livePreview.setBackground(LiquidGlassKit.createGlassmorphismSurface(context, 16f, false));
            LinearLayout.LayoutParams prevLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            prevLp.bottomMargin = LiquidGlassKit.dpInt(context, 10);
            livePreview.setLayoutParams(prevLp);
            root.addView(livePreview);

            Runnable refreshLivePreview = () ->
            {
                Typeface tf = resolveActiveTypeface(context, Typeface.NORMAL);
                livePreview.setTypeface(tf != null ? tf : Typeface.DEFAULT);
                MotionKit.animateGlassShimmer(livePreview);
            };
            refreshLivePreview.run();

            ScrollView scroll = new ScrollView(context);
            scroll.setVerticalScrollBarEnabled(false);
            scroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                Math.min(LiquidGlassKit.dpInt(context, 420), (int) (dm.heightPixels * 0.56f))));

            LinearLayout body = new LinearLayout(context);
            body.setOrientation(LinearLayout.VERTICAL);
            scroll.addView(body);
            root.addView(scroll);

            // Master Toggle + Scope Row
            LinearLayout ctrlCard = new LinearLayout(context);
            ctrlCard.setOrientation(LinearLayout.VERTICAL);
            ctrlCard.setBackground(LiquidGlassKit.createGlassmorphismSurface(context, 18f, false));
            ctrlCard.setPadding(
                LiquidGlassKit.dpInt(context, 12), LiquidGlassKit.dpInt(context, 10),
                LiquidGlassKit.dpInt(context, 12), LiquidGlassKit.dpInt(context, 12));

            LinearLayout toggleRow = new LinearLayout(context);
            toggleRow.setOrientation(LinearLayout.HORIZONTAL);
            toggleRow.setGravity(Gravity.CENTER_VERTICAL);

            TextView enablePill = makePill(context,
                Config.getFontInjectEnabled() ? (en ? "Injection: ON" : "Inject Font: BẬT") : (en ? "Injection: OFF" : "Inject Font: TẮT"),
                Config.getFontInjectEnabled());
            toggleRow.addView(enablePill);

            TextView scopeAllPill = makePill(context, en ? "All Zalo" : "Toàn bộ Zalo", "all".equals(Config.getFontInjectScope()));
            TextView scopeChatPill = makePill(context, en ? "Chat only" : "Chỉ khung chat", "chat".equals(Config.getFontInjectScope()));
            toggleRow.addView(scopeAllPill);
            toggleRow.addView(scopeChatPill);
            ctrlCard.addView(toggleRow);

            enablePill.setOnClickListener(v ->
            {
                boolean nv = !Config.getFontInjectEnabled();
                Config.setFontInjectEnabled(nv);
                invalidateCache();
                stylePill(context, enablePill, nv);
                enablePill.setText(nv ? (en ? "Injection: ON" : "Inject Font: BẬT") : (en ? "Injection: OFF" : "Inject Font: TẮT"));
                refreshLivePreview.run();
            });
            scopeAllPill.setOnClickListener(v ->
            {
                Config.setFontInjectScope("all");
                invalidateCache();
                stylePill(context, scopeAllPill, true);
                stylePill(context, scopeChatPill, false);
            });
            scopeChatPill.setOnClickListener(v ->
            {
                Config.setFontInjectScope("chat");
                invalidateCache();
                stylePill(context, scopeAllPill, false);
                stylePill(context, scopeChatPill, true);
            });

            // Import .ttf / .otf button
            TextView importBtn = new TextView(context);
            importBtn.setText(en ? "+ Import Custom Font (.ttf / .otf)" : "+ Nhập tệp phông chữ (.ttf / .otf)");
            importBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            importBtn.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            importBtn.setTextColor(Color.WHITE);
            importBtn.setGravity(Gravity.CENTER);
            importBtn.setClickable(true);
            importBtn.setBackground(LiquidGlassKit.createAccentPill(context, 14f));
            LinearLayout.LayoutParams ibLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, LiquidGlassKit.dpInt(context, 42));
            ibLp.topMargin = LiquidGlassKit.dpInt(context, 10);
            importBtn.setLayoutParams(ibLp);
            MotionKit.attachLiquidPress(importBtn, 0.94f, true);
            importBtn.setOnClickListener(v ->
            {
                dismissSheet.run();
                launchFontPicker(context);
            });
            ctrlCard.addView(importBtn);
            body.addView(ctrlCard);

            // Built-in Curated Presets Grid
            TextView presetHeader = makeSectionHeader(context, en ? "CURATED FONT PRESETS" : "PHÔNG CHỮ CÀI SẴN");
            body.addView(presetHeader);

            final String[] presetIds = {
                PRESET_SYSTEM, PRESET_ROUNDED, PRESET_SERIF, PRESET_MONO,
                PRESET_BOLD, PRESET_CONDENSED, PRESET_LIGHT
            };
            GridLayout presetGrid = new GridLayout(context);
            presetGrid.setColumnCount(2);
            int gap = LiquidGlassKit.dpInt(context, 4);
            int cardW = (sheetWidth - (padH * 2) - (gap * 4)) / 2;

            final List<LinearLayout> presetCards = new ArrayList<>();
            final Runnable[] refreshCustomListHolder = new Runnable[1];

            for (String pid : presetIds)
            {
                boolean active = pid.equals(Config.getFontInjectPreset());
                LinearLayout card = new LinearLayout(context);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setGravity(Gravity.CENTER);
                card.setPadding(
                    LiquidGlassKit.dpInt(context, 8), LiquidGlassKit.dpInt(context, 9),
                    LiquidGlassKit.dpInt(context, 8), LiquidGlassKit.dpInt(context, 9));
                card.setBackground(LiquidGlassKit.createCardSurface(context, 15f, active));
                card.setClickable(true);
                GridLayout.LayoutParams glp = new GridLayout.LayoutParams();
                glp.width = cardW;
                glp.height = LiquidGlassKit.dpInt(context, 56);
                glp.setMargins(gap, gap, gap, gap);
                card.setLayoutParams(glp);

                TextView sampleTv = new TextView(context);
                sampleTv.setTag(TAG_SKIP_FONT_INJECT, Boolean.TRUE);
                sampleTv.setText("Xin chào Aa");
                sampleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
                sampleTv.setTextColor(LiquidGlassKit.textPrimary(context));
                Typeface sampleTf = resolvePresetTypeface(context, pid, Typeface.NORMAL);
                sampleTv.setTypeface(sampleTf != null ? sampleTf : Typeface.DEFAULT);
                sampleTv.setGravity(Gravity.CENTER);
                card.addView(sampleTv);

                TextView nameTv = new TextView(context);
                nameTv.setTag(TAG_SKIP_FONT_INJECT, Boolean.TRUE);
                nameTv.setText(presetDisplayName(pid, en));
                nameTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
                nameTv.setTextColor(LiquidGlassKit.textSecondary(context));
                nameTv.setGravity(Gravity.CENTER);
                card.addView(nameTv);

                MotionKit.attachLiquidPress(card, 0.94f, true);
                card.setOnClickListener(v ->
                {
                    Config.setFontInjectPreset(pid);
                    if (!PRESET_SYSTEM.equals(pid))
                    {
                        Config.setFontInjectEnabled(true);
                        stylePill(context, enablePill, true);
                        enablePill.setText(en ? "Injection: ON" : "Inject Font: BẬT");
                    }
                    invalidateCache();
                    for (int idx = 0; idx < presetCards.size(); idx++)
                    {
                        presetCards.get(idx).setBackground(
                            LiquidGlassKit.createCardSurface(context, 15f, presetIds[idx].equals(pid)));
                    }
                    if (refreshCustomListHolder[0] != null) refreshCustomListHolder[0].run();
                    refreshLivePreview.run();
                });

                presetCards.add(card);
                presetGrid.addView(card);
            }
            body.addView(presetGrid);

            // Imported .ttf / .otf Fonts Section
            TextView customHeader = makeSectionHeader(context,
                en ? "IMPORTED FONTS (TAP TO APPLY · HOLD TO DELETE)" : "FONT ĐÃ NHẬP (CHẠM ÁP DỤNG · NHẤN GIỮ XOÁ)");
            body.addView(customHeader);

            LinearLayout customListContainer = new LinearLayout(context);
            customListContainer.setOrientation(LinearLayout.VERTICAL);
            body.addView(customListContainer);

            refreshCustomListHolder[0] = () ->
            {
                customListContainer.removeAllViews();
                List<File> installed = listInstalledFonts(context);
                if (installed.isEmpty())
                {
                    TextView empty = new TextView(context);
                    empty.setText(en
                        ? "No custom .ttf / .otf fonts imported yet."
                        : "Chưa có tệp font .ttf / .otf nào được nhập.");
                    empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                    empty.setTextColor(LiquidGlassKit.textSecondary(context));
                    empty.setPadding(LiquidGlassKit.dpInt(context, 4), LiquidGlassKit.dpInt(context, 6), 0, LiquidGlassKit.dpInt(context, 8));
                    customListContainer.addView(empty);
                    return;
                }
                String curCustom = Config.getFontInjectCustomFile();
                boolean isCustomPreset = PRESET_CUSTOM.equals(Config.getFontInjectPreset());
                for (File f : installed)
                {
                    boolean active = isCustomPreset && f.getName().equals(curCustom);
                    LinearLayout row = new LinearLayout(context);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setPadding(
                        LiquidGlassKit.dpInt(context, 12), LiquidGlassKit.dpInt(context, 10),
                        LiquidGlassKit.dpInt(context, 12), LiquidGlassKit.dpInt(context, 10));
                    row.setBackground(LiquidGlassKit.createCardSurface(context, 14f, active));
                    row.setClickable(true);
                    LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    rlp.bottomMargin = LiquidGlassKit.dpInt(context, 6);
                    row.setLayoutParams(rlp);

                    TextView label = new TextView(context);
                    label.setTag(TAG_SKIP_FONT_INJECT, Boolean.TRUE);
                    label.setText(f.getName());
                    label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
                    label.setTextColor(active ? LiquidGlassKit.accent(context) : LiquidGlassKit.textPrimary(context));
                    label.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                    try
                    {
                        Typeface tf = Typeface.createFromFile(f);
                        if (tf != null) label.setTypeface(tf);
                    }
                    catch (Throwable ignored) {}
                    row.addView(label);

                    TextView badge = new TextView(context);
                    badge.setText(active ? (en ? "Active" : "Đang dùng") : (en ? "Apply" : "Dùng"));
                    badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
                    badge.setTypeface(Typeface.DEFAULT_BOLD);
                    badge.setTextColor(active ? Color.WHITE : LiquidGlassKit.textSecondary(context));
                    badge.setPadding(LiquidGlassKit.dpInt(context, 8), LiquidGlassKit.dpInt(context, 3),
                        LiquidGlassKit.dpInt(context, 8), LiquidGlassKit.dpInt(context, 3));
                    badge.setBackground(active
                        ? LiquidGlassKit.createAccentPill(context, 10f)
                        : LiquidGlassKit.createPillSurface(context, false));
                    row.addView(badge);

                    MotionKit.attachLiquidPress(row, 0.95f, true);
                    row.setOnClickListener(v ->
                    {
                        Config.setFontInjectCustomFile(f.getName());
                        Config.setFontInjectPreset(PRESET_CUSTOM);
                        Config.setFontInjectEnabled(true);
                        invalidateCache();
                        stylePill(context, enablePill, true);
                        enablePill.setText(en ? "Injection: ON" : "Inject Font: BẬT");
                        for (LinearLayout pc : presetCards)
                            pc.setBackground(LiquidGlassKit.createCardSurface(context, 15f, false));
                        refreshCustomListHolder[0].run();
                        refreshLivePreview.run();
                    });
                    row.setOnLongClickListener(v ->
                    {
                        if (deleteInstalledFont(context, f))
                        {
                            Toast.makeText(context, en ? "Deleted font" : "Đã xoá font", Toast.LENGTH_SHORT).show();
                            refreshCustomListHolder[0].run();
                            refreshLivePreview.run();
                        }
                        return true;
                    });
                    customListContainer.addView(row);
                }
            };
            refreshCustomListHolder[0].run();

            dialog.setCanceledOnTouchOutside(true);
            LiquidGlassKit.showFloatingGlassSheetSafely(dialog, root);
        }
        catch (Throwable t)
        {
            Logger.e("FontInjectHook.showFontManagerSheet failed", t);
        }
    }

    private static TextView makeSectionHeader(Context ctx, String text)
    {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tv.setTextColor(LiquidGlassKit.textSecondary(ctx));
        tv.setPadding(LiquidGlassKit.dpInt(ctx, 4), LiquidGlassKit.dpInt(ctx, 12), 0, LiquidGlassKit.dpInt(ctx, 6));
        return tv;
    }

    private static TextView makePill(Context ctx, String text, boolean active)
    {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.8f);
        tv.setPadding(
            LiquidGlassKit.dpInt(ctx, 10), LiquidGlassKit.dpInt(ctx, 6),
            LiquidGlassKit.dpInt(ctx, 10), LiquidGlassKit.dpInt(ctx, 6));
        tv.setClickable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = LiquidGlassKit.dpInt(ctx, 6);
        tv.setLayoutParams(lp);
        stylePill(ctx, tv, active);
        MotionKit.attachLiquidPress(tv, 0.90f, true);
        return tv;
    }

    private static void stylePill(Context ctx, TextView tv, boolean active)
    {
        tv.setBackground(LiquidGlassKit.createPillSurface(ctx, active));
        tv.setTextColor(active ? LiquidGlassKit.accent(ctx) : LiquidGlassKit.textPrimary(ctx));
        tv.setTypeface(Typeface.create("sans-serif-medium", active ? Typeface.BOLD : Typeface.NORMAL));
    }

    private static void launchFontPicker(Context ctx)
    {
        Activity act = unwrapActivity(ctx);
        if (act == null) act = ZaloXposedSettingsMenuHook.getTopActivity();
        if (act == null) return;
        try
        {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                "font/ttf", "font/otf", "font/collection",
                "application/x-font-ttf", "application/x-font-truetype",
                "application/x-font-opentype", "application/octet-stream"
            });
            act.startActivityForResult(intent, REQUEST_CODE_PICK_CUSTOM_FONT);
        }
        catch (Throwable t)
        {
            try
            {
                Intent fallback = new Intent(Intent.ACTION_GET_CONTENT);
                fallback.addCategory(Intent.CATEGORY_OPENABLE);
                fallback.setType("*/*");
                act.startActivityForResult(fallback, REQUEST_CODE_PICK_CUSTOM_FONT);
            }
            catch (Throwable t2)
            {
                Logger.e("launchFontPicker failed", t2);
            }
        }
    }

    private static Activity unwrapActivity(Context context)
    {
        Context ctx = context;
        while (ctx instanceof ContextWrapper)
        {
            if (ctx instanceof Activity a) return a;
            ctx = ((ContextWrapper) ctx).getBaseContext();
        }
        return null;
    }
}
