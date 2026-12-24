package io.github.electroheavenvn.zaloxposed.hooks.ui;

import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;

import io.github.electroheavenvn.zaloxposed.hooks.BaseHook;
import io.github.electroheavenvn.zaloxposed.utilities.Config;
import io.github.electroheavenvn.zaloxposed.utilities.Logger;

import org.luckypray.dexkit.query.FindMethod;
import org.luckypray.dexkit.query.enums.StringMatchType;
import org.luckypray.dexkit.query.matchers.MethodMatcher;
import org.luckypray.dexkit.result.MethodData;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Random;

public class CustomBackgroundHook extends BaseHook
{
    private static final String BG_TAG = "zalo_bg_msg_root";
    private static final long MAX_BG_FILE_BYTES = 32L * 1024L * 1024L;
    private static final int MAX_IMAGE_DIM_PX = 16384;
    private static final Random random = new Random();
    private static AssetManager sAssetManager;
    public static WeakReference<ImageView> sBgView = new WeakReference<>(null);
    private static volatile WeakReference<Bitmap> sActiveBgBitmap = new WeakReference<>(null);

    public static boolean isAllowedBackgroundUriScheme(String scheme)
    {
        return "content".equalsIgnoreCase(scheme) || "android.resource".equalsIgnoreCase(scheme);
    }

    public static boolean isSafeAssetName(String name)
    {
        return name != null && !name.isEmpty()
            && !name.contains("..") && !name.contains("/") && !name.contains("\\");
    }

    public static Bitmap getActiveWallpaperBitmap()
    {
        if (!Config.getEnableBackground()) return null;
        Bitmap b = sActiveBgBitmap.get();
        return (b != null && !b.isRecycled()) ? b : null;
    }

    public static boolean hasCustomBackground(Context context)
    {
        if (context == null) return false;
        File file = new File(context.getFilesDir(), "custom_app_bg.png");
        return file.isFile() && !Files.isSymbolicLink(file.toPath()) && file.length() > 0;
    }

    @SuppressWarnings("ResultOfMethodCallIgnored")
    public static boolean saveCustomBackground(Context context, Uri uri)
    {
        if (context == null || uri == null) return false;
        if (!isAllowedBackgroundUriScheme(uri.getScheme())) return false;
        File tmpFile = null;
        try
        {
            DisplayMetrics dm = context.getResources().getDisplayMetrics();
            int maxW = Math.max(dm.widthPixels, 720);
            int maxH = Math.max(dm.heightPixels, 1280);

            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            try (InputStream is = context.getContentResolver().openInputStream(uri))
            {
                if (is == null) return false;
                BitmapFactory.decodeStream(is, null, options);
            }
            if (options.outWidth <= 0 || options.outHeight <= 0
                || options.outWidth > MAX_IMAGE_DIM_PX || options.outHeight > MAX_IMAGE_DIM_PX)
            {
                return false;
            }

            int sampleSize = 1;
            while ((options.outWidth / (sampleSize * 2) >= maxW || options.outHeight / (sampleSize * 2) >= maxH)
                && sampleSize < 64)
            {
                sampleSize *= 2;
            }

            options.inJustDecodeBounds = false;
            options.inSampleSize = sampleSize;
            Bitmap bitmap;
            try (InputStream is = context.getContentResolver().openInputStream(uri))
            {
                if (is == null) return false;
                bitmap = BitmapFactory.decodeStream(is, null, options);
            }

            if (bitmap == null) return false;

            File bgFile = new File(context.getFilesDir(), "custom_app_bg.png");
            if (Files.isSymbolicLink(bgFile.toPath()))
            {
                if (!bitmap.isRecycled()) bitmap.recycle();
                return false;
            }
            tmpFile = new File(context.getFilesDir(), "custom_app_bg." + android.os.Process.myPid() + ".tmp");
            try (FileOutputStream fos = new FileOutputStream(tmpFile, false))
            {
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 90, fos))
                    return false;
                fos.flush();
            }
            finally
            {
                if (!bitmap.isRecycled()) bitmap.recycle();
            }
            Config.applyPrivatePermissions(tmpFile);
            try
            {
                Files.move(tmpFile.toPath(), bgFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            }
            catch (AtomicMoveNotSupportedException ignored)
            {
                Files.move(tmpFile.toPath(), bgFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
            Config.applyPrivatePermissions(bgFile);
            return true;
        }
        catch (Throwable t)
        {
            Logger.e("saveCustomBackground failed", t);
            return false;
        }
        finally
        {
            if (tmpFile != null && tmpFile.exists())
            {
                try { tmpFile.delete(); } catch (Throwable ignored) {}
            }
        }
    }

    public static Bitmap loadBg(Context context)
    {
        // 1. Try custom user image first (reject symlinks & oversize files; downsample defensively)
        if (context != null)
        {
            File customFile = new File(context.getFilesDir(), "custom_app_bg.png");
            if (customFile.isFile() && !Files.isSymbolicLink(customFile.toPath())
                && customFile.length() > 0 && customFile.length() <= MAX_BG_FILE_BYTES)
            {
                try
                {
                    DisplayMetrics dm = context.getResources().getDisplayMetrics();
                    int maxW = Math.max(dm.widthPixels, 720);
                    int maxH = Math.max(dm.heightPixels, 1280);
                    BitmapFactory.Options opts = new BitmapFactory.Options();
                    opts.inJustDecodeBounds = true;
                    BitmapFactory.decodeFile(customFile.getAbsolutePath(), opts);
                    if (opts.outWidth > 0 && opts.outHeight > 0
                        && opts.outWidth <= MAX_IMAGE_DIM_PX && opts.outHeight <= MAX_IMAGE_DIM_PX)
                    {
                        int sampleSize = 1;
                        while ((opts.outWidth / (sampleSize * 2) >= maxW || opts.outHeight / (sampleSize * 2) >= maxH)
                            && sampleSize < 64)
                        {
                            sampleSize *= 2;
                        }
                        opts.inJustDecodeBounds = false;
                        opts.inSampleSize = sampleSize;
                        return BitmapFactory.decodeFile(customFile.getAbsolutePath(), opts);
                    }
                }
                catch (Throwable t)
                {
                    Logger.e("Error loading custom background file", t);
                }
            }
        }

        // 2. Fallback to bundled wallpapers if any
        if (sAssetManager != null)
        {
            try
            {
                String[] bgImgs = sAssetManager.list("bg");
                if (bgImgs != null && bgImgs.length > 0)
                {
                    String bgImg = bgImgs[random.nextInt(bgImgs.length)];
                    if (isSafeAssetName(bgImg))
                    {
                        try (InputStream stream = sAssetManager.open("bg/" + bgImg))
                        {
                            return BitmapFactory.decodeStream(stream);
                        }
                    }
                }
            }
            catch (Throwable t)
            {
                Logger.e("Error loading bundled background", t);
            }
        }
        return null;
    }

    public static void reloadBackground(Context context)
    {
        ImageView currentView = sBgView.get();
        if (currentView == null) return;
        if (!Config.getEnableBackground())
        {
            new Handler(Looper.getMainLooper()).post(() ->
            {
                ImageView bgView = sBgView.get();
                if (bgView == null) return;
                sActiveBgBitmap = new WeakReference<>(null);
                bgView.setImageDrawable(null);
                bgView.setVisibility(View.GONE);
                io.github.electroheavenvn.zaloxposed.utilities.LiquidGlassKit.notifyStyleChanged();
            });
            return;
        }
        Context appCtx = context != null ? context.getApplicationContext() : currentView.getContext().getApplicationContext();
        Thread t = new Thread(() ->
        {
            Bitmap bg = loadBg(appCtx);
            new Handler(Looper.getMainLooper()).post(() ->
            {
                ImageView bgView = sBgView.get();
                if (bgView == null) return;
                if (!Config.getEnableBackground() || bg == null)
                {
                    sActiveBgBitmap = new WeakReference<>(null);
                    bgView.setImageDrawable(null);
                    bgView.setVisibility(View.GONE);
                    io.github.electroheavenvn.zaloxposed.utilities.LiquidGlassKit.notifyStyleChanged();
                    return;
                }
                sActiveBgBitmap = new WeakReference<>(bg);
                bgView.setImageDrawable(new BitmapDrawable(bgView.getContext().getResources(), bg));
                bgView.setAlpha(Config.getBackgroundOpacity());
                bgView.setVisibility(View.VISIBLE);
                io.github.electroheavenvn.zaloxposed.utilities.LiquidGlassKit.notifyStyleChanged();
            });
        }, "zxp-bg-load");
        t.setDaemon(true);
        t.start();
    }

    @Override
    public void hook() throws Throwable
    {
        sAssetManager = this.assetManager;

        Class<?> msgViewCls = Class.forName("com.zing.zalo.ui.maintab.MainTabView", false, classLoader);
        List<Method> targetMethods = cachedMethods("hook.mainTab.onCreateView", b -> b.findMethod(FindMethod.create()
            .matcher(MethodMatcher.create()
                .declaredClass(msgViewCls)
                .modifiers(Modifier.PUBLIC | Modifier.FINAL)
                .returnType("android.view.View")
                .paramCount(3)
                .paramTypes("android.view.LayoutInflater", "android.view.ViewGroup", "android.os.Bundle")
                .addUsingString("onCreateView", StringMatchType.Equals)
            )));
        if (targetMethods.isEmpty())
        {
            Logger.e("Target method not found");
            return;
        }
        for (Method m : targetMethods)
        {
            Logger.i("Hooking: " + m);
            module.hook(m).intercept(chain ->
            {
                Object result = chain.proceed();
                if (!(result instanceof FrameLayout root))
                {
                    Logger.e("Not a FrameLayout: " + result);
                    return result;
                }

                View existing = root.findViewWithTag(BG_TAG);
                if (existing instanceof ImageView existingBg)
                {
                    sBgView = new WeakReference<>(existingBg);
                    reloadBackground(root.getContext());
                    return result;
                }

                ImageView bgView = new ImageView(root.getContext());
                bgView.setTag(BG_TAG);
                bgView.setScaleType(ImageView.ScaleType.CENTER_CROP);
                bgView.setClickable(false);
                bgView.setFocusable(false);
                bgView.setVisibility(View.GONE);
                sBgView = new WeakReference<>(bgView);
                int insertIdx = Math.min(1, root.getChildCount());
                root.addView(bgView, insertIdx, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

                if (Config.getEnableBackground())
                {
                    reloadBackground(root.getContext());
                }
                return result;
            });
        }
    }
}
