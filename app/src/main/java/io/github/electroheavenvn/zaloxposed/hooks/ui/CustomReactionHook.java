package io.github.electroheavenvn.zaloxposed.hooks.ui;

import android.annotation.SuppressLint;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import io.github.electroheavenvn.zaloxposed.hooks.BaseHook;
import io.github.electroheavenvn.zaloxposed.utilities.Config;
import io.github.electroheavenvn.zaloxposed.utilities.HookDescriptorCache;
import io.github.electroheavenvn.zaloxposed.utilities.HookHealthRegistry;
import io.github.electroheavenvn.zaloxposed.utilities.LiquidGlassKit;
import io.github.electroheavenvn.zaloxposed.utilities.Logger;
import io.github.electroheavenvn.zaloxposed.utilities.MotionKit;
import io.github.electroheavenvn.zaloxposed.utilities.Utils;
import io.github.electroheavenvn.zaloxposed.utilities.ZaloResolver;

import org.json.JSONObject;
import org.luckypray.dexkit.query.FindMethod;
import org.luckypray.dexkit.query.matchers.MethodMatcher;
import org.luckypray.dexkit.result.MethodDataList;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

/**
 * Custom Message Reaction Hook — lets users react to any Zalo message with
 * diverse emojis, custom text (e.g. "OK", "Đỉnh", "10đ", "Chốt"), and custom
 * reaction counts (1..99).
 *
 * Dispatches through Zalo's native reaction pipeline:
 *   26.11.02+: Lzzk;.a(100, icon) -> Lrfg;.D0(Lry3;, Lzzk;, 9, false, null)
 *   26.10.02 : Lm00/h;.a(100, icon) -> Ltg0/y;.D0(Lj20/q;, Lm00/i;, 9, false, null)
 *
 * Entry points:
 *   1) Direct "React tuỳ chỉnh" tab inside ClientMessageEditorHook (triple-tap message).
 *   2) Injected at the top of Zalo's native "+" reaction picker sheet
 *      (ExpandReactionPickerBottomSheet).
 */
@SuppressLint("SetTextI18n")
public class CustomReactionHook extends BaseHook
{
    private static final int ID_CUSTOM_REACT_BAR = 0x7F0A9950;
    private static final int MAX_REACTION_LEN = 24;
    public static final int MIN_REACTION_COUNT = 1;
    public static final int MAX_REACTION_COUNT = 99;
    private static final long BATCH_INTERVAL_MS = 45L;

    private static final int[] COUNT_PRESETS = {1, 3, 5, 10, 20, 50};

    private static final String[] PRESET_FACES = {
        "😂", "🤣", "❤️", "😍", "🥰", "😘", "😭", "🥹", "😱", "🤯",
        "🤔", "😎", "🥳", "😡", "🥶", "🫠", "🤡", "💀", "👻", "😈"
    };

    private static final String[] PRESET_ICONS = {
        "👍", "👎", "👏", "🙌", "🙏", "🤝", "🫶", "✌️", "👌", "💪",
        "🫡", "💯", "🔥", "⭐", "⚡", "🏆", "🎁", "🍻", "☕", "🌹"
    };

    private static final String[] PRESET_TEXT = {
        "OK", "Đỉnh", "10đ", "Chốt", "Chuẩn", "Quá đã",
        "Gắt", "Hảo", "Haha", "Ủa alo", "Tuyệt", "VIP"
    };

    private static final String[][] VERSION_TUPLES = {
        // {helperCls, msgCls, itemCls, factoryCls}
        {"rfg", "ry3", "zzk", "zzk"},
        {"tg0.y", "j20.q", "m00.i", "m00.h"}
    };

    private static volatile ClassLoader cachedClassLoader;
    private static volatile Method createReactionItemMethod;
    private static volatile Method dispatchReactionMethod;
    private static volatile Class<?> resolvedMsgClass;
    private static volatile Field sheetMsgField;
    private static volatile Method sheetCloseMethod;
    private boolean pickerHooked = false;

    public static boolean isDispatchResolved()
    {
        return createReactionItemMethod != null && dispatchReactionMethod != null;
    }

    public static String[][] getPresetCategories()
    {
        return new String[][]{
            PRESET_FACES.clone(),
            PRESET_ICONS.clone(),
            PRESET_TEXT.clone()
        };
    }

    public static Class<?> getResolvedMsgClass()
    {
        return resolvedMsgClass;
    }

    @Override
    public void hook() throws Throwable
    {
        cachedClassLoader = classLoader;
        resolveReactionMethods(classLoader);
        if (createReactionItemMethod == null || dispatchReactionMethod == null)
        {
            resolveReactionMethodsFromCache(classLoader);
        }
        if (createReactionItemMethod == null || dispatchReactionMethod == null)
        {
            resolveReactionMethodsViaDexKit(classLoader);
        }
        if (resolvedMsgClass != null)
        {
            ZaloResolver.registerMessageClass(resolvedMsgClass);
        }
        boolean ready = isDispatchResolved();
        if (!isDryRun() || ready)
        {
            HookHealthRegistry.report("custom_reaction", "React tuỳ chỉnh & số lượng", "Custom Reactions",
                ready, ready ? (resolvedMsgClass != null ? resolvedMsgClass.getName() : "OK") : "Dispatch method unresolved");
        }
        if (!isDryRun() && !pickerHooked)
        {
            pickerHooked = true;
            hookExpandReactionPicker();
        }
    }

    private static void resolveReactionMethodsFromCache(ClassLoader cl)
    {
        Method cachedDispatch = HookDescriptorCache.getCachedMethod("hook.customReaction.dispatch", cl);
        Method cachedFactory = HookDescriptorCache.getCachedMethod("hook.customReaction.factory", cl);
        if (cachedDispatch != null && cachedFactory != null)
        {
            Class<?>[] pt = cachedDispatch.getParameterTypes();
            if (pt.length == 5)
            {
                dispatchReactionMethod = cachedDispatch;
                createReactionItemMethod = cachedFactory;
                resolvedMsgClass = pt[0];
            }
        }
    }

    private static Class<?> loadFirstClass(ClassLoader cl, String... names)
    {
        for (String name : names)
        {
            try { return Class.forName(name, false, cl); }
            catch (ClassNotFoundException ignored) {}
        }
        return null;
    }

    private static void resolveReactionMethods(ClassLoader cl)
    {
        if (cl == null) return;
        if (createReactionItemMethod != null && dispatchReactionMethod != null) return;

        for (String[] tuple : VERSION_TUPLES)
        {
            try
            {
                Class<?> helperCls = Class.forName(tuple[0], false, cl);
                Class<?> msgCls = Class.forName(tuple[1], false, cl);
                Class<?> itemCls = Class.forName(tuple[2], false, cl);
                Class<?> factoryCls = Class.forName(tuple[3], false, cl);

                Method factory = factoryCls.getDeclaredMethod("a", int.class, String.class);
                if (!Modifier.isStatic(factory.getModifiers())) continue;
                factory.setAccessible(true);

                Method dispatch = helperCls.getDeclaredMethod(
                    "D0", msgCls, itemCls, int.class, boolean.class, JSONObject.class);
                if (!Modifier.isStatic(dispatch.getModifiers())) continue;
                dispatch.setAccessible(true);

                createReactionItemMethod = factory;
                dispatchReactionMethod = dispatch;
                resolvedMsgClass = msgCls;
                Logger.i("CustomReactionHook: resolved native reaction tuple " + tuple[0] + "/" + tuple[1]);
                return;
            }
            catch (Throwable ignored) {}
        }
    }

    private void resolveReactionMethodsViaDexKit(ClassLoader cl)
    {
        try
        {
            org.luckypray.dexkit.DexKitBridge b = requireBridge();
            if (b == null) return;
            MethodDataList candidates = b.findMethod(
                FindMethod.create().matcher(
                    MethodMatcher.create()
                        .modifiers(Modifier.STATIC)
                        .paramCount(5)
                        .paramTypes(null, null, "int", "boolean", "org.json.JSONObject")
                )
            );
            int inspected = 0;
            for (var md : candidates)
            {
                if (++inspected > 32) break;
                try
                {
                    Method m = md.getMethodInstance(cl);
                    Class<?>[] pt = m.getParameterTypes();
                    if (pt.length != 5 || pt[2] != int.class || pt[3] != boolean.class || pt[4] != JSONObject.class)
                    {
                        continue;
                    }
                    Class<?> msgCandidate = pt[0];
                    Class<?> itemCandidate = pt[1];
                    Method factory = findReactionFactory(b, itemCandidate, cl);
                    if (factory != null)
                    {
                        m.setAccessible(true);
                        factory.setAccessible(true);
                        dispatchReactionMethod = m;
                        createReactionItemMethod = factory;
                        resolvedMsgClass = msgCandidate;
                        HookDescriptorCache.putMethod("hook.customReaction.dispatch", m);
                        HookDescriptorCache.putMethod("hook.customReaction.factory", factory);
                        Logger.i("CustomReactionHook: DexKit resolved "
                            + m.getDeclaringClass().getName() + "." + m.getName()
                            + " (msg=" + msgCandidate.getName() + ")");
                        return;
                    }
                }
                catch (Throwable ignored) {}
            }
        }
        catch (Throwable t)
        {
            Logger.e("CustomReactionHook: DexKit reaction lookup failed", t);
        }
    }

    private Method findReactionFactory(org.luckypray.dexkit.DexKitBridge b, Class<?> itemCls, ClassLoader cl)
    {
        try
        {
            for (Method m : itemCls.getDeclaredMethods())
            {
                Class<?>[] pt = m.getParameterTypes();
                if (Modifier.isStatic(m.getModifiers())
                    && pt.length == 2 && pt[0] == int.class && pt[1] == String.class
                    && itemCls.isAssignableFrom(m.getReturnType()))
                {
                    return m;
                }
            }
            if (b != null)
            {
                MethodDataList factories = b.findMethod(
                    FindMethod.create().matcher(
                        MethodMatcher.create()
                            .modifiers(Modifier.STATIC)
                            .paramTypes(int.class, String.class)
                            .returnType(itemCls.getName())
                    )
                );
                if (!factories.isEmpty())
                {
                    return factories.get(0).getMethodInstance(cl);
                }
            }
        }
        catch (Throwable ignored) {}
        return null;
    }

    private void hookExpandReactionPicker()
    {
        try
        {
            Class<?> pickerCls = Class.forName(
                "com.zing.zalo.ui.widget.reaction.bottomsheet.ExpandReactionPickerBottomSheet",
                false, classLoader);
            Class<?> msgCls = resolvedMsgClass != null
                ? resolvedMsgClass
                : loadFirstClass(classLoader, "ry3", "j20.q");
            if (msgCls != null)
            {
                for (Field f : pickerCls.getDeclaredFields())
                {
                    if (f.getType().equals(msgCls))
                    {
                        f.setAccessible(true);
                        sheetMsgField = f;
                        break;
                    }
                }
            }
            if (sheetMsgField == null)
            {
                for (String fn : new String[]{"Y1", "h2"})
                {
                    try
                    {
                        Field f = pickerCls.getDeclaredField(fn);
                        if (!java.util.List.class.isAssignableFrom(f.getType()))
                        {
                            f.setAccessible(true);
                            sheetMsgField = f;
                            break;
                        }
                    }
                    catch (NoSuchFieldException ignored) {}
                }
            }
            try
            {
                sheetCloseMethod = pickerCls.getMethod("close");
            }
            catch (Throwable ignored) {}

            // Find (LayoutInflater, LinearLayout, Bundle) -> void dynamically (q6 in 26.11.02, o6 in 26.10.02)
            Method inflateMethod = null;
            for (Method m : pickerCls.getDeclaredMethods())
            {
                Class<?>[] pt = m.getParameterTypes();
                if (m.getReturnType() == void.class && pt.length == 3
                    && pt[0] == LayoutInflater.class && pt[1] == LinearLayout.class && pt[2] == Bundle.class)
                {
                    inflateMethod = m;
                    break;
                }
            }
            if (inflateMethod == null) return;
            Logger.i("CustomReactionHook: Hooking ExpandReactionPickerBottomSheet." + inflateMethod.getName());
            module.hook(inflateMethod).intercept(chain ->
            {
                Object res = chain.proceed();
                try
                {
                    Object sheet = chain.getThisObject();
                    Object containerObj = chain.getArg(1);
                    if (sheet == null || !(containerObj instanceof LinearLayout container)) return res;
                    if (container.findViewById(ID_CUSTOM_REACT_BAR) != null) return res;

                    Object msgObj = sheetMsgField != null ? sheetMsgField.get(sheet) : null;
                    if (msgObj == null) return res;

                    View customBar = buildRichReactionPanel(container.getContext(), msgObj, true, () ->
                    {
                        try
                        {
                            if (sheetCloseMethod != null) sheetCloseMethod.invoke(sheet);
                        }
                        catch (Throwable ignored) {}
                    });
                    container.addView(customBar, 0);
                }
                catch (Throwable t)
                {
                    Logger.e("CustomReactionHook: inject bar failed", t);
                }
                return res;
            });
        }
        catch (Throwable t)
        {
            Logger.e("CustomReactionHook: ExpandReactionPickerBottomSheet hook failed", t);
        }
    }

    /**
     * Normalizes user reaction input (accepts any emoji or custom text, trims,
     * caps at 24 UTF-16 code units without splitting surrogate pairs or trailing ZWJ).
     */
    public static String normalizeReactionInput(String raw)
    {
        if (raw == null) return "";
        String clean = raw.replace('\n', ' ').replace('\r', ' ').trim();
        if (clean.isEmpty()) return "";
        if (clean.length() > MAX_REACTION_LEN)
        {
            int end = MAX_REACTION_LEN;
            if (end > 0 && Character.isHighSurrogate(clean.charAt(end - 1)))
            {
                end--;
            }
            while (end > 0 && clean.charAt(end - 1) == '\u200D')
            {
                end--;
            }
            clean = clean.substring(0, end).trim();
        }
        return clean;
    }

    public static int clampReactionCount(int count)
    {
        return Math.max(MIN_REACTION_COUNT, Math.min(MAX_REACTION_COUNT, count));
    }

    public static int parseReactionCount(String raw, int fallback)
    {
        if (raw == null) return clampReactionCount(fallback);
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) return clampReactionCount(fallback);
        try
        {
            return clampReactionCount(Integer.parseInt(trimmed));
        }
        catch (NumberFormatException ignored)
        {
            return clampReactionCount(fallback);
        }
    }

    private static boolean dispatchReactionOnce(Object msgObj, String icon)
    {
        try
        {
            if (createReactionItemMethod == null || dispatchReactionMethod == null)
            {
                ClassLoader cl = cachedClassLoader != null ? cachedClassLoader : msgObj.getClass().getClassLoader();
                resolveReactionMethods(cl);
            }
            if (createReactionItemMethod == null || dispatchReactionMethod == null)
            {
                return false;
            }
            Object reactionItem = createReactionItemMethod.invoke(null, 100, icon);
            if (reactionItem == null) return false;

            dispatchReactionMethod.invoke(null, msgObj, reactionItem, 9, false, null);
            return true;
        }
        catch (Throwable t)
        {
            Logger.e("dispatchReactionOnce failed", t);
            return false;
        }
    }

    /**
     * Sends a single custom text or emoji reaction to the target message object.
     */
    public static boolean sendCustomReaction(Object msgObj, String rawInput)
    {
        return sendCustomReactionBatch(msgObj, rawInput, 1, null);
    }

    /**
     * Sends 1..99 custom reactions (paced at 45ms when count > 1 so Zalo increments
     * cleanly without dropping rapid taps) and persists the reaction once to recents.
     */
    public static boolean sendCustomReactionBatch(Object msgObj, String rawInput, int requestedCount, Runnable onComplete)
    {
        String icon = normalizeReactionInput(rawInput);
        if (msgObj == null || icon.isEmpty()) return false;
        int count = clampReactionCount(requestedCount);
        if (!dispatchReactionOnce(msgObj, icon)) return false;

        Config.addRecentCustomReaction(icon);
        if (count == 1)
        {
            if (onComplete != null) onComplete.run();
            return true;
        }

        Handler handler = new Handler(Looper.getMainLooper());
        final int[] remaining = {count - 1};
        Runnable step = new Runnable()
        {
            @Override
            public void run()
            {
                if (remaining[0] <= 0)
                {
                    if (onComplete != null) onComplete.run();
                    return;
                }
                remaining[0]--;
                boolean ok = dispatchReactionOnce(msgObj, icon);
                if (ok && remaining[0] > 0)
                {
                    handler.postDelayed(this, BATCH_INTERVAL_MS);
                }
                else if (onComplete != null)
                {
                    onComplete.run();
                }
            }
        };
        handler.postDelayed(step, BATCH_INTERVAL_MS);
        return true;
    }

    /**
     * Builds the rich Custom Reaction panel (custom text/emoji input, reaction count
     * selector 1..99, recent chips, and categorized diverse emoji/text pickers).
     * Shared by ClientMessageEditorHook (Tab 2), ExpandReactionPickerBottomSheet, and
     * showCustomReactionSheet.
     */
    public static View buildRichReactionPanel(Context ctx, Object msgObj, boolean wrapInCard, Runnable onSent)
    {
        boolean en = Utils.IsEnglish();
        LinearLayout container = new LinearLayout(ctx);
        container.setId(ID_CUSTOM_REACT_BAR);
        container.setOrientation(LinearLayout.VERTICAL);

        if (wrapInCard)
        {
            container.setBackground(LiquidGlassKit.createCardSurface(ctx, 18f, false));
            int padH = LiquidGlassKit.dpInt(ctx, 12);
            int padV = LiquidGlassKit.dpInt(ctx, 10);
            container.setPadding(padH, padV, padH, padV);
            LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            int mH = LiquidGlassKit.dpInt(ctx, 12);
            cardLp.setMargins(mH, LiquidGlassKit.dpInt(ctx, 6), mH, LiquidGlassKit.dpInt(ctx, 8));
            container.setLayoutParams(cardLp);

            TextView label = new TextView(ctx);
            label.setText(en ? "Custom Reaction (emoji, text & count)" : "React tuỳ chỉnh (emoji, chữ & số lượng)");
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            label.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            label.setTextColor(LiquidGlassKit.textSecondary(ctx));
            label.setPadding(LiquidGlassKit.dpInt(ctx, 2), 0, 0, LiquidGlassKit.dpInt(ctx, 7));
            container.addView(label);
        }
        else
        {
            container.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        final int[] selectedCount = {1};
        final boolean[] syncingCount = {false};

        // 1. Custom text / emoji input row + Send button
        LinearLayout inputRow = new LinearLayout(ctx);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);

        final EditText et = new EditText(ctx);
        et.setHint(en ? "Type custom text or emoji..." : "Nhập nội dung hoặc emoji bất kỳ...");
        et.setHintTextColor(LiquidGlassKit.textTertiary(ctx));
        et.setTextColor(LiquidGlassKit.textPrimary(ctx));
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        et.setSingleLine(true);
        et.setInputType(InputType.TYPE_CLASS_TEXT);
        et.setImeOptions(EditorInfo.IME_ACTION_SEND);
        et.setFilters(new InputFilter[]{new InputFilter.LengthFilter(MAX_REACTION_LEN)});
        et.setBackground(LiquidGlassKit.createInputSurface(ctx, 13f));
        et.setPadding(
            LiquidGlassKit.dpInt(ctx, 12), LiquidGlassKit.dpInt(ctx, 9),
            LiquidGlassKit.dpInt(ctx, 12), LiquidGlassKit.dpInt(ctx, 9));
        LinearLayout.LayoutParams etLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        etLp.rightMargin = LiquidGlassKit.dpInt(ctx, 8);
        et.setLayoutParams(etLp);
        inputRow.addView(et);

        final TextView sendBtn = new TextView(ctx);
        sendBtn.setText(en ? "React" : "Thả");
        sendBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        sendBtn.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        sendBtn.setTextColor(Color.WHITE);
        sendBtn.setGravity(Gravity.CENTER);
        sendBtn.setClickable(true);
        sendBtn.setPadding(
            LiquidGlassKit.dpInt(ctx, 15), LiquidGlassKit.dpInt(ctx, 9),
            LiquidGlassKit.dpInt(ctx, 15), LiquidGlassKit.dpInt(ctx, 9));
        sendBtn.setBackground(LiquidGlassKit.createAccentPill(ctx, 13f));
        MotionKit.attachLiquidPress(sendBtn, 0.92f, true);
        inputRow.addView(sendBtn);
        container.addView(inputRow);

        // 2. Quantity selector row (1, 3, 5, 10, 20, 50 + custom numeric input 1..99)
        LinearLayout countHeader = new LinearLayout(ctx);
        countHeader.setOrientation(LinearLayout.HORIZONTAL);
        countHeader.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams chLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        chLp.topMargin = LiquidGlassKit.dpInt(ctx, 10);
        countHeader.setLayoutParams(chLp);

        TextView countLabel = new TextView(ctx);
        countLabel.setText(en ? "Count" : "Số lượng");
        countLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        countLabel.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        countLabel.setTextColor(LiquidGlassKit.textSecondary(ctx));
        LinearLayout.LayoutParams clLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clLp.rightMargin = LiquidGlassKit.dpInt(ctx, 8);
        countLabel.setLayoutParams(clLp);
        countHeader.addView(countLabel);

        HorizontalScrollView countScroll = new HorizontalScrollView(ctx);
        countScroll.setHorizontalScrollBarEnabled(false);
        countScroll.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout countPillRow = new LinearLayout(ctx);
        countPillRow.setOrientation(LinearLayout.HORIZONTAL);
        countPillRow.setGravity(Gravity.CENTER_VERTICAL);

        final EditText countEt = new EditText(ctx);
        countEt.setText("1");
        countEt.setHint("1-99");
        countEt.setHintTextColor(LiquidGlassKit.textTertiary(ctx));
        countEt.setTextColor(LiquidGlassKit.textPrimary(ctx));
        countEt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        countEt.setGravity(Gravity.CENTER);
        countEt.setSingleLine(true);
        countEt.setInputType(InputType.TYPE_CLASS_NUMBER);
        countEt.setFilters(new InputFilter[]{new InputFilter.LengthFilter(2)});
        countEt.setBackground(LiquidGlassKit.createInputSurface(ctx, 10f));
        countEt.setPadding(
            LiquidGlassKit.dpInt(ctx, 6), LiquidGlassKit.dpInt(ctx, 4),
            LiquidGlassKit.dpInt(ctx, 6), LiquidGlassKit.dpInt(ctx, 4));
        LinearLayout.LayoutParams ceLp = new LinearLayout.LayoutParams(
            LiquidGlassKit.dpInt(ctx, 44), ViewGroup.LayoutParams.WRAP_CONTENT);
        ceLp.leftMargin = LiquidGlassKit.dpInt(ctx, 6);
        countEt.setLayoutParams(ceLp);

        final List<TextView> countPills = new ArrayList<>();
        final Runnable refreshCountUi = () ->
        {
            int c = selectedCount[0];
            sendBtn.setText(c > 1
                ? (en ? "React ×" + c : "Thả ×" + c)
                : (en ? "React" : "Thả"));
            for (int i = 0; i < countPills.size(); i++)
            {
                boolean active = COUNT_PRESETS[i] == c;
                TextView p = countPills.get(i);
                p.setBackground(active
                    ? LiquidGlassKit.createAccentPill(ctx, 11f)
                    : LiquidGlassKit.createPillSurface(ctx, false));
                p.setTextColor(active ? Color.WHITE : LiquidGlassKit.textPrimary(ctx));
            }
        };

        for (int presetVal : COUNT_PRESETS)
        {
            TextView pill = new TextView(ctx);
            pill.setText("×" + presetVal);
            pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            pill.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            pill.setGravity(Gravity.CENTER);
            pill.setClickable(true);
            pill.setPadding(
                LiquidGlassKit.dpInt(ctx, 10), LiquidGlassKit.dpInt(ctx, 5),
                LiquidGlassKit.dpInt(ctx, 10), LiquidGlassKit.dpInt(ctx, 5));
            LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            pLp.rightMargin = LiquidGlassKit.dpInt(ctx, 5);
            pill.setLayoutParams(pLp);
            MotionKit.attachLiquidPress(pill, 0.90f, true);
            pill.setOnClickListener(v ->
            {
                selectedCount[0] = presetVal;
                syncingCount[0] = true;
                countEt.setText(String.valueOf(presetVal));
                countEt.setSelection(countEt.getText().length());
                syncingCount[0] = false;
                refreshCountUi.run();
            });
            countPills.add(pill);
            countPillRow.addView(pill);
        }
        countScroll.addView(countPillRow);
        countHeader.addView(countScroll);
        countHeader.addView(countEt);
        container.addView(countHeader);
        refreshCountUi.run();

        countEt.addTextChangedListener(new TextWatcher()
        {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override
            public void afterTextChanged(Editable s)
            {
                if (syncingCount[0]) return;
                String txt = s != null ? s.toString().trim() : "";
                if (txt.isEmpty()) return;
                selectedCount[0] = parseReactionCount(txt, 1);
                refreshCountUi.run();
            }
        });

        final java.util.function.Consumer<String> fireReaction = (rawContent) ->
        {
            String val = normalizeReactionInput(rawContent);
            if (val.isEmpty())
            {
                Toast.makeText(ctx, en ? "Enter text or emoji first" : "Nhập chữ hoặc emoji trước", Toast.LENGTH_SHORT).show();
                return;
            }
            int qty = parseReactionCount(countEt.getText() != null ? countEt.getText().toString() : "", selectedCount[0]);
            selectedCount[0] = qty;
            boolean ok = sendCustomReactionBatch(msgObj, val, qty, null);
            if (ok)
            {
                String suffix = qty > 1 ? " ×" + qty : "";
                Toast.makeText(ctx, (en ? "Reacted: " : "Đã thả react: ") + val + suffix, Toast.LENGTH_SHORT).show();
                if (onSent != null) onSent.run();
            }
            else
            {
                Toast.makeText(ctx, en ? "Failed to send reaction" : "Không thể gửi react", Toast.LENGTH_SHORT).show();
            }
        };

        Runnable submitInput = () ->
            fireReaction.accept(et.getText() != null ? et.getText().toString() : "");

        et.setOnEditorActionListener((v, actionId, event) ->
        {
            if (actionId == EditorInfo.IME_ACTION_SEND || actionId == EditorInfo.IME_ACTION_DONE)
            {
                submitInput.run();
                return true;
            }
            return false;
        });
        sendBtn.setOnClickListener(v -> submitInput.run());

        // 3. Recents strip
        List<String> recents = Config.getRecentCustomReactions();
        if (!recents.isEmpty())
        {
            TextView recLabel = new TextView(ctx);
            recLabel.setText(en ? "Recent" : "Gần đây");
            recLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            recLabel.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            recLabel.setTextColor(LiquidGlassKit.textSecondary(ctx));
            recLabel.setPadding(LiquidGlassKit.dpInt(ctx, 2), LiquidGlassKit.dpInt(ctx, 10), 0, LiquidGlassKit.dpInt(ctx, 5));
            container.addView(recLabel);

            HorizontalScrollView hsv = new HorizontalScrollView(ctx);
            hsv.setHorizontalScrollBarEnabled(false);
            LinearLayout chipRow = new LinearLayout(ctx);
            chipRow.setOrientation(LinearLayout.HORIZONTAL);
            for (String chipText : recents)
            {
                TextView chip = createReactionChip(ctx, chipText, false);
                chip.setOnClickListener(v -> fireReaction.accept(chipText));
                chip.setOnLongClickListener(v ->
                {
                    appendToReactionInput(et, chipText);
                    return true;
                });
                chipRow.addView(chip);
            }
            hsv.addView(chipRow);
            container.addView(hsv);
        }

        // 4. Diverse emoji & quick text category switcher + multi-row grid
        String[] tabTitles = en
            ? new String[]{"Faces", "Symbols", "Quick Text"}
            : new String[]{"Cảm xúc", "Biểu tượng", "Chữ nhanh"};
        String[][] categories = {PRESET_FACES, PRESET_ICONS, PRESET_TEXT};

        LinearLayout catBar = new LinearLayout(ctx);
        catBar.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams cbLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cbLp.topMargin = LiquidGlassKit.dpInt(ctx, 11);
        cbLp.bottomMargin = LiquidGlassKit.dpInt(ctx, 7);
        catBar.setLayoutParams(cbLp);

        final LinearLayout gridHost = new LinearLayout(ctx);
        gridHost.setOrientation(LinearLayout.VERTICAL);

        final List<TextView> catButtons = new ArrayList<>();
        final Runnable[] renderCategory = new Runnable[1];
        final int[] activeCat = {0};

        renderCategory[0] = () ->
        {
            for (int i = 0; i < catButtons.size(); i++)
            {
                boolean sel = i == activeCat[0];
                TextView b = catButtons.get(i);
                b.setBackground(sel
                    ? LiquidGlassKit.createAccentPill(ctx, 12f)
                    : LiquidGlassKit.createPillSurface(ctx, false));
                b.setTextColor(sel ? Color.WHITE : LiquidGlassKit.textSecondary(ctx));
            }
            gridHost.removeAllViews();
            String[] items = categories[activeCat[0]];
            boolean isTextCat = activeCat[0] == 2;
            int cols = isTextCat ? 3 : 5;
            for (int i = 0; i < items.length; i += cols)
            {
                LinearLayout row = new LinearLayout(ctx);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rLp.bottomMargin = LiquidGlassKit.dpInt(ctx, 6);
                row.setLayoutParams(rLp);

                for (int c = 0; c < cols; c++)
                {
                    int idx = i + c;
                    if (idx < items.length)
                    {
                        final String token = items[idx];
                        TextView cell = createReactionChip(ctx, token, !isTextCat);
                        LinearLayout.LayoutParams cellLp = new LinearLayout.LayoutParams(
                            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                        if (c < cols - 1) cellLp.rightMargin = LiquidGlassKit.dpInt(ctx, 6);
                        cell.setLayoutParams(cellLp);
                        cell.setGravity(Gravity.CENTER);
                        cell.setOnClickListener(v -> fireReaction.accept(token));
                        cell.setOnLongClickListener(v ->
                        {
                            appendToReactionInput(et, token);
                            return true;
                        });
                        row.addView(cell);
                    }
                    else
                    {
                        View spacer = new View(ctx);
                        spacer.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
                        row.addView(spacer);
                    }
                }
                gridHost.addView(row);
            }
        };

        for (int i = 0; i < tabTitles.length; i++)
        {
            final int catIdx = i;
            TextView tab = new TextView(ctx);
            tab.setText(tabTitles[i]);
            tab.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            tab.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            tab.setGravity(Gravity.CENTER);
            tab.setClickable(true);
            tab.setPadding(
                LiquidGlassKit.dpInt(ctx, 10), LiquidGlassKit.dpInt(ctx, 6),
                LiquidGlassKit.dpInt(ctx, 10), LiquidGlassKit.dpInt(ctx, 6));
            LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i < tabTitles.length - 1) tLp.rightMargin = LiquidGlassKit.dpInt(ctx, 6);
            tab.setLayoutParams(tLp);
            MotionKit.attachLiquidPress(tab, 0.93f, true);
            tab.setOnClickListener(v ->
            {
                activeCat[0] = catIdx;
                renderCategory[0].run();
            });
            catButtons.add(tab);
            catBar.addView(tab);
        }
        container.addView(catBar);
        container.addView(gridHost);
        renderCategory[0].run();

        TextView hint = new TextView(ctx);
        hint.setText(en
            ? "Tap any chip to react · Long-press to append into input"
            : "Chạm để thả ngay · Nhấn giữ để ghép vào ô nhập");
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        hint.setTextColor(LiquidGlassKit.textTertiary(ctx));
        hint.setPadding(LiquidGlassKit.dpInt(ctx, 2), LiquidGlassKit.dpInt(ctx, 4), 0, 0);
        container.addView(hint);

        return container;
    }

    private static TextView createReactionChip(Context ctx, String text, boolean isEmoji)
    {
        TextView chip = new TextView(ctx);
        chip.setText(text);
        chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, isEmoji ? 18f : 13f);
        chip.setTextColor(LiquidGlassKit.textPrimary(ctx));
        chip.setPadding(
            LiquidGlassKit.dpInt(ctx, isEmoji ? 6 : 11),
            LiquidGlassKit.dpInt(ctx, isEmoji ? 7 : 6),
            LiquidGlassKit.dpInt(ctx, isEmoji ? 6 : 11),
            LiquidGlassKit.dpInt(ctx, isEmoji ? 7 : 6));
        chip.setBackground(LiquidGlassKit.createPillSurface(ctx, false));
        chip.setClickable(true);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cLp.rightMargin = LiquidGlassKit.dpInt(ctx, 6);
        chip.setLayoutParams(cLp);
        MotionKit.attachLiquidPress(chip, 0.90f, true);
        return chip;
    }

    private static void appendToReactionInput(EditText et, String token)
    {
        String current = et.getText() != null ? et.getText().toString() : "";
        String combined = normalizeReactionInput(current + token);
        et.setText(combined);
        et.setSelection(combined.length());
    }

    /**
     * Standalone Liquid Glass dialog for reacting to any message object.
     */
    public static void showCustomReactionSheet(Context ctx, Object msgObj)
    {
        if (ctx == null || msgObj == null) return;
        try
        {
            boolean en = Utils.IsEnglish();
            DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
            int sheetWidth = dm.widthPixels - LiquidGlassKit.dpInt(ctx, 20);

            Dialog dialog = new Dialog(ctx);
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

            LinearLayout root = new LinearLayout(ctx);
            root.setOrientation(LinearLayout.VERTICAL);
            int padH = LiquidGlassKit.dpInt(ctx, 16);
            root.setPadding(padH, LiquidGlassKit.dpInt(ctx, 10), padH, LiquidGlassKit.dpInt(ctx, 16));
            root.setMinimumWidth(sheetWidth);
            root.setBackground(LiquidGlassKit.createSheetSurface(ctx, 28f));

            Runnable dismissSheet = () ->
                MotionKit.animateSheetDismiss(dialog, root, LiquidGlassKit.DEFAULT_SHEET_BLUR_RADIUS);

            View handle = new View(ctx);
            LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(
                LiquidGlassKit.dpInt(ctx, 38), LiquidGlassKit.dpInt(ctx, 4));
            hLp.gravity = Gravity.CENTER_HORIZONTAL;
            hLp.bottomMargin = LiquidGlassKit.dpInt(ctx, 10);
            handle.setLayoutParams(hLp);
            GradientDrawable hBg = new GradientDrawable();
            hBg.setCornerRadius(LiquidGlassKit.dp(ctx, 10));
            hBg.setColor(LiquidGlassKit.handleColor(ctx));
            handle.setBackground(hBg);
            root.addView(handle);

            LinearLayout header = new LinearLayout(ctx);
            header.setOrientation(LinearLayout.HORIZONTAL);
            header.setGravity(Gravity.CENTER_VERTICAL);
            header.setPadding(LiquidGlassKit.dpInt(ctx, 2), 0, 0, LiquidGlassKit.dpInt(ctx, 10));

            TextView titleTv = new TextView(ctx);
            titleTv.setText(en ? "Custom Message Reaction" : "React tin nhắn tuỳ chỉnh");
            titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17.5f);
            titleTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            titleTv.setTextColor(LiquidGlassKit.textPrimary(ctx));
            titleTv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            header.addView(titleTv);

            TextView closeBtn = new TextView(ctx);
            closeBtn.setText("✕");
            closeBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            closeBtn.setTypeface(Typeface.DEFAULT_BOLD);
            closeBtn.setTextColor(LiquidGlassKit.textSecondary(ctx));
            closeBtn.setGravity(Gravity.CENTER);
            int cSz = LiquidGlassKit.dpInt(ctx, 30);
            closeBtn.setLayoutParams(new LinearLayout.LayoutParams(cSz, cSz));
            closeBtn.setBackground(LiquidGlassKit.createPillSurface(ctx, false));
            MotionKit.attachLiquidPress(closeBtn, 0.88f, true);
            closeBtn.setOnClickListener(v -> dismissSheet.run());
            header.addView(closeBtn);
            MotionKit.attachSwipeToDismiss(header, root, dismissSheet);
            root.addView(header);

            ScrollView scroll = new ScrollView(ctx);
            scroll.setVerticalScrollBarEnabled(false);
            scroll.addView(buildRichReactionPanel(ctx, msgObj, false, dismissSheet));
            root.addView(scroll);

            dialog.setCanceledOnTouchOutside(true);
            dialog.setContentView(root);
            LiquidGlassKit.showFloatingGlassSheetSafely(dialog, root);
        }
        catch (Throwable t)
        {
            Logger.e("showCustomReactionSheet failed", t);
        }
    }
}
