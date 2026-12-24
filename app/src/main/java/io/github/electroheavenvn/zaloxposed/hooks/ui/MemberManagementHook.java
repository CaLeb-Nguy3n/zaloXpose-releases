package io.github.electroheavenvn.zaloxposed.hooks.ui;

import android.content.Context;
import android.view.View;

import io.github.electroheavenvn.zaloxposed.hooks.BaseHook;
import io.github.electroheavenvn.zaloxposed.utilities.Logger;
import io.github.electroheavenvn.zaloxposed.utilities.MemberNotesStore;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Runtime hook supporting Community & Group Member Management:
 * - Exposes the Zalo ClassLoader to MemberManagementSheet for Control Center access.
 * - Enforces local per-member message mute/dimming in ChatRow without touching Zalo's server.
 */
public class MemberManagementHook extends BaseHook
{
    private static volatile ClassLoader zaloClassLoader;
    private Field senderUidField;

    public static void openManager(Context context)
    {
        MemberManagementSheet.showGroupPicker(context, zaloClassLoader);
    }

    @Override
    public void hook() throws Throwable
    {
        zaloClassLoader = classLoader;
        hookLocalMutedSenderDimming();
    }

    private void hookLocalMutedSenderDimming()
    {
        try
        {
            Class<?> chatRowClass = Class.forName("com.zing.zalo.ui.chat.chatrow.ChatRow", false, classLoader);
            Method q2Method = null;
            for (Method m : chatRowClass.getDeclaredMethods())
            {
                if ("q2".equals(m.getName()) && m.getParameterCount() == 2 && m.getParameterTypes()[1] == boolean.class)
                {
                    q2Method = m;
                    break;
                }
            }
            if (q2Method == null) return;

            module.hook(q2Method).intercept(chain ->
            {
                Object res = chain.proceed();
                try
                {
                    if (!(chain.getThisObject() instanceof View row)) return res;
                    Object msgObj = chain.getArg(0);
                    if (msgObj == null) return res;

                    String senderUid = extractSenderUid(msgObj);
                    if (senderUid != null && !senderUid.isEmpty() && MemberNotesStore.isMutedAnywhere(senderUid))
                    {
                        row.setAlpha(0.16f);
                    }
                    else if (!PrivacyShieldHook.isShieldActive() && row.getAlpha() < 0.25f)
                    {
                        row.setAlpha(1.0f);
                    }
                }
                catch (Throwable ignored) {}
                return res;
            });
        }
        catch (Throwable t)
        {
            Logger.e("MemberManagementHook: ChatRow mute hook skipped", t);
        }
    }

    private String extractSenderUid(Object msgObj)
    {
        try
        {
            if (senderUidField == null)
            {
                // j20.q stores sender UID in field "b" (String) in Zalo v26.10.02
                try
                {
                    Field f = msgObj.getClass().getDeclaredField("b");
                    if (f.getType() == String.class)
                    {
                        f.setAccessible(true);
                        senderUidField = f;
                    }
                }
                catch (Throwable ignored) {}
            }
            if (senderUidField != null)
            {
                Object val = senderUidField.get(msgObj);
                if (val instanceof String s) return s;
            }
        }
        catch (Throwable ignored) {}
        return null;
    }
}
