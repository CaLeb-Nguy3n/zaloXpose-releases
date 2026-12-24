package io.github.electroheavenvn.zaloxposed.hooks.functional;

import io.github.electroheavenvn.zaloxposed.hooks.BaseHook;
import io.github.electroheavenvn.zaloxposed.utilities.Config;
import io.github.electroheavenvn.zaloxposed.utilities.HookHealthRegistry;
import io.github.electroheavenvn.zaloxposed.utilities.Logger;

import org.json.JSONObject;
import org.luckypray.dexkit.query.FindClass;
import org.luckypray.dexkit.query.matchers.ClassMatcher;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Unlocks Zalo v26.11.02 & v26.10.02 hidden server-gated features & client limits:
 * - Unlimited Pinned Chats & Pinboard items (MAX_ITEM_PIN_PREF, l6j.e/i/j, mhp.C7, maxPinOther, pin_setting.maxPin, pinboard_max)
 * - Unlimited Community / Group joins & creation quotas (owned_community_quota, onboarding limits)
 * - Native Rich Text Formatting (CHAT_TYPO_FEATURE_ENABLE, expanded hex color whitelist, font sizes 8-36)
 * - Original full-resolution photo sending & viewing + JXL upload
 * - In-chat & feed translation + Partial message quote + Voice-to-Text (incl. E2EE) + AI OCR
 * - MediaPipe Video Call face filters, custom ringtones, call background, CallStyle notifications
 * - Higher limits (200 multi-select, 50 photos/files, 10k chars) + zero Story/promo ads
 */
public class UnlockHiddenFeaturesHook extends BaseHook
{
    public static final int UNLIMITED_PIN_COUNT = 999;

    private static final String EXPANDED_RTF_COLOR_WHITELIST =
        "#050a19,#15a85f,#f7b503,#f27806,#db342e,#0068ff,#a855f7,#ec4899,#06b6d4,#ffffff";

    private static final Set<String> PIN_COUNT_KEYS = new HashSet<>();
    private static final Set<String> PIN_ENABLE_KEYS = new HashSet<>();
    private static final Map<String, Integer> HIDDEN_INT_OVERRIDES = new HashMap<>();

    static
    {
        // --- 0. Unlimited Pin Keys (Zalo 26.11.02 + 26.10.02) ---
        PIN_COUNT_KEYS.add("MAX_ITEM_PIN_PREF");
        PIN_COUNT_KEYS.add("features@pin_setting@maxPinOther");
        PIN_COUNT_KEYS.add("features@pin_setting@maxPin");
        PIN_COUNT_KEYS.add("maxPin");
        PIN_COUNT_KEYS.add("maxPinOther");
        PIN_COUNT_KEYS.add("pinboard_max");
        PIN_COUNT_KEYS.add("csc_pinboard_max");
        PIN_COUNT_KEYS.add("PIN_MAX");
        PIN_COUNT_KEYS.add("max_pin");
        PIN_COUNT_KEYS.add("limit_pin");

        PIN_ENABLE_KEYS.add("features@pin_setting@enablePinOther");
        PIN_ENABLE_KEYS.add("features@pin_setting@enablePinOA");
        PIN_ENABLE_KEYS.add("features@pin_setting@enable_pin_stranger");
        // --- 1. Media Quality & Original Photos ---
        HIDDEN_INT_OVERRIDES.put("media_picker@pick_quality@allow_send_original_photo", 1);
        HIDDEN_INT_OVERRIDES.put("media_picker@pick_quality@free_user_can_reupload_original", 1);
        HIDDEN_INT_OVERRIDES.put("media_picker@pick_quality@using_remember_quality", 1);
        HIDDEN_INT_OVERRIDES.put("media_viewer@enable_view_origin", 1);
        HIDDEN_INT_OVERRIDES.put("jxl_chat@enable_upload", 1);
        HIDDEN_INT_OVERRIDES.put("jxl_chat@upload_e2ee", 1);
        HIDDEN_INT_OVERRIDES.put("chat@video@showHdOnboardEnable", 1);
        HIDDEN_INT_OVERRIDES.put("chat_thumb_generate@target_quality", 95);

        // --- 2. Chat Power Features & Native RTF ---
        HIDDEN_INT_OVERRIDES.put("chat_translate@enable", 1);
        HIDDEN_INT_OVERRIDES.put("chat_translate.footer_v2", 1);
        HIDDEN_INT_OVERRIDES.put("chat.message.partial_quote.enable", 1);
        HIDDEN_INT_OVERRIDES.put("chat.message.partial_quote.max_line", 10);
        HIDDEN_INT_OVERRIDES.put("chat@message@rtf_configs@rtf_font_size_min", 8);
        HIDDEN_INT_OVERRIDES.put("chat@message@rtf_configs@rtf_font_size_max", 36);
        HIDDEN_INT_OVERRIDES.put("voice_to_text@enable", 1);
        HIDDEN_INT_OVERRIDES.put("voice_to_text@enable_e2ee", 1);
        HIDDEN_INT_OVERRIDES.put("voicebubble.toggle_inear_enable", 1);
        HIDDEN_INT_OVERRIDES.put("chat_voice_record@new_ui_v2_3", 1);
        HIDDEN_INT_OVERRIDES.put("ai_vision@enable_features", 1);
        HIDDEN_INT_OVERRIDES.put("ai_vision@enable_quick_trigger_ocr", 1);
        HIDDEN_INT_OVERRIDES.put("chat_file@audio_file_player", 1);
        HIDDEN_INT_OVERRIDES.put("android@miniapp@pdf_preview@enable", 1);

        // --- 3. Expanded Limits ---
        HIDDEN_INT_OVERRIDES.put("features@chat_multi_selection.max_number_of_selected_messages", 200);
        HIDDEN_INT_OVERRIDES.put("features@gallery.max_photo_chat_send", 50);
        HIDDEN_INT_OVERRIDES.put("file@max_file_count", 50);
        HIDDEN_INT_OVERRIDES.put("features@messages@max_char", 10000);
        HIDDEN_INT_OVERRIDES.put("features@messages@max_byte", 30000);

        // --- 4. VoIP, Video Call AI Filters & Custom Ringtones ---
        HIDDEN_INT_OVERRIDES.put("mediapipe@faceeffect@enable", 1);
        HIDDEN_INT_OVERRIDES.put("features@voip@display_videocall_filter", 1);
        HIDDEN_INT_OVERRIDES.put("features@voip@feature_ringtone", 1);
        HIDDEN_INT_OVERRIDES.put("features@voip@enable_item_base_on_system_ringtone_v2", 1);
        HIDDEN_INT_OVERRIDES.put("voip@setting_call_background@enable", 1);
        HIDDEN_INT_OVERRIDES.put("voip@enable_notif_call_style", 1);

        // --- 5. Native Hidden Animations & Modern UI ---
        HIDDEN_INT_OVERRIDES.put("features@chat@keyboard_animation", 1);
        HIDDEN_INT_OVERRIDES.put("features@chat.auto_play_gif.panel", 1);
        HIDDEN_INT_OVERRIDES.put("features@chat_sticker.expand_suggestion_new_ui.enable", 1);
        HIDDEN_INT_OVERRIDES.put("features@chat_sticker@expand_panel@enable", 1);
        HIDDEN_INT_OVERRIDES.put("chat@enable_floating_date_view", 1);
        HIDDEN_INT_OVERRIDES.put("chat_right_menu@new_version", 1);
        HIDDEN_INT_OVERRIDES.put("new_mini_profile@enable", 1);
        HIDDEN_INT_OVERRIDES.put("profile@friends_avatar@open_on_click", 1);
        HIDDEN_INT_OVERRIDES.put("profile@self_avatar@open_on_click", 1);
        HIDDEN_INT_OVERRIDES.put("social@emoji_status@enable", 1);
        HIDDEN_INT_OVERRIDES.put("features@globalsearch@integrations@enable_emoji_status", 1);
        HIDDEN_INT_OVERRIDES.put("social@feed_reactions@enable", 1);
        HIDDEN_INT_OVERRIDES.put("social@feed_reactions@enable_ui_v2", 1);
        HIDDEN_INT_OVERRIDES.put("social@feed_reactions@enable_ui_v3", 1);
        HIDDEN_INT_OVERRIDES.put("social@feed_multi_photo@enable_layout_multi_photo", 1);
        HIDDEN_INT_OVERRIDES.put("social@story@enable_beauty_mode", 1);
        HIDDEN_INT_OVERRIDES.put("social@story@enable_camera_gallery_mini", 1);
        HIDDEN_INT_OVERRIDES.put("story@text_story@enable_thumb_font", 1);
        HIDDEN_INT_OVERRIDES.put("reaction_ui@enable", 1);
        HIDDEN_INT_OVERRIDES.put("reaction_ui@enable_system", 1);
        HIDDEN_INT_OVERRIDES.put("reaction_ui@enable_undo_reaction_message_type", 1);
        HIDDEN_INT_OVERRIDES.put("reaction_ui@show_reaction_on_detail", 1);
        HIDDEN_INT_OVERRIDES.put("reaction_ui@show_remove_in_detail", 1);

        // --- 6. Kill Story Ads & Paid Upsells ---
        HIDDEN_INT_OVERRIDES.put("social@story@story_ads@enable", 0);
        HIDDEN_INT_OVERRIDES.put("promote@subscription@rolled_media_view", 0);
        HIDDEN_INT_OVERRIDES.put("reaction_ui.enable_promotion", 0);
        HIDDEN_INT_OVERRIDES.put("social@profile@promote_avatar_frame@enable", 0);
        HIDDEN_INT_OVERRIDES.put("social@profile@visit_profile_zstyle@enable", 0);
        HIDDEN_INT_OVERRIDES.put("chat.chat_privacy.badge_promote", 0);
    }

    /**
     * Pure helper for pin integer override keys: returns 999 for pin count limits,
     * 1 for pin-enable feature gates (OA / Other / Stranger), or null when not a pin key.
     */
    public static Integer resolvePinIntOverride(String key, boolean unlimitedPinEnabled)
    {
        if (!unlimitedPinEnabled || key == null) return null;
        if (PIN_COUNT_KEYS.contains(key)) return UNLIMITED_PIN_COUNT;
        if (PIN_ENABLE_KEYS.contains(key)) return 1;
        return null;
    }

    public static boolean isPinCountKey(String key)
    {
        return key != null && PIN_COUNT_KEYS.contains(key);
    }

    public static boolean isPinEnableKey(String key)
    {
        return key != null && PIN_ENABLE_KEYS.contains(key);
    }

    /**
     * Patches both nested {@code pin_setting} JSON (parsed by Zalo 26.11.02 {@code wcz.w})
     * and top-level legacy pin fields when Unlimited Pin is enabled.
     */
    public static void patchPinJson(JSONObject json, boolean unlimitedPinEnabled)
    {
        if (json == null || !unlimitedPinEnabled) return;
        try
        {
            json.put("maxPin", UNLIMITED_PIN_COUNT);
            json.put("maxPinOther", UNLIMITED_PIN_COUNT);
            json.put("pinboard_max", UNLIMITED_PIN_COUNT);
            json.put("csc_pinboard_max", UNLIMITED_PIN_COUNT);
            JSONObject pinSetting = json.optJSONObject("pin_setting");
            if (pinSetting != null)
            {
                pinSetting.put("maxPin", UNLIMITED_PIN_COUNT);
                pinSetting.put("maxPinOther", UNLIMITED_PIN_COUNT);
                pinSetting.put("enablePinOther", 1);
                pinSetting.put("enablePinOA", 1);
                pinSetting.put("enable_pin_stranger", 1);
            }
        }
        catch (Throwable ignored) {}
    }

    private int pinHooksInstalled = 0;

    @Override
    public void hook() throws Throwable
    {
        pinHooksInstalled = 0;
        hookRemoteConfig();
        hookPrefLimitsAndTypo();
        hookPinHelper();
        hookPinWriter2611();
        hookRtfColorWhitelistValidator();
        hookCommunityQuotaParser();
        hookLegacyServerConfigParser();

        HookHealthRegistry.report("unlimited_pin", "Ghim hội thoại không giới hạn", "Unlimited Pinned Chats",
            pinHooksInstalled > 0, pinHooksInstalled + " pin limit handlers active");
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

    private void hookRemoteConfig()
    {
        try
        {
            // 26.11.02: xfl (f/g/k); 26.10.02: im0.n (f/j)
            Class<?> remoteCfgClass = loadFirstClass("xfl", "im0.n");
            if (remoteCfgClass == null) return;

            Method getInt = remoteCfgClass.getDeclaredMethod("f", String.class, int.class);
            module.hook(getInt).setPriority(15).intercept(chain ->
            {
                Object keyObj = chain.getArg(0);
                if (keyObj instanceof String key)
                {
                    Integer pinOverride = resolvePinIntOverride(key, Config.getUnlimitedPin());
                    if (pinOverride != null) return pinOverride;

                    if (Config.getUnlimitedCommunity() && (
                        "community@member_onboarding_limit".equals(key)
                        || "community@admin_onboarding_limit".equals(key)
                        || "features@voip@limit_member_in_groupcall_entry_group_attachment".equals(key)
                        || "group@pullOfflineMsg@maxMembers".equals(key)))
                    {
                        return 9999;
                    }
                    if (Config.getUnlockHiddenFeatures())
                    {
                        Integer override = HIDDEN_INT_OVERRIDES.get(key);
                        if (override != null) return override;
                    }
                }
                return chain.proceed();
            });
            pinHooksInstalled++;

            // 26.11.02 single-arg helper: xfl.g(String) -> delegates to f(key, 0)
            try
            {
                Method getInt1 = remoteCfgClass.getDeclaredMethod("g", String.class);
                if (getInt1.getReturnType() == int.class)
                {
                    module.hook(getInt1).setPriority(15).intercept(chain ->
                    {
                        Object keyObj = chain.getArg(0);
                        if (keyObj instanceof String key)
                        {
                            Integer pinOverride = resolvePinIntOverride(key, Config.getUnlimitedPin());
                            if (pinOverride != null) return pinOverride;
                            if (Config.getUnlockHiddenFeatures())
                            {
                                Integer override = HIDDEN_INT_OVERRIDES.get(key);
                                if (override != null) return override;
                            }
                        }
                        return chain.proceed();
                    });
                }
            }
            catch (NoSuchMethodException ignored) {}

            // getString(String, String) -> k in 26.11.02, j in 26.10.02
            Method getStr = null;
            for (String mn : new String[]{"k", "j"})
            {
                try
                {
                    Method m = remoteCfgClass.getDeclaredMethod(mn, String.class, String.class);
                    if (m.getReturnType() == String.class) { getStr = m; break; }
                }
                catch (NoSuchMethodException ignored) {}
            }
            if (getStr != null)
            {
                module.hook(getStr).setPriority(15).intercept(chain ->
                {
                    if (Config.getUnlockHiddenFeatures() && "chat@message@rtf_configs@rtf_font_color_whitelist".equals(chain.getArg(0)))
                    {
                        return EXPANDED_RTF_COLOR_WHITELIST;
                    }
                    return chain.proceed();
                });
            }
        }
        catch (Throwable t)
        {
            Logger.e("UnlockHiddenFeaturesHook: RemoteConfig hook failed", t);
        }
    }

    private void hookPrefLimitsAndTypo()
    {
        try
        {
            // 26.11.02: olj (t/s); 26.10.02: p60.p0 (l/k)
            Class<?> prefClass = loadFirstClass("olj", "p60.p0");
            if (prefClass == null) return;

            Method getIntPref = null;
            for (String mn : new String[]{"t", "l"})
            {
                try { getIntPref = prefClass.getDeclaredMethod(mn, int.class, String.class, boolean.class); break; }
                catch (NoSuchMethodException ignored) {}
            }
            if (getIntPref != null)
            {
                module.hook(getIntPref).intercept(chain ->
                {
                    Object keyObj = chain.getArg(1);
                    if (keyObj instanceof String key)
                    {
                        Integer pinOverride = resolvePinIntOverride(key, Config.getUnlimitedPin());
                        if (pinOverride != null) return pinOverride;

                        if (Config.getUnlockHiddenFeatures() && "CHAT_TYPO_NUM_OF_CHAR_LIMIT".equals(key))
                        {
                            return 5000;
                        }
                    }
                    return chain.proceed();
                });
                pinHooksInstalled++;
            }

            Method getBoolPref = null;
            for (String mn : new String[]{"s", "k"})
            {
                try { getBoolPref = prefClass.getDeclaredMethod(mn, String.class, boolean.class, boolean.class, boolean.class); break; }
                catch (NoSuchMethodException ignored) {}
            }
            if (getBoolPref != null)
            {
                module.hook(getBoolPref).intercept(chain ->
                {
                    if (Config.getUnlockHiddenFeatures() && "CHAT_TYPO_FEATURE_ENABLE".equals(chain.getArg(0)))
                    {
                        return true;
                    }
                    return chain.proceed();
                });
            }
        }
        catch (Throwable t)
        {
            Logger.e("UnlockHiddenFeaturesHook: pref hook skipped", t);
        }
    }

    /**
     * Hooks Zalo's PinConversationManager directly so the 26.11.02 clamp
     * ({@code l6j.e()}: {@code if (val >= 0 && val <= 50) return val; else return 1;})
     * cannot reject 999 and revert to 1! Also unlocks OA/Other pinning gates and
     * keeps 26.10.02 {@code dt1.a.C} compatibility + DexKit fallback for future versions.
     */
    private void hookPinHelper()
    {
        // 1. Zalo 26.11.02 PinConversationManager (l6j: e()=maxPinOther, i()=enablePinOA, j()=enablePinOther)
        Class<?> pinMgrClass = loadFirstClass("l6j");
        if (pinMgrClass == null)
        {
            // Dynamic DexKit fallback for obfuscated future versions
            try
            {
                pinMgrClass = cachedClass("hook.pin.manager", b ->
                    b.findClass(FindClass.create().matcher(
                        ClassMatcher.create().usingStrings(
                            "features@pin_setting@maxPinOther",
                            "features@pin_setting@enablePinOther"))));
            }
            catch (Throwable ignored) {}
        }

        if (pinMgrClass != null)
        {
            try
            {
                // l6j.e() -> int maxPinOther (bypasses hardcoded <= 50 clamp!)
                Method maxOther = null;
                try
                {
                    Method m = pinMgrClass.getDeclaredMethod("e");
                    if (m.getReturnType() == int.class && !Modifier.isStatic(m.getModifiers()))
                        maxOther = m;
                }
                catch (NoSuchMethodException ignored) {}

                if (maxOther != null)
                {
                    module.hook(maxOther).intercept(chain ->
                    {
                        if (Config.getUnlimitedPin()) return UNLIMITED_PIN_COUNT;
                        return chain.proceed();
                    });
                    pinHooksInstalled++;
                    Logger.i("UnlockHiddenFeaturesHook: hooked PinConversationManager maxPinOther -> " + maxOther);
                }

                // l6j.i() -> enablePinOA, l6j.j() -> enablePinOther
                for (String mn : new String[]{"i", "j"})
                {
                    try
                    {
                        Method m = pinMgrClass.getDeclaredMethod(mn);
                        if (m.getReturnType() == boolean.class && !Modifier.isStatic(m.getModifiers()))
                        {
                            module.hook(m).intercept(chain ->
                            {
                                if (Config.getUnlimitedPin()) return true;
                                return chain.proceed();
                            });
                            pinHooksInstalled++;
                        }
                    }
                    catch (NoSuchMethodException ignored) {}
                }
            }
            catch (Throwable t)
            {
                Logger.e("UnlockHiddenFeaturesHook: PinConversationManager hook failed", t);
            }
        }

        // 2. Zalo 26.10.02 compatibility: dt1.a.C(int, int, int, String)
        try
        {
            Class<?> dt1a = Class.forName("dt1.a", false, classLoader);
            Method mC = dt1a.getDeclaredMethod("C", int.class, int.class, int.class, String.class);
            module.hook(mC).intercept(chain ->
            {
                Object keyObj = chain.getArg(3);
                if (keyObj instanceof String key)
                {
                    Integer pinOverride = resolvePinIntOverride(key, Config.getUnlimitedPin());
                    if (pinOverride != null) return pinOverride;
                }
                return chain.proceed();
            });
            pinHooksInstalled++;
        }
        catch (Throwable ignored) {}
    }

    /**
     * Intercepts Zalo 26.11.02 {@code mhp.C7(int)} which persists server-supplied
     * {@code pin_setting.maxPin} into {@code MAX_ITEM_PIN_PREF}, forcing 999 so
     * persisted state never downgrades the client-side pin cap back to 5.
     */
    private void hookPinWriter2611()
    {
        try
        {
            Class<?> mhp = loadFirstClass("mhp");
            if (mhp == null) return;
            Method c7 = mhp.getDeclaredMethod("C7", int.class);
            if (Modifier.isStatic(c7.getModifiers()) && c7.getReturnType() == void.class)
            {
                module.hook(c7).intercept(chain ->
                {
                    if (Config.getUnlimitedPin())
                    {
                        return chain.proceed(new Object[]{UNLIMITED_PIN_COUNT});
                    }
                    return chain.proceed();
                });
                pinHooksInstalled++;
            }
        }
        catch (Throwable ignored) {}
    }

    /**
     * Allows any valid #RRGGBB hex color in Zalo's RTF TextStyle renderer
     * (26.10.02: bt1.j0.x1; 26.11.02: qbq.a uses xfl.k whitelist already hooked above).
     */
    private void hookRtfColorWhitelistValidator()
    {
        try
        {
            Class<?> j0Class = Class.forName("bt1.j0", false, classLoader);
            Method x1 = j0Class.getDeclaredMethod("x1", String.class);
            module.hook(x1).intercept(chain ->
            {
                if (Config.getUnlockHiddenFeatures() && chain.getArg(0) instanceof String color)
                {
                    if (color.matches("^#[0-9a-fA-F]{6}$"))
                    {
                        return color;
                    }
                }
                return chain.proceed();
            });
        }
        catch (Throwable ignored) {}
    }

    /**
     * Overrides client-side community quota JSON (owned_community_quota & enable_qm_rtf).
     */
    private void hookCommunityQuotaParser()
    {
        try
        {
            // 26.11.02: pni; 26.10.02: dp.b0
            Class<?> b0Class = loadFirstClass("pni", "dp.b0");
            if (b0Class == null) return;
            Method bMethod = b0Class.getDeclaredMethod("b", JSONObject.class);
            module.hook(bMethod).intercept(chain ->
            {
                if (chain.getArg(0) instanceof JSONObject json)
                {
                    try
                    {
                        if (Config.getUnlimitedCommunity())
                        {
                            JSONObject quota = json.optJSONObject("owned_community_quota");
                            if (quota == null) quota = new JSONObject();
                            quota.put("max", 999);
                            quota.put("limit", 999);
                            quota.put("max_owned", 999);
                            quota.put("max_join", 999);
                            quota.put("remain", 999);
                            quota.put("owned", 0);
                            json.put("owned_community_quota", quota);
                        }
                        if (Config.getUnlockHiddenFeatures())
                        {
                            JSONObject rtf = json.optJSONObject("enable_qm_rtf");
                            if (rtf == null) rtf = new JSONObject();
                            rtf.put("enable", 1);
                            json.put("enable_qm_rtf", rtf);
                        }
                    }
                    catch (Throwable ignored) {}
                }
                return chain.proceed();
            });
        }
        catch (Throwable ignored) {}
    }

    private void hookLegacyServerConfigParser()
    {
        try
        {
            // 26.11.02: wcz (t/w); 26.10.02: bt1.p4 (R1/U1/e2)
            Class<?> parserClass = loadFirstClass("wcz", "bt1.p4");
            if (parserClass == null) return;
            for (String mn : new String[]{"t", "R1"})
            {
                try
                {
                    Method r1 = parserClass.getDeclaredMethod(mn, JSONObject.class);
                    module.hook(r1).intercept(chain ->
                    {
                        if (Config.getUnlockHiddenFeatures() && chain.getArg(0) instanceof JSONObject json)
                        {
                            try { json.put("enable_anim_main_tab", 1); } catch (Throwable ignored) {}
                        }
                        return chain.proceed();
                    });
                    break;
                }
                catch (Throwable ignored) {}
            }

            for (String mn : new String[]{"w", "U1"})
            {
                try
                {
                    Method u1 = parserClass.getDeclaredMethod(mn, boolean.class, JSONObject.class, JSONObject.class);
                    module.hook(u1).intercept(chain ->
                    {
                        if (Config.getUnlockHiddenFeatures() || Config.getUnlimitedPin())
                        {
                            injectLegacyFlags(chain.getArg(1));
                            injectLegacyFlags(chain.getArg(2));
                        }
                        return chain.proceed();
                    });
                    pinHooksInstalled++;
                    break;
                }
                catch (Throwable ignored) {}
            }

            try
            {
                Method e2 = parserClass.getDeclaredMethod("e2", JSONObject.class);
                module.hook(e2).intercept(chain ->
                {
                    if (Config.getUnlockHiddenFeatures() || Config.getUnlimitedPin())
                    {
                        injectLegacyFlags(chain.getArg(0));
                    }
                    return chain.proceed();
                });
            }
            catch (Throwable ignored) {}
        }
        catch (Throwable ignored) {}
    }

    private static void injectLegacyFlags(Object obj)
    {
        if (!(obj instanceof JSONObject json)) return;
        try
        {
            if (Config.getUnlockHiddenFeatures())
            {
                json.put("enable_anim_main_tab", 1);
                json.put("enable_anim_viewfull_diff_ratio", 1);
                json.put("enable_in_setting_change_theme", 1);
                json.put("enable_reply_msg_by_sticker", 1);
                json.put("enable_show_preview_sticker", 1);
                json.put("enable_feed_translate", 1);
                json.put("enable_auto_translate_msg_info", 1);
                json.put("enable_story_animated_viewers_animation", 1);
                json.put("enable_minimized_horizontal_alpha_effect", 1);
                json.put("enable_emoji_status", 1);
                json.put("enable_custom_notification_call", 1);
            }
            patchPinJson(json, Config.getUnlimitedPin());
        }
        catch (Throwable ignored) {}
    }
}
