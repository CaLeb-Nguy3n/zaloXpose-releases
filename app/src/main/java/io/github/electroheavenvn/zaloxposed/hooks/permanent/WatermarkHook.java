package io.github.electroheavenvn.zaloxposed.hooks.permanent;

import android.widget.TextView;

import io.github.electroheavenvn.zaloxposed.hooks.BaseHook;
import io.github.electroheavenvn.zaloxposed.utilities.Logger;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

@SuppressWarnings("unused")
public class WatermarkHook extends BaseHook
{
    private Field actionEditTextField = null;

    @Override
    public void hook() throws Throwable
    {
        hookChatInputBar();
    }

    private void hookChatInputBar() throws ClassNotFoundException, NoSuchMethodException
    {
        Class<?> chatInputBar = Class.forName("com.zing.zalo.ui.chat.widget.inputbar.ChatInputBar", false, classLoader);
        Class<?> actionEditText = Class.forName("com.zing.zalo.uicontrol.ActionEditText", false, classLoader);
        Method setupEditTextState = chatInputBar.getDeclaredMethod("setupEditTextState", int.class);
        for (Field f : chatInputBar.getDeclaredFields())
        {
            if (!actionEditText.isAssignableFrom(f.getType()))
                continue;
            actionEditTextField = f;
            break;
        }
        if (actionEditTextField == null)
        {
            Logger.e("Target field not found");
            return;
        }
        actionEditTextField.setAccessible(true);
        Logger.i("Hooking: " + setupEditTextState);
        module.hook(setupEditTextState).setPriority(15).intercept(chain ->
        {
            Object result = chain.proceed();
            TextView actionEditTextView = (TextView)actionEditTextField.get(chain.getThisObject());
            if (actionEditTextView == null)
                return result;
            CharSequence hint = actionEditTextView.getHint();
            if (hint == null || hint.length() <= 0)
                return result;
            actionEditTextView.setHint("zaloXpose by Cale Nguy3n");
            return result;
        });
    }
}