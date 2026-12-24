package io.github.electroheavenvn.zaloxposed.hooks.ui;

import android.content.Context;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.view.View;

import io.github.electroheavenvn.zaloxposed.hooks.BaseHook;
import io.github.electroheavenvn.zaloxposed.utilities.Config;
import io.github.electroheavenvn.zaloxposed.utilities.HookHealthRegistry;
import io.github.electroheavenvn.zaloxposed.utilities.Logger;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Applies user-configured global Chat Text Color, Font Size Scale (85% - 140%),
 * Font Family (Default / Bold / Italic / Serif / Monospace), and injected custom
 * Typeface from FontInjectHook to all chat bubbles.
 *
 * Compatible with Zalo 26.11.02 (ChatRow.setMessage + ry3.a2() / S3) and older versions
 * (ChatRow.q2 + Y1()).
 */
public class ChatTextStyleHook extends BaseHook
{
    private final Map<Paint, Float> originalSizes = new WeakHashMap<>();
    private final Map<Paint, Integer> originalColors = new WeakHashMap<>();
    private final Map<Paint, Typeface> originalTypefaces = new WeakHashMap<>();

    private volatile Method paintGetterMethod = null;
    private volatile Field paintField = null;
    private volatile boolean paintLookupDone = false;

    @Override
    public void hook() throws Throwable
    {
        try
        {
            Class<?> chatRowClass = Class.forName("com.zing.zalo.ui.chat.chatrow.ChatRow", false, classLoader);
            Method targetMethod = null;

            // 1. Canonical Zalo 26.11.02+ bind entry point: ChatRow.setMessage(Lry3;)
            for (Method m : chatRowClass.getDeclaredMethods())
            {
                if ("setMessage".equals(m.getName()) && m.getParameterCount() == 1
                    && !m.getParameterTypes()[0].isPrimitive())
                {
                    targetMethod = m;
                    break;
                }
            }
            // 2. Backwards compatibility with older Zalo versions: ChatRow.q2(msg, boolean)
            if (targetMethod == null)
            {
                for (Method m : chatRowClass.getDeclaredMethods())
                {
                    if ("q2".equals(m.getName()) && m.getParameterCount() == 2
                        && m.getParameterTypes()[1].equals(boolean.class))
                    {
                        targetMethod = m;
                        break;
                    }
                }
            }

            if (targetMethod == null)
            {
                HookHealthRegistry.report("chat_text_style", "Kiểu chữ khung chat", "Chat Text Style", false, "ChatRow bind method not found");
                return;
            }

            Logger.i("ChatTextStyleHook: Hooking ChatRow -> " + targetMethod);
            module.hook(targetMethod).setPriority(18).intercept(chain ->
            {
                try
                {
                    Object msgObj = chain.getArg(0);
                    Context ctx = (chain.getThisObject() instanceof View v) ? v.getContext() : null;
                    if (msgObj != null)
                    {
                        applyGlobalStyleToMsg(msgObj, ctx);
                    }
                }
                catch (Throwable ignored) {}
                return chain.proceed();
            });

            HookHealthRegistry.report("chat_text_style", "Kiểu chữ khung chat", "Chat Text Style", true, targetMethod.getName());
        }
        catch (Throwable t)
        {
            Logger.e(t);
            HookHealthRegistry.report("chat_text_style", "Kiểu chữ khung chat", "Chat Text Style", false, t.getMessage());
        }
    }

    private Paint resolveMessagePaint(Object msgObj)
    {
        try
        {
            if (!paintLookupDone)
            {
                Class<?> cls = msgObj.getClass();
                Method best = null;
                // Prefer known Zalo 26.11.02 (a2) and legacy (Y1) zero-arg TextPaint getters
                for (String preferred : new String[]{"a2", "Y1"})
                {
                    try
                    {
                        Method m = cls.getMethod(preferred);
                        if (Paint.class.isAssignableFrom(m.getReturnType()))
                        {
                            best = m;
                            break;
                        }
                    }
                    catch (NoSuchMethodException ignored) {}
                }
                // Fallback: any public zero-arg method returning TextPaint / Paint
                if (best == null)
                {
                    for (Method m : cls.getMethods())
                    {
                        if (m.getParameterCount() == 0 && !Modifier.isStatic(m.getModifiers())
                            && TextPaint.class.isAssignableFrom(m.getReturnType()))
                        {
                            best = m;
                            break;
                        }
                    }
                }
                if (best == null)
                {
                    for (Method m : cls.getMethods())
                    {
                        if (m.getParameterCount() == 0 && !Modifier.isStatic(m.getModifiers())
                            && Paint.class.isAssignableFrom(m.getReturnType()))
                        {
                            best = m;
                            break;
                        }
                    }
                }
                paintGetterMethod = best;

                // Field fallback (S3 in Zalo 26.11.02 or any non-static TextPaint field)
                Field fieldHit = null;
                try
                {
                    Field s3 = cls.getDeclaredField("S3");
                    if (Paint.class.isAssignableFrom(s3.getType()))
                    {
                        s3.setAccessible(true);
                        fieldHit = s3;
                    }
                }
                catch (NoSuchFieldException ignored) {}
                if (fieldHit == null)
                {
                    for (Field f : cls.getDeclaredFields())
                    {
                        if (!Modifier.isStatic(f.getModifiers()) && TextPaint.class.isAssignableFrom(f.getType()))
                        {
                            f.setAccessible(true);
                            fieldHit = f;
                            break;
                        }
                    }
                }
                paintField = fieldHit;
                paintLookupDone = true;
            }

            Method getter = paintGetterMethod;
            if (getter != null)
            {
                Object paintObj = getter.invoke(msgObj);
                if (paintObj instanceof Paint p) return p;
            }
            Field f = paintField;
            if (f != null)
            {
                Object paintObj = f.get(msgObj);
                if (paintObj instanceof Paint p) return p;
            }
        }
        catch (Throwable ignored) {}
        return null;
    }

    private void applyGlobalStyleToMsg(Object msgObj, Context ctx)
    {
        int color = Config.getChatTextColor();
        float scale = Config.getChatFontScale();
        int family = Config.getChatFontFamily();
        boolean fontInjectOn = Config.getFontInjectEnabled();

        boolean customColor = (color != 0);
        boolean customScale = Math.abs(scale - 1.0f) > 0.01f;
        boolean customFamily = (family != 0);

        if (!customColor && !customScale && !customFamily && !fontInjectOn) return;

        try
        {
            Paint paint = resolveMessagePaint(msgObj);
            if (paint == null) return;

            synchronized (originalSizes)
            {
                if (!originalSizes.containsKey(paint))
                {
                    originalSizes.put(paint, paint.getTextSize());
                    originalColors.put(paint, paint.getColor());
                    originalTypefaces.put(paint, paint.getTypeface());
                }

                if (customColor)
                {
                    paint.setColor(color);
                }

                if (customScale)
                {
                    Float baseSize = originalSizes.get(paint);
                    if (baseSize != null && baseSize > 0f)
                    {
                        paint.setTextSize(baseSize * scale);
                    }
                }

                if (fontInjectOn)
                {
                    int style = (family == 1) ? Typeface.BOLD
                        : (family == 2 ? Typeface.ITALIC : (paint.getTypeface() != null ? paint.getTypeface().getStyle() : Typeface.NORMAL));
                    Typeface injected = FontInjectHook.resolveActiveTypeface(ctx, style);
                    if (injected != null)
                    {
                        FontInjectHook.applyTypefaceDirect(paint, injected);
                        return;
                    }
                }

                if (customFamily)
                {
                    switch (family)
                    {
                        case 1: paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)); break;
                        case 2: paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.ITALIC)); break;
                        case 3: paint.setTypeface(Typeface.SERIF); break;
                        case 4: paint.setTypeface(Typeface.MONOSPACE); break;
                        default: break;
                    }
                }
            }
        }
        catch (Throwable ignored) {}
    }
}
