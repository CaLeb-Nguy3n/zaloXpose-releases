package io.github.electroheavenvn.zaloxposed;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.pm.ApplicationInfo;
import android.content.res.AssetManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import io.github.electroheavenvn.zaloxposed.hooks.*;
import io.github.electroheavenvn.zaloxposed.hooks.ads.*;
import io.github.electroheavenvn.zaloxposed.hooks.custommenu.ZaloXposedSettingsMenuHook;
import io.github.electroheavenvn.zaloxposed.hooks.functional.*;
import io.github.electroheavenvn.zaloxposed.hooks.morphe.*;
import io.github.electroheavenvn.zaloxposed.hooks.permanent.*;
import io.github.electroheavenvn.zaloxposed.hooks.privacy.*;
import io.github.electroheavenvn.zaloxposed.hooks.tracking.*;
import io.github.electroheavenvn.zaloxposed.hooks.ui.*;
import io.github.electroheavenvn.zaloxposed.utilities.Config;
import io.github.electroheavenvn.zaloxposed.utilities.HookDescriptorCache;
import io.github.electroheavenvn.zaloxposed.utilities.Logger;
import io.github.electroheavenvn.zaloxposed.utilities.ModUpdateChecker;
import io.github.electroheavenvn.zaloxposed.utilities.Utils;

import java.io.File;

import org.luckypray.dexkit.DexKitBridge;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

public class ZaloXposedLoader extends XposedModule
{
    private static final int HOOKS_PER_MAIN_CHUNK = 3;

    private static final ArrayList<BaseHook> syncHooks = new ArrayList<>();
    private static final ArrayList<BaseHook> dexKitHooks = new ArrayList<>();
    private static final ArrayList<BaseHook> childProcessHooks = new ArrayList<>();
    private static final ZaloXposedSettingsMenuHook settingsMenuHook = new ZaloXposedSettingsMenuHook();
    private static final CustomReactionHook customReactionHook = new CustomReactionHook();
    private static final LiquidGlassUIHook liquidGlassUIHook = new LiquidGlassUIHook();
    private static final Set<String> installedHookTargets = ConcurrentHashMap.newKeySet();

    @SuppressLint("StaticFieldLeak")
    private static AppIntroOverlay introOverlay = null;
    private static boolean introShown = false;

    private static volatile boolean dexkitLoaded = false;
    private static volatile String processName = "";

    static
    {
        try
        {
            System.loadLibrary("dexkit");
            dexkitLoaded = true;
        }
        catch (Throwable t)
        {
            Log.e(MorpheConstants.getModuleName(), "Failed to load dexkit native library", t);
        }

        // Tier 0: Zero-DexKit hooks — install synchronously in onPackageReady() (< 40ms total).
        syncHooks.add(new SpoofZaloSignatureHook());
        syncHooks.add(new ResourceHook());
        syncHooks.add(new UnlockHiddenFeaturesHook());
        syncHooks.add(new WatermarkHook());
        syncHooks.add(new DisableDohHook());
        syncHooks.add(customReactionHook);
        syncHooks.add(new ClientMessageEditorHook());
        syncHooks.add(new VoiceDspHook());
        syncHooks.add(new ChatInputFontMenuHook());
        syncHooks.add(new ChatTextStyleHook());
        syncHooks.add(new FontInjectHook());
        syncHooks.add(new PrivacyShieldHook());
        syncHooks.add(new MemberManagementHook());
        syncHooks.add(new DisableFlagSecureHook());

        // Tier 1: DexKit-backed hooks — read straight from HookDescriptorCache on warm starts (< 30ms),
        // or resolve completely off the Main Thread on cold starts so onPackageReady() NEVER ANRs.
        dexKitHooks.add(settingsMenuHook);
        dexKitHooks.add(new CustomBackgroundHook());
        dexKitHooks.add(liquidGlassUIHook);
        dexKitHooks.add(new EnableE2EEHook());
        dexKitHooks.add(new EnableLabelHook());
        dexKitHooks.add(new RestoreGoogleDriveBackupHook());
        dexKitHooks.add(new RestoreProfileMusicHook());
        dexKitHooks.add(new EnableSetNicknameInGroupHook());
        dexKitHooks.add(new AntiRecallDeleteChatRowHook());
        dexKitHooks.add(new DisableFirebaseLoggingHook());
        dexKitHooks.add(new DisableZaloTrackingHook());
        dexKitHooks.add(new HideAdsHook());
        dexKitHooks.add(new CustomizeBottomRowHook());
        dexKitHooks.add(new EnableChatHeadHook());
        dexKitHooks.add(new ExtendedGridMenuHook());
        dexKitHooks.add(new ExtendedGroupSettingMenuHook());
        dexKitHooks.add(new TTLHook());
        dexKitHooks.add(new UnlockZCloudHook());
        dexKitHooks.add(new EnableShareHiddenStickerPackHook());
        dexKitHooks.add(new AntiRecallDeleteHook());
        dexKitHooks.add(new SilentTypingHook());
        dexKitHooks.add(new BlockSendSeenHook());
        dexKitHooks.add(new ExtendedGroupRightMenuHook());
        dexKitHooks.add(new TrollReplyAndFontHook());

        childProcessHooks.add(new SpoofZaloSignatureHook());
        childProcessHooks.add(new VoiceDspHook());
        childProcessHooks.add(new DisableDohHook());

        if (MorpheConstants.isPatchedByMorphe())
        {
            syncHooks.add(new SpoofAppSignatureHook());
            syncHooks.add(new SpoofPackageNameHook());
            syncHooks.add(new FixProviderHook());
            childProcessHooks.add(new SpoofAppSignatureHook());
            childProcessHooks.add(new SpoofPackageNameHook());
            childProcessHooks.add(new FixProviderHook());
        }
    }

    private void hookDisplayCustomIntro(ClassLoader classLoader)
    {
        String[] entryActivities = {
            "com.zing.zalo.ui.ZaloLauncherActivity",
            "com.zing.zalo.ui.SplashActivity"
        };
        for (String actName : entryActivities)
        {
            try
            {
                Class<?> clazz = Class.forName(actName, false, classLoader);
                Method onCreate = clazz.getDeclaredMethod("onCreate", Bundle.class);
                hook(onCreate).setPriority(5).intercept(chain ->
                {
                    Object result = chain.proceed();
                    if (!introShown && chain.getThisObject() instanceof Activity activity)
                    {
                        introShown = true;
                        try
                        {
                            View decor = activity.getWindow() != null ? activity.getWindow().getDecorView() : null;
                            if (decor instanceof ViewGroup decorGroup)
                            {
                                AppIntroOverlay overlay = new AppIntroOverlay(activity);
                                introOverlay = overlay;
                                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT);
                                decorGroup.addView(overlay, lp);

                                new Handler(Looper.getMainLooper()).postDelayed(this::dismissIntroSmoothly, 1550);
                            }
                        }
                        catch (Throwable t)
                        {
                            Logger.e(t);
                        }
                    }
                    return result;
                });
            }
            catch (Throwable ignored) {}
        }
    }

    private void dismissIntroSmoothly()
    {
        try
        {
            AppIntroOverlay overlay = introOverlay;
            if (overlay != null)
            {
                introOverlay = null;
                overlay.dismissSmoothly();
            }
        }
        catch (Throwable ignored) {}
    }

    @Override
    public void onModuleLoaded(ModuleLoadedParam param)
    {
        processName = param != null && param.getProcessName() != null ? param.getProcessName() : "";
        log(Log.INFO, MorpheConstants.getModuleName(), "Loaded (" + processName + ")");
        Logger.Init(this);
    }

    @SuppressWarnings("JavaReflectionMemberAccess")
    @Override
    public void onPackageReady(PackageReadyParam param)
    {
        if (!param.getPackageName().startsWith("com.zing.zalo"))
            return;
        if (!param.isFirstPackage())
            return;
        long startTime = System.currentTimeMillis();
        Common.setPackageName(param.getPackageName());

        if (MorpheConstants.isPatchedByMorphe())
        {
            try
            {
                System.loadLibrary("ZaloXposedNative");
            }
            catch (Throwable t)
            {
                Logger.e("Failed to load ZaloXposedNative", t);
            }
        }

        final ApplicationInfo appInfo = param.getApplicationInfo();
        final ClassLoader classLoader = param.getClassLoader();

        // Child processes (:push, :remote, :call, :miniapp, etc.) skip DexKit, dexlib2, and all UI hooks
        // to avoid simultaneous 5x CPU/RAM storms and Service/Broadcast ANRs during Zalo startup.
        if (Common.isChildProcessName(processName))
        {
            Utils.InitBasic(appInfo, classLoader);
            Config.enableAsyncPersistence();
            Config.Load();
            for (BaseHook hook : childProcessHooks)
            {
                runSingleHook(hook, this, () -> null, classLoader, null);
            }
            Logger.d("zaloXpose child process (" + processName + ") ready in " + (System.currentTimeMillis() - startTime) + "ms");
            return;
        }

        Logger.i("Loading zaloXpose");
        Utils.InitBasic(appInfo, classLoader);
        Config.enableAsyncPersistence();
        Config.Load();

        File cacheFile = new File(new File(appInfo.dataDir, "files/ZaloXposed"), "hook_cache.json");
        HookDescriptorCache.init(cacheFile,
            HookDescriptorCache.computeFingerprint(appInfo.sourceDir, ModUpdateChecker.CURRENT_VERSION));

        AssetManager assetManager = null;
        try
        {
            assetManager = AssetManager.class.getDeclaredConstructor().newInstance();
            Method addAssetPath = AssetManager.class.getMethod("addAssetPath", String.class);
            addAssetPath.invoke(assetManager, getModuleApplicationInfo().sourceDir);
        }
        catch (Throwable e)
        {
            Logger.e("AssetManager init failed", e);
        }

        hookDisplayCustomIntro(classLoader);

        // Tier 0: install all zero-DexKit hooks + early settings/lifecycle hooks synchronously (< 40ms).
        try
        {
            settingsMenuHook.init(this, (DexKitBridge) null, classLoader, assetManager);
            settingsMenuHook.hookEarly();
            settingsMenuHook.clearBridge();
        }
        catch (Throwable t)
        {
            Logger.e("settingsMenuHook.hookEarly failed", t);
        }
        try
        {
            liquidGlassUIHook.init(this, (DexKitBridge) null, classLoader, assetManager);
            liquidGlassUIHook.hookEarly();
            liquidGlassUIHook.clearBridge();
        }
        catch (Throwable t)
        {
            Logger.e("liquidGlassUIHook.hookEarly failed", t);
        }
        for (BaseHook hook : syncHooks)
        {
            runSingleHook(hook, this, () -> null, classLoader, assetManager);
        }

        final List<BaseHook> pendingDexKitHooks = new ArrayList<>();
        boolean needUtilsDexKit = true;

        if (HookDescriptorCache.wasLoadedFromDisk())
        {
            // Warm start: resolve directly from in-memory HookDescriptorCache (0 ms DexKit on Main Thread).
            final boolean[] utilsMissed = {false};
            Supplier<DexKitBridge> utilsSpy = () -> { utilsMissed[0] = true; return null; };
            try
            {
                Utils.Init(appInfo, classLoader, utilsSpy);
            }
            catch (Throwable t)
            {
                Logger.e("Utils warm init failed", t);
                utilsMissed[0] = true;
            }
            needUtilsDexKit = utilsMissed[0];

            for (BaseHook hook : dexKitHooks)
            {
                final boolean[] hookMissed = {false};
                Supplier<DexKitBridge> hookSpy = () -> { hookMissed[0] = true; return null; };
                XposedInterface dedup = BaseHook.dedupInterface(this, hook.getClass().getName(), installedHookTargets);
                runSingleHook(hook, dedup, hookSpy, classLoader, assetManager);
                if (hookMissed[0])
                {
                    pendingDexKitHooks.add(hook);
                }
            }
        }
        else
        {
            // Cold start: NEVER open DexKitBridge on Main Thread; schedule full background indexing.
            pendingDexKitHooks.addAll(dexKitHooks);
        }

        if (!CustomReactionHook.isDispatchResolved()
            && !HookDescriptorCache.isKnownMiss("hook.customReaction.dispatch"))
        {
            pendingDexKitHooks.add(customReactionHook);
        }

        long syncElapsed = System.currentTimeMillis() - startTime;
        if (!needUtilsDexKit && pendingDexKitHooks.isEmpty())
        {
            log(Log.INFO, MorpheConstants.getModuleName(),
                "Ready in " + syncElapsed + "ms (warm cache-only, entries=" + HookDescriptorCache.size() + ")");
            return;
        }

        if (!dexkitLoaded)
        {
            Logger.e("DexKit native library unavailable; " + pendingDexKitHooks.size() + " hooks deferred/skipped (" + syncElapsed + "ms)");
            return;
        }

        log(Log.INFO, MorpheConstants.getModuleName(),
            "Sync init " + syncElapsed + "ms (warm=" + HookDescriptorCache.wasLoadedFromDisk()
                + ", pending=" + pendingDexKitHooks.size() + "); starting background DexKit");
        scheduleBackgroundDexKitWarmup(appInfo, classLoader, assetManager, needUtilsDexKit, pendingDexKitHooks, startTime);
    }

    private void runSingleHook(
        BaseHook hook,
        XposedInterface xposedIface,
        Supplier<DexKitBridge> bridgeSupplier,
        ClassLoader classLoader,
        AssetManager assetManager)
    {
        try
        {
            long t0 = System.currentTimeMillis();
            hook.init(xposedIface, bridgeSupplier, classLoader, assetManager);
            hook.hook();
            long elapsed = System.currentTimeMillis() - t0;
            if (elapsed > 250L)
                Logger.w("Slow hook: " + hook.getClass().getSimpleName() + " took " + elapsed + "ms");
            else
                Logger.d(hook.getClass().getSimpleName() + " finished in " + elapsed + "ms");
        }
        catch (Throwable e)
        {
            Logger.e(e);
        }
        finally
        {
            hook.clearBridge();
        }
    }

    /**
     * Runs 100% of DexKitBridge APK indexing and descriptor discovery on a low-priority background
     * daemon thread using a no-op XposedInterface, flushes the complete hook_cache.json atomically,
     * and then installs the resolved hooks on the Main Thread in small 3-hook chunks so the UI
     * never stalls or ANRs even on a brand-new cold install.
     */
    private void scheduleBackgroundDexKitWarmup(
        ApplicationInfo appInfo,
        ClassLoader classLoader,
        AssetManager assetManager,
        boolean needUtilsDexKit,
        List<BaseHook> pendingHooks,
        long processStartTime)
    {
        final String sourceDir = appInfo.sourceDir;
        final List<BaseHook> workList = new ArrayList<>(pendingHooks);
        Thread bg = new Thread(() ->
        {
            try
            {
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
            }
            catch (Throwable ignored) {}

            long bgStart = System.currentTimeMillis();
            DexKitBridge bgBridge = null;
            try
            {
                bgBridge = DexKitBridge.create(sourceDir);
                final DexKitBridge finalBridge = bgBridge;
                Supplier<DexKitBridge> bgSupplier = () -> finalBridge;

                if (needUtilsDexKit)
                {
                    try
                    {
                        Utils.Init(appInfo, classLoader, bgSupplier);
                    }
                    catch (Throwable t)
                    {
                        Logger.e("Background Utils.Init failed", t);
                    }
                }

                XposedInterface noop = BaseHook.noopInterface();
                for (BaseHook hook : workList)
                {
                    try
                    {
                        hook.init(noop, bgSupplier, classLoader, assetManager);
                        hook.hook();
                    }
                    catch (Throwable t)
                    {
                        Logger.e("Background resolve failed for " + hook.getClass().getSimpleName(), t);
                    }
                    finally
                    {
                        hook.clearBridge();
                    }
                }

                // Persist the complete descriptor cache before closing DexKit so Launch #2 is 100% warm.
                boolean flushed = HookDescriptorCache.flushIfDirty();
                log(Log.INFO, MorpheConstants.getModuleName(),
                    "Background DexKit indexed " + workList.size() + " hooks in "
                        + (System.currentTimeMillis() - bgStart) + "ms (entries=" + HookDescriptorCache.size()
                        + ", flushed=" + flushed + ")");
            }
            catch (Throwable t)
            {
                Logger.e("Background DexKit warmup failed", t);
                return;
            }
            finally
            {
                if (bgBridge != null)
                {
                    try { bgBridge.close(); } catch (Throwable ignored) {}
                }
                Utils.releaseDexCaches();
            }

            installHooksChunkedOnMainThread(workList, classLoader, assetManager, processStartTime);
        }, "zxp-dexkit-bg");
        bg.setDaemon(true);
        bg.start();
    }

    private void installHooksChunkedOnMainThread(
        List<BaseHook> workList,
        ClassLoader classLoader,
        AssetManager assetManager,
        long processStartTime)
    {
        if (workList.isEmpty()) return;
        Handler mainHandler = new Handler(Looper.getMainLooper());
        final int[] index = {0};
        Runnable chunkRunner = new Runnable()
        {
            @Override
            public void run()
            {
                int end = Math.min(index[0] + HOOKS_PER_MAIN_CHUNK, workList.size());
                while (index[0] < end)
                {
                    BaseHook hook = workList.get(index[0]++);
                    XposedInterface dedup = BaseHook.dedupInterface(
                        ZaloXposedLoader.this, hook.getClass().getName(), installedHookTargets);
                    runSingleHook(hook, dedup, () -> null, classLoader, assetManager);
                }
                if (index[0] < workList.size())
                {
                    mainHandler.post(this);
                }
                else
                {
                    log(Log.INFO, MorpheConstants.getModuleName(),
                        "Async hooks installed (" + workList.size() + " hooks, total "
                            + (System.currentTimeMillis() - processStartTime) + "ms)");
                }
            }
        };
        mainHandler.post(chunkRunner);
    }
}
