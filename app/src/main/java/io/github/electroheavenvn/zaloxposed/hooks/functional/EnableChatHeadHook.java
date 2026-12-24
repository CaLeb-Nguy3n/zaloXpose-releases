package io.github.electroheavenvn.zaloxposed.hooks.functional;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.view.Display;
import android.view.WindowManager;

import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.reference.FieldReference;
import io.github.electroheavenvn.zaloxposed.hooks.BaseHook;
import io.github.electroheavenvn.zaloxposed.utilities.Config;
import io.github.electroheavenvn.zaloxposed.utilities.Logger;
import io.github.electroheavenvn.zaloxposed.utilities.Utils;

import org.luckypray.dexkit.query.FindClass;
import org.luckypray.dexkit.query.FindMethod;
import org.luckypray.dexkit.query.enums.StringMatchType;
import org.luckypray.dexkit.query.matchers.ClassMatcher;
import org.luckypray.dexkit.query.matchers.FieldMatcher;
import org.luckypray.dexkit.query.matchers.MethodMatcher;
import org.luckypray.dexkit.result.ClassData;
import org.luckypray.dexkit.result.MethodData;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;

import io.github.libxposed.api.XposedInterface;

// It would be great if we can patch dex...
public class EnableChatHeadHook extends BaseHook
{
    static Field isAndroid10FullOrOlder = null;
    static Field isAndroid11OrNewerFull = null;
    static Field chatHeadUnavailable = null;
    static boolean chatHeadUnavailableOriginalValue = false;
    static Class<?> androidVersionCheckClass = null;
    static Class<?> classContainsChatHeadUnavailableConfig = null;
    static boolean hooked = false;

    @Override
    public void hook() throws Throwable
    {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R)
            return;
        // Chat Head requires restart to take effect; skip 18 DexKit scans, 2 Disassemble passes,
        // and the global ContextWrapper.registerReceiver hook when disabled (default).
        if (!Config.getEnableChatHead() || isDryRun())
            return;
        org.luckypray.dexkit.DexKitBridge b = requireBridge();
        if (b == null)
            return;
        fixMiniChatAndroid13();
        List<MethodData> methods = b.findMethod(FindMethod.create()
            .matcher(MethodMatcher.create()
                .returnType("void")
                .modifiers(Modifier.PUBLIC | Modifier.STATIC)
                .paramCount(0)
                .addUsingString("ENABLE_SOCKET_UPLOAD_FOR_VIDEO", StringMatchType.Equals)
                .addUsingString("MALICIOUS_MIME_TYPE", StringMatchType.Equals)
                .addUsingString("NOTIFICATION_MANAGER_CONFIG", StringMatchType.Equals)
                .addUsingString("ACTION_FOR_SKIP_JUMP_DOMAIN", StringMatchType.Equals)
            ));
        if (methods.isEmpty())
        {
            Logger.e("Target method not found 1");
            return;
        }
        Method targetMethod = methods.get(0).getMethodInstance(classLoader);
        classContainsChatHeadUnavailableConfig = targetMethod.getDeclaringClass();
        methods = bridge.findMethod(FindMethod.create()
            .matcher(MethodMatcher.create()
                .name("<clinit>")
                .addUsingNumber(26)
                .addUsingNumber(29)
                .addUsingNumber(30)
                .addUsingNumber(33)
                .addUsingField(FieldMatcher.create().name("SDK_INT"))
            ));
        if (methods.isEmpty())
        {
            Logger.e("Target method not found 2");
            return;
        }
        for (MethodData m : methods)
        {
            Class<?> tempandroidVersionCheckClass = Objects.requireNonNull(m.getDeclaredClass()).getInstance(classLoader);
            if (!Modifier.isAbstract(tempandroidVersionCheckClass.getModifiers()))
                continue;
            androidVersionCheckClass = tempandroidVersionCheckClass;
            break;
        }
        if (androidVersionCheckClass == null)
        {
            Logger.e("Target class not found 3");
            return;
        }
        // Resolve fields & install sub-hooks eagerly during startup before DexKitBridge/dexlib2 are released
        loadFields();
        if (isAndroid10FullOrOlder != null && isAndroid11OrNewerFull != null && chatHeadUnavailable != null)
        {
            doHook(new SpoofAndroidVersionCheckFields());
        }
        final boolean[] originalCaptured = {false};
        Config.addOnConfigChangedListener((key, oldValue, newValue) ->
        {
            if (!Config.KEY_ENABLE_CHAT_HEAD.equals(key) || !(newValue instanceof Boolean enabled))
                return;
            if (chatHeadUnavailable == null)
                return;
            try
            {
                if (enabled)
                {
                    if (!originalCaptured[0])
                    {
                        chatHeadUnavailableOriginalValue = chatHeadUnavailable.getBoolean(null);
                        originalCaptured[0] = true;
                    }
                    chatHeadUnavailable.set(null, false);
                }
                else if (originalCaptured[0])
                {
                    chatHeadUnavailable.set(null, chatHeadUnavailableOriginalValue);
                }
            }
            catch (Exception ignored) { }
        });
        Logger.i("Hooking [0]: " + targetMethod);
        module.hook(targetMethod).intercept(chain ->
        {
            Object result = chain.proceed();
            if (chatHeadUnavailable == null)
                return result;
            if (!Config.getEnableChatHead())
                return result;
            try
            {
                if (!originalCaptured[0])
                {
                    chatHeadUnavailableOriginalValue = chatHeadUnavailable.getBoolean(null);
                    originalCaptured[0] = true;
                }
                chatHeadUnavailable.set(null, false);
            }
            catch (Exception ignored) { }
            return result;
        });
    }

    private void doHook(SpoofAndroidVersionCheckFields spoofHook) throws NoSuchMethodException, ClassNotFoundException
    {
        if (hooked)
            return;
        List<MethodData> methods;
        methods = bridge.findMethod(FindMethod.create()
            .matcher(MethodMatcher.create()
                .declaredClass("com.zing.zalo.ui.settings.SettingMessageV2View")
                .returnType("void")
                .modifiers(Modifier.PUBLIC | Modifier.FINAL)
                .paramCount(0)
                .addUsingString("QUICK_MESSAGE_FEATURE_ENABLE", StringMatchType.Equals)
            ));
        if (methods.isEmpty())
            Logger.e("Target method not found 1");
        for (MethodData m : methods)
        {
            Method method = m.getMethodInstance(classLoader);
            Logger.i("Hooking [1]: " + method);
            module.hook(method).intercept(spoofHook);
        }
        methods = bridge.findMethod(FindMethod.create()
            .matcher(MethodMatcher.create()
                .declaredClass("com.zing.zalo.ui.maintab.MainTabView")
                .returnType("void")
                .modifiers(Modifier.PUBLIC | Modifier.FINAL)
                .paramCount(0)
                .addUsingString("DEFAULT_REQUEST_CHAT_HEAD_AFTER_INSTALL_AUTO_RESTORE", StringMatchType.Equals)
                .addUsingString("LAST_TIME_SHOW_REMIND_UPDATE_MINI_CHAT_PERMISSION", StringMatchType.Equals)
                .addUsingString("CONFIG_POPUP_BA_PURCHASE_SUCCESS_${UserID}", StringMatchType.Equals)
                .addUsingString("SHOULD_REMIND_UPDATE_MINI_CHAT_PERMISSION", StringMatchType.Equals)
                .addUsingString("LAST_TIME_SHOW_REMIND_UPDATE_MINI_CHAT_PERMISSION", StringMatchType.Equals)
            ));
        if (methods.isEmpty())
            Logger.e("Target method not found 2");
        for (MethodData m : methods)
        {
            Method method = m.getMethodInstance(classLoader);
            Logger.i("Hooking [2]: " + method);
            module.hook(method).intercept(spoofHook);
        }
        methods = bridge.findMethod(FindMethod.create()
            .matcher(MethodMatcher.create()
                .declaredClass("com.zing.zalo.ui.maintab.group.GroupTabView")
                .returnType("void")
                .modifiers(Modifier.PUBLIC | Modifier.FINAL)
                .paramCount(1)
                .paramTypes("int")
                .addUsingString("name", StringMatchType.Equals)
                .addUsingString("id", StringMatchType.Equals)
                .addUsingField(FieldMatcher.create().name("str_optionM_receiveNotification"))
                .addUsingField(FieldMatcher.create().name("str_optionM_muteConversation"))
                .addUsingField(FieldMatcher.create().name("str_hide_message"))
                .addUsingField(FieldMatcher.create().name("context_menu_item_leave_group"))
                .addUsingField(FieldMatcher.create().name("str_leave_community"))
                .addUsingField(FieldMatcher.create().name("str_open_bubble_chat"))
                .addUsingField(FieldMatcher.create().name("str_open_chat_head"))
            ));
        if (methods.isEmpty())
            Logger.e("Target method not found 3");
        for (MethodData m : methods)
        {
            Method method = m.getMethodInstance(classLoader);
            Logger.i("Hooking [3]: " + method);
            module.hook(method).intercept(spoofHook);
        }
        methods = bridge.findMethod(FindMethod.create()
            .matcher(MethodMatcher.create()
                .declaredClass("com.zing.zalo.ui.maintab.group.GroupTabView")
                .returnType("void")
                .modifiers(Modifier.PUBLIC | Modifier.FINAL)
                .paramCount(0)
                .addUsingNumber(27)
                .addUsingNumber(36)
                .addUsingNumber(59)
                .addUsingNumber(6074)
                .addUsingField(FieldMatcher.create().name("Companion"))
            ));
        if (methods.isEmpty())
            Logger.e("Target method not found 4");
        for (MethodData m : methods)
        {
            Method method = m.getMethodInstance(classLoader);
            Logger.i("Hooking [4]: " + method);
            module.hook(method).intercept(spoofHook);
        }
        methods = bridge.findMethod(FindMethod.create()
            .matcher(MethodMatcher.create()
                .declaredClass("com.zing.zalo.ui.maintab.msg.MessagesView")
                .returnType("void")
                .modifiers(Modifier.PUBLIC | Modifier.FINAL)
                .paramCount(0)
                .addUsingNumber(36)
                .addUsingNumber(137)
                .addUsingNumber(5200)
                .addUsingNumber(3000)
                .addUsingString("ConversationLabel", StringMatchType.Equals)
                .addUsingString("checkRetrySyncTabReddot ", StringMatchType.Equals)
                .addUsingField(FieldMatcher.create().name("Companion"))
            ));
        if (methods.isEmpty())
            Logger.e("Target method not found 5");
        for (MethodData m : methods)
        {
            Method method = m.getMethodInstance(classLoader);
            Logger.i("Hooking [5]: " + method);
            module.hook(method).intercept(spoofHook);
        }
        methods = bridge.findMethod(FindMethod.create()
            .matcher(MethodMatcher.create()
                .declaredClass("com.zing.zalo.ui.maintab.msg.TabMsgContextMenuView")
                .returnType("void")
                .modifiers(Modifier.PUBLIC | Modifier.FINAL)
                .paramCount(1)
                .paramTypes("java.util.ArrayList")
                .addUsingField(Utils.GetDescriptor(isAndroid10FullOrOlder))
            ));
        if (methods.isEmpty())
            Logger.e("Target method not found 6");
        for (MethodData m : methods)
        {
            Method method = m.getMethodInstance(classLoader);
            Logger.i("Hooking [6]: " + method);
            module.hook(method).intercept(spoofHook);
        }
        methods = bridge.findMethod(FindMethod.create()
            .matcher(MethodMatcher.create()
                .returnType("boolean")
                .modifiers(Modifier.PUBLIC | Modifier.STATIC)
                .paramCount(1)
                .paramTypes("int")
                .addUsingString("%s", StringMatchType.Equals)
                .addUsingString("ENABLE_POPUP_QUICK_REPLY_%s", StringMatchType.Equals)
                .addUsingString("my", StringMatchType.Equals)
                .addUsingString("DEACTIVATE_ACCOUNT_SETTING_%s", StringMatchType.Equals)
                .addUsingString("ENABLE_BLOCK_HIDE_PRIVACY_SETTING_${UserID}", StringMatchType.Equals)
            ));
        if (methods.isEmpty())
            Logger.e("Target method not found 7");
        for (MethodData m : methods)
        {
            Method method = m.getMethodInstance(classLoader);
            Logger.i("Hooking [7]: " + method);
            module.hook(method).intercept(spoofHook);
        }
        methods = bridge.findMethod(FindMethod.create()
            .matcher(MethodMatcher.create()
                .name("run")
                .returnType("void")
                .modifiers(Modifier.PUBLIC | Modifier.FINAL)
                .paramCount(0) 
                .addUsingString("System Setting not allow to create Bubbles on Screen", StringMatchType.Equals)
                .addUsingString("ChatView: Open Bubble Chat", StringMatchType.Contains)
            ));
        if (methods.isEmpty())
            Logger.e("Target method not found 8");
        for (MethodData m : methods)
        {
            Method method = m.getMethodInstance(classLoader);
            Logger.i("Hooking [8]: " + method);
            module.hook(method).intercept(spoofHook);
        }
        methods = bridge.findMethod(FindMethod.create()
            .matcher(MethodMatcher.create()
                .returnType("boolean")
                .modifiers(Modifier.PUBLIC)
                .paramCount(3)
                .paramTypes("com.zing.zalo.control.ContactProfile", null, null)
                .addUsingString("KILL_CHAT_HEAD_COUNT", StringMatchType.Equals)
                .addUsingString("CHAT_HEAD_SPAM_COUNT", StringMatchType.Equals)
                .addUsingString("KILL_CHAT_HEAD_DISABLE_TIME", StringMatchType.Equals)
                .addUsingString("CHAT_HEAD_EXPIRED_SPAM_TIME", StringMatchType.Equals)
                .addUsingString("KILL_CHAT_HEAD_START_TIME", StringMatchType.Equals)
            ));
        if (methods.isEmpty())
            Logger.e("Target method not found 9");
        for (MethodData m : methods)
        {
            Method method = m.getMethodInstance(classLoader);
            Logger.i("Hooking [9]: " + method);
            module.hook(method).intercept(spoofHook);
        }
        // 13(12 now) already included the same method
        // methods = bridge.findMethod(FindMethod.create()
        //     .matcher(MethodMatcher.create()
        //         .name("run")
        //         .returnType("void")
        //         .modifiers(Modifier.PUBLIC | Modifier.FINAL)
        //         .paramCount(0)
        //         .addUsingString("MAIN_CHAT_HEAD", StringMatchType.Equals)
        //         .addUsingString("MiniChatController", StringMatchType.Equals)
        //         .addUsingField(FieldMatcher.create().name("logo_zalo_chathead"))
        //     ));
        // if (methods.isEmpty())
        //     Logger.e("Target method not found 10");
        // for (MethodData m : methods)
        // {
        //     Method method = m.getMethodInstance(classLoader);
        //     Logger.i("Hooking [10]: " + method);
        //     module.hook(method).intercept(spoofHook);
        // }
        List<ClassData> classes = bridge.findClass(FindClass.create()
            .matcher(ClassMatcher.create()
                .modifiers(Modifier.PUBLIC | Modifier.FINAL)
                .addUsingString("MiniChatController", StringMatchType.Equals)
                .fieldCount(5)
                .addMethod(MethodMatcher.create()
                    .returnType("boolean")
                    .modifiers(Modifier.PUBLIC | Modifier.STATIC)
                    .paramCount(0)
                    .addInvoke(MethodMatcher.create()
                        .name("canDrawOverlays")
                        .declaredClass("android.provider.Settings"))
                    .addInvoke(MethodMatcher.create()
                        .name("getAppContext")
                        .declaredClass("com.zing.zalo.MainApplication"))
                )
            ));
        if (classes.isEmpty())
        {
            Logger.e("Target class not found 10");
        }
        else
        {
            Class<?> clazz = classes.get(0).getInstance(classLoader);
            methods = bridge.findMethod(FindMethod.create()
                .matcher(MethodMatcher.create()
                    .declaredClass(clazz)
                    .addUsingField(Utils.GetDescriptor(isAndroid10FullOrOlder))
                ));
            if (methods.isEmpty())
                Logger.e("Target method not found 10");
            for (MethodData m : methods)
            {
                Method method = m.getMethodInstance(classLoader);
                Logger.i("Hooking [10]: " + method);
                module.hook(method).intercept(spoofHook);
            }
        }
        methods = bridge.findMethod(FindMethod.create()
            .matcher(MethodMatcher.create()
                .returnType("boolean")
                .modifiers(Modifier.PUBLIC | Modifier.STATIC)
                .paramCount(0)
                .addUsingString("SETTING_ENABLE_CHAT_HEAD_SERVER", StringMatchType.Equals)
            ));
        if (methods.isEmpty())
            Logger.e("Target method not found 11");
        for (MethodData m : methods)
        {
            Method method = m.getMethodInstance(classLoader);
            Logger.i("Hooking [11]: " + method);
            module.hook(method).intercept(chain ->
            {
                if (!Config.getEnableChatHead())
                    return chain.proceed();
                return true;
            });
        }
        methods = bridge.findMethod(FindMethod.create()
            .matcher(MethodMatcher.create()
                .name("run")
                .returnType("void")
                .modifiers(Modifier.PUBLIC | Modifier.FINAL)
                .paramCount(0)
                .addUsingField(Utils.GetDescriptor(isAndroid10FullOrOlder))
                .addInvoke(MethodMatcher.create()
                    .name("run")
                    .modifiers(Modifier.PUBLIC | Modifier.FINAL)
                    .returnType("void")
                    .addUsingString("MiniChatController", StringMatchType.Equals)
                    .addUsingString("ChatHeadManager", StringMatchType.Equals))
                .addInvoke("Landroid/os/Handler;->post(Ljava/lang/Runnable;)Z")
            ));
        if (methods.isEmpty())
            Logger.e("Target method not found 12");
        for (MethodData m : methods)
        {
            Method method = m.getMethodInstance(classLoader);
            Logger.i("Hooking [12]: " + method);
            module.hook(method).intercept(spoofHook);
        }
        methods = bridge.findMethod(FindMethod.create()
            .matcher(MethodMatcher.create()
                .name("run")
                .returnType("void")
                .modifiers(Modifier.PUBLIC | Modifier.FINAL)
                .paramCount(0)
                .addInvoke("Landroid/os/Handler;->post(Ljava/lang/Runnable;)Z")
                .addUsingField(Utils.GetDescriptor(isAndroid10FullOrOlder))
                .addUsingField(FieldMatcher.create().declaredClass("com.zing.zalo.ui.WebViewMPActivity").name("Companion"))
            ));
        if (methods.isEmpty())
            Logger.e("Target method not found 13");
        for (MethodData m : methods)
        {
            Method method = m.getMethodInstance(classLoader);
            Logger.i("Hooking [13]: " + method);
            module.hook(method).intercept(spoofHook);
        }
        methods = bridge.findMethod(FindMethod.create()
        .matcher(MethodMatcher.create()
            .name("run")
            .returnType("void")
            .modifiers(Modifier.PUBLIC | Modifier.FINAL)
            .paramCount(0) 
            .addInvoke("Landroid/widget/Toast;->show()V")
            .addInvoke("Landroid/view/LayoutInflater;->from(Landroid/content/Context;)Landroid/view/LayoutInflater;")
            .addUsingField(Utils.GetDescriptor(isAndroid10FullOrOlder))
            .addUsingField(FieldMatcher.create().declaredClass("com.zing.zalo.comm.chathead.bubblechat.ui.ZaloBubbleActivity").name("Companion"))
        ));
        if (methods.isEmpty())
            Logger.e("Target method not found 14");
        for (MethodData m : methods)
        {
            Method method = m.getMethodInstance(classLoader);
            Logger.i("Hooking [14]: " + method);
            module.hook(method).intercept(spoofHook);
        }
        Method method = Class.forName("com.zing.zalo.ui.maintab.group.GroupTabView", false, classLoader).getDeclaredMethod("onActivityResult", int.class, int.class, Intent.class);
        Logger.i("Hooking [-1]: " + method);
        module.hook(method).intercept(spoofHook);
        method = Class.forName("com.zing.zalo.ui.maintab.msg.MessagesView", false, classLoader).getDeclaredMethod("onActivityResult", int.class, int.class, Intent.class);
        Logger.i("Hooking [-2]: " + method);
        module.hook(method).intercept(spoofHook);
        hooked = true;
    }

    private void fixMiniChatAndroid13() throws ClassNotFoundException, NoSuchMethodException
    {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU)
            return;
        Method method = Class.forName("android.content.ContextWrapper", false, classLoader).getDeclaredMethod("registerReceiver", BroadcastReceiver.class, IntentFilter.class);
        module.hook(method).intercept(chain ->
        {
            if (!Config.getEnableChatHead())
                return chain.proceed();
            Object thisObj = chain.getThisObject();
            if (thisObj != null && "com.zing.zalo.comm.chathead.minichat.ui.service.MiniChatService".equals(thisObj.getClass().getName()))
            {
                Method registerReceiver3Args = Context.class.getDeclaredMethod("registerReceiver", BroadcastReceiver.class, IntentFilter.class, int.class);
                registerReceiver3Args.setAccessible(true);
                registerReceiver3Args.invoke(thisObj, (BroadcastReceiver) chain.getArg(0), (IntentFilter) chain.getArg(1), Context.RECEIVER_NOT_EXPORTED);
                return null;
            }
            return chain.proceed();
        });
        try
        {
            method = Class.forName("androidx.window.extensions.layout.WindowLayoutComponentImpl", false, classLoader).getDeclaredMethod("addWindowLayoutInfoListener", Context.class, Class.forName("androidx.window.extensions.core.util.function.Consumer", false, classLoader));
            module.hook(method).intercept(new FixWindowLayoutComponentImpl());
        }
        catch (Throwable ignored) {}
    }

    private static synchronized void loadFields() throws IOException, NoSuchFieldException
    {
        if (androidVersionCheckClass == null || classContainsChatHeadUnavailableConfig == null)
            return;
        if (isAndroid10FullOrOlder != null && isAndroid11OrNewerFull != null && chatHeadUnavailable != null)
            return;
        ArrayList<Instruction> instructions = Utils.Disassemble(androidVersionCheckClass, "<clinit>");
        for (Instruction instruction : instructions)
        {
            if (instruction.getOpcode() == Opcode.SPUT_BOOLEAN && instruction instanceof OneRegisterInstruction oneRegisterInstruction)
            {
                FieldReference field = (FieldReference)((ReferenceInstruction)instruction).getReference();
                String fieldName = field.getName();
                if (isAndroid10FullOrOlder == null)
                    isAndroid10FullOrOlder = androidVersionCheckClass.getDeclaredField(fieldName);
                else if (isAndroid11OrNewerFull == null)
                {
                    isAndroid11OrNewerFull = androidVersionCheckClass.getDeclaredField(fieldName);
                    break;
                }
            }
        }
        if (isAndroid10FullOrOlder == null)
        {
            Logger.e("Target field not found 1");
            return;
        }
        if (isAndroid11OrNewerFull == null)
        {
            Logger.e("Target field not found 2");
            return;
        }
        instructions = Utils.Disassemble(classContainsChatHeadUnavailableConfig, "<clinit>");
        for (int i = instructions.size() - 1; i >= 1; i--)
        {
            Instruction instruction = instructions.get(i);
            Instruction prevInstruction = instructions.get(i - 1);
            if (instruction.getOpcode() == Opcode.SPUT_BOOLEAN && instruction instanceof OneRegisterInstruction oneRegisterInstruction
                && prevInstruction.getOpcode() == Opcode.SGET_BOOLEAN && prevInstruction instanceof OneRegisterInstruction prevOneRegisterInstruction)
            {
                FieldReference field = (FieldReference)((ReferenceInstruction)prevInstruction).getReference();
                String fieldName = field.getName();
                if (!fieldName.equals(isAndroid11OrNewerFull.getName()) || !field.getDefiningClass().equals(Utils.GetDescriptor(isAndroid11OrNewerFull.getDeclaringClass())))
                    continue;
                field = (FieldReference)((ReferenceInstruction)instruction).getReference();
                fieldName = field.getName();
                chatHeadUnavailable = classContainsChatHeadUnavailableConfig.getDeclaredField(fieldName);
                break;
            }
        }
        if (chatHeadUnavailable == null)
        {
            Logger.e("Target field not found 3");
            return;
        }
        isAndroid10FullOrOlder.setAccessible(true);
        isAndroid11OrNewerFull.setAccessible(true);
        chatHeadUnavailable.setAccessible(true);
    }

    static class FixWindowLayoutComponentImpl implements XposedInterface.Hooker
    {
        public Object intercept(XposedInterface.Chain chain) throws Throwable
        {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !Config.getEnableChatHead())
                return chain.proceed();
            Context ctx = (Context) chain.getArg(0);
            if (ctx == null || ctx instanceof Activity || ctx.isUiContext())
                return chain.proceed();
            Context windowContext = null;
            try
            {
                Logger.i("Invalid context, creating new...");
                Context appCtx = ctx.getApplicationContext();
                DisplayManager dm = appCtx != null ? (DisplayManager) appCtx.getSystemService(Context.DISPLAY_SERVICE) : null;
                Display defaultDisplay = dm != null ? dm.getDisplay(Display.DEFAULT_DISPLAY) : null;
                if (defaultDisplay != null)
                    windowContext = appCtx.createWindowContext(defaultDisplay, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null);
            }
            catch (Throwable t)
            {
                Logger.e(t);
            }
            if (windowContext != null)
                return chain.proceed(new Object[]{windowContext, chain.getArg(1)});
            return chain.proceed();
        }
    }

    static class SpoofAndroidVersionCheckFields implements XposedInterface.Hooker
    {
        private static final Object SPOOF_LOCK = new Object();
        private static int depth = 0;
        private static Boolean savedAndroid10 = null;
        private static Boolean savedAndroid11 = null;

        public Object intercept(XposedInterface.Chain chain) throws Throwable
        {
            if (isAndroid10FullOrOlder == null || isAndroid11OrNewerFull == null || chatHeadUnavailable == null)
                return chain.proceed();
            if (!Config.getEnableChatHead())
                return chain.proceed();
            boolean entered = false;
            synchronized (SPOOF_LOCK)
            {
                try
                {
                    if (depth == 0)
                    {
                        Boolean orig10 = (Boolean) isAndroid10FullOrOlder.get(null);
                        Boolean orig11 = (Boolean) isAndroid11OrNewerFull.get(null);
                        if (orig10 == null || orig11 == null)
                            return chain.proceed();
                        savedAndroid10 = orig10;
                        savedAndroid11 = orig11;
                        isAndroid10FullOrOlder.set(null, !orig10);
                        isAndroid11OrNewerFull.set(null, !orig11);
                    }
                    depth++;
                    entered = true;
                }
                catch (Throwable t)
                {
                    Logger.e(t);
                }
            }
            if (!entered)
                return chain.proceed();
            try
            {
                return chain.proceed();
            }
            finally
            {
                synchronized (SPOOF_LOCK)
                {
                    depth = Math.max(0, depth - 1);
                    if (depth == 0)
                    {
                        try
                        {
                            if (savedAndroid10 != null) isAndroid10FullOrOlder.set(null, savedAndroid10);
                            if (savedAndroid11 != null) isAndroid11OrNewerFull.set(null, savedAndroid11);
                        }
                        catch (Throwable t)
                        {
                            Logger.e(t);
                        }
                        finally
                        {
                            savedAndroid10 = null;
                            savedAndroid11 = null;
                        }
                    }
                }
            }
        }
    }
}