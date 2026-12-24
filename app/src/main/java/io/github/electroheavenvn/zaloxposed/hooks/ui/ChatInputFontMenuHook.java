package io.github.electroheavenvn.zaloxposed.hooks.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.TextView;

import io.github.electroheavenvn.zaloxposed.hooks.BaseHook;
import io.github.electroheavenvn.zaloxposed.utilities.Config;
import io.github.electroheavenvn.zaloxposed.utilities.LiquidGlassKit;
import io.github.electroheavenvn.zaloxposed.utilities.Logger;
import io.github.electroheavenvn.zaloxposed.utilities.MotionKit;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

public class ChatInputFontMenuHook extends BaseHook
{
    private static final int ID_FONT_MENU_BUTTON = 0x7F0A9876;
    private static final int TAG_LISTENER_ATTACHED = 0x7F0A9877;
    private Field actionEditTextField = null;
    private Field sendButtonField = null;

    @Override
    public void hook() throws Throwable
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
                }
                if (f.getName().equals("q") && View.class.isAssignableFrom(f.getType()))
                {
                    sendButtonField = f;
                    sendButtonField.setAccessible(true);
                }
            }

            Method setupEditTextState = chatInputBarClass.getDeclaredMethod("setupEditTextState", int.class);
            Logger.i("ChatInputFontMenuHook: Hooking setupEditTextState -> " + setupEditTextState);

            module.hook(setupEditTextState).setPriority(12).intercept(chain ->
            {
                Object result = chain.proceed();
                try
                {
                    Object chatInputBar = chain.getThisObject();
                    if (!(chatInputBar instanceof ViewGroup inputBarGroup)) return result;
                    Context context = inputBarGroup.getContext();

                    EditText actionEditText = null;
                    if (actionEditTextField != null)
                    {
                        Object et = actionEditTextField.get(chatInputBar);
                        if (et instanceof EditText) actionEditText = (EditText) et;
                    }
                    if (actionEditText == null) return result;
                    final EditText finalEditText = actionEditText;

                    TextView fontBtn = inputBarGroup.findViewById(ID_FONT_MENU_BUTTON);
                    if (fontBtn == null)
                    {
                        fontBtn = new TextView(context);
                        fontBtn.setId(ID_FONT_MENU_BUTTON);
                        fontBtn.setText("Aa");
                        fontBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                        fontBtn.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                        fontBtn.setTextColor(LiquidGlassKit.textPrimary(context));
                        fontBtn.setGravity(Gravity.CENTER);
                        fontBtn.setBackground(LiquidGlassKit.createPillSurface(context, false));

                        int btnSize = LiquidGlassKit.dpInt(context, 32);
                        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(btnSize, btnSize);
                        lp.gravity = Gravity.CENTER_VERTICAL | Gravity.END;
                        lp.rightMargin = LiquidGlassKit.dpInt(context, 48);
                        fontBtn.setLayoutParams(lp);

                        MotionKit.attachLiquidPress(fontBtn, 0.88f, true);
                        fontBtn.setOnClickListener(v -> FontMenuDialog.show(v.getContext(), finalEditText));
                        inputBarGroup.addView(fontBtn);
                    }

                    // Keep button hidden when input is empty so Zalo's Voice button is never covered
                    boolean hasText = finalEditText.getText().length() > 0;
                    if (hasText)
                    {
                        if (Config.getEnableFluidAnimations())
                            MotionKit.animatePopShow(fontBtn);
                        else
                            fontBtn.setVisibility(View.VISIBLE);
                    }
                    else
                    {
                        fontBtn.setVisibility(View.GONE);
                    }

                    if (finalEditText.getTag(TAG_LISTENER_ATTACHED) == null)
                    {
                        finalEditText.setTag(TAG_LISTENER_ATTACHED, Boolean.TRUE);

                        finalEditText.addTextChangedListener(new TextWatcher()
                        {
                            @Override
                            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

                            @Override
                            public void onTextChanged(CharSequence s, int start, int before, int count)
                            {
                                View btn = inputBarGroup.findViewById(ID_FONT_MENU_BUTTON);
                                if (btn == null) return;
                                boolean show = s != null && s.length() > 0;
                                if (Config.getEnableFluidAnimations())
                                {
                                    if (show) MotionKit.animatePopShow(btn);
                                    else MotionKit.animatePopHide(btn);
                                }
                                else
                                {
                                    btn.setVisibility(show ? View.VISIBLE : View.GONE);
                                }
                            }

                            @Override
                            public void afterTextChanged(Editable s) {}
                        });

                        GestureDetector doubleTapDetector = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener()
                        {
                            @Override
                            public boolean onDoubleTap(MotionEvent e)
                            {
                                FontMenuDialog.show(context, finalEditText);
                                return true;
                            }
                        });

                        finalEditText.setOnTouchListener((v, event) ->
                        {
                            doubleTapDetector.onTouchEvent(event);
                            return false;
                        });
                    }

                    if (sendButtonField != null)
                    {
                        Object sendBtn = sendButtonField.get(chatInputBar);
                        if (sendBtn instanceof View)
                        {
                            ((View) sendBtn).setOnLongClickListener(v ->
                            {
                                FontMenuDialog.show(v.getContext(), finalEditText);
                                return true;
                            });
                        }
                    }

                    // Long-press Emoji button to open Quick Replies / Special Text / Secret Message sheet
                    int emojiId = context.getResources().getIdentifier("new_chat_input_btn_chat_emoji", "id", context.getPackageName());
                    if (emojiId != 0)
                    {
                        View emojiBtn = inputBarGroup.findViewById(emojiId);
                        if (emojiBtn != null)
                        {
                            emojiBtn.setLongClickable(true);
                            emojiBtn.setOnLongClickListener(v ->
                            {
                                QuickReplySheet.show(v.getContext(), finalEditText, 0);
                                return true;
                            });
                        }
                    }
                }
                catch (Exception e)
                {
                    Logger.e(e);
                }
                return result;
            });

            Method onLongClickMethod = chatInputBarClass.getDeclaredMethod("onLongClick", View.class);
            Logger.i("ChatInputFontMenuHook: Hooking onLongClick -> " + onLongClickMethod);

            module.hook(onLongClickMethod).intercept(chain ->
            {
                View clickedView = (View) chain.getArg(0);
                if (clickedView != null)
                {
                    Context context = clickedView.getContext();
                    int sendId = context.getResources().getIdentifier("new_chat_input_btn_chat_send", "id", context.getPackageName());
                    if (sendId != 0 && clickedView.getId() == sendId)
                    {
                        Object chatInputBar = chain.getThisObject();
                        if (actionEditTextField != null)
                        {
                            Object et = actionEditTextField.get(chatInputBar);
                            if (et instanceof EditText)
                            {
                                FontMenuDialog.show(context, (EditText) et);
                                return true;
                            }
                        }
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
}
