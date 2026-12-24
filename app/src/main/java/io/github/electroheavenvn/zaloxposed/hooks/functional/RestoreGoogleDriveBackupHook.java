package io.github.electroheavenvn.zaloxposed.hooks.functional;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;

import io.github.electroheavenvn.zaloxposed.hooks.BaseHook;
import io.github.electroheavenvn.zaloxposed.hooks.custommenu.ZaloXposedSettingsMenuHook;
import io.github.electroheavenvn.zaloxposed.utilities.Config;
import io.github.electroheavenvn.zaloxposed.utilities.DriveBackupHelper;
import io.github.electroheavenvn.zaloxposed.utilities.Logger;

import org.luckypray.dexkit.query.FindClass;
import org.luckypray.dexkit.query.FindMethod;
import org.luckypray.dexkit.query.enums.StringMatchType;
import org.luckypray.dexkit.query.matchers.ClassMatcher;
import org.luckypray.dexkit.query.matchers.MethodMatcher;
import org.luckypray.dexkit.result.ClassData;
import org.luckypray.dexkit.result.MethodData;

import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;

public class RestoreGoogleDriveBackupHook extends BaseHook
{
    private static volatile WeakReference<Object> lastSyncViewRef = new WeakReference<>(null);
    private static volatile Method syncViewP6Method = null;

    @Override
    public void hook() throws Throwable
    {
        hookRestoreOldGDriveBackupSection();
        hookShowNewGDriveBackupSection();
        hookGoogleDriveAuthBridge();
    }

    private void hookGoogleDriveAuthBridge()
    {
        // 1. Track SyncGoogleAccountBaseView email sync method (O6 in 26.11.02, P6 in 26.10.02)
        try
        {
            Class<?> syncViewCls = Class.forName(
                "com.zing.zalo.ui.backuprestore.drive.SyncGoogleAccountBaseView", false, classLoader);
            Method syncMethod = null;
            for (String mName : new String[]{"O6", "P6"})
            {
                try
                {
                    Method m = syncViewCls.getDeclaredMethod(mName, String.class);
                    if (m.getReturnType() == void.class) { syncMethod = m; break; }
                }
                catch (NoSuchMethodException ignored) {}
            }
            if (syncMethod != null)
            {
                syncViewP6Method = syncMethod;
                syncMethod.setAccessible(true);
                Logger.i("Hooking SyncGoogleAccountBaseView." + syncMethod.getName());
                module.hook(syncMethod).intercept(chain ->
                {
                    lastSyncViewRef = new WeakReference<>(chain.getThisObject());
                    return chain.proceed();
                });
            }
        }
        catch (Throwable t)
        {
            Logger.e("SyncGoogleAccountBaseView sync hook skipped", t);
        }

        // 2. Hook SMLGoogleAuthRefresh (Ln7l;.q1 in 26.11.02, Lfn/h;.s0 in 26.10.02)
        try
        {
            Class<?> authRefreshCls = findAuthRefreshClass();
            if (authRefreshCls != null)
            {
                Method refreshMethod = null;
                for (String mName : new String[]{"q1", "s0"})
                {
                    try { refreshMethod = authRefreshCls.getDeclaredMethod(mName, Object.class); break; }
                    catch (NoSuchMethodException ignored) {}
                }
                if (refreshMethod == null)
                {
                    for (Method m : authRefreshCls.getDeclaredMethods())
                    {
                        if (m.getParameterCount() == 1 && m.getParameterTypes()[0] == Object.class
                            && m.getReturnType() == Object.class)
                        {
                            refreshMethod = m;
                            break;
                        }
                    }
                }
                Class<?> authResultCls = loadFirstClass("m7l", "fn.g");
                if (refreshMethod != null && authResultCls != null)
                {
                Constructor<?> authResultCtor = authResultCls.getDeclaredConstructor(int.class, Intent.class, String.class);
                authResultCtor.setAccessible(true);

                Logger.i("Hooking Google Drive auth refresh: " + refreshMethod);
                module.hook(refreshMethod).intercept(chain ->
                {
                    Object reqArg = chain.getArg(0);
                    String email = extractEmailFromAuthReq(reqArg);

                    // If user already connected an OAuth2 token in our bridge, return SUCCESS (status=0) immediately!
                    String savedToken = DriveBackupHelper.getValidAccessToken(email);
                    if (savedToken != null && !savedToken.isEmpty())
                    {
                        return authResultCtor.newInstance(0, null, savedToken);
                    }

                    // Otherwise let stock GMS flow run (still works on rooted/original-sig setups)
                    Object result = chain.proceed();
                    int status = extractStatusFromAuthResult(result);
                    if (status == 3 || status == 4 || (status == 2 && extractIntentFromAuthResult(result) == null))
                    {
                        Activity topAct = ZaloXposedSettingsMenuHook.getTopActivity();
                        if (topAct != null)
                        {
                            final String targetEmail = email;
                            Runnable retryAction = () -> retrySyncAccount(targetEmail);
                            DriveBackupHelper.showDriveBackupBridgeSheet(topAct, targetEmail, retryAction);
                        }
                    }
                    return result;
                });
                }
            }
        }
        catch (Throwable t)
        {
            Logger.e("Google Drive auth refresh hook failed", t);
        }

        // 3. Hook GoogleAuthUtil.getAccountId helper (Lrtb;.b in 26.11.02, Lfn/d;.b in 26.10.02)
        try
        {
            Class<?> authHelperCls = loadFirstClass("rtb", "fn.d");
            if (authHelperCls != null)
            {
            Method getAccountId = authHelperCls.getDeclaredMethod("b", Context.class, String.class);
            Logger.i("Hooking Google Drive accountId helper: " + getAccountId);
            module.hook(getAccountId).intercept(chain ->
            {
                String email = (chain.getArg(1) instanceof String s) ? s : "";
                if (DriveBackupHelper.hasSavedToken(email))
                {
                    try
                    {
                        Object nativeId = chain.proceed();
                        if (nativeId instanceof String idStr && !idStr.trim().isEmpty())
                            return idStr;
                    }
                    catch (Throwable ignored) {}
                    return DriveBackupHelper.deriveStableAccountId(email);
                }
                return chain.proceed();
            });
            }
        }
        catch (Throwable t)
        {
            Logger.e("Google Drive accountId hook skipped", t);
        }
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

    private Class<?> findAuthRefreshClass()
    {
        Class<?> direct = loadFirstClass("n7l", "fn.h");
        if (direct != null) return direct;
        return cachedClass("hook.gdrive.authRefresh", b -> b.findClass(FindClass.create()
            .matcher(ClassMatcher.create()
                .addUsingString("SMLGoogleAuthRefresh", StringMatchType.Equals)
            )));
    }

    private static String extractEmailFromAuthReq(Object req)
    {
        if (req == null) return "";
        try
        {
            Field f = req.getClass().getDeclaredField("c");
            f.setAccessible(true);
            Object v = f.get(req);
            if (v instanceof String s) return s;
        }
        catch (Throwable ignored) {}
        return "";
    }

    private static int extractStatusFromAuthResult(Object res)
    {
        if (res == null) return -1;
        try
        {
            Field f = res.getClass().getDeclaredField("b");
            f.setAccessible(true);
            return f.getInt(res);
        }
        catch (Throwable ignored)
        {
            return -1;
        }
    }

    private static Intent extractIntentFromAuthResult(Object res)
    {
        if (res == null) return null;
        try
        {
            Field f = res.getClass().getDeclaredField("c");
            f.setAccessible(true);
            Object v = f.get(res);
            return (v instanceof Intent i) ? i : null;
        }
        catch (Throwable ignored)
        {
            return null;
        }
    }

    private static void retrySyncAccount(String email)
    {
        try
        {
            Object view = lastSyncViewRef.get();
            Method p6 = syncViewP6Method;
            if (view != null && p6 != null && email != null && !email.isEmpty())
            {
                p6.invoke(view, email);
            }
        }
        catch (Throwable t)
        {
            Logger.e("retrySyncAccount failed", t);
        }
    }

    private void hookShowNewGDriveBackupSection() throws ClassNotFoundException, NoSuchMethodException
    {
        Class<?> zCloudManager = cachedClass("hook.gdrive.zCloudMgr", b -> b.findClass(FindClass.create()
            .matcher(ClassMatcher.create()
                .modifiers(Modifier.PUBLIC | Modifier.ABSTRACT)
                .addUsingString("?e2esession=", StringMatchType.Equals)
                .addUsingString("&version=", StringMatchType.Equals)
                .addUsingString("SMLZCloud", StringMatchType.Equals)
                .addUsingString(" failed. Retrying in ", StringMatchType.Equals)
            )));
        if (zCloudManager == null)
        {
            Logger.e("Target class not found 2");
            return;
        }
        List<Method> targets = cachedMethods("hook.gdrive.showNew", b -> b.findMethod(FindMethod.create()
            .matcher(MethodMatcher.create()
                .declaredClass(zCloudManager)
                .modifiers(Modifier.PUBLIC | Modifier.STATIC | Modifier.FINAL)
                .returnType("boolean")
                .paramCount(0)
                .addInvoke(MethodMatcher.create()
                    .declaredClass(zCloudManager)
                    .modifiers(Modifier.PUBLIC | Modifier.STATIC | Modifier.FINAL)
                    .returnType("boolean")
                    .paramCount(0)
                    .addInvoke(MethodMatcher.create()
                        .modifiers(Modifier.PUBLIC | Modifier.STATIC)
                        .returnType("int")
                        .paramCount(0)
                        .addUsingString("ZALO_CLOUD_SUBSCRIPTION_PLAN_", StringMatchType.Equals)
                    )
                    .addInvoke(MethodMatcher.create()
                        .declaredClass(zCloudManager)
                        .modifiers(Modifier.PUBLIC | Modifier.STATIC | Modifier.FINAL)
                        .returnType("boolean")
                        .paramCount(0)
                    )
                )
            )));
        if (targets.isEmpty())
        {
            Logger.e("Target method not found 2");
            return;
        }
        for (Method method : targets)
        {
            Logger.i("Hooking: " + method);
            module.hook(method).intercept(chain ->
            {
                if (Config.getRestoreGoogleDriveBackup())
                    return true;
                return chain.proceed();
            });
        }
    }

    private void hookRestoreOldGDriveBackupSection() throws ClassNotFoundException, NoSuchMethodException
    {
        Class<?> smlBackupManager = cachedClass("hook.gdrive.backupMgr", b -> b.findClass(FindClass.create()
            .matcher(ClassMatcher.create()
                .modifiers(Modifier.PUBLIC | Modifier.FINAL)
                .addUsingString("AUTO_BACKUP_PENDING_TIME", StringMatchType.Equals)
                .addUsingString("SMLBackupManager", StringMatchType.Equals)
                .addUsingString("Auto-backup setting: ", StringMatchType.Equals)
                .addUsingString("Wifi-only mode: ", StringMatchType.Equals)
                .addUsingString("Backup Info: ", StringMatchType.Equals)
                .addUsingString("Last restore TS: ", StringMatchType.Equals)
            )));
        if (smlBackupManager == null)
        {
            Logger.e("Target class not found 1");
            return;
        }
        List<Method> targets = cachedMethods("hook.gdrive.restoreOld", b -> b.findMethod(FindMethod.create()
            .matcher(MethodMatcher.create()
                .declaredClass(smlBackupManager)
                .modifiers(Modifier.PUBLIC | Modifier.FINAL)
                .returnType("boolean")
                .paramCount(0)
                .addUsingNumber(2)
                .addUsingNumber(3)
            )));
        if (targets.isEmpty())
        {
            Logger.e("Target method not found 1");
            return;
        }
        for (Method method : targets)
        {
            Logger.i("Hooking: " + method);
            module.hook(method).intercept(chain ->
            {
                if (Config.getRestoreGoogleDriveBackup())
                    return true;
                return chain.proceed();
            });
        }
    }
}
