package io.github.electroheavenvn.zaloxposed.hooks.ui;

import android.annotation.SuppressLint;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import io.github.electroheavenvn.zaloxposed.hooks.BaseHook;
import io.github.electroheavenvn.zaloxposed.utilities.Config;
import io.github.electroheavenvn.zaloxposed.utilities.HookHealthRegistry;
import io.github.electroheavenvn.zaloxposed.utilities.LiquidGlassKit;
import io.github.electroheavenvn.zaloxposed.utilities.Logger;
import io.github.electroheavenvn.zaloxposed.utilities.MotionKit;
import io.github.electroheavenvn.zaloxposed.utilities.SecretMessageHelper;
import io.github.electroheavenvn.zaloxposed.utilities.Utils;
import io.github.electroheavenvn.zaloxposed.utilities.ZaloResolver;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

public class ClientMessageEditorHook extends BaseHook
{
    private static final long TRIPLE_TAP_WINDOW_MS = 550L;
    private static final long MAX_SINGLE_TAP_DURATION_MS = 350L;

    private static class TapTracker
    {
        long lastTapTime = 0;
        long downTime = 0;
        int count = 0;
        float downX = 0f;
        float downY = 0f;
        int activePointerId = MotionEvent.INVALID_POINTER_ID;
    }

    private final Map<View, TapTracker> trackers = new WeakHashMap<>();

    private Method getMessageMethod = null;
    private Method setMessageMethod = null;
    private Method bindLayoutMethod = null;   // ChatRow.i2(Lry3;Ldx3;I)
    private Method bindContentMethod = null;  // ChatRow.f2(Lry3;Ldx3;Z)
    private Method bubbleMaxWidthMethod = null;
    private Field msgFieldFallback = null;
    private Field rowMsgField = null;         // ChatRow.i
    private Field rowExtraField = null;       // ChatRow.j (dx3)
    private Field msgTextField = null;
    private Field msgQuoteField = null;
    private Field quoteMsgField = null;
    private Method q2Method = null;
    private Method textPaintMethod = null;
    private Field msgTextPaintField = null;
    private Method i2Method = null;           // ChatRowHasCaption.I2()

    private static boolean isKnownMessageType(Class<?> type, Class<?> resolvedMsgClass)
    {
        if (type == null || type.isPrimitive()) return false;
        if (resolvedMsgClass != null && type.equals(resolvedMsgClass)) return true;
        return ZaloResolver.isMessageClass(type);
    }

    /**
     * Resolves Zalo's message model class directly from ChatRow's public {@code getMessage()}
     * or known R8 candidates without triggering a slow DexKit scan on Tier 0.
     */
    public static Class<?> resolveMessageClassFromChatRow(Class<?> chatRowClass)
    {
        if (chatRowClass == null) return null;
        try
        {
            Method gm = chatRowClass.getMethod("getMessage");
            Class<?> ret = gm.getReturnType();
            if (ret != null && !ret.isPrimitive()
                && !ret.getName().startsWith("android.")
                && !ret.getName().startsWith("java."))
            {
                ZaloResolver.registerMessageClass(ret);
                return ret;
            }
        }
        catch (NoSuchMethodException ignored) {}
        catch (Throwable ignored) {}
        return null;
    }

    /**
     * Finds the 0-arg TextPaint getter on the message model ({@code a2()} in Zalo 26.11.02,
     * {@code Y1()} in Zalo 26.10.02, or any 0-arg method returning {@link android.text.TextPaint}).
     */
    public static Method resolveTextPaintMethod(Class<?> msgClass)
    {
        if (msgClass == null) return null;
        for (String name : new String[]{"a2", "Y1"})
        {
            try
            {
                Method m = msgClass.getMethod(name);
                if (android.graphics.Paint.class.isAssignableFrom(m.getReturnType()))
                {
                    m.setAccessible(true);
                    return m;
                }
            }
            catch (NoSuchMethodException ignored) {}
            catch (Throwable ignored) {}
        }
        for (Method m : msgClass.getMethods())
        {
            if (m.getParameterCount() == 0 && !Modifier.isStatic(m.getModifiers())
                && android.text.TextPaint.class.isAssignableFrom(m.getReturnType()))
            {
                m.setAccessible(true);
                return m;
            }
        }
        return null;
    }

    /**
     * Resolves the per-message TextPaint field (e.g. {@code ry3.S3}) so custom text color
     * applies only to the edited bubble without mutating the shared static default TextPaint.
     */
    public static Field resolveTextPaintField(Class<?> msgClass)
    {
        if (msgClass == null) return null;
        try
        {
            Field s3 = msgClass.getDeclaredField("S3");
            if (!Modifier.isStatic(s3.getModifiers())
                && android.text.TextPaint.class.isAssignableFrom(s3.getType()))
            {
                s3.setAccessible(true);
                return s3;
            }
        }
        catch (NoSuchFieldException ignored) {}
        for (Field f : msgClass.getDeclaredFields())
        {
            if (!Modifier.isStatic(f.getModifiers())
                && android.text.TextPaint.class.isAssignableFrom(f.getType()))
            {
                f.setAccessible(true);
                return f;
            }
        }
        return null;
    }

    /**
     * Resolves the quoted-reply object field on the message model ({@code W1: Lxkl;} in 26.11.02,
     * {@code c01.k} in 26.10.02, or any field whose type name contains "Quote").
     */
    public static Field resolveQuoteField(Class<?> msgClass)
    {
        if (msgClass == null) return null;
        for (Field f : msgClass.getDeclaredFields())
        {
            if (Modifier.isStatic(f.getModifiers())) continue;
            String tn = f.getType().getName();
            if ("xkl".equals(tn) || "c01.k".equals(tn) || tn.contains("Quote"))
            {
                f.setAccessible(true);
                return f;
            }
        }
        try
        {
            Field w1 = msgClass.getDeclaredField("W1");
            if (!Modifier.isStatic(w1.getModifiers()) && !w1.getType().isPrimitive()
                && !w1.getType().getName().startsWith("java.")
                && !w1.getType().getName().startsWith("android."))
            {
                w1.setAccessible(true);
                return w1;
            }
        }
        catch (NoSuchFieldException ignored) {}
        return null;
    }

    /**
     * Resolves the quote text field inside the quote object ({@code xkl.f} in 26.11.02,
     * {@code c01.k.f} in 26.10.02, with fallback to first non-empty String field).
     */
    public static Field resolveQuoteTextField(Object quoteObj)
    {
        if (quoteObj == null) return null;
        Class<?> qc = quoteObj.getClass();
        try
        {
            Field f = qc.getDeclaredField("f");
            if (!Modifier.isStatic(f.getModifiers()) && f.getType().equals(String.class))
            {
                f.setAccessible(true);
                return f;
            }
        }
        catch (NoSuchFieldException ignored) {}
        for (Field f : qc.getDeclaredFields())
        {
            if (!Modifier.isStatic(f.getModifiers()) && f.getType().equals(String.class))
            {
                try
                {
                    f.setAccessible(true);
                    Object val = f.get(quoteObj);
                    if (val instanceof String s && !s.isEmpty())
                    {
                        return f;
                    }
                }
                catch (Throwable ignored) {}
            }
        }
        return null;
    }

    /**
     * Clears cached StaticLayout / Spannable / qj4 rendering objects on the message model so
     * the next re-bind rebuilds the layout directly from {@code msg.f}.
     */
    public static int invalidateMessageTextCaches(Object msg)
    {
        if (msg == null) return 0;
        Class<?> cls = msg.getClass();
        int cleared = 0;

        // 1. Official 26.11.02 cache reset method: ry3.V5() -> sets P3=true, S3/T3/U3/j4/k4/D3=null
        try
        {
            Method v5 = cls.getMethod("V5");
            if (v5.getParameterCount() == 0 && !Modifier.isStatic(v5.getModifiers())
                && v5.getReturnType() == void.class)
            {
                v5.setAccessible(true);
                v5.invoke(msg);
                cleared++;
            }
        }
        catch (Throwable ignored) {}

        // 2. Defensively clear qj4 / StaticLayout / CharSequence(Spannable) layout cache fields
        for (Field f : cls.getDeclaredFields())
        {
            if (Modifier.isStatic(f.getModifiers()) || Modifier.isFinal(f.getModifiers())) continue;
            Class<?> ft = f.getType();
            String tn = ft.getName();
            if ("qj4".equals(tn)
                || android.text.Layout.class.isAssignableFrom(ft)
                || android.text.Spanned.class.isAssignableFrom(ft)
                || isLayoutWrapperType(ft))
            {
                try
                {
                    f.setAccessible(true);
                    if (f.get(msg) != null)
                    {
                        f.set(msg, null);
                        cleared++;
                    }
                }
                catch (Throwable ignored) {}
            }
        }

        // 3. Ensure dirty rebuild flag P3 is true if present
        try
        {
            Field p3 = cls.getDeclaredField("P3");
            if (!Modifier.isStatic(p3.getModifiers()) && p3.getType() == boolean.class)
            {
                p3.setAccessible(true);
                p3.setBoolean(msg, true);
            }
        }
        catch (Throwable ignored) {}

        return cleared;
    }

    private static boolean isLayoutWrapperType(Class<?> ft)
    {
        if (ft == null || ft.isPrimitive() || ft.getName().startsWith("java.") || ft.getName().startsWith("android."))
            return false;
        try
        {
            for (Field sub : ft.getDeclaredFields())
            {
                if (!Modifier.isStatic(sub.getModifiers())
                    && android.text.Layout.class.isAssignableFrom(sub.getType()))
                {
                    return true;
                }
            }
        }
        catch (Throwable ignored) {}
        return false;
    }

    private Class<?> resolveMessageClass(Class<?> chatRowClass)
    {
        Class<?> fromGetter = resolveMessageClassFromChatRow(chatRowClass);
        if (fromGetter != null) return fromGetter;

        Class<?> direct = ZaloResolver.loadFirstClass(classLoader, ZaloResolver.MESSAGE_MODEL_CANDIDATES);
        if (direct != null)
        {
            ZaloResolver.registerMessageClass(direct);
            return direct;
        }
        if (q2Method != null)
        {
            Class<?> param0 = q2Method.getParameterTypes()[0];
            if (!param0.isPrimitive() && !param0.getName().startsWith("android.") && !param0.getName().startsWith("java."))
            {
                ZaloResolver.registerMessageClass(param0);
                return param0;
            }
        }
        Class<?> fromReaction = CustomReactionHook.getResolvedMsgClass();
        if (fromReaction != null)
        {
            ZaloResolver.registerMessageClass(fromReaction);
            return fromReaction;
        }
        Class<?> fromDisk = ZaloResolver.resolveMessageClass(classLoader, null);
        if (fromDisk != null) return fromDisk;
        return ZaloResolver.resolveMessageClass(classLoader, requireBridge());
    }

    @Override
    public void hook() throws Throwable
    {
        try
        {
            Class<?> chatRowClass = Class.forName("com.zing.zalo.ui.chat.chatrow.ChatRow", false, classLoader);

            for (Method m : chatRowClass.getDeclaredMethods())
            {
                if (m.getName().equals("q2") && m.getParameterCount() == 2 && m.getParameterTypes()[1].equals(boolean.class))
                {
                    m.setAccessible(true);
                    q2Method = m;
                    break;
                }
            }

            Class<?> resolvedMsgClass = resolveMessageClass(chatRowClass);

            // Prefer ChatRow.getMessage() directly
            try
            {
                Method gm = chatRowClass.getMethod("getMessage");
                if (isKnownMessageType(gm.getReturnType(), resolvedMsgClass))
                {
                    getMessageMethod = gm;
                }
            }
            catch (NoSuchMethodException ignored) {}

            if (getMessageMethod == null)
            {
                for (Method m : chatRowClass.getMethods())
                {
                    if (m.getParameterCount() == 0 && !Modifier.isStatic(m.getModifiers())
                        && isKnownMessageType(m.getReturnType(), resolvedMsgClass))
                    {
                        getMessageMethod = m;
                        break;
                    }
                }
            }

            if (getMessageMethod == null)
            {
                for (Method m : chatRowClass.getDeclaredMethods())
                {
                    if (m.getParameterCount() == 0 && !Modifier.isStatic(m.getModifiers())
                        && isKnownMessageType(m.getReturnType(), resolvedMsgClass))
                    {
                        getMessageMethod = m;
                        getMessageMethod.setAccessible(true);
                        break;
                    }
                }
            }

            if (resolvedMsgClass != null)
            {
                for (Field f : chatRowClass.getDeclaredFields())
                {
                    if (!Modifier.isStatic(f.getModifiers()) && f.getType().equals(resolvedMsgClass))
                    {
                        f.setAccessible(true);
                        if (rowMsgField == null || "i".equals(f.getName()))
                        {
                            rowMsgField = f;
                        }
                        if (msgFieldFallback == null) msgFieldFallback = f;
                    }
                }

                // Resolve real 26.11.02 re-bind methods: setMessage(Lry3;), f2(Lry3;Ldx3;Z), i2(Lry3;Ldx3;I)
                try
                {
                    setMessageMethod = chatRowClass.getMethod("setMessage", resolvedMsgClass);
                    setMessageMethod.setAccessible(true);
                }
                catch (NoSuchMethodException ignored) {}

                for (Method m : chatRowClass.getDeclaredMethods())
                {
                    Class<?>[] pts = m.getParameterTypes();
                    if (pts.length == 3 && pts[0].equals(resolvedMsgClass))
                    {
                        if ("i2".equals(m.getName()) && pts[2].equals(int.class))
                        {
                            m.setAccessible(true);
                            bindLayoutMethod = m;
                        }
                        else if ("f2".equals(m.getName()) && pts[2].equals(boolean.class))
                        {
                            m.setAccessible(true);
                            bindContentMethod = m;
                        }
                    }
                }

                Class<?> extraType = bindLayoutMethod != null ? bindLayoutMethod.getParameterTypes()[1]
                    : (bindContentMethod != null ? bindContentMethod.getParameterTypes()[1] : null);
                if (extraType != null)
                {
                    for (Field f : chatRowClass.getDeclaredFields())
                    {
                        if (!Modifier.isStatic(f.getModifiers()) && f.getType().equals(extraType))
                        {
                            f.setAccessible(true);
                            if (rowExtraField == null || "j".equals(f.getName()))
                            {
                                rowExtraField = f;
                            }
                        }
                    }
                }

                try
                {
                    bubbleMaxWidthMethod = chatRowClass.getMethod("getBubbleMaxWidth");
                    bubbleMaxWidthMethod.setAccessible(true);
                }
                catch (NoSuchMethodException ignored) {}
            }

            boolean resolvedOk = (getMessageMethod != null || msgFieldFallback != null);
            HookHealthRegistry.report("triple_tap_editor", "Sửa tin nhắn 3 chạm", "Triple-Tap Editor",
                resolvedOk, resolvedMsgClass != null
                    ? (resolvedMsgClass.getName() + (setMessageMethod != null ? " (setMessage)" : ""))
                    : "ChatRow getter missing");
            Logger.i("ClientMessageEditorHook: resolved msgClass="
                + (resolvedMsgClass != null ? resolvedMsgClass.getName() : "null")
                + ", getter=" + (getMessageMethod != null ? getMessageMethod.getName() : "fieldFallback")
                + ", setMessage=" + (setMessageMethod != null)
                + ", i2=" + (bindLayoutMethod != null));

            Method dispatchTouchMethod = chatRowClass.getDeclaredMethod("dispatchTouchEvent", MotionEvent.class);
            Logger.i("ClientMessageEditorHook: Hooking dispatchTouchEvent -> " + dispatchTouchMethod);

            module.hook(dispatchTouchMethod).intercept(chain ->
            {
                if (!Config.getEnableClientMessageEditor() || PrivacyShieldHook.isShieldActive())
                {
                    return chain.proceed();
                }

                Object thisObj = chain.getThisObject();
                if (!(thisObj instanceof View chatRowView))
                {
                    return chain.proceed();
                }

                MotionEvent ev = (MotionEvent) chain.getArg(0);
                if (ev != null)
                {
                    int action = ev.getActionMasked();
                    if (action == MotionEvent.ACTION_DOWN)
                    {
                        TapTracker tracker = getOrCreateTracker(chatRowView);
                        long now = System.currentTimeMillis();
                        if (now - tracker.lastTapTime > TRIPLE_TAP_WINDOW_MS)
                        {
                            tracker.count = 0;
                        }
                        tracker.downTime = now;
                        tracker.downX = ev.getRawX();
                        tracker.downY = ev.getRawY();
                        tracker.activePointerId = ev.getPointerId(0);
                    }
                    else if (action == MotionEvent.ACTION_POINTER_DOWN)
                    {
                        // Multi-touch pinch/gesture resets tap sequence
                        TapTracker tracker = getOrCreateTracker(chatRowView);
                        tracker.activePointerId = MotionEvent.INVALID_POINTER_ID;
                        tracker.count = 0;
                    }
                    else if (action == MotionEvent.ACTION_UP)
                    {
                        TapTracker tracker = getOrCreateTracker(chatRowView);
                        long now = System.currentTimeMillis();
                        if (tracker.activePointerId != MotionEvent.INVALID_POINTER_ID
                            && (now - tracker.downTime) <= MAX_SINGLE_TAP_DURATION_MS)
                        {
                            float slop = ViewConfiguration.get(chatRowView.getContext()).getScaledTouchSlop();
                            float dx = Math.abs(ev.getRawX() - tracker.downX);
                            float dy = Math.abs(ev.getRawY() - tracker.downY);
                            if (dx <= slop * 2.0f && dy <= slop * 2.0f)
                            {
                                if (now - tracker.lastTapTime <= TRIPLE_TAP_WINDOW_MS)
                                {
                                    tracker.count++;
                                }
                                else
                                {
                                    tracker.count = 1;
                                }
                                tracker.lastTapTime = now;

                                if (tracker.count >= 3)
                                {
                                    tracker.count = 0;
                                    tracker.lastTapTime = 0L;
                                    chatRowView.post(() -> handleEditMessage(chatRowView));
                                }
                            }
                            else
                            {
                                tracker.count = 0;
                            }
                        }
                        tracker.activePointerId = MotionEvent.INVALID_POINTER_ID;
                    }
                }

                return chain.proceed();
            });
        }
        catch (Throwable t)
        {
            Logger.e(t);
        }
    }

    private TapTracker getOrCreateTracker(View chatRowView)
    {
        synchronized (trackers)
        {
            TapTracker tracker = trackers.get(chatRowView);
            if (tracker == null)
            {
                tracker = new TapTracker();
                trackers.put(chatRowView, tracker);
            }
            return tracker;
        }
    }

    private Object extractMessage(View chatRowView)
    {
        try
        {
            if (getMessageMethod != null)
            {
                Object msg = getMessageMethod.invoke(chatRowView);
                if (msg != null) return msg;
            }
            if (msgFieldFallback != null)
            {
                return msgFieldFallback.get(chatRowView);
            }
        }
        catch (Throwable t)
        {
            Logger.e("ClientMessageEditorHook: extractMessage failed", t);
        }
        return null;
    }

    private void handleEditMessage(View chatRowView)
    {
        try
        {
            Object msg = extractMessage(chatRowView);
            if (msg == null) return;

            Class<?> msgClass = msg.getClass();

            if (msgTextField == null)
            {
                try
                {
                    msgTextField = msgClass.getDeclaredField("f");
                    msgTextField.setAccessible(true);
                }
                catch (NoSuchFieldException e)
                {
                    for (Field f : msgClass.getDeclaredFields())
                    {
                        if (f.getType().equals(String.class))
                        {
                            msgTextField = f;
                            msgTextField.setAccessible(true);
                            break;
                        }
                    }
                }
            }

            if (msgTextField == null) return;

            String currentText = (String) msgTextField.get(msg);
            if (currentText == null) currentText = "";

            if (msgQuoteField == null)
            {
                msgQuoteField = resolveQuoteField(msgClass);
            }

            Object quoteObj = msgQuoteField != null ? msgQuoteField.get(msg) : null;
            String currentQuoteText = null;

            if (quoteObj != null)
            {
                if (quoteMsgField == null)
                {
                    quoteMsgField = resolveQuoteTextField(quoteObj);
                }
                if (quoteMsgField != null)
                {
                    Object qVal = quoteMsgField.get(quoteObj);
                    if (qVal instanceof String)
                    {
                        currentQuoteText = (String) qVal;
                    }
                }
            }

            showEditDialog(chatRowView, msg, currentText, quoteObj, currentQuoteText);
        }
        catch (Exception e)
        {
            Logger.e(e);
        }
    }

    @SuppressLint("SetTextI18n")
    private void showEditDialog(View chatRowView, Object msg, String currentText, Object quoteObj, String currentQuoteText)
    {
        Context context = chatRowView.getContext();
        boolean en = Utils.IsEnglish();
        DisplayMetrics dm = context.getResources().getDisplayMetrics();
        int sheetWidth = dm.widthPixels - LiquidGlassKit.dpInt(context, 20);

        final Dialog dialog = new Dialog(context);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        final LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        int padH = LiquidGlassKit.dpInt(context, 16);
        root.setPadding(padH, LiquidGlassKit.dpInt(context, 10), padH, LiquidGlassKit.dpInt(context, 16));
        root.setMinimumWidth(sheetWidth);
        root.setBackground(LiquidGlassKit.createSheetSurface(context, 28f));

        final Runnable dismissSheet = () ->
            MotionKit.animateSheetDismiss(dialog, root, LiquidGlassKit.DEFAULT_SHEET_BLUR_RADIUS);

        // 1. Drag Header
        LinearLayout dragHeader = new LinearLayout(context);
        dragHeader.setOrientation(LinearLayout.VERTICAL);

        View handle = new View(context);
        LinearLayout.LayoutParams handleLp = new LinearLayout.LayoutParams(
            LiquidGlassKit.dpInt(context, 38), LiquidGlassKit.dpInt(context, 4));
        handleLp.gravity = Gravity.CENTER_HORIZONTAL;
        handleLp.topMargin = LiquidGlassKit.dpInt(context, 2);
        handleLp.bottomMargin = LiquidGlassKit.dpInt(context, 10);
        handle.setLayoutParams(handleLp);
        GradientDrawable handleBg = new GradientDrawable();
        handleBg.setCornerRadius(LiquidGlassKit.dp(context, 10));
        handleBg.setColor(LiquidGlassKit.handleColor(context));
        handle.setBackground(handleBg);
        dragHeader.addView(handle);

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(LiquidGlassKit.dpInt(context, 2), 0, 0, LiquidGlassKit.dpInt(context, 10));

        TextView titleTv = new TextView(context);
        titleTv.setText(en ? "Message Tools" : "Tuỳ chỉnh tin nhắn");
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f);
        titleTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        titleTv.setTextColor(LiquidGlassKit.textPrimary(context));
        titleTv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        header.addView(titleTv);

        TextView closeBtn = new TextView(context);
        closeBtn.setText("✕");
        closeBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        closeBtn.setTypeface(Typeface.DEFAULT_BOLD);
        closeBtn.setTextColor(LiquidGlassKit.textSecondary(context));
        closeBtn.setGravity(Gravity.CENTER);
        int closeSize = LiquidGlassKit.dpInt(context, 30);
        closeBtn.setLayoutParams(new LinearLayout.LayoutParams(closeSize, closeSize));
        closeBtn.setBackground(LiquidGlassKit.createPillSurface(context, false));
        MotionKit.attachLiquidPress(closeBtn, 0.88f, true);
        closeBtn.setOnClickListener(v -> dismissSheet.run());
        header.addView(closeBtn);

        dragHeader.addView(header);
        MotionKit.attachSwipeToDismiss(dragHeader, root, dismissSheet);
        root.addView(dragHeader);

        // 2. Direct 2-Tab Switcher ("Sửa tin nhắn" | "React tuỳ chỉnh")
        LinearLayout tabBar = new LinearLayout(context);
        tabBar.setOrientation(LinearLayout.HORIZONTAL);
        tabBar.setBackground(LiquidGlassKit.createCardSurface(context, 16f, false));
        int tabPad = LiquidGlassKit.dpInt(context, 4);
        tabBar.setPadding(tabPad, tabPad, tabPad, tabPad);
        LinearLayout.LayoutParams tbLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tbLp.bottomMargin = LiquidGlassKit.dpInt(context, 12);
        tabBar.setLayoutParams(tbLp);

        TextView tabEditBtn = createTabPill(context, en ? "Edit Message" : "Sửa tin nhắn");
        TextView tabReactBtn = createTabPill(context, en ? "Custom React" : "React tuỳ chỉnh");
        LinearLayout.LayoutParams tp1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tp1.rightMargin = LiquidGlassKit.dpInt(context, 4);
        tabEditBtn.setLayoutParams(tp1);
        tabReactBtn.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        tabBar.addView(tabEditBtn);
        tabBar.addView(tabReactBtn);
        root.addView(tabBar);

        // 3. Scrollable Dual-Tab Body
        ScrollView scrollView = new ScrollView(context);
        scrollView.setVerticalScrollBarEnabled(false);
        LinearLayout bodyHost = new LinearLayout(context);
        bodyHost.setOrientation(LinearLayout.VERTICAL);

        // --- TAB 0: Direct Message Editor ---
        final LinearLayout editTab = new LinearLayout(context);
        editTab.setOrientation(LinearLayout.VERTICAL);

        final String decodedSecret = SecretMessageHelper.decode(currentText);
        if (decodedSecret != null && !decodedSecret.isEmpty())
        {
            TextView secretHeader = createFieldLabel(context, en ? "Decoded Hidden Message" : "Nội dung ẩn đã giải mã");
            editTab.addView(secretHeader);

            TextView secretBox = new TextView(context);
            secretBox.setText(decodedSecret);
            secretBox.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
            secretBox.setTextColor(LiquidGlassKit.accent(context));
            secretBox.setPadding(
                LiquidGlassKit.dpInt(context, 14),
                LiquidGlassKit.dpInt(context, 11),
                LiquidGlassKit.dpInt(context, 14),
                LiquidGlassKit.dpInt(context, 11));
            secretBox.setBackground(LiquidGlassKit.createCardSurface(context, 14f, true));
            LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sbLp.bottomMargin = LiquidGlassKit.dpInt(context, 12);
            secretBox.setLayoutParams(sbLp);
            editTab.addView(secretBox);
        }

        TextView labelMsg = createFieldLabel(context, en ? "Content" : "Nội dung");
        editTab.addView(labelMsg);

        final EditText inputMsg = createGlassEditText(context, SecretMessageHelper.stripSecret(currentText));
        editTab.addView(inputMsg);

        // Optional local timestamp editor (never alias msgTextField when message text looks like HH:mm)
        Field foundTimeField = null;
        String foundTimeVal = null;
        try
        {
            for (Field f : msg.getClass().getDeclaredFields())
            {
                if (f.equals(msgTextField)) continue;
                if (f.getType().equals(String.class))
                {
                    f.setAccessible(true);
                    Object v = f.get(msg);
                    if (v instanceof String s && s.matches("^\\d{1,2}:\\d{2}$"))
                    {
                        foundTimeField = f;
                        foundTimeVal = s;
                        break;
                    }
                }
            }
        }
        catch (Throwable ignored) {}
        final Field timeField = foundTimeField;
        final EditText inputTime;
        if (timeField != null && foundTimeVal != null)
        {
            TextView labelTime = createFieldLabel(context, en ? "Display Time" : "Giờ hiển thị");
            labelTime.setPadding(
                LiquidGlassKit.dpInt(context, 2),
                LiquidGlassKit.dpInt(context, 12),
                0,
                LiquidGlassKit.dpInt(context, 6));
            editTab.addView(labelTime);
            inputTime = createGlassEditText(context, foundTimeVal);
            editTab.addView(inputTime);
        }
        else
        {
            inputTime = null;
        }

        // Circular Color Swatches
        TextView labelColor = createFieldLabel(context, en ? "Text Color" : "Màu chữ");
        labelColor.setPadding(
            LiquidGlassKit.dpInt(context, 2),
            LiquidGlassKit.dpInt(context, 14),
            0,
            LiquidGlassKit.dpInt(context, 8));
        editTab.addView(labelColor);

        final int[] chosenColor = {0};
        final int[] colors = {
            0, 0xFFFF3B30, 0xFF007AFF, 0xFF34C759, 0xFFFFCC00, 0xFFAF52DE,
            0xFFFF9500, 0xFFFF2D55, 0xFF00C7BE, 0xFFFFFFFF, 0xFF1C1C1E
        };

        HorizontalScrollView colorScroll = new HorizontalScrollView(context);
        colorScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout colorRow = new LinearLayout(context);
        colorRow.setOrientation(LinearLayout.HORIZONTAL);
        colorRow.setPadding(0, LiquidGlassKit.dpInt(context, 2), 0, LiquidGlassKit.dpInt(context, 4));

        final List<FrameLayout> swatches = new ArrayList<>();
        for (int i = 0; i < colors.length; i++)
        {
            final int c = colors[i];
            final FrameLayout swatch = createColorSwatch(context, c, i == 0);
            swatches.add(swatch);
            swatch.setOnClickListener(v ->
            {
                chosenColor[0] = c;
                inputMsg.setTextColor(c != 0 ? c : LiquidGlassKit.textPrimary(context));
                for (int idx = 0; idx < swatches.size(); idx++)
                {
                    updateSwatchRing(context, swatches.get(idx), colors[idx], swatches.get(idx) == swatch);
                }
            });
            colorRow.addView(swatch);
        }
        colorScroll.addView(colorRow);
        editTab.addView(colorScroll);

        final EditText inputQuote;
        if (quoteObj != null && currentQuoteText != null)
        {
            TextView labelQuote = createFieldLabel(context, en ? "Quoted Reply" : "Trích dẫn");
            labelQuote.setPadding(
                LiquidGlassKit.dpInt(context, 2),
                LiquidGlassKit.dpInt(context, 14),
                0,
                LiquidGlassKit.dpInt(context, 6));
            editTab.addView(labelQuote);

            inputQuote = createGlassEditText(context, currentQuoteText);
            editTab.addView(inputQuote);
        }
        else
        {
            inputQuote = null;
        }
        bodyHost.addView(editTab);

        // --- TAB 1: Rich Custom Reaction Panel (inline, diverse emoji + count + custom text) ---
        final View reactTab = CustomReactionHook.buildRichReactionPanel(context, msg, false, dismissSheet);
        reactTab.setVisibility(View.GONE);
        bodyHost.addView(reactTab);

        scrollView.addView(bodyHost);
        LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        scrollView.setLayoutParams(svLp);
        root.addView(scrollView);

        // 4. Footer (visible on Edit tab)
        final LinearLayout footer = new LinearLayout(context);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setPadding(0, LiquidGlassKit.dpInt(context, 14), 0, 0);

        TextView cancelBtn = createFooterPill(context, en ? "Cancel" : "Huỷ", LiquidGlassKit.textSecondary(context), false);
        cancelBtn.setOnClickListener(v -> dismissSheet.run());
        footer.addView(cancelBtn);

        TextView saveBtn = createFooterPill(context, en ? "Apply" : "Áp dụng", Color.WHITE, true);
        saveBtn.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        saveBtn.setOnClickListener(v ->
        {
            try
            {
                String newText = inputMsg.getText().toString();
                if (msgTextField != null)
                {
                    String finalText = (decodedSecret != null && !decodedSecret.isEmpty())
                        ? SecretMessageHelper.encode(newText, decodedSecret)
                        : newText;
                    msgTextField.set(msg, finalText);
                }

                if (quoteObj != null && inputQuote != null && quoteMsgField != null)
                {
                    quoteMsgField.set(quoteObj, inputQuote.getText().toString());
                }

                if (timeField != null && inputTime != null)
                {
                    String newTime = inputTime.getText().toString().trim();
                    if (!newTime.isEmpty()) timeField.set(msg, newTime);
                }

                // 1. Invalidate cached qj4/StaticLayout/Spannable text caches on msg (ry3.V5 + field clear)
                invalidateMessageTextCaches(msg);

                // 2. Apply custom text color AFTER cache invalidation (using a per-message TextPaint copy
                //    assigned to msg.S3 so we never corrupt the shared static default TextPaint ry3.n4!)
                if (chosenColor[0] != 0)
                {
                    try
                    {
                        if (textPaintMethod == null)
                        {
                            textPaintMethod = resolveTextPaintMethod(msg.getClass());
                        }
                        if (msgTextPaintField == null)
                        {
                            msgTextPaintField = resolveTextPaintField(msg.getClass());
                        }
                        Object basePaint = textPaintMethod != null ? textPaintMethod.invoke(msg) : null;
                        if (basePaint instanceof android.text.TextPaint tp)
                        {
                            if (msgTextPaintField != null)
                            {
                                android.text.TextPaint perMsgPaint = new android.text.TextPaint(tp);
                                perMsgPaint.setColor(chosenColor[0]);
                                msgTextPaintField.set(msg, perMsgPaint);
                            }
                            else
                            {
                                tp.setColor(chosenColor[0]);
                            }
                        }
                        else if (basePaint instanceof android.graphics.Paint p)
                        {
                            p.setColor(chosenColor[0]);
                        }
                    }
                    catch (Throwable ignored) {}
                }

                // 3. Clear cached quote reference & cached caption StaticLayout on ChatRow/ChatRowHasCaption
                //    so re-binding regenerates both main bubble text and quoted reply immediately in-place.
                rebindChatRowInPlace(chatRowView, msg, quoteObj);

                dismissSheet.run();
            }
            catch (Exception e)
            {
                Logger.e(e);
                Toast.makeText(context, (en ? "Update failed: " : "Không thể cập nhật: ") + e.getMessage(), Toast.LENGTH_SHORT).show();
            }
        });
        footer.addView(saveBtn);
        root.addView(footer);

        // Tab switch logic
        final java.util.function.Consumer<Integer> selectTab = (idx) ->
        {
            boolean isEdit = idx == 0;
            editTab.setVisibility(isEdit ? View.VISIBLE : View.GONE);
            footer.setVisibility(isEdit ? View.VISIBLE : View.GONE);
            reactTab.setVisibility(isEdit ? View.GONE : View.VISIBLE);

            tabEditBtn.setBackground(isEdit ? LiquidGlassKit.createAccentPill(context, 12f) : null);
            tabEditBtn.setTextColor(isEdit ? Color.WHITE : LiquidGlassKit.textSecondary(context));

            tabReactBtn.setBackground(!isEdit ? LiquidGlassKit.createAccentPill(context, 12f) : null);
            tabReactBtn.setTextColor(!isEdit ? Color.WHITE : LiquidGlassKit.textSecondary(context));
        };
        tabEditBtn.setOnClickListener(v -> selectTab.accept(0));
        tabReactBtn.setOnClickListener(v -> selectTab.accept(1));
        selectTab.accept(0);

        dialog.setCanceledOnTouchOutside(true);
        dialog.setContentView(root);
        LiquidGlassKit.showFloatingGlassSheetSafely(dialog, root);
    }

    /**
     * Forces a ChatRow (including ChatRowHasCaption / ChatRowText) to rebuild its cached text,
     * StaticLayout, and quoted-reply layout immediately in-place on both Zalo 26.11.02 and 26.10.02.
     */
    private void rebindChatRowInPlace(View chatRowView, Object msg, Object quoteObj)
    {
        if (chatRowView == null || msg == null) return;

        // 1. Clear cached quote reference on ChatRow (e.g. Z2: Lxkl;) so f2 sets a3=true and rebuilds quote UI
        if (quoteObj != null)
        {
            Class<?> quoteType = quoteObj.getClass();
            for (Class<?> c = chatRowView.getClass(); c != null && c != View.class && c != Object.class; c = c.getSuperclass())
            {
                for (Field f : c.getDeclaredFields())
                {
                    if (!Modifier.isStatic(f.getModifiers()) && f.getType().equals(quoteType))
                    {
                        try
                        {
                            f.setAccessible(true);
                            if (f.get(chatRowView) == quoteObj)
                            {
                                f.set(chatRowView, null);
                            }
                        }
                        catch (Throwable ignored) {}
                    }
                }
            }
        }

        // 2. Clear cached StaticLayout / precomputed text layout fields on ChatRowHasCaption / subclasses
        for (Class<?> c = chatRowView.getClass(); c != null && c != View.class && c != Object.class; c = c.getSuperclass())
        {
            for (Field f : c.getDeclaredFields())
            {
                if (Modifier.isStatic(f.getModifiers()) || Modifier.isFinal(f.getModifiers())) continue;
                Class<?> ft = f.getType();
                if (android.text.StaticLayout.class.isAssignableFrom(ft)
                    || "ji4".equals(ft.getName()))
                {
                    try
                    {
                        f.setAccessible(true);
                        f.set(chatRowView, null);
                    }
                    catch (Throwable ignored) {}
                }
            }
        }

        // 3. Re-bind via ChatRow.setMessage(msg) (Zalo 26.11.02):
        //    Temporarily clear ChatRow.i so setMessage's `if (this.i != msg)` check runs p2 -> f2 -> I2 -> requestLayout!
        boolean reboundViaSetMessage = false;
        if (setMessageMethod != null)
        {
            Object prevMsg = null;
            boolean clearedRowMsg = false;
            try
            {
                if (rowMsgField != null)
                {
                    prevMsg = rowMsgField.get(chatRowView);
                    rowMsgField.set(chatRowView, null);
                    clearedRowMsg = true;
                }
                setMessageMethod.invoke(chatRowView, msg);
                reboundViaSetMessage = true;
            }
            catch (Throwable t)
            {
                Logger.e("ClientMessageEditorHook: setMessage rebind failed", t);
                if (clearedRowMsg && rowMsgField != null)
                {
                    try { rowMsgField.set(chatRowView, prevMsg != null ? prevMsg : msg); }
                    catch (Throwable ignored) {}
                }
            }
        }

        // 4. Invoke ChatRowHasCaption.I2() (updates caption string n7 from ry3.f)
        try
        {
            Method captionRefresh = i2Method;
            if (captionRefresh == null || !captionRefresh.getDeclaringClass().isAssignableFrom(chatRowView.getClass()))
            {
                for (Method m : chatRowView.getClass().getMethods())
                {
                    if (m.getName().equals("I2") && m.getParameterCount() == 0 && !Modifier.isStatic(m.getModifiers()))
                    {
                        m.setAccessible(true);
                        captionRefresh = m;
                        i2Method = m;
                        break;
                    }
                }
            }
            if (captionRefresh != null)
            {
                captionRefresh.invoke(chatRowView);
            }
        }
        catch (Throwable ignored) {}

        // 5. Synchronously rebuild StaticLayout via ChatRow.i2(msg, dx3, bubbleMaxWidth) if available
        if (bindLayoutMethod != null && rowExtraField != null)
        {
            try
            {
                Object extra = rowExtraField.get(chatRowView);
                if (extra != null)
                {
                    int maxW = 0;
                    if (bubbleMaxWidthMethod != null)
                    {
                        Object wObj = bubbleMaxWidthMethod.invoke(chatRowView);
                        if (wObj instanceof Integer wi) maxW = wi;
                    }
                    if (maxW <= 0) maxW = Math.max(chatRowView.getWidth(), 600);
                    bindLayoutMethod.invoke(chatRowView, msg, extra, maxW);
                }
            }
            catch (Throwable ignored) {}
        }

        // 6. Legacy 26.10.02 fallback ONLY when setMessage(msg) was not available (in 26.11.02 q2 is download-retry!)
        if (!reboundViaSetMessage && q2Method != null)
        {
            try
            {
                q2Method.invoke(chatRowView, msg, true);
            }
            catch (Throwable ignored) {}
        }

        // 7. Force layout & immediate redraw on both the ChatRow and its RecyclerView/ListView parent
        chatRowView.forceLayout();
        chatRowView.requestLayout();
        chatRowView.invalidate();
        if (chatRowView.getParent() instanceof ViewGroup parent)
        {
            parent.requestLayout();
            parent.invalidate();
        }
    }

    private static TextView createTabPill(Context ctx, String label)
    {
        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tv.setGravity(Gravity.CENTER);
        tv.setClickable(true);
        tv.setPadding(
            LiquidGlassKit.dpInt(ctx, 10),
            LiquidGlassKit.dpInt(ctx, 8),
            LiquidGlassKit.dpInt(ctx, 10),
            LiquidGlassKit.dpInt(ctx, 8));
        MotionKit.attachLiquidPress(tv, 0.94f, true);
        return tv;
    }

    private static TextView createFieldLabel(Context ctx, String text)
    {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tv.setTextColor(LiquidGlassKit.textSecondary(ctx));
        tv.setPadding(LiquidGlassKit.dpInt(ctx, 2), 0, 0, LiquidGlassKit.dpInt(ctx, 6));
        return tv;
    }

    private static EditText createGlassEditText(Context ctx, String initialText)
    {
        EditText et = new EditText(ctx);
        et.setText(initialText);
        et.setTextColor(LiquidGlassKit.textPrimary(ctx));
        et.setHintTextColor(LiquidGlassKit.textTertiary(ctx));
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        et.setPadding(
            LiquidGlassKit.dpInt(ctx, 14),
            LiquidGlassKit.dpInt(ctx, 11),
            LiquidGlassKit.dpInt(ctx, 14),
            LiquidGlassKit.dpInt(ctx, 11));
        et.setBackground(LiquidGlassKit.createInputSurface(ctx, 14f));
        et.setSelection(et.getText().length());
        return et;
    }

    private static FrameLayout createColorSwatch(Context ctx, int color, boolean selected)
    {
        FrameLayout wrap = new FrameLayout(ctx);
        int outer = LiquidGlassKit.dpInt(ctx, 34);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(outer, outer);
        lp.rightMargin = LiquidGlassKit.dpInt(ctx, 8);
        wrap.setLayoutParams(lp);
        wrap.setClickable(true);

        View inner = new View(ctx);
        int innerSize = LiquidGlassKit.dpInt(ctx, 24);
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(innerSize, innerSize, Gravity.CENTER);
        inner.setLayoutParams(ilp);

        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        if (color != 0)
        {
            dot.setColor(color);
            dot.setStroke(LiquidGlassKit.dpInt(ctx, 0.8f), LiquidGlassKit.isDarkMode(ctx) ? 0x33FFFFFF : 0x22000000);
        }
        else
        {
            dot.setColor(LiquidGlassKit.isDarkMode(ctx) ? 0xFF3A3C44 : 0xFFD8DCE4);
            dot.setStroke(LiquidGlassKit.dpInt(ctx, 1f), LiquidGlassKit.textTertiary(ctx));
        }
        inner.setBackground(dot);
        wrap.addView(inner);

        updateSwatchRing(ctx, wrap, color, selected);
        MotionKit.attachLiquidPress(wrap, 0.88f, true);
        return wrap;
    }

    private static void updateSwatchRing(Context ctx, FrameLayout wrap, int color, boolean selected)
    {
        if (selected)
        {
            GradientDrawable ring = new GradientDrawable();
            ring.setShape(GradientDrawable.OVAL);
            ring.setColor(Color.TRANSPARENT);
            ring.setStroke(LiquidGlassKit.dpInt(ctx, 2f), color != 0 ? color : LiquidGlassKit.accent(ctx));
            wrap.setBackground(ring);
        }
        else
        {
            wrap.setBackground(null);
        }
    }

    private static TextView createFooterPill(Context ctx, String text, int textColor, boolean isPrimary)
    {
        TextView btn = new TextView(ctx);
        btn.setText(text);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        btn.setTextColor(textColor);
        btn.setGravity(Gravity.CENTER);
        btn.setClickable(true);
        btn.setBackground(isPrimary
            ? LiquidGlassKit.createAccentPill(ctx, 14f)
            : LiquidGlassKit.createCardSurface(ctx, 14f, false));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            0, LiquidGlassKit.dpInt(ctx, 42), 1f);
        lp.leftMargin = LiquidGlassKit.dpInt(ctx, 4);
        lp.rightMargin = LiquidGlassKit.dpInt(ctx, 4);
        btn.setLayoutParams(lp);

        MotionKit.attachLiquidPress(btn, 0.94f, true);
        return btn;
    }
}
