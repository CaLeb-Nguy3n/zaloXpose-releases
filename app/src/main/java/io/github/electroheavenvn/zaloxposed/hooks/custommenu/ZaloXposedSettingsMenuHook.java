package io.github.electroheavenvn.zaloxposed.hooks.custommenu;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Dialog;
import android.content.ContentResolver;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.InputType;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import io.github.electroheavenvn.zaloxposed.MorpheConstants;
import io.github.electroheavenvn.zaloxposed.hooks.BaseHook;
import io.github.electroheavenvn.zaloxposed.hooks.ResourceHook;
import io.github.electroheavenvn.zaloxposed.hooks.ui.CustomBackgroundHook;
import io.github.electroheavenvn.zaloxposed.ui.SecurityLockHelper;
import io.github.electroheavenvn.zaloxposed.utilities.Config;
import io.github.electroheavenvn.zaloxposed.utilities.FontHelper;
import io.github.electroheavenvn.zaloxposed.utilities.LiquidGlassKit;
import io.github.electroheavenvn.zaloxposed.utilities.Logger;
import io.github.electroheavenvn.zaloxposed.utilities.MotionKit;
import io.github.electroheavenvn.zaloxposed.utilities.Utils;

import org.luckypray.dexkit.query.FindMethod;
import org.luckypray.dexkit.query.enums.StringMatchType;
import org.luckypray.dexkit.query.matchers.MethodMatcher;
import org.luckypray.dexkit.result.MethodData;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

@SuppressLint("SetTextI18n")
public class ZaloXposedSettingsMenuHook extends BaseHook
{
    private static final String CUSTOM_ITEM_MARKER = "zalo_xposed_settings";
    private static final int CUSTOM_DRAWABLE_ID = -6767;
    private static final int REQUEST_CODE_IMPORT_CONFIG = 3636;
    private static final int REQUEST_CODE_PICK_BACKGROUND = 4282;
    private static boolean isOpenZaloXposedSettings1 = false;
    private static boolean isOpenZaloXposedSettings2 = false;
    private static java.lang.ref.WeakReference<Activity> lastResumedActivity = null;
    private static volatile ZaloXposedSettingsMenuHook sInstance = null;

    public static Activity getTopActivity()
    {
        if (lastResumedActivity == null) return null;
        Activity a = lastResumedActivity.get();
        return (a != null && !a.isFinishing() && !a.isDestroyed()) ? a : null;
    }

    public static boolean openControlCenter(Context context)
    {
        ZaloXposedSettingsMenuHook inst = sInstance;
        Activity act = null;
        if (context != null)
        {
            act = inst != null ? inst.getActivity(context) : (context instanceof Activity a ? a : null);
        }
        if (act == null || act.isFinishing() || act.isDestroyed())
        {
            act = getTopActivity();
        }
        if (act == null) return false;
        final Activity host = act;
        final ZaloXposeControlCenter.Callbacks cbs = inst != null
            ? inst.createControlCenterCallbacks()
            : null;
        final boolean lockRequired = Config.getAppLockEnabled() && Config.getAppLockProtectControlCenter();
        new Handler(Looper.getMainLooper()).post(() ->
        {
            Runnable open = () -> ZaloXposeControlCenter.show(host, cbs);
            if (lockRequired)
                SecurityLockHelper.requireUnlock(host, open);
            else
                open.run();
        });
        return true;
    }
    @SuppressLint("StaticFieldLeak")
    private static LinearLayout rootLayout = null;
    private static Class<?> headerTextViewClass = null;
    private TextView templateHeader = null;
    private View templateSeparator = null;

    private void createCustomMenu() throws Exception
    {
        Context context = rootLayout.getContext();
        View separator;
        TextView headerTitle;
        RelativeLayout listItemSetting;


        headerTitle = createHeaderTitle(context);
        headerTitle.setText(Utils.IsEnglish() ? "Liquid Glass & Motion" : "Liquid Glass & Chuyển động");
        rootLayout.addView(headerTitle);

        listItemSetting = ListItemSettingHelper.CreateNew(context);
        rootLayout.addView(listItemSetting);
        ListItemSettingHelper.SetIDTracking(listItemSetting, "");
        ListItemSettingHelper.ShowDivider(listItemSetting);
        ListItemSettingHelper.SetTitle(listItemSetting, Utils.IsEnglish() ? "Liquid Glass interface" : "Giao diện Liquid Glass");
        ListItemSettingHelper.SetSubtitle(listItemSetting, Utils.IsEnglish() ? "Floating translucent dock, input capsule and glass sheets (restart to apply)" : "Thanh điều hướng, khung nhập và hộp thoại kính mờ (khởi động lại để áp dụng)");
        ListItemSettingHelper.SetSwitch(listItemSetting, Config.getEnableLiquidGlass());
        ListItemSettingHelper.SetCheckedChangeListener(listItemSetting, Config::setEnableLiquidGlass);

        listItemSetting = ListItemSettingHelper.CreateNew(context);
        rootLayout.addView(listItemSetting);
        ListItemSettingHelper.SetIDTracking(listItemSetting, "");
        ListItemSettingHelper.ShowDivider(listItemSetting);
        ListItemSettingHelper.SetTitle(listItemSetting, Utils.IsEnglish() ? "Fluid spring animations" : "Hiệu ứng chuyển động mượt");
        ListItemSettingHelper.SetSubtitle(listItemSetting, Utils.IsEnglish() ? "Spring physics for tabs, lists, dialogs and chat bubbles" : "Chuyển động lò xo toàn app: chuyển tab, lướt danh sách, hội thoại");
        ListItemSettingHelper.SetSwitch(listItemSetting, Config.getEnableFluidAnimations());
        ListItemSettingHelper.SetCheckedChangeListener(listItemSetting, Config::setEnableFluidAnimations);

        RelativeLayout animIntensityItem = ListItemSettingHelper.CreateNew(context);
        rootLayout.addView(animIntensityItem);
        ListItemSettingHelper.SetIDTracking(animIntensityItem, "");
        ListItemSettingHelper.ShowDivider(animIntensityItem);
        ListItemSettingHelper.SetTitle(animIntensityItem, Utils.IsEnglish() ? "Animation intensity" : "Cường độ hiệu ứng chuyển động");
        final String[] intensityLabels = {
            Utils.IsEnglish() ? "Subtle" : "Tinh tế",
            Utils.IsEnglish() ? "Vivid" : "Sống động",
            Utils.IsEnglish() ? "Expressive" : "Siêu nổi bật"
        };
        int curIntensity = Math.max(0, Math.min(Config.getAnimationIntensity(), 2));
        ListItemSettingHelper.SetSubtitle(animIntensityItem, intensityLabels[curIntensity]);
        ListItemSettingHelper.SetShowChevronRight(animIntensityItem, true);
        ListItemSettingHelper.SetOnClickListener(animIntensityItem, v -> showGlassOptionSheet(
            context,
            Utils.IsEnglish() ? "Animation intensity" : "Cường độ hiệu ứng chuyển động",
            intensityLabels,
            Math.max(0, Math.min(Config.getAnimationIntensity(), 2)),
            which ->
            {
                Config.setAnimationIntensity(which);
                try { ListItemSettingHelper.SetSubtitle(animIntensityItem, intensityLabels[which]); } catch (Exception ignored) {}
            }
        ));

        listItemSetting = ListItemSettingHelper.CreateNew(context);
        rootLayout.addView(listItemSetting);
        ListItemSettingHelper.SetIDTracking(listItemSetting, "");
        ListItemSettingHelper.ShowDivider(listItemSetting);
        ListItemSettingHelper.SetTitle(listItemSetting, Utils.IsEnglish() ? "Unlock all hidden Zalo features" : "Mở khoá toàn bộ tính năng ẩn của Zalo");
        ListItemSettingHelper.SetSubtitle(listItemSetting, Utils.IsEnglish() ? "Original HD photos, translate, voice-to-text, AI OCR, video filters, higher limits" : "Ảnh gốc không nén, dịch tin nhắn, voice-to-text E2EE, AI OCR, filter video call, bỏ giới hạn gửi");
        ListItemSettingHelper.SetSwitch(listItemSetting, Config.getUnlockHiddenFeatures());
        ListItemSettingHelper.SetCheckedChangeListener(listItemSetting, Config::setUnlockHiddenFeatures);

        listItemSetting = ListItemSettingHelper.CreateNew(context);
        rootLayout.addView(listItemSetting);
        ListItemSettingHelper.SetIDTracking(listItemSetting, "");
        ListItemSettingHelper.ShowDivider(listItemSetting);
        ListItemSettingHelper.SetTitle(listItemSetting, Utils.IsEnglish() ? "Privacy Shield" : "Chế độ riêng tư (Privacy Shield)");
        ListItemSettingHelper.SetSubtitle(listItemSetting, Utils.IsEnglish() ? "Long-press top bar to blur messages; hold a bubble to peek" : "Nhấn giữ thanh tiêu đề để làm mờ tin nhắn, giữ vào tin để xem tạm");
        ListItemSettingHelper.SetSwitch(listItemSetting, Config.getEnablePrivacyShield());
        ListItemSettingHelper.SetCheckedChangeListener(listItemSetting, Config::setEnablePrivacyShield);

        listItemSetting = ListItemSettingHelper.CreateNew(context);
        rootLayout.addView(listItemSetting);
        ListItemSettingHelper.SetIDTracking(listItemSetting, "");
        ListItemSettingHelper.HideDivider(listItemSetting);
        ListItemSettingHelper.SetTitle(listItemSetting, Utils.IsEnglish() ? "Allow screenshots everywhere" : "Cho phép chụp màn hình mọi nơi");
        ListItemSettingHelper.SetSubtitle(listItemSetting, Utils.IsEnglish() ? "Bypass FLAG_SECURE in protected chats and media" : "Gỡ bỏ chặn chụp ảnh và quay màn hình trong chat bảo mật");
        ListItemSettingHelper.SetSwitch(listItemSetting, Config.getDisableFlagSecure());
        ListItemSettingHelper.SetCheckedChangeListener(listItemSetting, Config::setDisableFlagSecure);

        separator = createSeparator(context);
        rootLayout.addView(separator);

        headerTitle = createHeaderTitle(context);
        headerTitle.setText(Utils.IsEnglish() ? "App Custom Wallpaper" : "Hình nền ứng dụng");
        rootLayout.addView(headerTitle);

        // 1. Bật/Tắt hình nền
        listItemSetting = ListItemSettingHelper.CreateNew(context);
        rootLayout.addView(listItemSetting);
        ListItemSettingHelper.SetIDTracking(listItemSetting, "");
        ListItemSettingHelper.ShowDivider(listItemSetting);
        ListItemSettingHelper.SetTitle(listItemSetting, Utils.IsEnglish() ? "Enable app wallpaper" : "Bật hình nền ứng dụng");
        ListItemSettingHelper.SetSubtitle(listItemSetting, Utils.IsEnglish() ? "Apply wallpaper across main app screen" : "Hiển thị ảnh nền trên toàn bộ màn hình chính");
        ListItemSettingHelper.SetSwitch(listItemSetting, Config.getEnableBackground());
        ListItemSettingHelper.SetCheckedChangeListener(listItemSetting, enabled -> {
            Config.setEnableBackground(enabled);
            CustomBackgroundHook.reloadBackground(context);
        });

        // 2. Chọn ảnh từ thiết bị
        RelativeLayout pickBgItem = ListItemSettingHelper.CreateNew(context);
        rootLayout.addView(pickBgItem);
        ListItemSettingHelper.SetIDTracking(pickBgItem, "");
        ListItemSettingHelper.ShowDivider(pickBgItem);
        ListItemSettingHelper.SetTitle(pickBgItem, Utils.IsEnglish() ? "Select wallpaper from device" : "Chọn ảnh nền từ thiết bị");
        boolean hasCustom = CustomBackgroundHook.hasCustomBackground(context);
        ListItemSettingHelper.SetSubtitle(pickBgItem, hasCustom ?
            (Utils.IsEnglish() ? "Custom photo set (tap to change)" : "Đã cài ảnh từ máy (chạm để đổi ảnh khác)") :
            (Utils.IsEnglish() ? "Tap to choose image from gallery" : "Chạm để chọn ảnh từ thư viện máy"));
        ListItemSettingHelper.SetShowChevronRight(pickBgItem, true);
        ListItemSettingHelper.SetOnClickListener(pickBgItem, v -> launchImagePicker(context));

        // 3. Độ mờ / Độ đậm
        RelativeLayout opacityItem = ListItemSettingHelper.CreateNew(context);
        rootLayout.addView(opacityItem);
        ListItemSettingHelper.SetIDTracking(opacityItem, "");
        ListItemSettingHelper.ShowDivider(opacityItem);
        ListItemSettingHelper.SetTitle(opacityItem, Utils.IsEnglish() ? "Wallpaper opacity" : "Độ mờ / Độ đậm ảnh nền");
        int opacityPct = (int)(Config.getBackgroundOpacity() * 100);
        ListItemSettingHelper.SetSubtitle(opacityItem, opacityPct + "%" + (Utils.IsEnglish() ? " (tap to adjust)" : " (chạm để chỉnh)"));
        ListItemSettingHelper.SetShowChevronRight(opacityItem, true);
        ListItemSettingHelper.SetOnClickListener(opacityItem, v -> showOpacityDialog(context, opacityItem));

        // 4. Xoá ảnh nền tuỳ chọn
        RelativeLayout resetBgItem = ListItemSettingHelper.CreateNew(context);
        rootLayout.addView(resetBgItem);
        ListItemSettingHelper.SetIDTracking(resetBgItem, "");
        ListItemSettingHelper.HideDivider(resetBgItem);
        ListItemSettingHelper.SetTitle(resetBgItem, Utils.IsEnglish() ? "Remove custom wallpaper" : "Xoá ảnh nền tuỳ chỉnh");
        ListItemSettingHelper.SetSubtitle(resetBgItem, Utils.IsEnglish() ? "Remove chosen image and revert to default" : "Xoá ảnh đã cài, quay về mặc định");
        ListItemSettingHelper.SetShowChevronRight(resetBgItem, true);
        ListItemSettingHelper.SetOnClickListener(resetBgItem, v -> {
            resetCustomBackground(context);
            try {
                ListItemSettingHelper.SetSubtitle(pickBgItem, Utils.IsEnglish() ? "Tap to choose image from gallery" : "Chạm để chọn ảnh từ thư viện máy");
            } catch (Exception ignored) {}
        });

        // ==================== TÍNH NĂNG TROLL & FONT CHỮ ====================
        separator = createSeparator(context);
        rootLayout.addView(separator);
        headerTitle = createHeaderTitle(context);
        headerTitle.setText(Utils.IsEnglish() ? "Troll & Text Formatting" : "Troll & Tuỳ chỉnh tin nhắn");
        rootLayout.addView(headerTitle);

        // 1. Sửa tin nhắn tại chỗ
        listItemSetting = ListItemSettingHelper.CreateNew(context);
        rootLayout.addView(listItemSetting);
        ListItemSettingHelper.SetIDTracking(listItemSetting, "");
        ListItemSettingHelper.ShowDivider(listItemSetting);
        ListItemSettingHelper.SetTitle(listItemSetting, Utils.IsEnglish() ? "Local message editor" : "Sửa tin nhắn tại chỗ");
        ListItemSettingHelper.SetSubtitle(listItemSetting, Utils.IsEnglish() ? "Triple-tap any message to edit text and color locally" : "Chạm 3 lần vào tin nhắn bất kỳ để sửa nội dung và màu chữ");
        ListItemSettingHelper.SetSwitch(listItemSetting, Config.getEnableClientMessageEditor());
        ListItemSettingHelper.SetCheckedChangeListener(listItemSetting, Config::setEnableClientMessageEditor);

        // 2. Sửa trích dẫn trả lời
        listItemSetting = ListItemSettingHelper.CreateNew(context);
        rootLayout.addView(listItemSetting);
        ListItemSettingHelper.SetIDTracking(listItemSetting, "");
        ListItemSettingHelper.ShowDivider(listItemSetting);
        ListItemSettingHelper.SetTitle(listItemSetting, Utils.IsEnglish() ? "Edit reply quote" : "Sửa trích dẫn khi trả lời");
        ListItemSettingHelper.SetSubtitle(listItemSetting, Utils.IsEnglish() ? "Tap quote bar or use /troll <quote> | <reply>" : "Chạm vào thanh trích dẫn hoặc dùng /troll <câu giả> | <trả lời>");
        ListItemSettingHelper.SetSwitch(listItemSetting, Config.getEnableTrollReply());
        ListItemSettingHelper.SetCheckedChangeListener(listItemSetting, Config::setEnableTrollReply);

        // 3. Kiểu chữ mặc định
        RelativeLayout fontItem = ListItemSettingHelper.CreateNew(context);
        rootLayout.addView(fontItem);
        ListItemSettingHelper.SetIDTracking(fontItem, "");
        ListItemSettingHelper.ShowDivider(fontItem);
        ListItemSettingHelper.SetTitle(fontItem, Utils.IsEnglish() ? "Default text style" : "Kiểu chữ mặc định");
        ListItemSettingHelper.SetSubtitle(fontItem, getFontDisplayName(Config.getDefaultFontStyle()));
        ListItemSettingHelper.SetShowChevronRight(fontItem, true);
        ListItemSettingHelper.SetOnClickListener(fontItem, v -> showFontSelectionDialog(context, fontItem));

        // 4. Hướng dẫn nhanh
        RelativeLayout syntaxItem = ListItemSettingHelper.CreateNew(context);
        rootLayout.addView(syntaxItem);
        ListItemSettingHelper.SetIDTracking(syntaxItem, "");
        ListItemSettingHelper.HideDivider(syntaxItem);
        ListItemSettingHelper.SetTitle(syntaxItem, Utils.IsEnglish() ? "Shortcuts & tips" : "Phím tắt và cách dùng");
        ListItemSettingHelper.SetSubtitle(syntaxItem, Utils.IsEnglish() ? "Gestures and quick text commands" : "Thao tác nhanh và lệnh định dạng");
        ListItemSettingHelper.SetShowChevronRight(syntaxItem, true);
        ListItemSettingHelper.SetOnClickListener(syntaxItem, v -> showSyntaxHelpDialog(context));


        separator = createSeparator(context);
        rootLayout.addView(separator);
        headerTitle = createHeaderTitle(context);
        headerTitle.setText("Mini Chat (Chat Head)");
        rootLayout.addView(headerTitle);
        listItemSetting = ListItemSettingHelper.CreateNew(context);
        rootLayout.addView(listItemSetting);
        ListItemSettingHelper.SetIDTracking(listItemSetting, "");
        ListItemSettingHelper.HideDivider(listItemSetting);
        ListItemSettingHelper.SetTitle(listItemSetting, Utils.IsEnglish() ? "Replace Android Bubble conversations with Mini Chat" : "Thay thế bong bóng hội thoại Android bằng Mini Chat");
        ListItemSettingHelper.SetSubtitle(listItemSetting, Utils.IsEnglish() ? "Requires Android 11 or higher" : "Yêu cầu Android 11 trở lên");
        ListItemSettingHelper.SetSwitch(listItemSetting, Config.getEnableChatHead());
        ListItemSettingHelper.SetCheckedChangeListener(listItemSetting, Config::setEnableChatHead);
        listItemSetting.setEnabled(Build.VERSION.SDK_INT > Build.VERSION_CODES.Q);


        separator = createSeparator(context);
        rootLayout.addView(separator);
        headerTitle = createHeaderTitle(context);
        headerTitle.setText(Utils.IsEnglish() ? "Disappearing messages" : "Tin nhắn tự xoá");
        rootLayout.addView(headerTitle);
        listItemSetting = ListItemSettingHelper.CreateNew(context);
        rootLayout.addView(listItemSetting);
        ListItemSettingHelper.SetIDTracking(listItemSetting, "");
        ListItemSettingHelper.ShowDivider(listItemSetting);
        ListItemSettingHelper.SetTitle(listItemSetting, Utils.IsEnglish() ? "Override disappearing messages config" : "Ghi đè cấu hình tin nhắn tự xoá");
        ListItemSettingHelper.SetSwitch(listItemSetting, Config.getEnableTTLOverride());
        ListItemSettingHelper.SetCheckedChangeListener(listItemSetting, Config::setEnableTTLOverride);
        headerTitle = createHeaderTitle(context);
        headerTitle.setText(Utils.IsEnglish() ? "Disappearing message time" : "Thời gian tin nhắn tự xoá");
        TextView titleView = findTitleTextView(headerTitle);
        if (titleView != null)
        {
            TextView listItemSettingTitle = findTitleTextView(listItemSetting);
            if (listItemSettingTitle != null)
                titleView.setTextColor(listItemSettingTitle.getTextColors());
        }
        rootLayout.addView(headerTitle);
        EditText input = new EditText(context);
        rootLayout.addView(input);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setImeOptions(EditorInfo.IME_ACTION_DONE);
        input.setText(Config.getTTL() + "");
        input.setHint(Utils.IsEnglish() ? "Enter value (milliseconds)" : "Nhập giá trị (mili giây)");
        styleEditText(input, context, listItemSetting);
        input.setOnEditorActionListener((textView, actionId, keyEvent) ->
        {
            if (actionId == EditorInfo.IME_ACTION_DONE)
            {
                try
                {
                    long ttlValue = Long.parseLong(textView.getText().toString());
                    Config.setTTL(ttlValue);
                }
                catch (Exception e)
                {
                    Logger.e(e);
                }
                textView.clearFocus();
                return true;
            }
            return false;
        });
        input.setOnFocusChangeListener((view, hasFocus) ->
        {
            if (!hasFocus)
            {
                try
                {
                    EditText editText = (EditText)view;
                    long ttlValue = Long.parseLong(editText.getText().toString());
                    Config.setTTL(ttlValue);
                    hideKeyboard(editText);
                }
                catch (Exception e)
                {
                    Logger.e(e);
                }
            }
        });
        rootLayout.setOnClickListener(v -> input.clearFocus());


        separator = createSeparator(context);
        rootLayout.addView(separator);
        headerTitle = createHeaderTitle(context);
        headerTitle.setText(Utils.IsEnglish() ? "Ads" : "Quảng cáo");
        rootLayout.addView(headerTitle);
        listItemSetting = ListItemSettingHelper.CreateNew(context);
        rootLayout.addView(listItemSetting);
        ListItemSettingHelper.SetIDTracking(listItemSetting, "");
        ListItemSettingHelper.ShowDivider(listItemSetting);
        ListItemSettingHelper.SetTitle(listItemSetting, Utils.IsEnglish() ? "Hide Media Box" : "Ẩn Media Box");
        ListItemSettingHelper.SetSwitch(listItemSetting, Config.getHideMediaBox());
        ListItemSettingHelper.SetCheckedChangeListener(listItemSetting, Config::setHideMediaBox);
        listItemSetting = ListItemSettingHelper.CreateNew(context);
        rootLayout.addView(listItemSetting);
        ListItemSettingHelper.SetIDTracking(listItemSetting, "");
        ListItemSettingHelper.ShowDivider(listItemSetting);
        ListItemSettingHelper.SetTitle(listItemSetting, Utils.IsEnglish() ? "Hide Business Box" : "Ẩn Business Box");
        ListItemSettingHelper.SetSwitch(listItemSetting, Config.getHideBizBox());
        ListItemSettingHelper.SetCheckedChangeListener(listItemSetting, Config::setHideBizBox);
        listItemSetting = ListItemSettingHelper.CreateNew(context);
        rootLayout.addView(listItemSetting);
        ListItemSettingHelper.SetIDTracking(listItemSetting, "");
        ListItemSettingHelper.ShowDivider(listItemSetting);
        ListItemSettingHelper.SetTitle(listItemSetting, Utils.IsEnglish() ? "Hide ZInstant Ads" : "Ẩn quảng cáo ZInstant");
        ListItemSettingHelper.SetSubtitle(listItemSetting, Utils.IsEnglish() ? "Hide ads in Messages tab" : "Ẩn quảng cáo trong tab Tin nhắn");
        ListItemSettingHelper.SetSwitch(listItemSetting, Config.getHideZInstantAds());
        ListItemSettingHelper.SetCheckedChangeListener(listItemSetting, Config::setHideZInstantAds);
        listItemSetting = ListItemSettingHelper.CreateNew(context);
        rootLayout.addView(listItemSetting);
        ListItemSettingHelper.SetIDTracking(listItemSetting, "");
        ListItemSettingHelper.ShowDivider(listItemSetting);
        ListItemSettingHelper.SetTitle(listItemSetting, Utils.IsEnglish() ? "Hide Ads in Timeline" : "Ẩn quảng cáo trong Nhật Ký");
        ListItemSettingHelper.SetSwitch(listItemSetting, Config.getHideFeedItemZInstantAds());
        ListItemSettingHelper.SetCheckedChangeListener(listItemSetting, Config::setHideFeedItemZInstantAds);
        listItemSetting = ListItemSettingHelper.CreateNew(context);
        rootLayout.addView(listItemSetting);
        ListItemSettingHelper.SetIDTracking(listItemSetting, "");
        ListItemSettingHelper.HideDivider(listItemSetting);
        ListItemSettingHelper.SetTitle(listItemSetting, Utils.IsEnglish() ? "Block ads network endpoints" : "Chặn yêu cầu mạng quảng cáo");
        ListItemSettingHelper.SetSwitch(listItemSetting, Config.getBlockAdsEndpoints());
        ListItemSettingHelper.SetCheckedChangeListener(listItemSetting, Config::setBlockAdsEndpoints);


        separator = createSeparator(context);
        rootLayout.addView(separator);
        headerTitle = createHeaderTitle(context);
        headerTitle.setText(Utils.IsEnglish() ? "Logging and tracking" : "Ghi nhật ký và theo dõi");
        rootLayout.addView(headerTitle);
        listItemSetting = ListItemSettingHelper.CreateNew(context);
        rootLayout.addView(listItemSetting);
        ListItemSettingHelper.SetIDTracking(listItemSetting, "");
        ListItemSettingHelper.ShowDivider(listItemSetting);
        ListItemSettingHelper.SetTitle(listItemSetting, Utils.IsEnglish() ? "Disable Firebase logging" : "Tắt ghi nhật ký Firebase");
        ListItemSettingHelper.SetSwitch(listItemSetting, Config.getDisableFirebaseLogging());
        ListItemSettingHelper.SetCheckedChangeListener(listItemSetting, Config::setDisableFirebaseLogging);
        listItemSetting = ListItemSettingHelper.CreateNew(context);
        rootLayout.addView(listItemSetting);
        ListItemSettingHelper.SetIDTracking(listItemSetting, "");
        ListItemSettingHelper.ShowDivider(listItemSetting);
        ListItemSettingHelper.SetTitle(listItemSetting, Utils.IsEnglish() ? "Disable Zalo tracking" : "Tắt tính năng theo dõi của Zalo");
        ListItemSettingHelper.SetSwitch(listItemSetting, Config.getDisableZaloTracking());
        ListItemSettingHelper.SetCheckedChangeListener(listItemSetting, Config::setDisableZaloTracking);
        listItemSetting = ListItemSettingHelper.CreateNew(context);
        rootLayout.addView(listItemSetting);
        ListItemSettingHelper.SetIDTracking(listItemSetting, "");
        ListItemSettingHelper.HideDivider(listItemSetting);
        ListItemSettingHelper.SetTitle(listItemSetting, Utils.IsEnglish() ? "Block QoS network endpoints" : "Chặn yêu cầu mạng QoS");
        ListItemSettingHelper.SetSwitch(listItemSetting, Config.getBlockQoSEndpoints());
        ListItemSettingHelper.SetCheckedChangeListener(listItemSetting, Config::setBlockQoSEndpoints);


        separator = createSeparator(context);
        rootLayout.addView(separator);
        headerTitle = createHeaderTitle(context);
        headerTitle.setText(Utils.IsEnglish() ? "Recalled and deleted messages" : "Thu hồi và xoá tin nhắn");
        rootLayout.addView(headerTitle);
        listItemSetting = ListItemSettingHelper.CreateNew(context);
        rootLayout.addView(listItemSetting);
        ListItemSettingHelper.SetIDTracking(listItemSetting, "");
        ListItemSettingHelper.ShowDivider(listItemSetting);
        ListItemSettingHelper.SetTitle(listItemSetting, Utils.IsEnglish() ? "Anti-Recall" : "Chống thu hồi tin nhắn");
        ListItemSettingHelper.SetSwitch(listItemSetting, Config.getEnableAntiRecall());
        ListItemSettingHelper.SetCheckedChangeListener(listItemSetting, Config::setEnableAntiRecall);
        listItemSetting = ListItemSettingHelper.CreateNew(context);
        rootLayout.addView(listItemSetting);
        ListItemSettingHelper.SetIDTracking(listItemSetting, "");
        ListItemSettingHelper.ShowDivider(listItemSetting);
        ListItemSettingHelper.SetTitle(listItemSetting, Utils.IsEnglish() ? "Anti-Delete" : "Chống xoá tin nhắn");
        ListItemSettingHelper.SetSwitch(listItemSetting, Config.getEnableAntiDelete());
        ListItemSettingHelper.SetCheckedChangeListener(listItemSetting, Config::setEnableAntiDelete);
        listItemSetting = ListItemSettingHelper.CreateNew(context);
        rootLayout.addView(listItemSetting);
        ListItemSettingHelper.SetIDTracking(listItemSetting, "");
        ListItemSettingHelper.ShowDivider(listItemSetting);
        ListItemSettingHelper.SetTitle(listItemSetting, Utils.IsEnglish() ? "Include my recalled messages" : "Bao gồm tin nhắn tôi đã thu hồi");
        ListItemSettingHelper.SetSwitch(listItemSetting, Config.getAntiRecallIncludeMe());
        ListItemSettingHelper.SetCheckedChangeListener(listItemSetting, Config::setAntiRecallIncludeMe);
        listItemSetting = ListItemSettingHelper.CreateNew(context);
        rootLayout.addView(listItemSetting);
        ListItemSettingHelper.SetIDTracking(listItemSetting, "");
        ListItemSettingHelper.HideDivider(listItemSetting);
        ListItemSettingHelper.SetTitle(listItemSetting, Utils.IsEnglish() ? "Include messages deleted by me" : "Bao gồm tin nhắn được tôi xoá");
        ListItemSettingHelper.SetSwitch(listItemSetting, Config.getAntiDeleteIncludeMyDeletion());
        ListItemSettingHelper.SetCheckedChangeListener(listItemSetting, Config::setAntiDeleteIncludeMyDeletion);


        separator = createSeparator(context);
        rootLayout.addView(separator);
        headerTitle = createHeaderTitle(context);
        headerTitle.setText(Utils.IsEnglish() ? "Privacy" : "Quyền riêng tư");
        rootLayout.addView(headerTitle);
        listItemSetting = ListItemSettingHelper.CreateNew(context);
        rootLayout.addView(listItemSetting);
        ListItemSettingHelper.SetIDTracking(listItemSetting, "");
        ListItemSettingHelper.ShowDivider(listItemSetting);
        ListItemSettingHelper.SetTitle(listItemSetting, Utils.IsEnglish() ? "Hide typing indicators" : "Ẩn trạng thái đang nhập");
        ListItemSettingHelper.SetSwitch(listItemSetting, Config.getEnableSilentTyping());
        ListItemSettingHelper.SetCheckedChangeListener(listItemSetting, Config::setEnableSilentTyping);
        listItemSetting = ListItemSettingHelper.CreateNew(context);
        rootLayout.addView(listItemSetting);
        ListItemSettingHelper.SetIDTracking(listItemSetting, "");
        ListItemSettingHelper.HideDivider(listItemSetting);
        ListItemSettingHelper.SetTitle(listItemSetting, Utils.IsEnglish() ? "Hide \"Seen\" status" : "Ẩn trạng thái Đã xem");
        ListItemSettingHelper.SetSwitch(listItemSetting, Config.getBlockSendSeen());
        ListItemSettingHelper.SetCheckedChangeListener(listItemSetting, Config::setBlockSendSeen);


        separator = createSeparator(context);
        rootLayout.addView(separator);
        headerTitle = createHeaderTitle(context);
        headerTitle.setText(Utils.IsEnglish() ? "User interface" : "Giao diện");
        rootLayout.addView(headerTitle);
        listItemSetting = ListItemSettingHelper.CreateNew(context);
        rootLayout.addView(listItemSetting);
        ListItemSettingHelper.SetIDTracking(listItemSetting, "");
        ListItemSettingHelper.ShowDivider(listItemSetting);
        ListItemSettingHelper.SetTitle(listItemSetting, Utils.IsEnglish() ? "Enable extended grid menu" : "Kích hoạt chat menu mở rộng");
        ListItemSettingHelper.SetSwitch(listItemSetting, Config.getEnableExtendedGridMenu());
        ListItemSettingHelper.SetCheckedChangeListener(listItemSetting, Config::setEnableExtendedGridMenu);
        listItemSetting = ListItemSettingHelper.CreateNew(context);
        rootLayout.addView(listItemSetting);
        ListItemSettingHelper.SetIDTracking(listItemSetting, "");
        ListItemSettingHelper.ShowDivider(listItemSetting);
        ListItemSettingHelper.SetTitle(listItemSetting, Utils.IsEnglish() ? "Enable extended group right menu" : "Kích hoạt menu nhóm mở rộng");
        ListItemSettingHelper.SetSwitch(listItemSetting, Config.getEnableExtendedGroupRightMenu());
        ListItemSettingHelper.SetCheckedChangeListener(listItemSetting, Config::setEnableExtendedGroupRightMenu);
        listItemSetting = ListItemSettingHelper.CreateNew(context);
        rootLayout.addView(listItemSetting);
        ListItemSettingHelper.SetIDTracking(listItemSetting, "");
        ListItemSettingHelper.ShowDivider(listItemSetting);
        ListItemSettingHelper.SetTitle(listItemSetting, Utils.IsEnglish() ? "Enable extended group settings menu" : "Kích hoạt menu cài đặt nhóm mở rộng");
        ListItemSettingHelper.SetSwitch(listItemSetting, Config.getEnableExtendedGroupSettingMenu());
        ListItemSettingHelper.SetCheckedChangeListener(listItemSetting, Config::setEnableExtendedGroupSettingMenu);


        separator = createSeparator(context);
        rootLayout.addView(separator);
        headerTitle = createHeaderTitle(context);
        headerTitle.setText("ZCloud");
        rootLayout.addView(headerTitle);
        listItemSetting = ListItemSettingHelper.CreateNew(context);
        rootLayout.addView(listItemSetting);
        ListItemSettingHelper.SetIDTracking(listItemSetting, "");
        ListItemSettingHelper.HideDivider(listItemSetting);
        ListItemSettingHelper.SetTitle(listItemSetting, Utils.IsEnglish() ? "Unlock ZCloud" : "Mở khoá ZCloud");
        ListItemSettingHelper.SetSubtitle(listItemSetting, Utils.IsEnglish() ? "Does not increase My Documents capacity" : "Không tăng dung lượng bộ nhớ My Documents");
        ListItemSettingHelper.SetSwitch(listItemSetting, Config.getUnlockZCloud());
        ListItemSettingHelper.SetCheckedChangeListener(listItemSetting, Config::setUnlockZCloud);


        separator = createSeparator(context);
        rootLayout.addView(separator);
        headerTitle = createHeaderTitle(context);
        headerTitle.setText(Utils.IsEnglish() ? "Backup messages" : "Sao lưu tin nhắn");
        rootLayout.addView(headerTitle);
        listItemSetting = ListItemSettingHelper.CreateNew(context);
        rootLayout.addView(listItemSetting);
        ListItemSettingHelper.SetIDTracking(listItemSetting, "");
        ListItemSettingHelper.HideDivider(listItemSetting);
        ListItemSettingHelper.SetTitle(listItemSetting, Utils.IsEnglish() ? "Restore Google Drive backup options" : "Phục hồi tuỳ chọn sao lưu ảnh bằng Google Drive");
        ListItemSettingHelper.SetSubtitle(listItemSetting, Utils.IsEnglish() ? "Replace the ZCloud backup options" : "Thay thế tuỳ chọn sao lưu bằng ZCloud");
        ListItemSettingHelper.SetSwitch(listItemSetting, Config.getRestoreGoogleDriveBackup());
        ListItemSettingHelper.SetCheckedChangeListener(listItemSetting, Config::setRestoreGoogleDriveBackup);


        separator = createSeparator(context);
        rootLayout.addView(separator);
        headerTitle = createHeaderTitle(context);
        headerTitle.setText(Utils.IsEnglish() ? "Profile" : "Hồ sơ");
        rootLayout.addView(headerTitle);
        listItemSetting = ListItemSettingHelper.CreateNew(context);
        rootLayout.addView(listItemSetting);
        ListItemSettingHelper.SetIDTracking(listItemSetting, "");
        ListItemSettingHelper.HideDivider(listItemSetting);
        ListItemSettingHelper.SetTitle(listItemSetting, Utils.IsEnglish() ? "Restore profile music options" : "Phục hồi tuỳ chọn nhạc nền hồ sơ");
        ListItemSettingHelper.SetSubtitle(listItemSetting, Utils.IsEnglish() ? "Replace the ZStyle profile music options" : "Thay thế tuỳ chọn chọn nhạc nền hồ sơ bằng ZStyle");
        ListItemSettingHelper.SetSwitch(listItemSetting, Config.getRestoreProfileMusic());
        ListItemSettingHelper.SetCheckedChangeListener(listItemSetting, Config::setRestoreProfileMusic);

        separator = createSeparator(context);
        rootLayout.addView(separator);
        headerTitle = createHeaderTitle(context);
        headerTitle.setText(Utils.IsEnglish() ? "Sticker pack" : "Bộ sticker");
        rootLayout.addView(headerTitle);
        listItemSetting = ListItemSettingHelper.CreateNew(context);
        rootLayout.addView(listItemSetting);
        ListItemSettingHelper.SetIDTracking(listItemSetting, "");
        ListItemSettingHelper.HideDivider(listItemSetting);
        ListItemSettingHelper.SetTitle(listItemSetting, Utils.IsEnglish() ? "Allow sharing hidden sticker packs" : "Cho phép chia sẻ bộ sticker ẩn");
        ListItemSettingHelper.SetSwitch(listItemSetting, Config.getEnableShareHiddenStickerPack());
        ListItemSettingHelper.SetCheckedChangeListener(listItemSetting, Config::setEnableShareHiddenStickerPack);

        
        separator = createSeparator(context);
        rootLayout.addView(separator);
        headerTitle = createHeaderTitle(context);
        headerTitle.setText(Utils.IsEnglish() ? "Bottom row" : "Thanh dưới");
        rootLayout.addView(headerTitle);
        listItemSetting = ListItemSettingHelper.CreateNew(context);
        rootLayout.addView(listItemSetting);
        ListItemSettingHelper.SetIDTracking(listItemSetting, "");
        ListItemSettingHelper.ShowDivider(listItemSetting);
        ListItemSettingHelper.SetTitle(listItemSetting, Utils.IsEnglish() ? "Enable bottom row customization" : "Kích hoạt tuỳ chỉnh thanh dưới");
        ListItemSettingHelper.SetSwitch(listItemSetting, Config.getEnableCustomizeBottomRow());
        ListItemSettingHelper.SetCheckedChangeListener(listItemSetting, Config::setEnableCustomizeBottomRow);
        listItemSetting = ListItemSettingHelper.CreateNew(context);
        rootLayout.addView(listItemSetting);
        ListItemSettingHelper.SetIDTracking(listItemSetting, "");
        ListItemSettingHelper.ShowDivider(listItemSetting);
        ListItemSettingHelper.SetTitle(listItemSetting, Utils.IsEnglish() ? "Hide Discovery tab" : "Ẩn tab Khám Phá");
        ListItemSettingHelper.SetSwitch(listItemSetting, Config.getHideDiscoveryTab());
        ListItemSettingHelper.SetCheckedChangeListener(listItemSetting, Config::setHideDiscoveryTab);
        listItemSetting = ListItemSettingHelper.CreateNew(context);
        rootLayout.addView(listItemSetting);
        ListItemSettingHelper.SetIDTracking(listItemSetting, "");
        ListItemSettingHelper.ShowDivider(listItemSetting);
        ListItemSettingHelper.SetTitle(listItemSetting, Utils.IsEnglish() ? "Hide Newsfeed tab" : "Ẩn tab Tường Nhà");
        ListItemSettingHelper.SetSwitch(listItemSetting, Config.getHideNewsFeedTab());
        ListItemSettingHelper.SetCheckedChangeListener(listItemSetting, Config::setHideNewsFeedTab);
        listItemSetting = ListItemSettingHelper.CreateNew(context);
        rootLayout.addView(listItemSetting);
        ListItemSettingHelper.SetIDTracking(listItemSetting, "");
        ListItemSettingHelper.ShowDivider(listItemSetting);
        ListItemSettingHelper.SetTitle(listItemSetting, Utils.IsEnglish() ? "Show Groups tab" : "Hiện tab Nhóm");
        ListItemSettingHelper.SetSwitch(listItemSetting, Config.getShowGroupsTab());
        ListItemSettingHelper.SetCheckedChangeListener(listItemSetting, Config::setShowGroupsTab);
        listItemSetting = ListItemSettingHelper.CreateNew(context);
        rootLayout.addView(listItemSetting);
        ListItemSettingHelper.SetIDTracking(listItemSetting, "");
        ListItemSettingHelper.HideDivider(listItemSetting);
        ListItemSettingHelper.SetTitle(listItemSetting, Utils.IsEnglish() ? "Show More tab" : "Hiện tab Thêm");
        ListItemSettingHelper.SetSwitch(listItemSetting, Config.getShowMoreTab());
        ListItemSettingHelper.SetCheckedChangeListener(listItemSetting, Config::setShowMoreTab);


        separator = createSeparator(context);
        rootLayout.addView(separator);
        headerTitle = createHeaderTitle(context);
        headerTitle.setText(Utils.IsEnglish() ? "Configuration backup & restore" : "Sao lưu & Khôi phục cấu hình");
        rootLayout.addView(headerTitle);

        listItemSetting = ListItemSettingHelper.CreateNew(context);
        rootLayout.addView(listItemSetting);
        ListItemSettingHelper.SetIDTracking(listItemSetting, "");
        ListItemSettingHelper.ShowDivider(listItemSetting);
        ListItemSettingHelper.SetTitle(listItemSetting, Utils.IsEnglish() ? "Export configuration file" : "Xuất tệp cấu hình");
        ListItemSettingHelper.SetSubtitle(listItemSetting, Utils.IsEnglish() ? "Save to Downloads/ZaloXposed" : "Lưu vào thư mục Downloads/ZaloXposed");
        ListItemSettingHelper.SetOnClickListener(listItemSetting, v -> exportConfigFile(context));

        listItemSetting = ListItemSettingHelper.CreateNew(context);
        rootLayout.addView(listItemSetting);
        ListItemSettingHelper.SetIDTracking(listItemSetting, "");
        ListItemSettingHelper.HideDivider(listItemSetting);
        ListItemSettingHelper.SetTitle(listItemSetting, Utils.IsEnglish() ? "Import configuration from file" : "Nhập cấu hình từ tệp");
        ListItemSettingHelper.SetSubtitle(listItemSetting, Utils.IsEnglish() ? "Choose a JSON file" : "Chọn tệp JSON từ bộ nhớ");
        ListItemSettingHelper.SetOnClickListener(listItemSetting, v -> openFilePickerForImport(context));


        Object restartButton = ZButtonHelper.CreateNew(context);
        rootLayout.addView((View)restartButton);
        ZButtonHelper.SetText(restartButton, Utils.IsEnglish() ? "Restart app" : "Khởi động lại ứng dụng");
        ZButtonHelper.SetOnClickListener(restartButton, v -> restartApp(context));
        LinearLayout.LayoutParams restartLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        int pad16 = dp(context, 16);
        restartLp.setMargins(pad16, pad16, pad16, 0);
        ((View)restartButton).setLayoutParams(restartLp);


        for (int i = 0; i < 5; i++)
        {
            separator = createSeparator(context);
            rootLayout.addView(separator);
        }
    }

    private boolean earlyHooksInstalled = false;

    public void hookEarly()
    {
        sInstance = this;
        if (earlyHooksInstalled || isDryRun())
            return;
        earlyHooksInstalled = true;
        hookActivityForFilePicker();
        ResourceHook.map(CUSTOM_DRAWABLE_ID, "extension_24px", "zds_oic_premium_crown_color_24");
        try { ListItemSettingHelper.Init(classLoader); } catch (Throwable t) { Logger.e("ListItemSettingHelper init skipped", t); }
        try { ZButtonHelper.Init(classLoader); } catch (Throwable t) { Logger.e("ZButtonHelper init skipped", t); }
    }

    @Override
    public void hook() throws Throwable
    {
        hookEarly();
        TabMeSettingItemHelper.Init(this::requireBridge, classLoader, isDryRun());
        hookTabMeView();
        hookSettingPrivateView();
        List<Method> fullZinsMethods = cachedMethods("hook.settings.tabMeFullZins", b -> b.findMethod(FindMethod.create()
            .matcher(MethodMatcher.create()
                .declaredClass("com.zing.zalo.ui.maintab.me.TabMeView")
                .modifiers(Modifier.PUBLIC | Modifier.FINAL)
                .returnType("boolean")
                .addUsingString("features@tabme@fullzins@enable", StringMatchType.Equals)
                .addUsingNumber(0)
                .addUsingNumber(1)
            )));
        if (fullZinsMethods.isEmpty())
        {
            Logger.e("Target method not found 5");
            return;
        }
        for (Method method : fullZinsMethods)
        {
            Logger.i("Hooking: " + method);
            module.hook(method).setPriority(10).intercept(chain -> false);
        }
    }

    private void exportConfigFile(Context context)
    {
        showSelectiveExportDialog(context);
    }

    @SuppressLint("SetTextI18n")
    private void showSelectiveExportDialog(Context context)
    {
        if (context == null) return;
        boolean en = Utils.IsEnglish();
        DisplayMetrics dm = context.getResources().getDisplayMetrics();
        int sheetWidth = dm.widthPixels - LiquidGlassKit.dpInt(context, 22);

        Dialog dialog = new Dialog(context);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        int padH = LiquidGlassKit.dpInt(context, 16);
        root.setPadding(padH, LiquidGlassKit.dpInt(context, 14), padH, LiquidGlassKit.dpInt(context, 16));
        root.setMinimumWidth(sheetWidth);
        root.setBackground(LiquidGlassKit.createSheetSurface(context, 26f));

        Runnable dismissSheet = () ->
            MotionKit.animateSheetDismiss(dialog, root, LiquidGlassKit.DEFAULT_SHEET_BLUR_RADIUS);

        TextView title = new TextView(context);
        title.setText(en ? "Export Configuration" : "Xuất cấu hình chọn lọc");
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17.5f);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        title.setTextColor(LiquidGlassKit.textPrimary(context));
        root.addView(title);

        TextView sub = new TextView(context);
        sub.setText(en
            ? "Choose scope & optional AES-256-GCM password encryption"
            : "Chọn nhóm cấu hình & đặt mật khẩu mã hoá AES-256-GCM (tuỳ chọn)");
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        sub.setTextColor(LiquidGlassKit.textSecondary(context));
        sub.setPadding(0, LiquidGlassKit.dpInt(context, 4), 0, LiquidGlassKit.dpInt(context, 12));
        root.addView(sub);

        final String[] scopes = {
            Config.SCOPE_ALL, Config.SCOPE_APPEARANCE, Config.SCOPE_VOICE_DSP, Config.SCOPE_PRIVACY_CHAT
        };
        final String[] scopeNames = en
            ? new String[]{"All Settings", "Visual & Glass", "Voice DSP", "Privacy & Chat"}
            : new String[]{"Tất cả", "Giao diện & Kính", "Voice DSP", "Chat & Riêng tư"};
        final int[] chosenIdx = {0};

        android.widget.HorizontalScrollView hsv = new android.widget.HorizontalScrollView(context);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout pillRow = new LinearLayout(context);
        pillRow.setOrientation(LinearLayout.HORIZONTAL);
        final TextView[] pills = new TextView[scopes.length];
        for (int i = 0; i < scopes.length; i++)
        {
            final int idx = i;
            TextView pill = new TextView(context);
            pill.setText(scopeNames[i]);
            pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.2f);
            pill.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            pill.setClickable(true);
            pill.setPadding(
                LiquidGlassKit.dpInt(context, 12), LiquidGlassKit.dpInt(context, 7),
                LiquidGlassKit.dpInt(context, 12), LiquidGlassKit.dpInt(context, 7));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = LiquidGlassKit.dpInt(context, 6);
            pill.setLayoutParams(lp);
            MotionKit.attachLiquidPress(pill, 0.92f, true);
            pill.setOnClickListener(v ->
            {
                chosenIdx[0] = idx;
                for (int j = 0; j < pills.length; j++)
                {
                    boolean sel = (j == idx);
                    pills[j].setBackground(sel
                        ? LiquidGlassKit.createAccentPill(context, 13f)
                        : LiquidGlassKit.createPillSurface(context, false));
                    pills[j].setTextColor(sel ? Color.WHITE : LiquidGlassKit.textPrimary(context));
                }
            });
            pills[i] = pill;
            pillRow.addView(pill);
        }
        pills[0].callOnClick();
        hsv.addView(pillRow);
        root.addView(hsv);

        android.widget.EditText passEt = new android.widget.EditText(context);
        passEt.setHint(en ? "Optional password (6+ chars for AES-256-GCM)" : "Mật khẩu mã hoá tuỳ chọn (≥ 6 ký tự, để trống = JSON)");
        passEt.setHintTextColor(LiquidGlassKit.textTertiary(context));
        passEt.setTextColor(LiquidGlassKit.textPrimary(context));
        passEt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        passEt.setSingleLine(true);
        passEt.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        passEt.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        passEt.setBackground(LiquidGlassKit.createInputSurface(context, 13f));
        passEt.setPadding(
            LiquidGlassKit.dpInt(context, 12), LiquidGlassKit.dpInt(context, 10),
            LiquidGlassKit.dpInt(context, 12), LiquidGlassKit.dpInt(context, 10));
        LinearLayout.LayoutParams passLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        passLp.topMargin = LiquidGlassKit.dpInt(context, 12);
        passEt.setLayoutParams(passLp);
        root.addView(passEt);

        LinearLayout footer = new LinearLayout(context);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setPadding(0, LiquidGlassKit.dpInt(context, 14), 0, 0);

        TextView cancelBtn = new TextView(context);
        cancelBtn.setText(en ? "Cancel" : "Huỷ");
        cancelBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        cancelBtn.setTextColor(LiquidGlassKit.textSecondary(context));
        cancelBtn.setGravity(Gravity.CENTER);
        cancelBtn.setClickable(true);
        cancelBtn.setBackground(LiquidGlassKit.createCardSurface(context, 14f, false));
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, LiquidGlassKit.dpInt(context, 42), 1f);
        cLp.rightMargin = LiquidGlassKit.dpInt(context, 6);
        cancelBtn.setLayoutParams(cLp);
        cancelBtn.setOnClickListener(v -> dismissSheet.run());
        footer.addView(cancelBtn);

        TextView okBtn = new TextView(context);
        okBtn.setText(en ? "Export" : "Xuất tệp");
        okBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        okBtn.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        okBtn.setTextColor(Color.WHITE);
        okBtn.setGravity(Gravity.CENTER);
        okBtn.setClickable(true);
        okBtn.setBackground(LiquidGlassKit.createAccentPill(context, 14f));
        okBtn.setLayoutParams(new LinearLayout.LayoutParams(0, LiquidGlassKit.dpInt(context, 42), 1f));
        okBtn.setOnClickListener(v ->
        {
            String scope = scopes[chosenIdx[0]];
            String passStr = passEt.getText() != null ? passEt.getText().toString() : "";
            if (!passStr.isEmpty() && passStr.length() < io.github.electroheavenvn.zaloxposed.utilities.EncryptedBackupHelper.MIN_PASSPHRASE_LENGTH)
            {
                Toast.makeText(context,
                    en ? "Password must be at least 6 characters (or leave empty)"
                       : "Mật khẩu mã hoá cần ít nhất 6 ký tự (hoặc để trống)",
                    Toast.LENGTH_SHORT).show();
                return;
            }
            char[] passChars = passStr.isEmpty() ? null : passStr.toCharArray();
            dismissSheet.run();
            new Thread(() -> writeExportedBackup(context, scope, passChars), "zxp-config-export").start();
        });
        footer.addView(okBtn);
        root.addView(footer);

        dialog.setCanceledOnTouchOutside(true);
        dialog.setContentView(root);
        if (dialog.getWindow() != null)
        {
            dialog.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        }
        LiquidGlassKit.showFloatingGlassSheetSafely(dialog, root);
    }

    private void writeExportedBackup(Context context, String scope, char[] passphrase)
    {
        try
        {
            boolean encrypted = (passphrase != null && passphrase.length >= io.github.electroheavenvn.zaloxposed.utilities.EncryptedBackupHelper.MIN_PASSPHRASE_LENGTH);
            String payload = Config.exportJsonRedacted(scope);
            if (encrypted)
            {
                payload = io.github.electroheavenvn.zaloxposed.utilities.EncryptedBackupHelper.encryptToEnvelope(payload, passphrase);
                java.util.Arrays.fill(passphrase, '\0');
                if (payload == null)
                {
                    new Handler(Looper.getMainLooper()).post(() ->
                        Toast.makeText(context, Utils.IsEnglish() ? "Encryption failed!" : "Mã hoá tệp thất bại!", Toast.LENGTH_SHORT).show());
                    return;
                }
            }

            String suffix = Config.SCOPE_ALL.equals(scope) ? "" : ("_" + scope);
            String ext = encrypted ? ".zxenc" : ".json";
            String fileName = "zaloxpose_config" + suffix + ext;
            boolean success = false;
            String exportedPath = "";
            byte[] bytes = payload.getBytes(java.nio.charset.StandardCharsets.UTF_8);

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            {
                ContentResolver resolver = context.getContentResolver();
                Uri collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI;
                String relativePath = android.os.Environment.DIRECTORY_DOWNLOADS + "/zaloXpose/";
                try
                {
                    String selection = MediaStore.MediaColumns.DISPLAY_NAME + " = ?";
                    resolver.delete(collection, selection, new String[]{fileName});
                }
                catch (Exception ignored) { }
                android.content.ContentValues contentValues = new android.content.ContentValues();
                contentValues.put(MediaStore.MediaColumns.DISPLAY_NAME, fileName);
                contentValues.put(MediaStore.MediaColumns.MIME_TYPE, "application/json");
                contentValues.put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath);
                Uri uri = resolver.insert(collection, contentValues);
                if (uri != null)
                {
                    try (java.io.OutputStream os = resolver.openOutputStream(uri, "rwt"))
                    {
                        if (os != null)
                        {
                            os.write(bytes);
                            os.flush();
                            success = true;
                            exportedPath = "Download/zaloXpose/" + fileName;
                        }
                    }
                }
            }
            if (!success)
            {
                File downloadDir = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS);
                File exportDir = new File(downloadDir, "zaloXpose");
                if (!exportDir.exists()) exportDir.mkdirs();
                File targetFile = new File(exportDir, fileName);
                try (java.io.FileOutputStream fos = new java.io.FileOutputStream(targetFile, false))
                {
                    fos.write(bytes);
                    fos.flush();
                    success = true;
                    exportedPath = targetFile.getAbsolutePath();
                }
            }
            boolean finalSuccess = success;
            String finalPath = exportedPath;
            new Handler(Looper.getMainLooper()).post(() ->
            {
                if (finalSuccess)
                    Toast.makeText(context,
                        Utils.IsEnglish()
                            ? (encrypted ? "Encrypted backup saved: " : "Exported config to: ") + finalPath
                            : (encrypted ? "Đã xuất bản sao lưu mã hoá AES-256: " : "Đã xuất cấu hình ra: ") + finalPath,
                        Toast.LENGTH_LONG).show();
                else
                    Toast.makeText(context, Utils.IsEnglish() ? "Export failed (permission denied)!" : "Xuất cấu hình thất bại (không có quyền bộ nhớ)!", Toast.LENGTH_SHORT).show();
            });
        }
        catch (Exception e)
        {
            Logger.e("writeExportedBackup failed", e);
        }
    }

    private void openFilePickerForImport(Context context)
    {
        try
        {
            Activity activity = null;
            Context ctx = context;
            while (ctx instanceof ContextWrapper)
            {
                if (ctx instanceof Activity)
                {
                    activity = (Activity)ctx;
                    break;
                }
                ctx = ((ContextWrapper)ctx).getBaseContext();
            }
            if (activity == null)
            {
                new Handler(Looper.getMainLooper()).post(() ->
                {
                    Toast.makeText(context, Utils.IsEnglish() ? "Cannot find activity to open file picker!" : "Không tìm thấy Activity để mở trình chọn file!", Toast.LENGTH_SHORT).show();
                });
                return;
            }
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            String[] extraMimeTypes = new String[]{"application/json", "text/*"};
            intent.putExtra(Intent.EXTRA_MIME_TYPES, extraMimeTypes);
            activity.startActivityForResult(intent, REQUEST_CODE_IMPORT_CONFIG);
        }
        catch (Exception e)
        {
            Logger.e(e);
            try
            {
                // Fallback to direct ACTION_GET_CONTENT
                if (context instanceof Activity)
                {
                    Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
                    intent.setType("*/*");
                    ((Activity)context).startActivityForResult(intent, REQUEST_CODE_IMPORT_CONFIG);
                }
            }
            catch (Exception ex)
            {
                Logger.e(ex);
            }
        }
    }

    private void hookActivityForFilePicker()
    {
        try
        {
            Method onActivityResultMethod = Activity.class.getDeclaredMethod("onActivityResult", int.class, int.class, Intent.class);
            Logger.i("Hooking: " + onActivityResultMethod);
            module.hook(onActivityResultMethod).setPriority(10).intercept(chain ->
            {
                int requestCode = (int)chain.getArg(0);
                if (requestCode == REQUEST_CODE_IMPORT_CONFIG)
                {
                    int resultCode = (int)chain.getArg(1);
                    Intent data = (Intent)chain.getArg(2);
                    Activity activity = (Activity)chain.getThisObject();
                    if (resultCode == Activity.RESULT_OK && data != null && data.getData() != null)
                        handleImportUri(activity, data.getData());
                    return null;
                }
                if (requestCode == REQUEST_CODE_PICK_BACKGROUND)
                {
                    int resultCode = (int)chain.getArg(1);
                    Intent data = (Intent)chain.getArg(2);
                    Activity activity = (Activity)chain.getThisObject();
                    if (resultCode == Activity.RESULT_OK && data != null && data.getData() != null)
                        handleBackgroundUri(activity, data.getData());
                    return null;
                }
                if (requestCode == io.github.electroheavenvn.zaloxposed.hooks.ui.StickerStudioSheet.REQUEST_CODE_PICK_STICKER_PHOTO
                    || requestCode == io.github.electroheavenvn.zaloxposed.hooks.ui.StickerStudioSheet.REQUEST_CODE_PICK_STICKER_VIDEO)
                {
                    int resultCode = (int)chain.getArg(1);
                    Intent data = (Intent)chain.getArg(2);
                    Activity activity = (Activity)chain.getThisObject();
                    if (resultCode == Activity.RESULT_OK && data != null && data.getData() != null
                        && isAllowedContentUri(activity, data.getData()))
                    {
                        boolean isVid = (requestCode == io.github.electroheavenvn.zaloxposed.hooks.ui.StickerStudioSheet.REQUEST_CODE_PICK_STICKER_VIDEO);
                        io.github.electroheavenvn.zaloxposed.hooks.ui.StickerStudioSheet.handlePickedMedia(activity, data.getData(), isVid);
                    }
                    return null;
                }
                if (requestCode == io.github.electroheavenvn.zaloxposed.hooks.ui.FontInjectHook.REQUEST_CODE_PICK_CUSTOM_FONT)
                {
                    int resultCode = (int)chain.getArg(1);
                    Intent data = (Intent)chain.getArg(2);
                    Activity activity = (Activity)chain.getThisObject();
                    if (resultCode == Activity.RESULT_OK && data != null && data.getData() != null
                        && isAllowedContentUri(activity, data.getData()))
                    {
                        io.github.electroheavenvn.zaloxposed.hooks.ui.FontInjectHook.handlePickedFont(activity, data.getData());
                    }
                    return null;
                }
                return chain.proceed();
            });

            Method onResumeMethod = Activity.class.getDeclaredMethod("onResume");
            module.hook(onResumeMethod).setPriority(5).intercept(chain ->
            {
                Object res = chain.proceed();
                if (chain.getThisObject() instanceof Activity act)
                {
                    lastResumedActivity = new java.lang.ref.WeakReference<>(act);
                    io.github.electroheavenvn.zaloxposed.hooks.ui.LiquidGlassUIHook.onActivityResumed(act);
                    io.github.electroheavenvn.zaloxposed.utilities.ModUpdateChecker.checkOnStartup(act);
                    attachSettingGearLongPress(act);
                }
                return res;
            });
        }
        catch (Exception e)
        {
            Logger.e(e);
        }
    }

    public static boolean isAllowedUriParts(String scheme, String authority, String selfPkg)
    {
        if (!"content".equalsIgnoreCase(scheme))
            return false;
        if (authority == null || authority.trim().isEmpty())
            return false;
        String authHost = authority.trim().toLowerCase(java.util.Locale.ROOT);
        // Strip multi-user prefix (e.g. "0@com.zing.zalo.provider") and optional port before host comparison
        int at = authHost.lastIndexOf('@');
        if (at >= 0) authHost = authHost.substring(at + 1);
        int colon = authHost.indexOf(':');
        if (colon >= 0) authHost = authHost.substring(0, colon);
        if (authHost.isEmpty())
            return false;
        if (selfPkg != null && !selfPkg.trim().isEmpty())
        {
            String pkgLow = selfPkg.trim().toLowerCase(java.util.Locale.ROOT);
            if (authHost.equals(pkgLow) || authHost.startsWith(pkgLow + "."))
                return false;
        }
        return true;
    }

    private static boolean isAllowedContentUri(Context context, Uri uri)
    {
        if (uri == null) return false;
        String selfPkg = context != null ? context.getPackageName() : "";
        if (!isAllowedUriParts(uri.getScheme(), uri.getAuthority(), selfPkg))
            return false;
        if (context != null && !selfPkg.isEmpty())
        {
            try
            {
                String host = uri.getHost();
                if (host != null && !host.isEmpty())
                {
                    android.content.pm.ProviderInfo pi = context.getPackageManager().resolveContentProvider(host, 0);
                    if (pi != null && selfPkg.equalsIgnoreCase(pi.packageName))
                        return false;
                }
            }
            catch (Throwable ignored) {}
        }
        return true;
    }

    private void handleImportUri(Context context, Uri uri)
    {
        try
        {
            if (!isAllowedContentUri(context, uri))
            {
                new Handler(Looper.getMainLooper()).post(() ->
                    Toast.makeText(context, Utils.IsEnglish() ? "Invalid or unsupported file URI." : "Định dạng URI tệp không hợp lệ!", Toast.LENGTH_SHORT).show()
                );
                return;
            }
            String rawContent = null;
            try (java.io.InputStream inputStream = context.getContentResolver().openInputStream(uri))
            {
                if (inputStream != null)
                {
                    java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream();
                    byte[] buf = new byte[4096];
                    int total = 0;
                    int n;
                    while ((n = inputStream.read(buf)) != -1)
                    {
                        total += n;
                        if (total > Config.MAX_CONFIG_BYTES)
                        {
                            rawContent = null;
                            break;
                        }
                        baos.write(buf, 0, n);
                    }
                    if (total <= Config.MAX_CONFIG_BYTES)
                    {
                        rawContent = baos.toString(java.nio.charset.StandardCharsets.UTF_8.name());
                    }
                }
            }
            if (rawContent == null || rawContent.trim().isEmpty())
            {
                new Handler(Looper.getMainLooper()).post(() ->
                    Toast.makeText(context, Utils.IsEnglish() ? "Failed to read configuration file!" : "Không thể đọc tệp cấu hình!", Toast.LENGTH_SHORT).show());
                return;
            }
            if (io.github.electroheavenvn.zaloxposed.utilities.EncryptedBackupHelper.isEncryptedEnvelope(rawContent))
            {
                final String encryptedEnvelope = rawContent;
                new Handler(Looper.getMainLooper()).post(() -> promptDecryptAndImport(context, encryptedEnvelope));
                return;
            }
            boolean finalSuccess = Config.importFromJsonString(rawContent, null);
            new Handler(Looper.getMainLooper()).post(() ->
            {
                if (finalSuccess)
                    Toast.makeText(context, Utils.IsEnglish() ? "Configuration imported successfully, restart app to apply." : "Đã nhập cấu hình, khởi động lại app để áp dụng.", Toast.LENGTH_LONG).show();
                else
                    Toast.makeText(context, Utils.IsEnglish() ? "Failed to read or parse configuration file!" : "Không thể đọc tệp hoặc định dạng JSON không hợp lệ!", Toast.LENGTH_SHORT).show();
            });
        }
        catch (Exception e)
        {
            Logger.e("handleImportUri failed", e);
            new Handler(Looper.getMainLooper()).post(() ->
            {
                Toast.makeText(context, Utils.IsEnglish() ? "Error importing configuration file." : "Lỗi khi nhập tệp cấu hình!", Toast.LENGTH_SHORT).show();
            });
        }
    }

    @SuppressLint("SetTextI18n")
    private void promptDecryptAndImport(Context context, String envelopeJson)
    {
        boolean en = Utils.IsEnglish();
        DisplayMetrics dm = context.getResources().getDisplayMetrics();
        int sheetWidth = dm.widthPixels - LiquidGlassKit.dpInt(context, 24);

        Dialog dialog = new Dialog(context);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        int padH = LiquidGlassKit.dpInt(context, 16);
        root.setPadding(padH, LiquidGlassKit.dpInt(context, 14), padH, LiquidGlassKit.dpInt(context, 16));
        root.setMinimumWidth(sheetWidth);
        root.setBackground(LiquidGlassKit.createSheetSurface(context, 26f));

        Runnable dismissSheet = () ->
            MotionKit.animateSheetDismiss(dialog, root, LiquidGlassKit.DEFAULT_SHEET_BLUR_RADIUS);

        TextView title = new TextView(context);
        title.setText(en ? "Decrypt Backup (AES-256-GCM)" : "Giải mã tệp sao lưu (AES-256-GCM)");
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        title.setTextColor(LiquidGlassKit.textPrimary(context));
        root.addView(title);

        android.widget.EditText passEt = new android.widget.EditText(context);
        passEt.setHint(en ? "Enter backup password..." : "Nhập mật khẩu giải mã...");
        passEt.setHintTextColor(LiquidGlassKit.textTertiary(context));
        passEt.setTextColor(LiquidGlassKit.textPrimary(context));
        passEt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        passEt.setSingleLine(true);
        passEt.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        passEt.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        passEt.setBackground(LiquidGlassKit.createInputSurface(context, 13f));
        passEt.setPadding(
            LiquidGlassKit.dpInt(context, 12), LiquidGlassKit.dpInt(context, 10),
            LiquidGlassKit.dpInt(context, 12), LiquidGlassKit.dpInt(context, 10));
        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pLp.topMargin = LiquidGlassKit.dpInt(context, 12);
        passEt.setLayoutParams(pLp);
        root.addView(passEt);

        LinearLayout footer = new LinearLayout(context);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setPadding(0, LiquidGlassKit.dpInt(context, 14), 0, 0);

        TextView cancelBtn = new TextView(context);
        cancelBtn.setText(en ? "Cancel" : "Huỷ");
        cancelBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        cancelBtn.setTextColor(LiquidGlassKit.textSecondary(context));
        cancelBtn.setGravity(Gravity.CENTER);
        cancelBtn.setClickable(true);
        cancelBtn.setBackground(LiquidGlassKit.createCardSurface(context, 14f, false));
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, LiquidGlassKit.dpInt(context, 42), 1f);
        cLp.rightMargin = LiquidGlassKit.dpInt(context, 6);
        cancelBtn.setLayoutParams(cLp);
        cancelBtn.setOnClickListener(v -> dismissSheet.run());
        footer.addView(cancelBtn);

        TextView unlockBtn = new TextView(context);
        unlockBtn.setText(en ? "Decrypt & Import" : "Giải mã & Nhập");
        unlockBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        unlockBtn.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        unlockBtn.setTextColor(Color.WHITE);
        unlockBtn.setGravity(Gravity.CENTER);
        unlockBtn.setClickable(true);
        unlockBtn.setBackground(LiquidGlassKit.createAccentPill(context, 14f));
        unlockBtn.setLayoutParams(new LinearLayout.LayoutParams(0, LiquidGlassKit.dpInt(context, 42), 1f));
        unlockBtn.setOnClickListener(v ->
        {
            char[] pass = passEt.getText() != null ? passEt.getText().toString().toCharArray() : new char[0];
            new Thread(() ->
            {
                String plain = io.github.electroheavenvn.zaloxposed.utilities.EncryptedBackupHelper.decryptEnvelope(envelopeJson, pass);
                java.util.Arrays.fill(pass, '\0');
                boolean ok = (plain != null) && Config.importFromJsonString(plain, null);
                new Handler(Looper.getMainLooper()).post(() ->
                {
                    if (ok)
                    {
                        dismissSheet.run();
                        Toast.makeText(context,
                            en ? "Encrypted backup restored! Restart Zalo to apply."
                               : "Đã giải mã & khôi phục cấu hình! Khởi động lại Zalo để áp dụng.",
                            Toast.LENGTH_LONG).show();
                    }
                    else
                    {
                        Toast.makeText(context,
                            en ? "Wrong password or corrupted backup file!"
                               : "Sai mật khẩu hoặc tệp sao lưu bị hỏng!",
                            Toast.LENGTH_SHORT).show();
                    }
                });
            }, "zxp-config-decrypt").start();
        });
        footer.addView(unlockBtn);
        root.addView(footer);

        dialog.setCanceledOnTouchOutside(true);
        dialog.setContentView(root);
        if (dialog.getWindow() != null)
        {
            dialog.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        }
        LiquidGlassKit.showFloatingGlassSheetSafely(dialog, root);
    }

    private Activity getActivity(Context context)
    {
        Context ctx = context;
        while (ctx instanceof ContextWrapper)
        {
            if (ctx instanceof Activity)
                return (Activity)ctx;
            ctx = ((ContextWrapper)ctx).getBaseContext();
        }
        return null;
    }

    private void launchImagePicker(Context context)
    {
        Activity activity = getActivity(context);
        if (activity == null)
        {
            new Handler(Looper.getMainLooper()).post(() ->
                Toast.makeText(context, Utils.IsEnglish() ? "Cannot find activity to pick image!" : "Không tìm thấy Activity để chọn ảnh!", Toast.LENGTH_SHORT).show()
            );
            return;
        }

        try
        {
            Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
            intent.setType("image/*");
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            activity.startActivityForResult(intent, REQUEST_CODE_PICK_BACKGROUND);
        }
        catch (Throwable t)
        {
            Logger.e(t);
            try
            {
                Intent intent = new Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI);
                activity.startActivityForResult(intent, REQUEST_CODE_PICK_BACKGROUND);
            }
            catch (Throwable ex)
            {
                Logger.e(ex);
            }
        }
    }

    private void handleBackgroundUri(Context context, Uri uri)
    {
        try
        {
            if (!isAllowedContentUri(context, uri))
            {
                new Handler(Looper.getMainLooper()).post(() ->
                    Toast.makeText(context, Utils.IsEnglish() ? "Failed to save wallpaper!" : "Không thể lưu hình nền!", Toast.LENGTH_SHORT).show()
                );
                return;
            }
            Context appCtx = context.getApplicationContext() != null ? context.getApplicationContext() : context;
            new Thread(() ->
            {
                boolean success = CustomBackgroundHook.saveCustomBackground(appCtx, uri);
                new Handler(Looper.getMainLooper()).post(() ->
                {
                    if (success)
                    {
                        Config.setEnableBackground(true);
                        CustomBackgroundHook.reloadBackground(context);
                        Toast.makeText(context, Utils.IsEnglish() ? "Custom wallpaper applied!" : "Đã cài đặt hình nền ứng dụng thành công!", Toast.LENGTH_SHORT).show();
                    }
                    else
                    {
                        Toast.makeText(context, Utils.IsEnglish() ? "Failed to save wallpaper!" : "Không thể lưu hình nền!", Toast.LENGTH_SHORT).show();
                    }
                });
            }, "zxp-bg-save").start();
        }
        catch (Throwable t)
        {
            Logger.e(t);
        }
    }

    private void showOpacityDialog(Context context, RelativeLayout settingItem)
    {
        Activity activity = getActivity(context);
        if (activity == null) return;

        final String[] options = new String[]{
            Utils.IsEnglish() ? "15% - Very subtle" : "15% - Mờ nhẹ",
            Utils.IsEnglish() ? "25% - Subtle (Default)" : "25% - Vừa phải (Mặc định)",
            Utils.IsEnglish() ? "40% - Moderate" : "40% - Khá rõ",
            Utils.IsEnglish() ? "60% - Vibrant" : "60% - Đậm nét",
            Utils.IsEnglish() ? "85% - Strong" : "85% - Rất đậm"
        };
        final float[] values = new float[]{0.15f, 0.25f, 0.40f, 0.60f, 0.85f};

        float current = Config.getBackgroundOpacity();
        int selected = 1;
        for (int i = 0; i < values.length; i++)
        {
            if (Math.abs(current - values[i]) < 0.05f)
            {
                selected = i;
                break;
            }
        }

        showGlassOptionSheet(
            activity,
            Utils.IsEnglish() ? "Wallpaper opacity" : "Độ mờ ảnh nền",
            options,
            selected,
            which ->
            {
                Config.setBackgroundOpacity(values[which]);
                CustomBackgroundHook.reloadBackground(context);
                try
                {
                    ListItemSettingHelper.SetSubtitle(settingItem, (int)(values[which] * 100) + "%");
                }
                catch (Exception ignored) {}
            }
        );
    }

    private void resetCustomBackground(Context context)
    {
        File customFile = new File(context.getFilesDir(), "custom_app_bg.png");
        if (customFile.exists())
        {
            customFile.delete();
            CustomBackgroundHook.reloadBackground(context);
            Toast.makeText(context, Utils.IsEnglish() ? "Custom wallpaper removed!" : "Đã xoá ảnh nền tuỳ chỉnh!", Toast.LENGTH_SHORT).show();
        }
        else
        {
            Toast.makeText(context, Utils.IsEnglish() ? "No custom wallpaper set" : "Chưa cài ảnh nền tuỳ chỉnh nào", Toast.LENGTH_SHORT).show();
        }
    }

    private void restartApp(Context context)
    {
        try
        {
            Config.flushSync();
            Intent intent = context.getPackageManager().getLaunchIntentForPackage(context.getPackageName());
            if (intent == null)
                return;
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            context.startActivity(intent);
            Activity act = getActivity(context);
            if (act != null && !act.isFinishing())
                act.finish();
            // Give ATMS enough time to dispatch the relaunch intent before exiting the process
            new Handler(Looper.getMainLooper()).postDelayed(() -> Runtime.getRuntime().exit(0), 350);
        }
        catch (Exception e)
        {
            Logger.e(e);
        }
    }

    @SuppressLint("PrivateApi")
    @SuppressWarnings("unchecked")
    private void hookTabMeView() throws Exception
    {
        Method cachedGetItem = io.github.electroheavenvn.zaloxposed.utilities.HookDescriptorCache.getCachedMethod("tabMe.getItemList", classLoader);
        Method method;
        if (cachedGetItem != null)
        {
            method = cachedGetItem;
        }
        else
        {
            List<Method> itemListMethods = cachedMethods("hook.settings.tabMeItemList", b -> b.findMethod(FindMethod.create()
                .matcher(MethodMatcher.create()
                    .declaredClass("com.zing.zalo.ui.maintab.me.TabMeView")
                    .modifiers(Modifier.STATIC)
                    .returnType("java.util.ArrayList")
                    .addUsingString("tab_me_privacy", StringMatchType.Equals)
                    .addUsingString("tab_me_tool_storage", StringMatchType.Equals)
                    .addUsingString("tab_me_account_and_security", StringMatchType.Equals)
                    .addUsingString("tab_me_business_tools", StringMatchType.Equals)
                )));
            if (itemListMethods.isEmpty())
            {
                Logger.e("Target method not found 1");
                return;
            }
            method = itemListMethods.get(0);
        }
        Logger.i("Hooking: " + method);
        module.hook(method).setPriority(10).intercept(chain ->
        {
            Object result = chain.proceed();
            if (!(result instanceof ArrayList))
                return result;
            try
            {
                Object separatorItem = null;
                int fallbackIconId = 0;
                ArrayList<Object> items = (ArrayList<Object>)result;
                if (items.size() > 1 && items.get(1) != null && !items.get(1).toString().contains("SettingData(id="))
                {
                    try { separatorItem = Utils.Clone(items.get(1)); } catch (Throwable ignored) {}
                }
                for (int i = items.size() - 1; i >= 0; i--)
                {
                    Object item = items.get(i);
                    if (item == null) continue;
                    String s = item.toString();
                    if (s.contains(CUSTOM_ITEM_MARKER))
                        return items;
                    if (fallbackIconId == 0 && s.contains("SettingData(id="))
                    {
                        try
                        {
                            int id = TabMeSettingItemHelper.GetIcon(item);
                            if (id > 0) fallbackIconId = id;
                        }
                        catch (Throwable ignored) {}
                    }
                    if (separatorItem == null && !s.contains("SettingData(id="))
                    {
                        try
                        {
                            separatorItem = Utils.Clone(item);
                        }
                        catch (Throwable ignored)
                        {
                            // Cosmetic separator clone failure must never block inserting the zaloXpose entry
                        }
                    }
                }
                int iconResId = resolveControlCenterIconId(fallbackIconId);
                Object customItem = TabMeSettingItemHelper.CreateNew(SettingItemID.PRIVACY, iconResId, "zaloXpose");
                TabMeSettingItemHelper.SetDescription(customItem, "by Cale Nguy3n");
                TabMeSettingItemHelper.SetTracking(customItem, CUSTOM_ITEM_MARKER);
                int insertAt = Math.min(2, items.size());
                items.add(insertAt, customItem);
                if (separatorItem != null)
                    items.add(insertAt + 1, separatorItem);
                return items;
            }
            catch (Throwable t)
            {
                Logger.e(t);
            }
            return result;
        });

        List<Method> clickMethods = cachedMethods("hook.settings.tabMeClick", b -> b.findMethod(FindMethod.create()
            .matcher(MethodMatcher.create()
                .modifiers(Modifier.PUBLIC)
                .paramCount(1)
                .returnType("void")
                .addUsingString("STR_SOURCE_START_VIEW", StringMatchType.Equals)
                .addUsingString("EXTRA_FEATURE_ID", StringMatchType.Equals)
                .addUsingString("features@business_account@zinstant@business_tool@enable", StringMatchType.Equals)
                .addUsingString("EXTRA_SOURCE_OPEN_MA", StringMatchType.Equals)
                .addUsingString("features@business_account@item_promotion@open_action@action_name", StringMatchType.Equals)
                .addUsingString("tab_me_open_item", StringMatchType.Equals)
            )));
        if (clickMethods.isEmpty())
        {
            Logger.e("Target onClick method not found");
            return;
        }
        method = clickMethods.get(0);
        Logger.i("Hooking: " + method);
        module.hook(method).setPriority(10).intercept(chain ->
        {
            Object tabMeItem = chain.getArg(0);
            if (tabMeItem == null)
                return chain.proceed();
            try
            {
                boolean isCustom = CUSTOM_ITEM_MARKER.equals(TabMeSettingItemHelper.GetTracking(tabMeItem))
                    || "zaloXpose".equals(TabMeSettingItemHelper.GetTitle(tabMeItem));
                if (isCustom)
                {
                    Activity hostActivity = resolveHostActivity(chain.getThisObject());
                    boolean lockRequired = Config.getAppLockEnabled() && Config.getAppLockProtectControlCenter();
                    if (hostActivity != null && !hostActivity.isFinishing())
                    {
                        isOpenZaloXposedSettings1 = isOpenZaloXposedSettings2 = false;
                        Runnable openControlCenter = () -> ZaloXposeControlCenter.show(hostActivity, createControlCenterCallbacks());
                        new Handler(Looper.getMainLooper()).post(() ->
                        {
                            if (lockRequired)
                                SecurityLockHelper.requireUnlock(hostActivity, openControlCenter);
                            else
                                openControlCenter.run();
                        });
                        return null;
                    }
                    if (lockRequired)
                    {
                        isOpenZaloXposedSettings1 = isOpenZaloXposedSettings2 = false;
                        return null;
                    }
                }
                isOpenZaloXposedSettings1 = isOpenZaloXposedSettings2 = isCustom;
            }
            catch (Throwable t)
            {
                Logger.e(t);
            }
            return chain.proceed();
        });
    }

    private static volatile int sSettingGearId = -1;

    private static int resolveControlCenterIconId(int fallbackIconId)
    {
        String[] candidates = {
            "zds_oic_premium_crown_color_24",
            "zds_ic_setting_line_24",
            "zds_ic_star_solid_24"
        };
        for (String name : candidates)
        {
            try
            {
                int id = Utils.GetDrawableResourceIdByName(name);
                if (id > 0) return id;
            }
            catch (Throwable ignored) {}
        }
        return fallbackIconId > 0 ? fallbackIconId : android.R.drawable.ic_menu_manage;
    }

    private void attachSettingGearLongPress(Activity act)
    {
        if (act == null || act.isFinishing()) return;
        try
        {
            if (sSettingGearId == -1)
            {
                sSettingGearId = act.getResources().getIdentifier("action_bar_setting_btn", "id", act.getPackageName());
            }
            if (sSettingGearId == 0) return;
            View decor = act.getWindow() != null ? act.getWindow().getDecorView() : null;
            if (decor == null) return;
            final int id = sSettingGearId;
            decor.postDelayed(() ->
            {
                try
                {
                    View gear = act.findViewById(id);
                    if (gear != null && !Boolean.TRUE.equals(gear.getTag(0x5A585047)))
                    {
                        gear.setTag(0x5A585047, Boolean.TRUE);
                        gear.setLongClickable(true);
                        gear.setOnLongClickListener(v ->
                        {
                            v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                            return openControlCenter(v.getContext());
                        });
                    }
                }
                catch (Throwable ignored) {}
            }, 350);
        }
        catch (Throwable ignored) {}
    }

    private Activity resolveHostActivity(Object target)
    {
        if (target instanceof Activity a && !a.isFinishing()) return a;
        if (target instanceof View v)
        {
            Activity a = getActivity(v.getContext());
            if (a != null && !a.isFinishing()) return a;
        }
        if (target != null)
        {
            try
            {
                Method getAct = target.getClass().getMethod("getActivity");
                Object res = getAct.invoke(target);
                if (res instanceof Activity a && !a.isFinishing()) return a;
            }
            catch (Throwable ignored) {}
            try
            {
                Method getCtx = target.getClass().getMethod("getContext");
                Object res = getCtx.invoke(target);
                if (res instanceof Context c)
                {
                    Activity a = getActivity(c);
                    if (a != null && !a.isFinishing()) return a;
                }
            }
            catch (Throwable ignored) {}
        }
        if (lastResumedActivity != null)
        {
            Activity cached = lastResumedActivity.get();
            if (cached != null && !cached.isFinishing()) return cached;
        }
        return null;
    }

    private ZaloXposeControlCenter.Callbacks createControlCenterCallbacks()
    {
        return new ZaloXposeControlCenter.Callbacks()
        {
            @Override public void onPickWallpaper(Context ctx) { launchImagePicker(ctx); }
            @Override public void onResetWallpaper(Context ctx) { resetCustomBackground(ctx); }
            @Override public void onExportConfig(Context ctx) { exportConfigFile(ctx); }
            @Override public void onImportConfig(Context ctx) { openFilePickerForImport(ctx); }
            @Override public void onShowShortcuts(Context ctx) { showSyntaxHelpDialog(ctx); }
            @Override public void onRestartApp(Context ctx) { restartApp(ctx); }
        };
    }

    private void hookSettingPrivateView() throws Exception
    {
        headerTextViewClass = Class.forName("com.zing.zalo.ui.widget.RobotoTextView", false, classLoader);
        List<Method> mCreate = cachedMethods("hook.settings.privateCreate", b -> b.findMethod(FindMethod.create()
            .matcher(MethodMatcher.create()
                .declaredClass("com.zing.zalo.ui.settings.SettingPrivateV2View")
                .modifiers(Modifier.PUBLIC | Modifier.FINAL)
                .returnType("android.view.View")
                .paramCount(3)
                .paramTypes("android.view.LayoutInflater", "android.widget.LinearLayout", "android.os.Bundle")
                .addUsingString("EXTRA_CURRENT_SEEN_SETTING", StringMatchType.Equals))));
        if (mCreate.isEmpty())
        {
            Logger.e("Target method not found 2");
            return;
        }
        Method method = mCreate.get(0);
        Logger.i("Hooking: " + method);
        module.hook(method).setPriority(10).intercept(chain ->
        {
            Object result = chain.proceed();
            if (isOpenZaloXposedSettings1 || isOpenZaloXposedSettings2)
                rootLayout = (LinearLayout)chain.getArg(1);
            else 
                rootLayout = null;
            return result;
        });
        List<Method> mSetup = cachedMethods("hook.settings.privateSetup", b -> b.findMethod(FindMethod.create()
            .matcher(MethodMatcher.create()
                .declaredClass("com.zing.zalo.ui.settings.SettingPrivateV2View")
                .modifiers(Modifier.PUBLIC | Modifier.FINAL)
                .returnType("void")
                .paramCount(0)
                .addUsingString("view_birthday", StringMatchType.Equals)
                .addUsingString("recently_online_status", StringMatchType.Equals)
                .addUsingString("display_seen_status", StringMatchType.Equals)
                .addUsingString("accept_stranger_call", StringMatchType.Equals)
                .addUsingString("allow_auto_friend_click", StringMatchType.Equals)
                .addUsingString("SETTING_PRIVACY_APP", StringMatchType.Equals)
            )));
        if (mSetup.isEmpty())
        {
            Logger.e("Target method not found 3");
            return;
        }
        method = mSetup.get(0);
        Logger.i("Hooking: " + method);
        module.hook(method).setPriority(10).intercept(chain ->
        {
            Object result = chain.proceed();
            if (!isOpenZaloXposedSettings1)
                return result;
            if (rootLayout == null)
                return result;
            isOpenZaloXposedSettings1 = false; 
            templateHeader = null;
            templateSeparator = null;
            try
            {
                loadTemplates();
                createCustomMenu();
            }
            catch (Exception e)
            {
                Logger.e(e);
            }
            return result;
        });
        List<Method> mActionBar = cachedMethods("hook.settings.privateActionBar", b -> b.findMethod(FindMethod.create()
            .matcher(MethodMatcher.create()
                .declaredClass("com.zing.zalo.ui.settings.SettingPrivateV2View")
                .modifiers(Modifier.PUBLIC | Modifier.FINAL)
                .returnType("void")
                .paramCount(0)
                .addInvoke(MethodMatcher.create()
                    .declaredClass("com.zing.zalo.zdesign.component.header.ZdsActionBar")
                    .modifiers(Modifier.PUBLIC | Modifier.FINAL)
                    .returnType("void")
                    .name("setMiddleTitle")
                )
            )));
        if (mActionBar.isEmpty())
        {
            Logger.e("Target method not found 4");
            return;
        }
        method = mActionBar.get(0);
        // Field actionBarField = Utils.FindFieldByType(Class.forName("com.zing.zalo.ui.settings.SettingPrivateV2View", false, classLoader), "com.zing.zalo.zdesign.component.header.ZdsActionBar");
        Field actionBarField = Utils.FindFieldByType(Class.forName("com.zing.zalo.ui.zviews.ZaloViewNewActionBar", false, classLoader), "com.zing.zalo.zdesign.component.header.ZdsActionBar");
        Logger.i("Hooking: " + method);
        module.hook(method).setPriority(10).intercept(chain ->
        {
            Object result = chain.proceed();
            if (!isOpenZaloXposedSettings2)
                return result;
            if (actionBarField == null)
                return result;
            isOpenZaloXposedSettings2 = false;
            try
            {
                Object actionBar = actionBarField.get(chain.getThisObject());
                if (actionBar == null)
                    return result;
                Method setMiddleTitle = actionBar.getClass().getMethod("setMiddleTitle", String.class);
                String moduleName = MorpheConstants.getModuleName();
                setMiddleTitle.invoke(actionBar, Utils.IsEnglish() ? moduleName + " Settings" : "Cài đặt " + moduleName);
            }
            catch (Exception t)
            {
                Logger.e(t);
            }
            return result;
        });
    }

    private TextView createHeaderTitle(Context context) throws Exception
    {
        TextView headerTitle = (TextView)headerTextViewClass.getConstructor(Context.class).newInstance(context);
        headerTitle.setVisibility(View.VISIBLE);
        if (templateHeader != null)
        {
            headerTitle.setTextColor(templateHeader.getTextColors());
            headerTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, templateHeader.getTextSize());
            headerTitle.setTypeface(templateHeader.getTypeface());
            headerTitle.setPadding(templateHeader.getPaddingLeft(), templateHeader.getPaddingTop(), templateHeader.getPaddingRight(), templateHeader.getPaddingBottom());
            try
            {
                headerTitle.setBackground(Objects.requireNonNull(templateHeader.getBackground()
                    .getConstantState())
                    .newDrawable()
                    .mutate()
                );
            }
            catch (Exception ignored)
            {
                headerTitle.setBackgroundColor(Color.TRANSPARENT);
            }
            if (templateHeader.getLayoutParams() instanceof LinearLayout.LayoutParams)
            {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams((LinearLayout.LayoutParams)templateHeader.getLayoutParams());
                headerTitle.setLayoutParams(lp);
            }
        }
        else
        {
            headerTitle.setTextColor(0xFF808080);
            headerTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            headerTitle.setBackgroundColor(Color.TRANSPARENT);
            int pad16 = dp(context, 16);
            int pad8 = dp(context, 8);
            headerTitle.setPadding(pad16, pad16, pad16, pad8);
        }
        return headerTitle;
    }

    private View createSeparator(Context context)
    {
        View separator = new View(context);
        if (templateSeparator != null)
        {
            try
            {
                separator.setBackground(Objects.requireNonNull(templateSeparator.getBackground()
                    .getConstantState())
                    .newDrawable()
                    .mutate()
                );
            }
            catch (Exception ignored) { }
            if (templateSeparator.getLayoutParams() instanceof LinearLayout.LayoutParams)
            {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams((LinearLayout.LayoutParams)templateSeparator.getLayoutParams());
                separator.setLayoutParams(lp);
            }
        }
        else
        {
            separator.setBackgroundColor(Color.TRANSPARENT);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 8));
            separator.setLayoutParams(lp);
        }
        return separator;
    }

    private void loadTemplates()
    {
        // Find templates, then hide all existing children
        int count = rootLayout.getChildCount();
        for (int i = 0; i < count; i++)
        {
            View child = rootLayout.getChildAt(i);
            if (child.getVisibility() != View.VISIBLE)
                continue;
            if (templateHeader == null && child.getClass() == headerTextViewClass)
                templateHeader = (TextView)child;
            else if (templateSeparator == null && child.getClass() == View.class)
                templateSeparator = child;
        }
        for (int i = 0; i < count; i++)
        {
            View child = rootLayout.getChildAt(i);
            child.setVisibility(View.GONE);
        }
    }

    private int dp(Context context, int value)
    {
        return (int)(value * context.getResources().getDisplayMetrics().density);
    }

    private void hideKeyboard(View view)
    {
        InputMethodManager imm = (InputMethodManager)view.getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null)
            imm.hideSoftInputFromWindow(view.getWindowToken(), 0);
    }

    private void styleEditText(EditText editText, Context context, RelativeLayout templateItem)
    {
        int pad16 = dp(context, 16);
        int pad12 = dp(context, 12);
        editText.setPadding(pad16, pad12, pad16, pad12);
        editText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        try
        {
            TextView titleView = findTitleTextView(templateItem);
            if (titleView != null)
            {
                editText.setTextColor(titleView.getTextColors());
                editText.setHintTextColor(titleView.getTextColors());
            }
            editText.setBackground(Objects.requireNonNull(templateItem.getBackground().getConstantState())
                .newDrawable()
                .mutate());
        }
        catch (Exception ignored) { }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        editText.setLayoutParams(lp);
    }

    private TextView findTitleTextView(View view)
    {
        if (view instanceof TextView)
            return (TextView)view;
        if (view instanceof ViewGroup group)
        {
            for (int i = 0; i < group.getChildCount(); i++)
            {
                TextView found = findTitleTextView(group.getChildAt(i));
                if (found != null)
                    return found;
            }
        }
        return null;
    }

    private static String getFontDisplayName(String style)
    {
        if (style == null) return "Tắt (Gửi bình thường)";
        switch (style)
        {
            case FontHelper.STYLE_BOLD: return "In đậm (Bold) - 𝐗𝐢𝐧 𝐜𝐡𝐚̀𝐨";
            case FontHelper.STYLE_ITALIC: return "In nghiêng (Italic) - 𝑋𝑖𝑛 𝑐ℎ𝑎̀𝑜";
            case FontHelper.STYLE_BOLD_ITALIC: return "Đậm & Nghiêng - 𝑿𝒊𝒏 𝒄𝒉𝒂̀𝒐";
            case FontHelper.STYLE_SCRIPT: return "Viết tay (Script) - 𝓧𝓲𝓷 𝓬𝓱𝓪̀𝓸";
            case FontHelper.STYLE_GOTHIC: return "Cổ điển (Gothic) - 𝖃𝖎𝖓 𝖈𝖍𝖆̀𝖔";
            case FontHelper.STYLE_MONO: return "Máy đánh chữ - 𝚇𝚒𝚗 𝚌𝚑𝚊̀𝚘";
            case FontHelper.STYLE_BUBBLE: return "Vòng tròn (Bubble) - Ⓧⓘⓝ ⓒⓗⓐ̀ⓞ";
            case FontHelper.STYLE_STRIKE: return "Gạch ngang - X̶i̶n̶ ̶c̶h̶à̶o̶";
            case FontHelper.STYLE_UNDERLINE: return "Gạch chân - X̲i̲n̲ ̲c̲h̲à̲o̲";
            default: return "Tắt (Gửi bình thường)";
        }
    }

    private void showFontSelectionDialog(Context context, RelativeLayout fontItem)
    {
        final String[] styles = {
            FontHelper.STYLE_NONE,
            FontHelper.STYLE_BOLD,
            FontHelper.STYLE_ITALIC,
            FontHelper.STYLE_BOLD_ITALIC,
            FontHelper.STYLE_SCRIPT,
            FontHelper.STYLE_GOTHIC,
            FontHelper.STYLE_MONO,
            FontHelper.STYLE_BUBBLE,
            FontHelper.STYLE_STRIKE,
            FontHelper.STYLE_UNDERLINE
        };

        final String[] names = {
            "Tắt (Mặc định - Gửi bình thường)",
            "In đậm (Bold) - 𝐗𝐢𝐧 𝐜𝐡𝐚̀𝐨",
            "In nghiêng (Italic) - 𝑋𝑖𝑛 𝑐ℎ𝑎̀𝑜",
            "Đậm & Nghiêng - 𝑿𝒊𝒏 𝒄𝒉𝒂̀𝒐",
            "Viết tay nghệ thuật (Script) - 𝓧𝓲𝓷 𝓬𝓱𝓪̀𝓸",
            "Chữ cổ điển (Gothic) - 𝖃𝖎𝖓 𝖈𝖍𝖆̀𝖔",
            "Máy đánh chữ (Monospace) - 𝚇𝚒𝚗 𝚌𝚑𝚊̀𝚘",
            "Vòng tròn (Bubble) - Ⓧⓘⓝ ⓒⓗⓐ̀ⓞ",
            "Gạch ngang (Strikethrough) - X̶i̶n̶ ̶c̶h̶à̶o̶",
            "Gạch chân (Underline) - X̲i̲n̲ ̲c̲h̲à̲o̲"
        };

        String currentStyle = Config.getDefaultFontStyle();
        int selectedIndex = 0;
        for (int i = 0; i < styles.length; i++)
        {
            if (styles[i].equalsIgnoreCase(currentStyle))
            {
                selectedIndex = i;
                break;
            }
        }

        showGlassOptionSheet(
            context,
            Utils.IsEnglish() ? "Default text style" : "Kiểu chữ mặc định",
            names,
            selectedIndex,
            which ->
            {
                String chosen = styles[which];
                Config.setDefaultFontStyle(chosen);
                try
                {
                    ListItemSettingHelper.SetSubtitle(fontItem, getFontDisplayName(chosen));
                }
                catch (Exception ignored) {}
            }
        );
    }

    private void showGlassOptionSheet(Context context, String title, String[] options, int selectedIndex, java.util.function.IntConsumer onSelected)
    {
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
        titleTv.setText(title);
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

        ScrollView scroll = new ScrollView(context);
        int maxH = (int) (dm.heightPixels * 0.48);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.min(maxH, LiquidGlassKit.dpInt(context, options.length * 56))));
        scroll.setVerticalScrollBarEnabled(false);

        LinearLayout list = new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);

        for (int i = 0; i < options.length; i++)
        {
            final int idx = i;
            boolean active = (i == selectedIndex);
            TextView row = new TextView(context);
            row.setText(options[i]);
            row.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
            row.setTextColor(active ? LiquidGlassKit.accent(context) : LiquidGlassKit.textPrimary(context));
            if (active) row.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            row.setPadding(
                LiquidGlassKit.dpInt(context, 14),
                LiquidGlassKit.dpInt(context, 13),
                LiquidGlassKit.dpInt(context, 14),
                LiquidGlassKit.dpInt(context, 13));
            row.setBackground(LiquidGlassKit.createCardSurface(context, 14f, active));
            row.setClickable(true);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = LiquidGlassKit.dpInt(context, 6);
            row.setLayoutParams(rlp);
            MotionKit.attachLiquidPress(row, 0.97f, true);
            row.setOnClickListener(v ->
            {
                onSelected.accept(idx);
                dismissSheet.run();
            });
            list.addView(row);
        }

        scroll.addView(list);
        root.addView(scroll);

        dialog.setCanceledOnTouchOutside(true);
        LiquidGlassKit.showFloatingGlassSheetSafely(dialog, root);
    }

    private void showSyntaxHelpDialog(Context context)
    {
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
        titleTv.setText(Utils.IsEnglish() ? "Shortcuts & tips" : "Phím tắt và cách dùng");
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

        String body =
            "Thẻ thông báo hệ thống & Sự kiện nhóm (mọi người đều thấy)\n" +
            "• Nhấn nút Aa → Thẻ TB (hoặc nhấn giữ Emoji → Thẻ TB) để mở trình tạo Thẻ thông báo có xem trước.\n" +
            "• Lệnh nhanh: /owner [tên], /admin [tên], /sys Tiêu đề | Mô tả | Nguồn, /card Tiêu đề | Mô tả | URL ảnh | Link, /ecard Tiêu đề | Mô tả.\n\n" +
            "Chữ màu, Cầu vồng & Cỡ chữ (mọi người đều thấy)\n" +
            "• Nhấn nút Aa cạnh nút Gửi để chọn Màu (Đỏ, Cam, Vàng, Xanh, Cầu vồng), Cỡ chữ, Đậm/Nghiêng/Gạch chân chuẩn Zalo (iOS/Android/PC đều hiển thị).\n" +
            "• Lệnh gõ nhanh: /r (đỏ), /or (cam), /y (vàng), /gr (xanh), /rb (cầu vồng), /big (chữ to).\n\n" +
            "Tiện ích & Tin nhắn ẩn\n" +
            "• Nhấn giữ nút Emoji để mở nhanh Tin mẫu, Tạo chữ đặc biệt và Tin nhắn ẩn (Zero-Width).\n\n" +
            "Chế độ riêng tư (Privacy Shield)\n" +
            "• Nhấn giữ thanh tiêu đề phía trên để làm mờ toàn bộ tin nhắn.\n" +
            "• Chạm giữ vào từng tin nhắn mờ để xem tạm riêng tin đó.\n\n" +
            "Sửa tin nhắn, React tuỳ chỉnh & Voice DSP\n" +
            "• Chạm 3 lần vào tin nhắn bất kỳ để mở hộp thoại 2 tab: Sửa tin nhắn trực tiếp & React tuỳ chỉnh (đa dạng emoji, chữ tuỳ chỉnh và số lượng 1–99).\n" +
            "• Chạm thanh trích dẫn khi reply hoặc gõ /troll <câu giả> | <trả lời>.\n" +
            "• Mở Voice DSP trong Trung tâm điều khiển hoặc nút Aa → Voice DSP để nhân bản giọng (Phụ nữ, Đàn ông, Cậu bé, Tổng hợp mã hoá), bật NUKE VOICE (loud mic ồm ồm siêu to) và tinh chỉnh EQ 3 dải.";

        TextView bodyTv = new TextView(context);
        bodyTv.setText(body);
        bodyTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.8f);
        bodyTv.setLineSpacing(LiquidGlassKit.dp(context, 3f), 1.0f);
        bodyTv.setTextColor(LiquidGlassKit.textPrimary(context));
        bodyTv.setPadding(
            LiquidGlassKit.dpInt(context, 14),
            LiquidGlassKit.dpInt(context, 12),
            LiquidGlassKit.dpInt(context, 14),
            LiquidGlassKit.dpInt(context, 12));
        bodyTv.setBackground(LiquidGlassKit.createInputSurface(context, 16f));
        root.addView(bodyTv);

        TextView okBtn = new TextView(context);
        okBtn.setText("Đóng");
        okBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        okBtn.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        okBtn.setTextColor(Color.WHITE);
        okBtn.setGravity(Gravity.CENTER);
        okBtn.setClickable(true);
        okBtn.setBackground(LiquidGlassKit.createAccentPill(context, 14f));
        LinearLayout.LayoutParams okLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, LiquidGlassKit.dpInt(context, 42));
        okLp.topMargin = LiquidGlassKit.dpInt(context, 14);
        okBtn.setLayoutParams(okLp);
        MotionKit.attachLiquidPress(okBtn, 0.96f, true);
        okBtn.setOnClickListener(v -> dismissSheet.run());
        root.addView(okBtn);

        dialog.setCanceledOnTouchOutside(true);
        LiquidGlassKit.showFloatingGlassSheetSafely(dialog, root);
    }
}