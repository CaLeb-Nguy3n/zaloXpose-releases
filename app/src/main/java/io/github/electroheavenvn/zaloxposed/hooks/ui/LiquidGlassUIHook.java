package io.github.electroheavenvn.zaloxposed.hooks.ui;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Scroller;
import android.widget.TextView;

import io.github.electroheavenvn.zaloxposed.hooks.BaseHook;
import io.github.electroheavenvn.zaloxposed.utilities.Config;
import io.github.electroheavenvn.zaloxposed.utilities.HookHealthRegistry;
import io.github.electroheavenvn.zaloxposed.utilities.LiquidGlassKit;
import io.github.electroheavenvn.zaloxposed.utilities.Logger;
import io.github.electroheavenvn.zaloxposed.utilities.MotionKit;
import io.github.electroheavenvn.zaloxposed.utilities.SecretMessageHelper;

import org.luckypray.dexkit.query.FindMethod;
import org.luckypray.dexkit.query.enums.StringMatchType;
import org.luckypray.dexkit.query.matchers.MethodMatcher;
import org.luckypray.dexkit.result.MethodData;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 120Hz zero-jitter Liquid Glass & Physics Animation Engine for Zalo:
 * - Bottom Dock: preserves CustomMainTab's exact native padding (fixes "Cá nhân" overflow!)
 *   while framing all 5 tabs symmetrically inside a zero-GC morphing Liquid Glass capsule.
 * - ViewPager: hardware-layered 2D depth + parallax page transform during drag/settle (locked 120fps).
 * - ChatRow: tracks per-message identity so read receipts, delivery ticks, and rebinds NEVER
 *   jitter existing messages; animates only genuine new messages & active scrolling.
 * - RecyclerView: animates strictly during active user scrolling (scrollState != 0), completely
 *   eliminating ZCloud / TabMe idle refresh twitching.
 */
public class LiquidGlassUIHook extends BaseHook
{
    private static final int TAG_GLASS_STYLED = 0x7F0A9910;
    private static final int TAG_MOTION_ATTACHED = 0x7F0A9911;
    private static final int TAG_BOUND_MSG_KEY = 0x7F0A9912;
    private static final int ID_SECRET_BADGE = 0x7F0A9913;
    private static final int TAG_ROW_ANIM_TIME = 0x7F0A9915;
    private static final int TAG_DOCK_CLEARANCE = 0x7F0A9916;
    private static final int TAG_MAIN_PAGER_LIST = 0x7F0A9917;
    private static final int TAG_PARENT_ATTACH_TIME = 0x7F0A9918;

    private final AtomicBoolean earlyHooked = new AtomicBoolean(false);
    private final AtomicBoolean mainTabHooked = new AtomicBoolean(false);

    private Field actionEditTextField = null;
    private Field msgTextField = null;
    private Field msgIdField = null;
    private Field msgIdLongField = null;
    private boolean msgIdSearched = false;
    private Method getScrollStateMethod = null;
    private int cachedSlidingTabsId = 0;
    private int cachedPagerId = 0;
    private int cachedTabMainHeightPx = -1;

    // Bounded set of already-seen chat messages so rebinds NEVER re-animate!
    private final LinkedHashSet<Long> seenMessageKeys = new LinkedHashSet<>();

    // Weakly tracked live glass views for instant restyling on theme or slider changes
    private static final java.util.Set<View> liveGlassViews =
        java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    private static final java.util.Set<EditText> liveChatInputs =
        java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    private static java.lang.ref.WeakReference<LiquidGlassKit.LiquidDockDrawable> activeDockRef = null;
    private static java.lang.ref.WeakReference<View> activeMainPagerRef = null;
    private static Boolean lastObservedDark = null;
    private boolean themeListenerRegistered = false;

    /**
     * Installs all zero-DexKit Liquid Glass & Motion hooks synchronously during Tier 0 startup
     * so MainTabView, ActionBar, ChatInputBar, ChatRow, RecyclerView, SlideAnimationLayout,
     * and Dialog animations are active from the very first cold-start frame.
     */
    public void hookEarly()
    {
        if (isDryRun()) return;
        if (!earlyHooked.compareAndSet(false, true)) return;

        registerLiveThemeListener();
        int okCount = 0;
        if (hookMainTabFloatingLayout()) okCount++;
        if (tryHookMainTabDirect()) okCount++;
        if (hookTopActionBar()) okCount++;
        if (hookChatInputCapsule()) okCount++;
        if (hookChatRowMotion()) okCount++;
        if (hookListScrollMotion()) okCount++;
        if (hookScreenTransitions()) okCount++;
        if (hookDialogMotion()) okCount++;

        HookHealthRegistry.report(
            "liquid_glass_motion",
            "Liquid Glass & Chuyển động",
            "Liquid Glass & Motion Engine",
            okCount >= 4,
            "tier0=" + okCount + "/8, mainTabDirect=" + mainTabHooked.get()
        );
    }

    @Override
    public void hook() throws Throwable
    {
        if (isDryRun())
        {
            // Background cold-start warmup: only resolve & cache MainTabView.onCreateView via DexKit
            hookMainTabDockAndPager();
            return;
        }
        hookEarly();
        if (!mainTabHooked.get())
        {
            hookMainTabDockAndPager();
        }
    }

    /**
     * Called on Activity.onResume to immediately sync all live Liquid Glass surfaces
     * whenever the user toggles Zalo's in-app Light / Dark theme.
     */
    public static void onActivityResumed(android.app.Activity activity)
    {
        if (activity == null) return;
        boolean dark = LiquidGlassKit.isDarkMode(activity);
        if (lastObservedDark == null || lastObservedDark != dark)
        {
            lastObservedDark = dark;
            LiquidGlassKit.notifyStyleChanged();
            invalidateAllLiveGlass();
        }
        notifyDockBackdropDirty();
    }

    public static void notifyDockBackdropDirty()
    {
        java.lang.ref.WeakReference<LiquidGlassKit.LiquidDockDrawable> ref = activeDockRef;
        LiquidGlassKit.LiquidDockDrawable dock = ref != null ? ref.get() : null;
        if (dock != null) dock.markBackdropDirty();
    }

    private static void invalidateAllLiveGlass()
    {
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() ->
        {
            synchronized (liveGlassViews)
            {
                for (View v : liveGlassViews)
                {
                    if (v != null) v.invalidate();
                }
            }
            synchronized (liveChatInputs)
            {
                for (EditText et : liveChatInputs)
                {
                    if (et != null) et.invalidate();
                }
            }
            notifyDockBackdropDirty();
        });
    }

    private void registerLiveThemeListener()
    {
        if (themeListenerRegistered) return;
        themeListenerRegistered = true;
        Config.addOnConfigChangedListener((key, oldVal, newVal) ->
        {
            if (key == null) return;
            if (key.equals(Config.KEY_GLASS_OPACITY)
                || key.equals(Config.KEY_GLASS_LIGHTING_INTENSITY)
                || key.equals(Config.KEY_UI_PALETTE_ID)
                || key.startsWith("ui_color_"))
            {
                LiquidGlassKit.notifyStyleChanged();
                invalidateAllLiveGlass();
            }
        });
    }

    // ==================== 0. Floating Edge-to-Edge MainTab Layout (Content Flows Behind Dock) ====================

    private boolean hookMainTabFloatingLayout()
    {
        try
        {
            Class<?> frameCls = Class.forName("com.zing.zalo.uicontrol.MainTabFrameLayout", false, classLoader);
            Method onMeasure = frameCls.getDeclaredMethod("onMeasure", int.class, int.class);
            module.hook(onMeasure).setPriority(8).intercept(chain ->
            {
                Object res = chain.proceed();
                if (!Config.getEnableLiquidGlass()) return res;
                try
                {
                    if (!(chain.getThisObject() instanceof ViewGroup frame)) return res;
                    Context ctx = frame.getContext();
                    if (cachedSlidingTabsId == 0)
                        cachedSlidingTabsId = ctx.getResources().getIdentifier("sliding_tabs", "id", ctx.getPackageName());
                    if (cachedPagerId == 0)
                        cachedPagerId = ctx.getResources().getIdentifier("pager", "id", ctx.getPackageName());
                    View tabBar = null;
                    View pager = null;
                    int childCount = frame.getChildCount();
                    for (int i = 0; i < childCount; i++)
                    {
                        View ch = frame.getChildAt(i);
                        int cid = ch.getId();
                        if (cid == cachedSlidingTabsId && cachedSlidingTabsId != 0) tabBar = ch;
                        else if (cid == cachedPagerId && cachedPagerId != 0) pager = ch;
                    }
                    if (tabBar == null || pager == null || tabBar == pager || tabBar.getVisibility() == View.GONE) return res;

                    int totalW = frame.getMeasuredWidth();
                    int totalH = frame.getMeasuredHeight();
                    if (totalW <= 0 || totalH <= 0) return res;

                    if (cachedTabMainHeightPx <= 0)
                    {
                        int dimId = ctx.getResources().getIdentifier("height_tab_main", "dimen", ctx.getPackageName());
                        cachedTabMainHeightPx = dimId != 0
                            ? ctx.getResources().getDimensionPixelSize(dimId)
                            : LiquidGlassKit.dpInt(ctx, 52);
                    }

                    // Extend ViewPager down behind sliding_tabs so chats/photos shine through the floating glass dock
                    int fullPagerH = Math.min(totalH, pager.getMeasuredHeight() + cachedTabMainHeightPx);
                    if (fullPagerH > pager.getMeasuredHeight())
                    {
                        pager.measure(
                            View.MeasureSpec.makeMeasureSpec(totalW, View.MeasureSpec.EXACTLY),
                            View.MeasureSpec.makeMeasureSpec(fullPagerH, View.MeasureSpec.EXACTLY));
                    }
                }
                catch (Throwable ignored) {}
                return res;
            });
            return true;
        }
        catch (Throwable t)
        {
            Logger.e("hookMainTabFloatingLayout failed", t);
            return false;
        }
    }

    // ==================== 1. Pixel-Centered Liquid Glass Bottom Dock + 120Hz ViewPager ====================

    /**
     * Zero-DexKit direct reflection resolver for MainTabView.onCreateView (e.g. n5 in Zalo 26.11.02)
     * so the floating glass dock & ViewPager physics activate on the very first cold-start frame.
     */
    private boolean tryHookMainTabDirect()
    {
        if (mainTabHooked.get()) return true;
        try
        {
            Class<?> mainTabCls = Class.forName("com.zing.zalo.ui.maintab.MainTabView", false, classLoader);
            List<Method> candidates = new ArrayList<>();
            for (Method m : mainTabCls.getDeclaredMethods())
            {
                if (m.getParameterCount() == 3
                    && View.class.equals(m.getReturnType())
                    && LayoutInflater.class.equals(m.getParameterTypes()[0])
                    && ViewGroup.class.equals(m.getParameterTypes()[1])
                    && Bundle.class.equals(m.getParameterTypes()[2]))
                {
                    candidates.add(m);
                }
            }
            if (candidates.size() == 1)
            {
                installMainTabHook(candidates.get(0));
                return true;
            }
        }
        catch (Throwable t)
        {
            Logger.e("tryHookMainTabDirect failed", t);
        }
        return false;
    }

    private void hookMainTabDockAndPager()
    {
        try
        {
            Class<?> mainTabCls = Class.forName("com.zing.zalo.ui.maintab.MainTabView", false, classLoader);
            List<Method> targetMethods = cachedMethods("hook.mainTab.onCreateView", b -> b.findMethod(FindMethod.create()
                .matcher(MethodMatcher.create()
                    .declaredClass(mainTabCls)
                    .modifiers(Modifier.PUBLIC | Modifier.FINAL)
                    .returnType("android.view.View")
                    .paramCount(3)
                    .paramTypes("android.view.LayoutInflater", "android.view.ViewGroup", "android.os.Bundle")
                    .addUsingString("onCreateView", StringMatchType.Equals)
                )));

            if (isDryRun()) return;
            for (Method m : targetMethods)
            {
                installMainTabHook(m);
            }
        }
        catch (Throwable t)
        {
            Logger.e(t);
        }
    }

    private void installMainTabHook(Method m)
    {
        if (m == null || !mainTabHooked.compareAndSet(false, true)) return;
        Logger.i("LiquidGlassUIHook: Hooking MainTabView -> " + m);
        module.hook(m).setPriority(8).intercept(chain ->
        {
            Object result = chain.proceed();
            if (!(result instanceof FrameLayout root)) return result;

            Context ctx = root.getContext();
            int slidingTabsId = ctx.getResources().getIdentifier("sliding_tabs", "id", ctx.getPackageName());
            int pagerId = ctx.getResources().getIdentifier("pager", "id", ctx.getPackageName());

            View tabBar = slidingTabsId != 0 ? root.findViewById(slidingTabsId) : null;
            View pager = pagerId != 0 ? root.findViewById(pagerId) : null;

            LiquidGlassKit.LiquidDockDrawable dockDrawable = null;
            if (tabBar != null && Config.getEnableLiquidGlass())
            {
                dockDrawable = new LiquidGlassKit.LiquidDockDrawable(ctx, tabBar);
                if (pager != null)
                {
                    activeMainPagerRef = new java.lang.ref.WeakReference<>(pager);
                }
                activeDockRef = new java.lang.ref.WeakReference<>(dockDrawable);
                tabBar.setBackground(dockDrawable);
                tabBar.setElevation(0f);
                if (tabBar instanceof ViewGroup tabVg)
                {
                    tabVg.setClipToPadding(false);
                    tabVg.setClipChildren(false);
                }
                tabBar.setTag(TAG_GLASS_STYLED, Boolean.TRUE);
                synchronized (liveGlassViews) { liveGlassViews.add(tabBar); }
            }

            final LiquidGlassKit.LiquidDockDrawable finalDock = dockDrawable;
            if (tabBar != null)
            {
                tabBar.post(() ->
                {
                    if (Config.getEnableLiquidGlass() && tabBar.getLayoutParams() instanceof FrameLayout.LayoutParams flp)
                    {
                        // Float dock cleanly above bottom edge (respecting gesture nav padding if Zalo set it)
                        int desiredMargin = tabBar.getPaddingBottom() > 0
                            ? LiquidGlassKit.dpInt(ctx, 4)
                            : LiquidGlassKit.dpInt(ctx, 8);
                        if (flp.bottomMargin != desiredMargin)
                        {
                            flp.bottomMargin = desiredMargin;
                            tabBar.setLayoutParams(flp);
                        }
                    }
                    List<View> tabs = extractMainTabViews(tabBar);
                    if (finalDock != null)
                    {
                        finalDock.setTabViews(tabs);
                        if (pager != null)
                        {
                            finalDock.snapToPage(getViewPagerCurrentItem(pager));
                            applyScrollClearanceInTree(pager);
                        }
                    }
                    if (Config.getEnableFluidAnimations())
                    {
                        wireInteractiveLiquidDockTouch(tabBar, tabs, pager, finalDock);
                    }
                    tabBar.addOnLayoutChangeListener((v, l, t2, r, b, ol, ot, or2, ob) ->
                    {
                        if (finalDock != null && (r - l != or2 - ol || b - t2 != ob - ot))
                        {
                            finalDock.setTabViews(extractMainTabViews(tabBar));
                        }
                    });
                });
            }

            if (pager != null)
            {
                wireViewPagerFluidAnimations(pager, tabBar, finalDock);
            }

            return result;
        });
    }

    private List<View> extractMainTabViews(View tabBar)
    {
        List<View> result = new ArrayList<>();
        try
        {
            Field tabsArrField = tabBar.getClass().getDeclaredField("b");
            tabsArrField.setAccessible(true);
            Object arrObj = tabsArrField.get(tabBar);
            if (arrObj instanceof View[] arr)
            {
                for (View v : arr)
                {
                    if (v != null && v.getVisibility() == View.VISIBLE) result.add(v);
                }
            }
        }
        catch (Throwable ignored) {}

        if (result.isEmpty() && tabBar instanceof ViewGroup vg)
        {
            collectClickableLeafTabs(vg, result);
        }
        return result;
    }

    private void collectClickableLeafTabs(ViewGroup group, List<View> out)
    {
        for (int i = 0; i < group.getChildCount(); i++)
        {
            View child = group.getChildAt(i);
            if (child.getVisibility() != View.VISIBLE) continue;
            if (child.getClass().getSimpleName().contains("TabMainView") || child.isClickable())
            {
                out.add(child);
            }
            else if (child instanceof ViewGroup sub)
            {
                collectClickableLeafTabs(sub, out);
            }
        }
    }

    private void wireInteractiveLiquidDockTouch(
        View tabBar, List<View> tabs, View pager, LiquidGlassKit.LiquidDockDrawable dock)
    {
        if (tabBar == null || dock == null) return;
        final float touchSlop = android.view.ViewConfiguration.get(tabBar.getContext()).getScaledTouchSlop();
        final float outMargin = LiquidGlassKit.dp(tabBar.getContext(), 28f);
        final float[] downX = {0f};
        final boolean[] isDragging = {false};
        final int[] lastScrubTab = {-1};

        View.OnTouchListener scrubListener = (v, event) ->
        {
            if (!Config.getEnableFluidAnimations()) return false;
            float localX = event.getX();
            float localY = event.getY();
            View cur = v;
            while (cur != null && cur != tabBar && cur.getParent() instanceof View parent)
            {
                localX += cur.getLeft();
                localY += cur.getTop();
                cur = parent;
            }

            switch (event.getActionMasked())
            {
                case android.view.MotionEvent.ACTION_DOWN:
                    downX[0] = localX;
                    isDragging[0] = false;
                    lastScrubTab[0] = dock.onTouchBegin(localX);
                    try { tabBar.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK); } catch (Throwable ignored) {}
                    return false;

                case android.view.MotionEvent.ACTION_MOVE:
                    if (Math.abs(localX - downX[0]) > touchSlop * 0.65f)
                        isDragging[0] = true;
                    int hoveredTab = dock.onTouchMove(localX);
                    if (isDragging[0] && hoveredTab != lastScrubTab[0])
                    {
                        lastScrubTab[0] = hoveredTab;
                        try { tabBar.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK); } catch (Throwable ignored) {}
                    }
                    return isDragging[0];

                case android.view.MotionEvent.ACTION_UP:
                    boolean slidOutVertically = !isDragging[0] && (localY < -outMargin || localY > tabBar.getHeight() + outMargin);
                    if (slidOutVertically)
                    {
                        dock.onTouchCancel(pager != null ? getViewPagerCurrentItem(pager) : 0);
                        isDragging[0] = false;
                        return false;
                    }
                    int targetIdx = dock.onTouchRelease(localX);
                    if (isDragging[0] && pager != null)
                    {
                        v.setPressed(false);
                        setViewPagerCurrentItem(pager, targetIdx);
                        isDragging[0] = false;
                        return true;
                    }
                    isDragging[0] = false;
                    return false;

                case android.view.MotionEvent.ACTION_CANCEL:
                    dock.onTouchCancel(pager != null ? getViewPagerCurrentItem(pager) : 0);
                    isDragging[0] = false;
                    return false;
            }
            return false;
        };

        if (tabBar.getTag(TAG_MOTION_ATTACHED) == null)
        {
            tabBar.setTag(TAG_MOTION_ATTACHED, Boolean.TRUE);
            tabBar.setOnTouchListener(scrubListener);
        }
        for (View t : tabs)
        {
            if (t != null && t.getTag(TAG_MOTION_ATTACHED) == null)
            {
                t.setTag(TAG_MOTION_ATTACHED, Boolean.TRUE);
                t.setOnTouchListener(scrubListener);
            }
        }
    }

    private void setViewPagerCurrentItem(View pager, int index)
    {
        try
        {
            Method m = pager.getClass().getMethod("setCurrentItem", int.class, boolean.class);
            m.invoke(pager, index, true);
        }
        catch (Throwable ignored) {}
    }

    private int getViewPagerCurrentItem(View pager)
    {
        try
        {
            Method m = pager.getClass().getMethod("getCurrentItem");
            Object v = m.invoke(pager);
            if (v instanceof Integer idx) return idx;
        }
        catch (Throwable ignored) {}
        return 0;
    }

    private void wireViewPagerFluidAnimations(View pager, View tabBar, LiquidGlassKit.LiquidDockDrawable dock)
    {
        try
        {
            Class<?> vpClass = Class.forName("com.zing.v4.view.ViewPager", false, classLoader);

            if (Config.getEnableFluidAnimations())
            {
                // 1. Silky Fluid Scroller (340ms deceleration)
                try
                {
                    Field scrollerField = vpClass.getDeclaredField("mScroller");
                    scrollerField.setAccessible(true);
                    Scroller fluidScroller = new Scroller(pager.getContext(), MotionKit.FLUID_DECEL)
                    {
                        @Override
                        public void startScroll(int startX, int startY, int dx, int dy, int duration)
                        {
                            super.startScroll(startX, startY, dx, dy, Math.max(duration, 340));
                        }

                        @Override
                        public void startScroll(int startX, int startY, int dx, int dy)
                        {
                            super.startScroll(startX, startY, dx, dy, 340);
                        }
                    };
                    scrollerField.set(pager, fluidScroller);
                }
                catch (Throwable ignored) {}

                // 2. Pure-2D GPU Depth + Parallax PageTransformer (resolve interface dynamically across Zalo versions)
                try
                {
                    Method setTransformer = null;
                    Class<?> transformerIface = null;
                    for (Method m : vpClass.getMethods())
                    {
                        if ("setPageTransformer".equals(m.getName()) && m.getParameterCount() == 2
                            && m.getParameterTypes()[0] == boolean.class && m.getParameterTypes()[1].isInterface())
                        {
                            setTransformer = m;
                            transformerIface = m.getParameterTypes()[1];
                            break;
                        }
                    }
                    if (setTransformer != null && transformerIface != null)
                    {
                        Object transformerProxy = Proxy.newProxyInstance(
                            classLoader,
                            new Class<?>[]{transformerIface},
                            (proxy, method, args) ->
                            {
                                String mName = method.getName();
                                if ("equals".equals(mName) && args != null && args.length == 1) return proxy == args[0];
                                if ("hashCode".equals(mName)) return System.identityHashCode(proxy);
                                if ("toString".equals(mName)) return "LiquidPageTransformerProxy";
                                if (args != null && args.length == 2 && args[0] instanceof View page && args[1] instanceof Float pos)
                                {
                                    applyLiquidPageTransform(page, pos);
                                }
                                return null;
                            }
                        );
                        setTransformer.invoke(pager, false, transformerProxy);
                    }
                }
                catch (Throwable t)
                {
                    Logger.e("PageTransformer setup failed", t);
                }
            }

            // 3. OnPageChangeListener: GPU hardware layer management + zero-GC morphing dock lens
            try
            {
                Method addListener = null;
                Class<?> listenerIface = null;
                for (Method m : vpClass.getMethods())
                {
                    if ("addOnPageChangeListener".equals(m.getName()) && m.getParameterCount() == 1
                        && m.getParameterTypes()[0].isInterface())
                    {
                        addListener = m;
                        listenerIface = m.getParameterTypes()[0];
                        break;
                    }
                }
                if (addListener != null && listenerIface != null)
                {
                Object listenerProxy = Proxy.newProxyInstance(
                    classLoader,
                    new Class<?>[]{listenerIface},
                    (proxy, method, args) ->
                    {
                        String name = method.getName();
                        if ("equals".equals(name) && args != null && args.length == 1) return proxy == args[0];
                        if ("hashCode".equals(name)) return System.identityHashCode(proxy);
                        if ("toString".equals(name)) return "LiquidPageChangeListenerProxy";
                        if ("onPageScrolled".equals(name) && args != null && args.length >= 2)
                        {
                            int pos = (int) args[0];
                            float offset = (float) args[1];
                            if (dock != null) dock.setPageScroll(pos, offset);
                        }
                        else if ("onPageSelected".equals(name) && args != null && args.length >= 1)
                        {
                            int pos = (int) args[0];
                            if (dock != null)
                            {
                                dock.snapToPage(pos);
                                if (tabBar != null && pager != null)
                                {
                                    tabBar.postDelayed(() -> applyScrollClearanceInTree(pager), 140L);
                                }
                            }
                            if (Config.getEnableFluidAnimations() && tabBar != null)
                            {
                                List<View> tabs = extractMainTabViews(tabBar);
                                for (int idx = 0; idx < tabs.size(); idx++)
                                {
                                    View tv = tabs.get(idx);
                                    if (idx == pos)
                                    {
                                        MotionKit.animateTabIconMorph(tv, true);
                                    }
                                    else if (dock == null)
                                    {
                                        MotionKit.animateTabIconMorph(tv, false);
                                    }
                                }
                            }
                        }
                        else if ("onPageScrollStateChanged".equals(name) && args != null && args.length >= 1)
                        {
                            int state = (int) args[0];
                            if (pager instanceof ViewGroup vg)
                            {
                                int layerType = (state != 0 && Config.getEnableFluidAnimations())
                                    ? View.LAYER_TYPE_HARDWARE : View.LAYER_TYPE_NONE;
                                for (int i = 0; i < vg.getChildCount(); i++)
                                {
                                    View child = vg.getChildAt(i);
                                    if (child.getLayerType() != layerType)
                                    {
                                        child.setLayerType(layerType, null);
                                    }
                                }
                            }
                        }
                        return null;
                    }
                );
                addListener.invoke(pager, listenerProxy);
                }
            }
            catch (Throwable t)
            {
                Logger.e("OnPageChangeListener setup failed", t);
            }
        }
        catch (Throwable t)
        {
            Logger.e(t);
        }
    }

    private static void applyLiquidPageTransform(View page, float position)
    {
        if (page == null) return;
        if (!Config.getEnableFluidAnimations())
        {
            page.setAlpha(1f);
            page.setScaleX(1f);
            page.setScaleY(1f);
            page.setTranslationX(0f);
            return;
        }

        float k = MotionKit.intensityScale();
        float absPos = Math.abs(position);
        if (absPos >= 1f)
        {
            page.setAlpha(0f);
            page.setScaleX(0.94f);
            page.setScaleY(0.94f);
            page.setTranslationX(0f);
        }
        else if (absPos < 0.003f)
        {
            page.setAlpha(1f);
            page.setScaleX(1f);
            page.setScaleY(1f);
            page.setTranslationX(0f);
        }
        else
        {
            float scale = 1.0f - Math.min(0.115f, 0.085f * k) * absPos;
            float alpha = 1.0f - Math.min(0.48f, 0.38f * k) * absPos;
            float parallaxX = -position * page.getWidth() * Math.min(0.20f, 0.16f * k);
            page.setScaleX(scale);
            page.setScaleY(scale);
            page.setAlpha(alpha);
            page.setTranslationX(parallaxX);
        }
    }

    // ==================== 2. Liquid Glass Top ActionBar ====================

    private boolean hookTopActionBar()
    {
        try
        {
            Class<?> actionBarClass = Class.forName("com.zing.zalo.zview.actionbar.ActionBar", false, classLoader);
            Method targetMethod = null;
            try
            {
                targetMethod = actionBarClass.getDeclaredMethod("onAttachedToWindow");
            }
            catch (NoSuchMethodException ignored)
            {
                for (Method m : actionBarClass.getDeclaredMethods())
                {
                    if (m.getName().equals("onLayout") && m.getParameterCount() == 5)
                    {
                        targetMethod = m;
                        break;
                    }
                }
            }

            if (targetMethod == null) return false;
            module.hook(targetMethod).intercept(chain ->
            {
                Object res = chain.proceed();
                Object self = chain.getThisObject();
                if (!(self instanceof View bar)) return res;

                if (Config.getEnableLiquidGlass() && bar.getTag(TAG_GLASS_STYLED) == null)
                {
                    bar.setTag(TAG_GLASS_STYLED, Boolean.TRUE);
                    if (bar.getVisibility() == View.VISIBLE && bar.getBackground() != null)
                    {
                        bar.setBackground(LiquidGlassKit.createTopBarGlass(bar.getContext()));
                        synchronized (liveGlassViews) { liveGlassViews.add(bar); }
                    }
                }
                return res;
            });
            return true;
        }
        catch (Throwable t)
        {
            Logger.e(t);
            return false;
        }
    }

    private void attachInteractivePressDeep(ViewGroup group)
    {
        for (int i = 0; i < group.getChildCount(); i++)
        {
            View child = group.getChildAt(i);
            if (child.isClickable() && child.getTag(TAG_MOTION_ATTACHED) == null)
            {
                child.setTag(TAG_MOTION_ATTACHED, Boolean.TRUE);
                MotionKit.attachLiquidPress(child, 0.88f, true);
            }
            if (child instanceof ViewGroup sub)
            {
                attachInteractivePressDeep(sub);
            }
        }
    }

    // ==================== 3. Liquid Glass Chat Input Capsule ====================

    private boolean hookChatInputCapsule()
    {
        try
        {
            Class<?> chatInputBarClass = Class.forName("com.zing.zalo.ui.chat.widget.inputbar.ChatInputBar", false, classLoader);
            Class<?> actionEditTextClass = Class.forName("com.zing.zalo.uicontrol.ActionEditText", false, classLoader);

            for (Field f : chatInputBarClass.getDeclaredFields())
            {
                if (actionEditTextClass.isAssignableFrom(f.getType()))
                {
                    actionEditTextField = f;
                    actionEditTextField.setAccessible(true);
                    break;
                }
            }

            Method setupEditTextState = chatInputBarClass.getDeclaredMethod("setupEditTextState", int.class);
            module.hook(setupEditTextState).setPriority(11).intercept(chain ->
            {
                Object result = chain.proceed();
                try
                {
                    Object self = chain.getThisObject();
                    if (!(self instanceof ViewGroup barGroup)) return result;
                    Context ctx = barGroup.getContext();

                    if (Config.getEnableLiquidGlass() && barGroup.getTag(TAG_GLASS_STYLED) == null)
                    {
                        barGroup.setTag(TAG_GLASS_STYLED, Boolean.TRUE);
                        barGroup.setBackground(LiquidGlassKit.createChatBarGlass(ctx));
                        synchronized (liveGlassViews) { liveGlassViews.add(barGroup); }

                        if (barGroup.getChildCount() > 0)
                        {
                            View inner = barGroup.getChildAt(0);
                            if (inner instanceof FrameLayout)
                            {
                                inner.setBackgroundColor(Color.TRANSPARENT);
                            }
                        }

                        if (actionEditTextField != null)
                        {
                            Object etObj = actionEditTextField.get(self);
                            if (etObj instanceof EditText et)
                            {
                                int padL = et.getPaddingLeft();
                                int padT = et.getPaddingTop();
                                int padR = et.getPaddingRight();
                                int padB = et.getPaddingBottom();
                                et.setBackground(LiquidGlassKit.createFloatingCapsuleInset(ctx, 2, 6, 2, 6, 22f));
                                int minH = LiquidGlassKit.dpInt(ctx, 14);
                                et.setPadding(Math.max(padL, minH), padT, Math.max(padR, minH), padB);
                                synchronized (liveChatInputs) { liveChatInputs.add(et); }
                            }
                        }
                    }

                    if (Config.getEnableFluidAnimations() && barGroup.getTag(TAG_MOTION_ATTACHED) == null)
                    {
                        barGroup.setTag(TAG_MOTION_ATTACHED, Boolean.TRUE);
                        String[] btnNames = {
                            "new_chat_input_btn_chat_emoji",
                            // Skip new_chat_input_btn_show_voice: Zalo uses its own OnTouchListener for hold-to-record & slide-to-cancel
                            "new_chat_input_btn_show_gallery",
                            "new_chat_input_btn_attach"
                        };
                        for (String name : btnNames)
                        {
                            int id = ctx.getResources().getIdentifier(name, "id", ctx.getPackageName());
                            if (id != 0)
                            {
                                View btn = barGroup.findViewById(id);
                                if (btn != null) MotionKit.attachLiquidPress(btn, 0.87f, true);
                            }
                        }

                        int sendId = ctx.getResources().getIdentifier("new_chat_input_btn_chat_send", "id", ctx.getPackageName());
                        final View sendBtn = sendId != 0 ? barGroup.findViewById(sendId) : null;
                        if (sendBtn != null && actionEditTextField != null)
                        {
                            Object etObj = actionEditTextField.get(self);
                            if (etObj instanceof EditText et)
                            {
                                // Unified iOS Liquid Jelly Press + Radiant Glass Spark Burst on Send
                                sendBtn.setOnTouchListener((v, event) ->
                                {
                                    int action = event.getActionMasked();
                                    if (action == android.view.MotionEvent.ACTION_DOWN)
                                    {
                                        v.animate().cancel();
                                        v.animate().scaleX(0.92f).scaleY(0.84f).alpha(0.90f)
                                            .setDuration(100).setInterpolator(MotionKit.FLUID_DECEL).start();
                                        try { v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK); } catch (Throwable ignored) {}
                                    }
                                    else if (action == android.view.MotionEvent.ACTION_UP || action == android.view.MotionEvent.ACTION_CANCEL)
                                    {
                                        v.animate().cancel();
                                        v.animate().scaleX(1f).scaleY(1f).alpha(1f)
                                            .setDuration(380).setInterpolator(MotionKit.SPRING_LIQUID_JELLY).start();
                                        if (action == android.view.MotionEvent.ACTION_UP
                                            && event.getX() >= 0 && event.getX() <= v.getWidth()
                                            && event.getY() >= 0 && event.getY() <= v.getHeight()
                                            && et.getText() != null && et.getText().length() > 0)
                                        {
                                            SendSparkOverlay.burstFromView(v);
                                        }
                                    }
                                    return false;
                                });

                                et.addTextChangedListener(new TextWatcher()
                                {
                                    private boolean hadText = et.getText().length() > 0;
                                    @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
                                    @Override public void afterTextChanged(Editable s) {}
                                    @Override
                                    public void onTextChanged(CharSequence s, int start, int before, int count)
                                    {
                                        boolean has = s != null && s.length() > 0;
                                        if (has && !hadText && Config.getEnableFluidAnimations())
                                        {
                                            MotionKit.animateSendButtonPop(sendBtn);
                                        }
                                        hadText = has;
                                    }
                                });
                            }
                        }
                    }
                }
                catch (Throwable t)
                {
                    Logger.e(t);
                }
                return result;
            });
            return true;
        }
        catch (Throwable t)
        {
            Logger.e(t);
            return false;
        }
    }

    // ==================== 4. Zero-Jitter ChatRow Motion (Per-Message Identity Tracking) ====================

    private boolean hookChatRowMotion()
    {
        try
        {
            Class<?> chatRowClass = Class.forName("com.zing.zalo.ui.chat.chatrow.ChatRow", false, classLoader);
            Method bindMethod = null;
            // Zalo 26.11.02+: ChatRow.setMessage(Lry3;) is the canonical message bind entry point
            for (Method m : chatRowClass.getDeclaredMethods())
            {
                if ("setMessage".equals(m.getName()) && m.getParameterCount() == 1
                    && !m.getParameterTypes()[0].isPrimitive())
                {
                    bindMethod = m;
                    break;
                }
            }
            // Fallback for older Zalo versions where q2(msg, boolean) was the bind method
            if (bindMethod == null)
            {
                for (Method m : chatRowClass.getDeclaredMethods())
                {
                    if ("q2".equals(m.getName()) && m.getParameterCount() == 2
                        && m.getParameterTypes()[1].equals(boolean.class))
                    {
                        bindMethod = m;
                        break;
                    }
                }
            }
            if (bindMethod == null) return false;

            Logger.i("LiquidGlassUIHook: Hooking ChatRow bind -> " + bindMethod);
            module.hook(bindMethod).intercept(chain ->
            {
                Object res = chain.proceed();
                try
                {
                    Object self = chain.getThisObject();
                    if (!(self instanceof View row)) return res;

                    Object msgObj = chain.getArg(0);
                    updateSecretBadge(row, msgObj);

                    if (!Config.getEnableFluidAnimations() || msgObj == null) return res;

                    // Extract stable message key so delivery ticks, read receipts, and rebinds NEVER jitter!
                    long msgKey = extractMessageKey(msgObj);
                    Object prevKeyObj = row.getTag(TAG_BOUND_MSG_KEY);
                    if (prevKeyObj instanceof Long prevKey && prevKey == msgKey)
                    {
                        return res;
                    }
                    row.setTag(TAG_BOUND_MSG_KEY, msgKey);

                    boolean alreadySeen;
                    synchronized (seenMessageKeys)
                    {
                        alreadySeen = seenMessageKeys.contains(msgKey);
                        if (!alreadySeen)
                        {
                            seenMessageKeys.add(msgKey);
                            if (seenMessageKeys.size() > 400)
                            {
                                Iterator<Long> it = seenMessageKeys.iterator();
                                if (it.hasNext()) { it.next(); it.remove(); }
                            }
                        }
                    }

                    // Do not animate alpha=1f on API 26-30 while PrivacyShield hides rows via alpha
                    if (PrivacyShieldHook.isShieldActive() && android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.S)
                        return res;

                    ViewGroup parent = (row.getParent() instanceof ViewGroup) ? (ViewGroup) row.getParent() : null;
                    boolean scrolling = parent != null && isParentScrolling(parent);

                    if (scrolling && Config.getEnableListScrollMotion())
                    {
                        boolean fromTop = row.isLaidOut() && parent.getHeight() > 0
                            && row.getTop() < (parent.getHeight() * 0.45f);
                        MotionKit.animateListRowScroll(row, fromTop);
                    }
                    else if (!alreadySeen)
                    {
                        final boolean isOutgoing = row.getClass().getSimpleName().contains("Right")
                            || row.getClass().getSimpleName().contains("Out");
                        final long boundKey = msgKey;
                        if (row.isLaidOut() && parent != null && parent.getHeight() > 0)
                        {
                            if (isChatOpenLongEnough(parent) && row.getTop() >= parent.getHeight() * 0.45f)
                            {
                                MotionKit.animateChatBubbleLaunch(row, isOutgoing);
                            }
                        }
                        else
                        {
                            // Pre-layout bind: defer until View has real coordinates after layout pass!
                            row.post(() ->
                            {
                                try
                                {
                                    if (!row.isAttachedToWindow()) return;
                                    Object curTag = row.getTag(TAG_BOUND_MSG_KEY);
                                    if (!(curTag instanceof Long curKey) || curKey != boundKey) return;
                                    ViewGroup p = (row.getParent() instanceof ViewGroup) ? (ViewGroup) row.getParent() : null;
                                    if (p == null) return;
                                    if (isParentScrolling(p))
                                    {
                                        if (Config.getEnableListScrollMotion())
                                        {
                                            boolean fromTop = p.getHeight() > 0 && row.getTop() < (p.getHeight() * 0.45f);
                                            MotionKit.animateListRowScroll(row, fromTop);
                                        }
                                        return;
                                    }
                                    if (isChatOpenLongEnough(p) && (p.getHeight() <= 0 || row.getTop() >= p.getHeight() * 0.45f))
                                    {
                                        MotionKit.animateChatBubbleLaunch(row, isOutgoing);
                                    }
                                }
                                catch (Throwable ignored) {}
                            });
                        }
                    }
                }
                catch (Throwable ignored) {}
                return res;
            });
            return true;
        }
        catch (Throwable t)
        {
            Logger.e(t);
            return false;
        }
    }

    private boolean isChatOpenLongEnough(ViewGroup parent)
    {
        if (parent == null) return false;
        Object attachObj = parent.getTag(TAG_PARENT_ATTACH_TIME);
        if (attachObj instanceof Long attachMs)
        {
            return (SystemClock.uptimeMillis() - attachMs) > 420L;
        }
        // First time observing this parent without RecyclerView.onAttachedToWindow tag:
        parent.setTag(TAG_PARENT_ATTACH_TIME, SystemClock.uptimeMillis());
        return false;
    }

    private long extractMessageKey(Object msgObj)
    {
        try
        {
            if (!msgIdSearched)
            {
                msgIdSearched = true;
                for (Field f : msgObj.getClass().getDeclaredFields())
                {
                    if (Modifier.isStatic(f.getModifiers())) continue;
                    String typeName = f.getType().getName();
                    if (typeName.endsWith(".MessageId"))
                    {
                        f.setAccessible(true);
                        msgIdField = f;
                    }
                    else if (msgIdLongField == null && f.getType().equals(long.class))
                    {
                        f.setAccessible(true);
                        long val = f.getLong(msgObj);
                        if (val > 1_000_000_000L)
                        {
                            msgIdLongField = f;
                        }
                    }
                }
            }
            if (msgIdLongField != null)
            {
                long id = msgIdLongField.getLong(msgObj);
                if (id != 0L) return id;
            }
            if (msgIdField != null)
            {
                Object idObj = msgIdField.get(msgObj);
                if (idObj != null)
                {
                    String s = idObj.toString();
                    if (s != null && !s.isEmpty()) return s.hashCode();
                }
            }
        }
        catch (Throwable ignored) {}
        return System.identityHashCode(msgObj);
    }

    // ==================== 5. Scroll-Only 120Hz List Motion (Zero ZCloud / TabMe Twitching!) ====================

    private boolean hookListScrollMotion()
    {
        try
        {
            Class<?> rvClass = Class.forName("androidx.recyclerview.widget.RecyclerView", false, classLoader);
            Method onAttached = rvClass.getDeclaredMethod("onAttachedToWindow");

            module.hook(onAttached).intercept(chain ->
            {
                Object res = chain.proceed();
                try
                {
                    if (!(chain.getThisObject() instanceof ViewGroup rv)) return res;
                    rv.setTag(TAG_PARENT_ATTACH_TIME, SystemClock.uptimeMillis());

                    // Apply bottom clearance for vertical lists inside MainTab pager (never overwrite
                    // RecyclerView hierarchy listeners or MsgModuleView native OnTouchListeners).
                    if (Config.getEnableLiquidGlass() && isDescendantOfMainPager(rv))
                    {
                        rv.post(() -> configureMainPagerScrollView(rv));
                    }
                }
                catch (Throwable ignored) {}
                return res;
            });

            // Hook RecyclerView child-attach hook for silky 120Hz scroll-wave animations strictly while scrolling!
            // In Zalo 26.11.02 R8 obfuscates dispatchChildAttached(View) to O(View); resolve dynamically.
            Method childAttachMethod = resolveRecyclerViewChildAttachMethod(rvClass);
            if (childAttachMethod != null)
            {
                Logger.i("LiquidGlassUIHook: Hooking RecyclerView child attach -> " + childAttachMethod);
                module.hook(childAttachMethod).intercept(chain ->
                {
                    Object res = chain.proceed();
                    try
                    {
                        if (!Config.getEnableFluidAnimations() || !Config.getEnableListScrollMotion())
                            return res;
                        if (!(chain.getThisObject() instanceof ViewGroup rv)) return res;
                        Object arg0 = chain.getArg(0);
                        if (!(arg0 instanceof View child)) return res;

                        // Strictly animate ONLY during active drag/settle (scrollState != 0) -> zero idle ZCloud/TabMe jitter!
                        if (!isParentScrolling(rv)) return res;
                        if (rv.getHeight() < LiquidGlassKit.dpInt(rv.getContext(), 200)) return res;

                        // ChatRow has its own per-message identity animation in hookChatRowMotion
                        String childCls = child.getClass().getName();
                        if (childCls.contains("ChatRow")) return res;
                        if (!isVerticalScrollContainer(rv)) return res;

                        // Skip tiny decorative dividers/headers
                        int minItemH = LiquidGlassKit.dpInt(rv.getContext(), 32);
                        if (child.getMeasuredHeight() > 0 && child.getMeasuredHeight() < minItemH) return res;

                        long now = SystemClock.uptimeMillis();
                        Object lastAnim = child.getTag(TAG_ROW_ANIM_TIME);
                        if (lastAnim instanceof Long prevMs && (now - prevMs) < 140L) return res;
                        child.setTag(TAG_ROW_ANIM_TIME, now);

                        if (PrivacyShieldHook.isShieldActive() && android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.S)
                            return res;

                        boolean fromTop = child.getTop() < (rv.getHeight() * 0.35f) && child.getTop() >= 0;
                        MotionKit.animateListRowScroll(child, fromTop);
                    }
                    catch (Throwable ignored) {}
                    return res;
                });
            }
            return true;
        }
        catch (Throwable t)
        {
            Logger.e(t);
            return false;
        }
    }

    private Method resolveRecyclerViewChildAttachMethod(Class<?> rvClass)
    {
        // 1. Standard unobfuscated names
        for (String name : new String[]{"onChildAttachedToWindow", "dispatchChildAttached"})
        {
            try
            {
                return rvClass.getDeclaredMethod(name, View.class);
            }
            catch (NoSuchMethodException ignored) {}
        }
        // 2. R8 obfuscated Zalo 26.11.02: unique non-static void method accepting a single View parameter (O(View))
        List<Method> voidViewMethods = new ArrayList<>();
        for (Method m : rvClass.getDeclaredMethods())
        {
            if (!Modifier.isStatic(m.getModifiers())
                && void.class.equals(m.getReturnType())
                && m.getParameterCount() == 1
                && View.class.equals(m.getParameterTypes()[0]))
            {
                voidViewMethods.add(m);
            }
        }
        return voidViewMethods.size() == 1 ? voidViewMethods.get(0) : null;
    }

    // ==================== 6. Smooth GPU-Layered Screen Push Transitions ====================

    private boolean hookScreenTransitions()
    {
        try
        {
            Class<?> slideLayoutCls = Class.forName("com.zing.zalo.zview.SlideAnimationLayout", false, classLoader);
            int hooked = 0;

            // 1. Older Zalo versions that declare onAttachedToWindow()
            try
            {
                Method onAttached = slideLayoutCls.getDeclaredMethod("onAttachedToWindow");
                module.hook(onAttached).intercept(chain ->
                {
                    Object res = chain.proceed();
                    if (chain.getThisObject() instanceof ViewGroup vg)
                    {
                        triggerScreenSlideOnce(vg);
                    }
                    return res;
                });
                hooked++;
            }
            catch (NoSuchMethodException ignored) {}

            // 2. Zalo 26.11.02: static factory SlideAnimationLayout.a(View, com.zing.zalo.zview.b) -> SlideAnimationLayout
            for (Method m : slideLayoutCls.getDeclaredMethods())
            {
                if (Modifier.isStatic(m.getModifiers())
                    && slideLayoutCls.equals(m.getReturnType())
                    && m.getParameterCount() >= 1
                    && View.class.isAssignableFrom(m.getParameterTypes()[0]))
                {
                    Logger.i("LiquidGlassUIHook: Hooking SlideAnimationLayout factory -> " + m);
                    module.hook(m).intercept(chain ->
                    {
                        Object res = chain.proceed();
                        if (res instanceof ViewGroup slideLayout)
                        {
                            slideLayout.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener()
                            {
                                @Override
                                public void onViewAttachedToWindow(View v)
                                {
                                    v.removeOnAttachStateChangeListener(this);
                                    if (v instanceof ViewGroup vg) triggerScreenSlideOnce(vg);
                                }

                                @Override
                                public void onViewDetachedFromWindow(View v) {}
                            });
                        }
                        return res;
                    });
                    hooked++;
                    break;
                }
            }

            // 3. Fallback: onLayout first pass if neither factory nor onAttachedToWindow matched
            if (hooked == 0)
            {
                Method onLayout = slideLayoutCls.getDeclaredMethod(
                    "onLayout", boolean.class, int.class, int.class, int.class, int.class);
                module.hook(onLayout).intercept(chain ->
                {
                    Object res = chain.proceed();
                    if (chain.getThisObject() instanceof ViewGroup vg)
                    {
                        triggerScreenSlideOnce(vg);
                    }
                    return res;
                });
                hooked++;
            }

            return hooked > 0;
        }
        catch (Throwable t)
        {
            Logger.e(t);
            return false;
        }
    }

    private void triggerScreenSlideOnce(ViewGroup slideLayout)
    {
        if (slideLayout == null || !Config.getEnableFluidAnimations()) return;
        if (slideLayout.getTag(TAG_MOTION_ATTACHED) != null) return;
        slideLayout.setTag(TAG_MOTION_ATTACHED, Boolean.TRUE);
        int minH = LiquidGlassKit.dpInt(slideLayout.getContext(), 320);
        if (slideLayout.getHeight() == 0 || slideLayout.getHeight() >= minH)
        {
            MotionKit.animateScreenSlideEnter(slideLayout);
        }
    }

    // ==================== 7. Smooth Spring Pop-Enter for Native Zalo Dialogs ====================

    private boolean hookDialogMotion()
    {
        try
        {
            Method showMethod = Dialog.class.getDeclaredMethod("show");
            module.hook(showMethod).setPriority(4).intercept(chain ->
            {
                Object res = chain.proceed();
                try
                {
                    if (!Config.getEnableFluidAnimations() || !Config.getEnableDialogMotion())
                        return res;
                    if (!(chain.getThisObject() instanceof Dialog dialog) || !dialog.isShowing())
                        return res;

                    Window win = dialog.getWindow();
                    if (win == null) return res;
                    WindowManager.LayoutParams lp = win.getAttributes();
                    if (lp != null && lp.type >= WindowManager.LayoutParams.FIRST_SYSTEM_WINDOW)
                        return res;

                    View decor = win.getDecorView();
                    if (decor == null || Boolean.TRUE.equals(decor.getTag(MotionKit.TAG_CUSTOM_GLASS_SHEET)))
                        return res;

                    View content = win.findViewById(android.R.id.content);
                    View target = (content instanceof ViewGroup vg && vg.getChildCount() > 0)
                        ? vg.getChildAt(0) : content;
                    if (target == null) return res;
                    if (Boolean.TRUE.equals(target.getTag(MotionKit.TAG_CUSTOM_GLASS_SHEET)))
                        return res;
                    if (target.getBackground() instanceof LiquidGlassKit.LiquidGlassDrawable)
                        return res;

                    // Defer 1 frame so custom sheets that tag themselves right after show() are skipped cleanly
                    final View finalTarget = target;
                    finalTarget.post(() ->
                    {
                        try
                        {
                            if (!dialog.isShowing() || !finalTarget.isAttachedToWindow()) return;
                            if (Boolean.TRUE.equals(decor.getTag(MotionKit.TAG_CUSTOM_GLASS_SHEET))
                                || Boolean.TRUE.equals(finalTarget.getTag(MotionKit.TAG_CUSTOM_GLASS_SHEET)))
                                return;
                            MotionKit.animateDialogPopEnter(finalTarget);
                        }
                        catch (Throwable ignored) {}
                    });
                }
                catch (Throwable ignored) {}
                return res;
            });
            return true;
        }
        catch (Throwable t)
        {
            Logger.e("hookDialogMotion failed", t);
            return false;
        }
    }

    // ==================== Helpers ====================

    private void updateSecretBadge(View row, Object msgObj)
    {
        if (!(row instanceof ViewGroup rowGroup)) return;
        View existing = rowGroup.findViewById(ID_SECRET_BADGE);

        String secret = null;
        String cover = null;
        if (msgObj != null)
        {
            try
            {
                if (msgTextField == null)
                {
                    msgTextField = msgObj.getClass().getDeclaredField("f");
                    msgTextField.setAccessible(true);
                }
                Object val = msgTextField.get(msgObj);
                if (val instanceof String s && SecretMessageHelper.hasSecret(s))
                {
                    secret = SecretMessageHelper.decode(s);
                    cover = SecretMessageHelper.stripSecret(s);
                }
            }
            catch (Throwable ignored) {}
        }

        if (secret == null || secret.isEmpty())
        {
            if (existing != null) existing.setVisibility(View.GONE);
            return;
        }

        final String finalSecret = secret;
        final String finalCover = cover;
        Context ctx = row.getContext();

        TextView badge;
        if (existing instanceof TextView tv)
        {
            badge = tv;
            badge.setVisibility(View.VISIBLE);
        }
        else
        {
            badge = new TextView(ctx);
            badge.setId(ID_SECRET_BADGE);
            badge.setText("Tin ẩn");
            badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
            badge.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            badge.setTextColor(LiquidGlassKit.accent(ctx));
            badge.setGravity(Gravity.CENTER);
            badge.setPadding(
                LiquidGlassKit.dpInt(ctx, 9),
                LiquidGlassKit.dpInt(ctx, 3),
                LiquidGlassKit.dpInt(ctx, 9),
                LiquidGlassKit.dpInt(ctx, 3));
            badge.setBackground(LiquidGlassKit.createPillSurface(ctx, true));
            badge.setClickable(true);

            ViewGroup.LayoutParams lp;
            if (rowGroup instanceof FrameLayout)
            {
                FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                flp.gravity = Gravity.TOP | Gravity.END;
                flp.topMargin = LiquidGlassKit.dpInt(ctx, 4);
                flp.rightMargin = LiquidGlassKit.dpInt(ctx, 10);
                lp = flp;
            }
            else
            {
                lp = new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            }
            badge.setLayoutParams(lp);
            MotionKit.attachLiquidPress(badge, 0.90f, true);
            rowGroup.addView(badge);
        }

        badge.setOnClickListener(v -> QuickReplySheet.showSecretRevealSheet(v.getContext(), finalCover, finalSecret));
    }

    private boolean isDescendantOfMainPager(View v)
    {
        java.lang.ref.WeakReference<View> ref = activeMainPagerRef;
        View pager = ref != null ? ref.get() : null;
        if (pager == null || v == null) return false;
        android.view.ViewParent p = v.getParent();
        for (int hops = 0; hops < 14 && p != null; hops++)
        {
            if (p == pager) return true;
            p = p.getParent();
        }
        return false;
    }

    private void applyScrollClearanceInTree(View root)
    {
        if (!Config.getEnableLiquidGlass() || !(root instanceof ViewGroup vg)) return;
        for (int i = 0; i < vg.getChildCount(); i++)
        {
            View child = vg.getChildAt(i);
            if (child == null) continue;
            String cls = child.getClass().getName();
            if (cls.contains("RecyclerView") || child instanceof android.widget.ListView || child instanceof android.widget.ScrollView)
            {
                configureMainPagerScrollView(child);
            }
            if (child instanceof ViewGroup sub)
            {
                applyScrollClearanceInTree(sub);
            }
        }
    }

    private void configureMainPagerScrollView(View v)
    {
        if (v == null || !Config.getEnableLiquidGlass()) return;
        if (!isVerticalScrollContainer(v)) return;
        v.setTag(TAG_MAIN_PAGER_LIST, Boolean.TRUE);
        if (v.getTag(TAG_DOCK_CLEARANCE) == null && v instanceof ViewGroup vg)
        {
            v.setTag(TAG_DOCK_CLEARANCE, Boolean.TRUE);
            int extraBottom = LiquidGlassKit.dpInt(v.getContext(), 74);
            vg.setClipToPadding(false);
            vg.setPadding(vg.getPaddingLeft(), vg.getPaddingTop(), vg.getPaddingRight(), vg.getPaddingBottom() + extraBottom);
        }
    }

    private boolean isVerticalScrollContainer(View v)
    {
        if (v instanceof android.widget.HorizontalScrollView) return false;
        if (v instanceof android.widget.ScrollView || v instanceof android.widget.ListView)
        {
            return v.getHeight() == 0 || v.getHeight() >= LiquidGlassKit.dpInt(v.getContext(), 220);
        }
        // Check RecyclerView LayoutManager orientation if unobfuscated, else standard View scroll capability
        try
        {
            Method getLm = v.getClass().getMethod("getLayoutManager");
            Object lm = getLm.invoke(v);
            if (lm != null)
            {
                Method canVert = lm.getClass().getMethod("canScrollVertically");
                Object res = canVert.invoke(lm);
                if (res instanceof Boolean b) return b;
            }
        }
        catch (Throwable ignored) {}
        if (v.canScrollVertically(1) || v.canScrollVertically(-1)) return true;
        if (v.canScrollHorizontally(1) || v.canScrollHorizontally(-1)) return false;
        return v.getHeight() >= LiquidGlassKit.dpInt(v.getContext(), 240);
    }

    private boolean isParentScrolling(ViewGroup parent)
    {
        try
        {
            if (getScrollStateMethod == null && parent.getClass().getName().contains("RecyclerView"))
            {
                getScrollStateMethod = parent.getClass().getMethod("getScrollState");
            }
            if (getScrollStateMethod != null && getScrollStateMethod.getDeclaringClass().isInstance(parent))
            {
                Object state = getScrollStateMethod.invoke(parent);
                return state instanceof Integer && ((Integer) state) != 0;
            }
        }
        catch (Throwable ignored) {}
        return false;
    }
}
