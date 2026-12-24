package io.github.electroheavenvn.zaloxposed.hooks.permanent;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.RectF;

import io.github.electroheavenvn.zaloxposed.hooks.BaseHook;
import io.github.electroheavenvn.zaloxposed.utilities.Logger;

import org.json.JSONObject;
import org.luckypray.dexkit.query.FindClass;
import org.luckypray.dexkit.query.FindMethod;
import org.luckypray.dexkit.query.enums.StringMatchType;
import org.luckypray.dexkit.query.matchers.ClassMatcher;
import org.luckypray.dexkit.query.matchers.MethodMatcher;
import org.luckypray.dexkit.result.ClassData;
import org.luckypray.dexkit.result.MethodData;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

public class AntiRecallDeleteChatRowHook extends BaseHook
{
    List<Field> msgFields = new ArrayList<>();
    Field msgTypeField = null;
    Field quoteField = null;
    Field quoteDisplayNameField = null;
    Field quoteAttrField = null;

    private static boolean isModMarker(Object val)
    {
        return "zaloXpose by Cale Nguy3n".equals(val)
            || "ZaloXposed by ElectroHeavenVN".equals(val)
            || "ZaloMorphe by ElectroHeavenVN".equals(val);
    }

    @Override
    public void hook() throws Throwable
    {
        Class<?> msgClass = cachedClass("hook.antiRecallRow.msgCls", b -> b.findClass(FindClass.create()
            .matcher(ClassMatcher.create()
                .addUsingString("gallery_save_video_detail", StringMatchType.Equals)
                .addUsingString("video_download", StringMatchType.Equals)
                .addUsingString("recommened.link", StringMatchType.Equals)
                .addUsingString("senderName", StringMatchType.Equals)
                .addUsingString("platformType", StringMatchType.Equals)
                .addUsingString("recommened.user", StringMatchType.Equals)
                .addUsingString("l.a.header.only", StringMatchType.Equals)
                .addUsingString("l.a.header.full", StringMatchType.Equals)
                .addUsingString("description", StringMatchType.Equals)
                .addUsingString("recommened.vip", StringMatchType.Equals)
                .addUsingString("globalMsgId", StringMatchType.Equals)
                .addUsingString("mentions", StringMatchType.Equals)
                .addUsingString("reference", StringMatchType.Equals)
            )));
        if (msgClass == null)
        {
            Logger.e("Target class not found");
            return;
        }
        Class<?> chatRow = Class.forName("com.zing.zalo.ui.chat.chatrow.ChatRow", false, classLoader);
        for (Field field : chatRow.getDeclaredFields())
        {
            if (field.getType().equals(msgClass))
            {
                field.setAccessible(true);
                msgFields.add(field);
            }
        }
        if (msgFields.isEmpty())
        {
            Logger.e("Target field not found");
            return;
        }
        String cachedTypeField = io.github.electroheavenvn.zaloxposed.utilities.HookDescriptorCache.getString("hook.antiRecallRow.msgTypeField");
        if (cachedTypeField != null && !cachedTypeField.isEmpty())
        {
            try { msgTypeField = msgClass.getDeclaredField(cachedTypeField); }
            catch (NoSuchFieldException ignored) {}
        }
        if (msgTypeField == null)
        {
            org.luckypray.dexkit.DexKitBridge b = requireBridge();
            if (b == null) return;
            List<MethodData> methods = b.findMethod(FindMethod.create()
                .matcher(MethodMatcher.create()
                    .declaredClass(msgClass)
                    .modifiers(Modifier.PUBLIC | Modifier.FINAL)
                    .returnType("boolean")
                    .paramCount(0)
                    .addUsingNumber(36)
                ));
            if (methods.isEmpty() || methods.get(0).getUsingFields().isEmpty())
            {
                Logger.e("Target method not found 1");
                return;
            }
            msgTypeField = methods.get(0).getUsingFields().get(0).getField().getFieldInstance(classLoader);
            io.github.electroheavenvn.zaloxposed.utilities.HookDescriptorCache.putString("hook.antiRecallRow.msgTypeField", msgTypeField.getName());
        }
        msgTypeField.setAccessible(true);
        List<Method> drawMethods = cachedMethods("hook.antiRecallRow.draw", b -> b.findMethod(FindMethod.create()
            .matcher(MethodMatcher.create()
                .declaredClass(chatRow)
                .modifiers(Modifier.PUBLIC)
                .returnType("void")
                .paramCount(5)
                .paramTypes("android.graphics.Canvas", "int", "int", "int", "int")
            )));
        if (drawMethods.isEmpty())
        {
            Logger.e("Target method not found 2");
            return;
        }
        final java.util.regex.Pattern recallMultiPattern = java.util.regex.Pattern.compile("(?s)ChatContent\\{msg='[0-9]+ messages reca.*?', .*");
        final java.util.regex.Pattern deleteMultiPattern = java.util.regex.Pattern.compile("(?s)ChatContent\\{msg='[0-9]+ messages dele.*?', .*");
        final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        fillPaint.setStyle(Paint.Style.FILL);
        final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeWidth(4f);
        strokePaint.setPathEffect(new DashPathEffect(new float[]{20f, 12f}, 0f));
        final RectF drawRect = new RectF();
        Method drawMethod = drawMethods.get(0);
        Logger.i("Hooking: " + drawMethod);
        module.hook(drawMethod).intercept(chain ->
        {
            Object thisObj = chain.getThisObject();
            Object msg = null;
            for (Field f : msgFields)
            {
                msg = f.get(thisObj);
                if (msg != null)
                    break;
            }
            if (msg == null)
                return chain.proceed();
            Object msgTypeVal = msgTypeField.get(msg);
            if (!(msgTypeVal instanceof Integer mt) || mt != 0)
                return chain.proceed();
            String msgStr = msg.toString();
            // toString limited msg content to ~18-20 chars
            boolean isRecall = msgStr.startsWith("ChatContent{msg='Message recalled', ") || recallMultiPattern.matcher(msgStr).matches();
            boolean isDelete = msgStr.startsWith("ChatContent{msg='Message deleted', ") || deleteMultiPattern.matcher(msgStr).matches();
            if (!isRecall && !isDelete)
                return chain.proceed();
            Object quote = null;
            if (quoteField == null)
            {
                for (Field f : msg.getClass().getFields())  // public fields
                {
                    Class<?> type = f.getType();
                    if (type.isPrimitive() || String.class.equals(type))
                        continue;
                    Object value = f.get(msg);
                    if (value == null)
                        continue;
                    String valueStr = value.toString();
                    if (!valueStr.startsWith("replySenderUid="))
                        continue;
                    if (!valueStr.contains("replySenderGlobalUid="))
                        continue;
                    quoteField = f;
                    quote = value;
                    break;
                }
            }
            else
            {
                quote = quoteField.get(msg);
            }
            if (quote == null)
                return chain.proceed();
            if (quoteDisplayNameField == null || quoteAttrField == null)
            {
                int count = 0;
                for (Field f : quote.getClass().getFields())  // public fields
                {
                    Class<?> type = f.getType();
                    if (type.isPrimitive() || !String.class.equals(type))
                        continue;
                    String value = (String) f.get(quote);
                    if (value == null)
                        continue;
                    if (isModMarker(value))
                    {
                        quoteDisplayNameField = f;
                        count++;
                        continue;
                    } 
                    if (value.endsWith(",\"generatedBy\":\"AntiRecallDeleteHook\"}"))
                    {
                        try
                        {
                            JSONObject obj = new JSONObject(value);
                            quoteAttrField = f;
                            count++;
                        }
                        catch (Exception ignored) { }
                    }
                }
                if (count != 2)
                    return chain.proceed();
            }
            else
            {
                if (!isModMarker(quoteDisplayNameField.get(quote)))
                    return chain.proceed();
                Object attr = quoteAttrField.get(quote);
                if (attr == null)
                    return chain.proceed();
                if (!attr.toString().endsWith(",\"generatedBy\":\"AntiRecallDeleteHook\"}"))
                    return chain.proceed();
            }
            Canvas canvas = (Canvas) chain.getArg(0);
            int left = (int) chain.getArg(1);
            int top = (int) chain.getArg(2);
            int right = (int) chain.getArg(3);
            int bottom = (int) chain.getArg(4);
            if (canvas == null || right <= left || bottom <= top)
                return chain.proceed();
            boolean darkTheme = (thisObj instanceof android.view.View v)
                && io.github.electroheavenvn.zaloxposed.utilities.LiquidGlassKit.isDarkMode(v.getContext());
            drawRect.set(left, top, right, bottom);
            fillPaint.setColor(isRecall ? (darkTheme ? 0xB0403800 : 0xDDFFFFDD) : (darkTheme ? 0xB0400000 : 0xDDFFDDDD));
            canvas.drawRoundRect(drawRect, 24f, 24f, fillPaint);
            strokePaint.setColor(isRecall ? 0xFFFBC02D : 0xFFE53935);
            canvas.drawRoundRect(drawRect, 24f, 24f, strokePaint);
            return null;
        });
    }
}