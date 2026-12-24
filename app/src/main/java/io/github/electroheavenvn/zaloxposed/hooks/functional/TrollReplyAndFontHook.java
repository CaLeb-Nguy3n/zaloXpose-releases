package io.github.electroheavenvn.zaloxposed.hooks.functional;

import android.annotation.SuppressLint;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import io.github.electroheavenvn.zaloxposed.hooks.BaseHook;
import io.github.electroheavenvn.zaloxposed.utilities.Config;
import io.github.electroheavenvn.zaloxposed.utilities.FontHelper;
import io.github.electroheavenvn.zaloxposed.utilities.LiquidGlassKit;
import io.github.electroheavenvn.zaloxposed.utilities.Logger;
import io.github.electroheavenvn.zaloxposed.utilities.MotionKit;
import io.github.electroheavenvn.zaloxposed.utilities.OutgoingRtfState;
import io.github.electroheavenvn.zaloxposed.utilities.StickerMakerHelper;
import io.github.electroheavenvn.zaloxposed.utilities.SystemCardRenderer;
import io.github.electroheavenvn.zaloxposed.utilities.SystemCardState;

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
import java.util.List;

public class TrollReplyAndFontHook extends BaseHook
{
    private Class<?> messageBuilderClass = null; // j20.n
    private Class<?> quoteClass = null;          // j20.l2
    private Class<?> rtfAttachClass = null;      // j20.n0
    private Class<?> photoAttachClass = null;    // j20.k0 (type 31, real HD photo card!)
    private Class<?> ecardAttachClass = null;    // j20.x  (type 21, chat.ecard)
    private Class<?> photoHashClass = null;      // bt1.l4
    private Class<?> hdMetaClass = null;         // j20.u1
    private Field builderTypeField = null;       // j20.n.e (int msgType)
    private Field builderHdMetaField = null;     // j20.n.n (j20.u1)
    private Field textMsgField = null;           // j20.n.g
    private Field attachObjField = null;         // j20.n.h (j20.t)
    private Field msgAttachObjField = null;      // j20.q.O1 (j20.t)
    private Field msgTypeResultField = null;     // j20.q.p (int msgType)
    private Method msgPostBuildMethod = null;    // j20.q.L5()
    private Field quoteField = null;             // j20.n.l
    private Field quoteMsgField = null;          // j20.l2.f

    @Override
    public void hook() throws Throwable
    {
        hookMessageBuilder();
        hookQuotePreviewBar();
    }

    private Class<?> loadFirstClass(String... names)
    {
        for (String name : names)
        {
            try { return Class.forName(name, false, classLoader); }
            catch (ClassNotFoundException ignored) {}
        }
        return null;
    }

    private Field resolveMsgAttachField(Class<?> msgCls)
    {
        if (msgAttachObjField != null) return msgAttachObjField;
        if (attachObjField != null)
        {
            Class<?> attachType = attachObjField.getType();
            for (Field f : msgCls.getDeclaredFields())
            {
                if (f.getType().equals(attachType))
                {
                    f.setAccessible(true);
                    msgAttachObjField = f;
                    return f;
                }
            }
        }
        for (String fn : new String[]{"F1", "O1"})
        {
            try
            {
                Field f = msgCls.getDeclaredField(fn);
                if (!f.getType().isPrimitive())
                {
                    f.setAccessible(true);
                    msgAttachObjField = f;
                    return f;
                }
            }
            catch (NoSuchFieldException ignored) {}
        }
        return null;
    }

    private Method resolveMsgPostBuildMethod(Class<?> msgCls)
    {
        if (msgPostBuildMethod != null) return msgPostBuildMethod;
        for (String mn : new String[]{"Q5", "L5"})
        {
            try
            {
                Method m = msgCls.getDeclaredMethod(mn);
                m.setAccessible(true);
                msgPostBuildMethod = m;
                return m;
            }
            catch (NoSuchMethodException ignored) {}
        }
        return null;
    }

    private void clearPhotoRemoteUrls(Object photoAttach)
    {
        if (photoAttach == null) return;
        for (Class<?> s = photoAttach.getClass().getSuperclass(); s != null && s != Object.class; s = s.getSuperclass())
        {
            try
            {
                Field fC = s.getDeclaredField("c");
                Field fD = s.getDeclaredField("d");
                if (fC.getType() == String.class && fD.getType() == String.class)
                {
                    fC.setAccessible(true); fC.set(photoAttach, "");
                    fD.setAccessible(true); fD.set(photoAttach, "");
                    return;
                }
            }
            catch (Throwable ignored) {}
        }
    }

    private void hookMessageBuilder()
    {
        try
        {
            quoteClass = loadFirstClass("xkl", "j20.l2");
            if (quoteClass == null)
            {
                quoteClass = cachedClass("hook.troll.quoteCls", b -> b.findClass(FindClass.create()
                    .matcher(ClassMatcher.create()
                        .addUsingString("replySenderUid=", StringMatchType.Contains)
                        .addUsingString("replySenderGlobalUid=", StringMatchType.Contains)
                        .addUsingString("replyMsg=", StringMatchType.Contains)
                    )));
            }

            if (quoteClass != null)
            {
                try
                {
                    quoteMsgField = quoteClass.getDeclaredField("f");
                    quoteMsgField.setAccessible(true);
                }
                catch (NoSuchFieldException e)
                {
                    for (Field f : quoteClass.getDeclaredFields())
                    {
                        if (f.getType().equals(String.class) && !Modifier.isStatic(f.getModifiers()))
                        {
                            quoteMsgField = f;
                            quoteMsgField.setAccessible(true);
                            break;
                        }
                    }
                }
            }

            Method buildMethod = null;
            Class<?> msgCls = io.github.electroheavenvn.zaloxposed.utilities.ZaloResolver.getCachedMessageClass();
            if (msgCls == null) msgCls = loadFirstClass("ry3", "j20.q");
            messageBuilderClass = loadFirstClass("ny3", "j20.n");
            if (messageBuilderClass != null)
            {
                try
                {
                    Method m = messageBuilderClass.getDeclaredMethod("a");
                    if (msgCls == null || m.getReturnType().equals(msgCls))
                    {
                        buildMethod = m;
                    }
                }
                catch (Throwable ignored) {}
            }
            if (buildMethod == null && msgCls != null)
            {
                final String msgClsName = msgCls.getName();
                List<Method> found = cachedMethods("hook.troll.buildMsg", b -> b.findMethod(FindMethod.create()
                    .matcher(MethodMatcher.create()
                        .name("a")
                        .modifiers(Modifier.PUBLIC | Modifier.FINAL)
                        .paramCount(0)
                        .returnType(msgClsName)
                    )));
                if (!found.isEmpty())
                {
                    buildMethod = found.get(0);
                    messageBuilderClass = buildMethod.getDeclaringClass();
                }
            }

            if (messageBuilderClass == null || buildMethod == null)
            {
                Logger.e("TrollReplyAndFontHook: Target messageBuilderClass or buildMethod not found");
                return;
            }

            try
            {
                builderTypeField = messageBuilderClass.getDeclaredField("e");
                builderTypeField.setAccessible(true);
            }
            catch (NoSuchFieldException ignored) {}

            try
            {
                builderHdMetaField = messageBuilderClass.getDeclaredField("n");
                builderHdMetaField.setAccessible(true);
            }
            catch (NoSuchFieldException ignored) {}

            try
            {
                textMsgField = messageBuilderClass.getDeclaredField("g");
                textMsgField.setAccessible(true);
            }
            catch (NoSuchFieldException ignored) {}

            try
            {
                attachObjField = messageBuilderClass.getDeclaredField("h");
                attachObjField.setAccessible(true);
            }
            catch (NoSuchFieldException ignored) {}

            rtfAttachClass = loadFirstClass("lf4", "j20.n0");
            photoAttachClass = loadFirstClass("cf4", "j20.k0");
            ecardAttachClass = loadFirstClass("he4", "j20.x");
            photoHashClass = loadFirstClass("bt1.l4");
            hdMetaClass = loadFirstClass("qeg", "j20.u1");

            try
            {
                quoteField = messageBuilderClass.getDeclaredField("l");
                quoteField.setAccessible(true);
            }
            catch (NoSuchFieldException ignored) {}

            if (quoteField == null && quoteClass != null)
            {
                for (Field f : messageBuilderClass.getDeclaredFields())
                {
                    if (f.getType().equals(quoteClass))
                    {
                        quoteField = f;
                        quoteField.setAccessible(true);
                        break;
                    }
                }
            }

            Logger.i("TrollReplyAndFontHook: Hooking message builder -> " + buildMethod);
            module.hook(buildMethod).setPriority(10).intercept(chain ->
            {
                Object builder = chain.getThisObject();
                final boolean[] proceeded = {false};
                if (builder != null && textMsgField != null)
                {
                    try
                    {
                        Object textObj = textMsgField.get(builder);
                        if (textObj instanceof String originalText)
                        {
                            // -1. Check armed Photo / Animated Video Sticker from Sticker Studio
                            StickerMakerHelper.ArmedSticker armedSticker = StickerMakerHelper.consumeArmed();
                            if (armedSticker != null && photoAttachClass != null && builderTypeField != null && attachObjField != null)
                            {
                                Object builtSticker = tryBuildLocalMediaMessage(
                                    builder, armedSticker.file, armedSticker.width, armedSticker.height, chain, proceeded);
                                if (proceeded[0])
                                    return builtSticker;
                            }

                            // 0. Check armed System / Event Banner Card OR quick slash command (/owner, /admin, /sys, /card, /ecard)
                            SystemCardState.CardSpec pendingCard = SystemCardState.parseSlashCommand(originalText);
                            if (pendingCard == null)
                            {
                                pendingCard = SystemCardState.consumeArmed();
                            }
                            if (pendingCard != null && builderTypeField != null && attachObjField != null)
                            {
                                Object builtCardMsg = tryBuildSystemCardMessage(builder, pendingCard, chain, proceeded);
                                if (proceeded[0])
                                {
                                    return builtCardMsg;
                                }
                            }

                            String text = originalText.trim();
                            String lower = text.toLowerCase(java.util.Locale.ROOT);

                            if (Config.getEnableTrollReply() && (lower.startsWith("/troll ") || lower.startsWith("/t ") || lower.startsWith("/q ") || lower.startsWith("/fake ")))
                            {
                                int firstSpace = text.indexOf(' ');
                                String content = text.substring(firstSpace + 1).trim();

                                String fakeQuote;
                                String realReply;

                                int barIdx = content.indexOf('|');
                                if (barIdx != -1)
                                {
                                    fakeQuote = content.substring(0, barIdx).trim();
                                    realReply = content.substring(barIdx + 1).trim();
                                }
                                else
                                {
                                    fakeQuote = content;
                                    realReply = ":))";
                                }

                                Object quoteObj = (quoteField != null) ? quoteField.get(builder) : null;
                                if (quoteObj != null && quoteMsgField != null)
                                {
                                    quoteMsgField.set(quoteObj, fakeQuote);
                                }

                                textMsgField.set(builder, realReply);
                            }

                            Object currentTextObj = textMsgField.get(builder);
                            if (currentTextObj instanceof String currentText)
                            {
                                // Check quick native RTF prefixes (/r, /or, /y, /gr, /rb, /big)
                                String trimmedCur = currentText.trim();
                                String lowCur = trimmedCur.toLowerCase(java.util.Locale.ROOT);
                                if (lowCur.startsWith("/r ")) { OutgoingRtfState.setColor(OutgoingRtfState.COLOR_RED); currentText = trimmedCur.substring(3).trim(); textMsgField.set(builder, currentText); }
                                else if (lowCur.startsWith("/or ")) { OutgoingRtfState.setColor(OutgoingRtfState.COLOR_ORANGE); currentText = trimmedCur.substring(4).trim(); textMsgField.set(builder, currentText); }
                                else if (lowCur.startsWith("/y ")) { OutgoingRtfState.setColor(OutgoingRtfState.COLOR_YELLOW); currentText = trimmedCur.substring(3).trim(); textMsgField.set(builder, currentText); }
                                else if (lowCur.startsWith("/gr ")) { OutgoingRtfState.setColor(OutgoingRtfState.COLOR_GREEN); currentText = trimmedCur.substring(4).trim(); textMsgField.set(builder, currentText); }
                                else if (lowCur.startsWith("/rb ")) { OutgoingRtfState.setColor(OutgoingRtfState.COLOR_RAINBOW); currentText = trimmedCur.substring(4).trim(); textMsgField.set(builder, currentText); }
                                else if (lowCur.startsWith("/big ")) { OutgoingRtfState.setFontSize(18); currentText = trimmedCur.substring(5).trim(); textMsgField.set(builder, currentText); }

                                // Preserve zero-width secret payloads across FontHelper transforms (strike/underline/flip would corrupt bits)
                                String transformed;
                                if (io.github.electroheavenvn.zaloxposed.utilities.SecretMessageHelper.hasSecret(currentText))
                                {
                                    String hiddenSecret = io.github.electroheavenvn.zaloxposed.utilities.SecretMessageHelper.decode(currentText);
                                    String visibleCover = io.github.electroheavenvn.zaloxposed.utilities.SecretMessageHelper.stripSecret(currentText);
                                    String styledCover = FontHelper.processText(visibleCover, Config.getDefaultFontStyle());
                                    transformed = (hiddenSecret != null)
                                        ? io.github.electroheavenvn.zaloxposed.utilities.SecretMessageHelper.encode(styledCover, hiddenSecret)
                                        : currentText;
                                }
                                else
                                {
                                    transformed = FontHelper.processText(currentText, Config.getDefaultFontStyle());
                                }
                                if (!currentText.equals(transformed))
                                {
                                    textMsgField.set(builder, transformed);
                                    currentText = transformed;
                                }

                                // Inject Native Zalo RTF styles (Real Colors, Rainbow, Sizes, Bold/Italic)
                                // visible to EVERY recipient on iOS, Android, and PC!
                                if (OutgoingRtfState.hasAnyActiveStyle() && rtfAttachClass != null && attachObjField != null)
                                {
                                    Object existingAttach = attachObjField.get(builder);
                                    if (existingAttach == null)
                                    {
                                        JSONObject rtfJson = OutgoingRtfState.buildRtfAttachJson(currentText);
                                        if (rtfJson != null)
                                        {
                                            Object n0Obj = rtfAttachClass.getDeclaredConstructor(JSONObject.class).newInstance(rtfJson);
                                            attachObjField.set(builder, n0Obj);
                                            proceeded[0] = true;
                                            Object msgResult;
                                            try
                                            {
                                                msgResult = chain.proceed();
                                            }
                                            finally
                                            {
                                                OutgoingRtfState.consumeAfterSend();
                                            }
                                            if (msgResult != null)
                                            {
                                                try
                                                {
                                                    Field af = resolveMsgAttachField(msgResult.getClass());
                                                    if (af != null && af.get(msgResult) == null)
                                                    {
                                                        af.set(msgResult, n0Obj);
                                                    }
                                                }
                                                catch (Throwable ignored) {}
                                            }
                                            return msgResult;
                                        }
                                    }
                                }
                            }
                        }
                    }
                    catch (Throwable e)
                    {
                        Logger.e(e);
                        if (proceeded[0])
                            throw e;
                    }
                }

                if (proceeded[0])
                    return null;
                return chain.proceed();
            });
        }
        catch (Throwable t)
        {
            Logger.e(t);
        }
    }

    private Object tryBuildLocalMediaMessage(
        Object builder, java.io.File mediaFile, int width, int height,
        io.github.libxposed.api.XposedInterface.Chain chain, boolean[] proceeded)
    {
        if (mediaFile == null || !mediaFile.isFile() || photoAttachClass == null) return null;
        try
        {
            String filePath = mediaFile.getAbsolutePath();
            Object k0 = photoAttachClass
                .getDeclaredConstructor(int.class, int.class, String.class, String.class, String.class, String.class)
                .newInstance(width, height, "", "", "", "");

            photoAttachClass.getDeclaredMethod("m", String.class).invoke(k0, filePath);
            clearPhotoRemoteUrls(k0);

            if (photoHashClass != null)
            {
                try
                {
                    Object hash = photoHashClass.getDeclaredMethod("i", String.class).invoke(null, filePath);
                    if (hash instanceof String hStr)
                    {
                        Field fY = photoAttachClass.getDeclaredField("y");
                        fY.setAccessible(true);
                        fY.set(k0, hStr);
                    }
                }
                catch (Throwable ignored) {}
            }

            photoAttachClass.getDeclaredMethod("o").invoke(k0);

            if (builderHdMetaField != null && hdMetaClass != null)
            {
                try
                {
                    Object u1 = builderHdMetaField.get(builder);
                    if (u1 == null) u1 = hdMetaClass.getDeclaredConstructor().newInstance();
                    Field fC = hdMetaClass.getDeclaredField("c");
                    fC.setAccessible(true);
                    fC.setInt(u1, 3);
                    builderHdMetaField.set(builder, u1);
                }
                catch (Throwable ignored) {}
            }

            builderTypeField.setInt(builder, 31);
            attachObjField.set(builder, k0);
            textMsgField.set(builder, filePath);

            proceeded[0] = true;
            Object msgResult = chain.proceed();
            if (msgResult != null)
            {
                try
                {
                    if (msgTypeResultField == null)
                    {
                        msgTypeResultField = msgResult.getClass().getDeclaredField("p");
                        msgTypeResultField.setAccessible(true);
                    }
                    msgTypeResultField.setInt(msgResult, 31);

                    Field af = resolveMsgAttachField(msgResult.getClass());
                    if (af != null) af.set(msgResult, k0);

                    Method pb = resolveMsgPostBuildMethod(msgResult.getClass());
                    if (pb != null) pb.invoke(msgResult);
                }
                catch (Throwable ignored) {}
            }
            return msgResult;
        }
        catch (Throwable t)
        {
            Logger.e("tryBuildLocalMediaMessage failed", t);
            return null;
        }
    }

    private Object tryBuildSystemCardMessage(Object builder, SystemCardState.CardSpec card, io.github.libxposed.api.XposedInterface.Chain chain, boolean[] proceeded)
    {
        try
        {
            int targetType;
            Object attachObj;
            String msgBody;

            if (card.mode == SystemCardState.MODE_NATIVE_ECARD && ecardAttachClass != null)
            {
                JSONObject ecardJson = SystemCardState.buildNativeEcardJson(card);
                if (ecardJson == null) return null;
                attachObj = ecardAttachClass.getDeclaredConstructor(JSONObject.class).newInstance(ecardJson);
                targetType = 21; // chat.ecard (j20.q.k3)
                msgBody = card.title;
            }
            else if (photoAttachClass != null)
            {
                Context appCtx = resolveZaloAppContext();
                if (appCtx == null) return null;

                java.io.File cardFile = SystemCardRenderer.renderToCacheFile(appCtx, card);
                if (cardFile == null || !cardFile.exists()) return null;
                String filePath = cardFile.getAbsolutePath();

                Object k0 = photoAttachClass
                    .getDeclaredConstructor(int.class, int.class, String.class, String.class, String.class, String.class)
                    .newInstance(SystemCardRenderer.FULL_WIDTH, SystemCardRenderer.FULL_HEIGHT, "", "", "", "");

                photoAttachClass.getDeclaredMethod("m", String.class).invoke(k0, filePath);
                clearPhotoRemoteUrls(k0);

                if (photoHashClass != null)
                {
                    try
                    {
                        Object hash = photoHashClass.getDeclaredMethod("i", String.class).invoke(null, filePath);
                        if (hash instanceof String hStr)
                        {
                            Field fY = photoAttachClass.getDeclaredField("y");
                            fY.setAccessible(true);
                            fY.set(k0, hStr);
                        }
                    }
                    catch (Throwable ignored) {}
                }

                photoAttachClass.getDeclaredMethod("o").invoke(k0);

                // Set HD photo upload flag (j20.u1.c = 3) matching bt1.c4.M
                if (builderHdMetaField != null && hdMetaClass != null)
                {
                    try
                    {
                        Object u1 = builderHdMetaField.get(builder);
                        if (u1 == null) u1 = hdMetaClass.getDeclaredConstructor().newInstance();
                        Field fC = hdMetaClass.getDeclaredField("c");
                        fC.setAccessible(true);
                        fC.setInt(u1, 3);
                        builderHdMetaField.set(builder, u1);
                    }
                    catch (Throwable ignored) {}
                }

                attachObj = k0;
                targetType = 31; // 0x1f = ZALO REAL HD PHOTO!
                msgBody = filePath;
            }
            else
            {
                return null;
            }

            builderTypeField.setInt(builder, targetType);
            attachObjField.set(builder, attachObj);
            textMsgField.set(builder, msgBody);

            proceeded[0] = true;
            Object msgResult = chain.proceed();
            if (msgResult != null)
            {
                try
                {
                    if (msgTypeResultField == null)
                    {
                        msgTypeResultField = msgResult.getClass().getDeclaredField("p");
                        msgTypeResultField.setAccessible(true);
                    }
                    msgTypeResultField.setInt(msgResult, targetType);

                    Field af = resolveMsgAttachField(msgResult.getClass());
                    if (af != null) af.set(msgResult, attachObj);

                    Method pb = resolveMsgPostBuildMethod(msgResult.getClass());
                    if (pb != null) pb.invoke(msgResult);
                }
                catch (Throwable t)
                {
                    Logger.e("SystemCard post-build patch failed", t);
                }
            }
            Logger.i("Sent SystemCard (type=" + targetType + ")");
            return msgResult;
        }
        catch (Throwable t)
        {
            Logger.e("tryBuildSystemCardMessage failed", t);
            return null;
        }
    }

    private Context resolveZaloAppContext()
    {
        try
        {
            Class<?> appCls = Class.forName("com.zing.zalo.MainApplication", false, classLoader);
            Object ctx = appCls.getMethod("getAppContext").invoke(null);
            if (ctx instanceof Context c) return c;
        }
        catch (Throwable ignored) {}
        try
        {
            Class<?> atCls = Class.forName("android.app.ActivityThread");
            Object app = atCls.getMethod("currentApplication").invoke(null);
            if (app instanceof Context c) return c;
        }
        catch (Throwable ignored) {}
        return null;
    }

    private void hookQuotePreviewBar()
    {
        try
        {
            Class<?> containerClass = Class.forName("com.zing.zalo.ui.chat.widget.attachment.ChatAttachmentContainer", false, classLoader);
            Class<?> itemClass = loadFirstClass("emf", "ai1.i");

            Method createReplyViewMethod = null;
            for (Method m : containerClass.getDeclaredMethods())
            {
                if ("f".equals(m.getName()) && m.getParameterCount() == 1
                    && View.class.isAssignableFrom(m.getReturnType()))
                {
                    createReplyViewMethod = m;
                    if (itemClass == null) itemClass = m.getParameterTypes()[0];
                    break;
                }
            }
            if (createReplyViewMethod == null && itemClass != null)
            {
                for (Method m : containerClass.getDeclaredMethods())
                {
                    if (m.getParameterCount() == 1 && m.getParameterTypes()[0].equals(itemClass)
                        && View.class.isAssignableFrom(m.getReturnType()))
                    {
                        createReplyViewMethod = m;
                        break;
                    }
                }
            }

            if (createReplyViewMethod == null || itemClass == null)
            {
                Logger.e("TrollReplyAndFontHook: createReplyViewMethod not found in ChatAttachmentContainer");
                return;
            }

            Field itemQuoteField = null;
            if (quoteClass != null)
            {
                for (Field f : itemClass.getDeclaredFields())
                {
                    if (f.getType().equals(quoteClass))
                    {
                        f.setAccessible(true);
                        itemQuoteField = f;
                        break;
                    }
                }
            }
            if (itemQuoteField == null)
            {
                try
                {
                    itemQuoteField = itemClass.getDeclaredField("d");
                    itemQuoteField.setAccessible(true);
                }
                catch (NoSuchFieldException ignored) {}
            }

            final Field finalItemQuoteField = itemQuoteField;

            Logger.i("TrollReplyAndFontHook: Hooking quote preview view -> " + createReplyViewMethod);
            module.hook(createReplyViewMethod).intercept(chain ->
            {
                Object resultView = chain.proceed();
                if (resultView instanceof View previewView)
                {
                    if (Config.getEnableFluidAnimations())
                    {
                        MotionKit.animateSpringIn(previewView, 14f, 0.97f, 260, 0);
                    }

                    if (Config.getEnableTrollReply())
                    {
                        Object item = chain.getArg(0);
                        if (item != null && finalItemQuoteField != null)
                        {
                            Object quoteObj = finalItemQuoteField.get(item);
                            if (quoteObj != null && quoteMsgField != null)
                            {
                                previewView.setOnLongClickListener(v ->
                                {
                                    showEditQuoteDialog(v.getContext(), quoteObj, previewView);
                                    return true;
                                });

                                previewView.setOnClickListener(v ->
                                    showEditQuoteDialog(v.getContext(), quoteObj, previewView));
                            }
                        }
                    }
                }

                return resultView;
            });
        }
        catch (Throwable t)
        {
            Logger.e(t);
        }
    }

    @SuppressLint("SetTextI18n")
    private void showEditQuoteDialog(Context context, Object quoteObj, View previewView)
    {
        try
        {
            String currentQuote = (String) quoteMsgField.get(quoteObj);
            if (currentQuote == null) currentQuote = "";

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

            LinearLayout dragHeader = new LinearLayout(context);
            dragHeader.setOrientation(LinearLayout.VERTICAL);

            View handle = new View(context);
            LinearLayout.LayoutParams handleLp = new LinearLayout.LayoutParams(
                LiquidGlassKit.dpInt(context, 38), LiquidGlassKit.dpInt(context, 4));
            handleLp.gravity = Gravity.CENTER_HORIZONTAL;
            handleLp.topMargin = LiquidGlassKit.dpInt(context, 2);
            handleLp.bottomMargin = LiquidGlassKit.dpInt(context, 12);
            handle.setLayoutParams(handleLp);
            GradientDrawable handleBg = new GradientDrawable();
            handleBg.setCornerRadius(LiquidGlassKit.dp(context, 10));
            handleBg.setColor(LiquidGlassKit.handleColor(context));
            handle.setBackground(handleBg);
            dragHeader.addView(handle);

            LinearLayout header = new LinearLayout(context);
            header.setOrientation(LinearLayout.HORIZONTAL);
            header.setGravity(Gravity.CENTER_VERTICAL);
            header.setPadding(LiquidGlassKit.dpInt(context, 2), 0, 0, LiquidGlassKit.dpInt(context, 12));

            TextView titleTv = new TextView(context);
            titleTv.setText("Sửa trích dẫn");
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

            final EditText input = new EditText(context);
            input.setText(currentQuote);
            input.setTextColor(LiquidGlassKit.textPrimary(context));
            input.setHintTextColor(LiquidGlassKit.textTertiary(context));
            input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
            input.setPadding(
                LiquidGlassKit.dpInt(context, 14),
                LiquidGlassKit.dpInt(context, 12),
                LiquidGlassKit.dpInt(context, 14),
                LiquidGlassKit.dpInt(context, 12));
            input.setBackground(LiquidGlassKit.createInputSurface(context, 14f));
            input.setSelection(input.getText().length());
            root.addView(input);

            LinearLayout footer = new LinearLayout(context);
            footer.setOrientation(LinearLayout.HORIZONTAL);
            footer.setPadding(0, LiquidGlassKit.dpInt(context, 16), 0, 0);

            TextView cancelBtn = new TextView(context);
            cancelBtn.setText("Huỷ");
            cancelBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            cancelBtn.setTextColor(LiquidGlassKit.textSecondary(context));
            cancelBtn.setGravity(Gravity.CENTER);
            cancelBtn.setClickable(true);
            cancelBtn.setBackground(LiquidGlassKit.createCardSurface(context, 14f, false));
            LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, LiquidGlassKit.dpInt(context, 42), 1f);
            lp1.rightMargin = LiquidGlassKit.dpInt(context, 4);
            cancelBtn.setLayoutParams(lp1);
            MotionKit.attachLiquidPress(cancelBtn, 0.94f, true);
            cancelBtn.setOnClickListener(v -> dismissSheet.run());
            footer.addView(cancelBtn);

            TextView saveBtn = new TextView(context);
            saveBtn.setText("Lưu");
            saveBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            saveBtn.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            saveBtn.setTextColor(Color.WHITE);
            saveBtn.setGravity(Gravity.CENTER);
            saveBtn.setClickable(true);
            saveBtn.setBackground(LiquidGlassKit.createAccentPill(context, 14f));
            LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, LiquidGlassKit.dpInt(context, 42), 1f);
            lp2.leftMargin = LiquidGlassKit.dpInt(context, 4);
            saveBtn.setLayoutParams(lp2);
            MotionKit.attachLiquidPress(saveBtn, 0.94f, true);
            saveBtn.setOnClickListener(v ->
            {
                try
                {
                    String newQuote = input.getText().toString();
                    quoteMsgField.set(quoteObj, newQuote);

                    int replyTextId = context.getResources().getIdentifier("reply_text", "id", context.getPackageName());
                    if (replyTextId != 0)
                    {
                        View tv = previewView.findViewById(replyTextId);
                        if (tv instanceof TextView)
                        {
                            ((TextView) tv).setText(newQuote);
                        }
                    }

                    dismissSheet.run();
                }
                catch (Exception e)
                {
                    Logger.e(e);
                    Toast.makeText(context, "Không thể sửa trích dẫn: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                }
            });
            footer.addView(saveBtn);

            root.addView(footer);

            dialog.setCanceledOnTouchOutside(true);
            dialog.setContentView(root);
            dialog.show();
            LiquidGlassKit.configureFloatingGlassSheet(dialog, root);
        }
        catch (Exception e)
        {
            Logger.e(e);
        }
    }
}
