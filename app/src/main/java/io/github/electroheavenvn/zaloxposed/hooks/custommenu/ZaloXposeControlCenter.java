package io.github.electroheavenvn.zaloxposed.hooks.custommenu;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.InputType;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import io.github.electroheavenvn.zaloxposed.hooks.ui.CustomBackgroundHook;
import io.github.electroheavenvn.zaloxposed.hooks.ui.MemberManagementHook;
import io.github.electroheavenvn.zaloxposed.hooks.ui.PrivacyShieldHook;
import io.github.electroheavenvn.zaloxposed.hooks.ui.VoiceDspSheet;
import io.github.electroheavenvn.zaloxposed.ui.SecurityLockHelper;
import io.github.electroheavenvn.zaloxposed.utilities.Config;
import io.github.electroheavenvn.zaloxposed.utilities.DriveBackupHelper;
import io.github.electroheavenvn.zaloxposed.utilities.FontHelper;
import io.github.electroheavenvn.zaloxposed.utilities.HookHealthRegistry;
import io.github.electroheavenvn.zaloxposed.utilities.LiquidGlassKit;
import io.github.electroheavenvn.zaloxposed.utilities.Logger;
import io.github.electroheavenvn.zaloxposed.utilities.ModUpdateChecker;
import io.github.electroheavenvn.zaloxposed.utilities.MotionKit;
import io.github.electroheavenvn.zaloxposed.utilities.OutgoingRtfState;
import io.github.electroheavenvn.zaloxposed.utilities.Utils;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Full-screen Floating Liquid Glass Control Center for zaloXpose by Cale Nguy3n.
 * - Button-first quick actions (Member Manager, Google Drive Bridge, Privacy Shield, PIN Lock)
 * - Continuous Liquid Glass opacity (0% clear glass -> 100% opaque) & optical lighting (0%..150%)
 * - System-suggested color palettes + per-component custom ARGB & hex colors with live preview
 * - Security lock controls (PBKDF2 PIN + Biometric + DoH), TTL quick presets & all retained hooks
 */
@SuppressLint("SetTextI18n")
public final class ZaloXposeControlCenter
{
    private static final int CONTROL_CENTER_BLUR_RADIUS = 44;
    private static final java.util.concurrent.atomic.AtomicBoolean sheetShowing = new java.util.concurrent.atomic.AtomicBoolean(false);

    public interface Callbacks
    {
        void onPickWallpaper(Context ctx);
        void onResetWallpaper(Context ctx);
        void onExportConfig(Context ctx);
        void onImportConfig(Context ctx);
        void onShowShortcuts(Context ctx);
        void onRestartApp(Context ctx);
    }

    private ZaloXposeControlCenter() {}

    public static void show(Context context, Callbacks callbacks)
    {
        if (context == null) return;
        if (context instanceof android.app.Activity act && (act.isFinishing() || act.isDestroyed())) return;
        if (!sheetShowing.compareAndSet(false, true)) return;
        try
        {
            DisplayMetrics dm = context.getResources().getDisplayMetrics();
            boolean dark = LiquidGlassKit.isDarkMode(context);
            boolean en = Utils.IsEnglish();

            final Dialog dialog = new Dialog(context);
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
            dialog.setOnDismissListener(d -> sheetShowing.set(false));

            final LinearLayout sheetRoot = new LinearLayout(context);
            sheetRoot.setOrientation(LinearLayout.VERTICAL);
            sheetRoot.setBackground(LiquidGlassKit.createSheetSurface(context, 30f));
            sheetRoot.setClipToPadding(false);

            final List<LinearLayout> sectionCards = new ArrayList<>();
            final List<View> accentButtons = new ArrayList<>();

            final Runnable applyLiveGlassTheme = () ->
            {
                LiquidGlassKit.notifyStyleChanged();
                sheetRoot.setBackground(LiquidGlassKit.createSheetSurface(context, 30f));
                for (LinearLayout card : sectionCards)
                {
                    card.setBackground(LiquidGlassKit.createCardSurface(context, 22f, false));
                }
                for (View btn : accentButtons)
                {
                    btn.setBackground(LiquidGlassKit.createAccentPill(context, 18f));
                }
                Window w = dialog.getWindow();
                if (w != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
                {
                    try
                    {
                        w.setBackgroundBlurRadius(LiquidGlassKit.dpInt(context,
                            LiquidGlassKit.computeWindowBlurRadiusDp(Config.getGlassOpacity())));
                    }
                    catch (Throwable ignored) {}
                }
                sheetRoot.invalidate();
            };

            final Runnable dismissAction = () ->
                MotionKit.animateSheetDismiss(dialog, sheetRoot, CONTROL_CENTER_BLUR_RADIUS);

            // ==================== Drag Handle + Hero Header ====================
            LinearLayout dragHeader = new LinearLayout(context);
            dragHeader.setOrientation(LinearLayout.VERTICAL);
            dragHeader.setPadding(
                LiquidGlassKit.dpInt(context, 16),
                LiquidGlassKit.dpInt(context, 10),
                LiquidGlassKit.dpInt(context, 16),
                LiquidGlassKit.dpInt(context, 12));

            View handle = new View(context);
            LinearLayout.LayoutParams handleLp = new LinearLayout.LayoutParams(
                LiquidGlassKit.dpInt(context, 40), LiquidGlassKit.dpInt(context, 4));
            handleLp.gravity = Gravity.CENTER_HORIZONTAL;
            handleLp.bottomMargin = LiquidGlassKit.dpInt(context, 12);
            handle.setLayoutParams(handleLp);
            GradientDrawable handleBg = new GradientDrawable();
            handleBg.setCornerRadius(LiquidGlassKit.dp(context, 10));
            handleBg.setColor(LiquidGlassKit.handleColor(context));
            handle.setBackground(handleBg);
            dragHeader.addView(handle);

            LinearLayout heroRow = new LinearLayout(context);
            heroRow.setOrientation(LinearLayout.HORIZONTAL);
            heroRow.setGravity(Gravity.CENTER_VERTICAL);

            BrandEmblemView emblem = new BrandEmblemView(context);
            int emblemSize = LiquidGlassKit.dpInt(context, 44);
            LinearLayout.LayoutParams emblemLp = new LinearLayout.LayoutParams(emblemSize, emblemSize);
            emblemLp.rightMargin = LiquidGlassKit.dpInt(context, 12);
            emblem.setLayoutParams(emblemLp);
            heroRow.addView(emblem);

            LinearLayout titleCol = new LinearLayout(context);
            titleCol.setOrientation(LinearLayout.VERTICAL);
            titleCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView brandTitle = new TextView(context);
            brandTitle.setText("zaloXpose");
            brandTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f);
            brandTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            brandTitle.setTextColor(LiquidGlassKit.textPrimary(context));
            brandTitle.setLetterSpacing(-0.02f);
            titleCol.addView(brandTitle);

            TextView brandSub = new TextView(context);
            brandSub.setText("by Cale Nguy3n · v" + ModUpdateChecker.CURRENT_VERSION);
            brandSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            brandSub.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            brandSub.setTextColor(Color.WHITE);
            brandSub.setPadding(
                LiquidGlassKit.dpInt(context, 8),
                LiquidGlassKit.dpInt(context, 2),
                LiquidGlassKit.dpInt(context, 8),
                LiquidGlassKit.dpInt(context, 2));
            brandSub.setBackground(LiquidGlassKit.createPillSurface(context, true));
            LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            subLp.topMargin = LiquidGlassKit.dpInt(context, 3);
            brandSub.setLayoutParams(subLp);
            titleCol.addView(brandSub);

            heroRow.addView(titleCol);

            TextView closeBtn = new TextView(context);
            closeBtn.setText("✕");
            closeBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            closeBtn.setTypeface(Typeface.DEFAULT_BOLD);
            closeBtn.setTextColor(LiquidGlassKit.textSecondary(context));
            closeBtn.setGravity(Gravity.CENTER);
            int closeSize = LiquidGlassKit.dpInt(context, 34);
            closeBtn.setLayoutParams(new LinearLayout.LayoutParams(closeSize, closeSize));
            closeBtn.setBackground(LiquidGlassKit.createPillSurface(context, false));
            MotionKit.attachLiquidPress(closeBtn, 0.86f, true);
            closeBtn.setOnClickListener(v -> dismissAction.run());
            heroRow.addView(closeBtn);

            dragHeader.addView(heroRow);

            // Live Status Telemetry Strip (Voice DSP / Glass / Privacy / Hook Health)
            HorizontalScrollView statusScroll = new HorizontalScrollView(context);
            statusScroll.setHorizontalScrollBarEnabled(false);
            LinearLayout.LayoutParams ssLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            ssLp.topMargin = LiquidGlassKit.dpInt(context, 10);
            statusScroll.setLayoutParams(ssLp);

            LinearLayout statusRow = new LinearLayout(context);
            statusRow.setOrientation(LinearLayout.HORIZONTAL);
            statusScroll.addView(statusRow);

            final TextView stVoiceChip = createStatusPill(context);
            final TextView stGlassChip = createStatusPill(context);
            final TextView stShieldChip = createStatusPill(context);
            final TextView stHealthChip = createStatusPill(context);
            statusRow.addView(stVoiceChip);
            statusRow.addView(stGlassChip);
            statusRow.addView(stShieldChip);
            statusRow.addView(stHealthChip);
            dragHeader.addView(statusScroll);

            // Pinned Category Navigation Bar (All | Visual | Voice & Chat | Privacy | System)
            final int CAT_ALL = 0xFF;
            final int CAT_VISUAL = 1;
            final int CAT_VOICE_CHAT = 2;
            final int CAT_PRIVACY = 4;
            final int CAT_SYSTEM = 8;
            final int[] catMasks = {CAT_ALL, CAT_VISUAL, CAT_VOICE_CHAT, CAT_PRIVACY, CAT_SYSTEM};
            final String[] catTitles = en
                ? new String[]{"All", "Visual", "Voice & Chat", "Privacy", "System"}
                : new String[]{"Tất cả", "Giao diện", "Voice & Chat", "Bảo mật", "Hệ thống"};

            HorizontalScrollView catScroll = new HorizontalScrollView(context);
            catScroll.setHorizontalScrollBarEnabled(false);
            LinearLayout.LayoutParams catSLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            catSLp.topMargin = LiquidGlassKit.dpInt(context, 9);
            catScroll.setLayoutParams(catSLp);

            LinearLayout catRow = new LinearLayout(context);
            catRow.setOrientation(LinearLayout.HORIZONTAL);
            catScroll.addView(catRow);
            final TextView[] catPills = new TextView[catTitles.length];
            for (int i = 0; i < catTitles.length; i++)
            {
                TextView p = new TextView(context);
                p.setText(catTitles[i]);
                p.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.2f);
                p.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                p.setGravity(Gravity.CENTER);
                p.setClickable(true);
                p.setPadding(
                    LiquidGlassKit.dpInt(context, 13), LiquidGlassKit.dpInt(context, 6),
                    LiquidGlassKit.dpInt(context, 13), LiquidGlassKit.dpInt(context, 6));
                LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (i < catTitles.length - 1) pLp.rightMargin = LiquidGlassKit.dpInt(context, 6);
                p.setLayoutParams(pLp);
                MotionKit.attachLiquidPress(p, 0.92f, true);
                catPills[i] = p;
                catRow.addView(p);
            }
            dragHeader.addView(catScroll);

            MotionKit.attachSwipeToDismiss(dragHeader, sheetRoot, dismissAction);
            sheetRoot.addView(dragHeader);

            View topDivider = new View(context);
            topDivider.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, LiquidGlassKit.dpInt(context, 0.8f))));
            topDivider.setBackgroundColor(dark ? 0x22FFFFFF : 0x18183258);
            sheetRoot.addView(topDivider);

            // ==================== Scrollable Content ====================
            ScrollView scroll = new ScrollView(context);
            scroll.setVerticalScrollBarEnabled(false);
            scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
            scroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

            LinearLayout content = new LinearLayout(context);
            content.setOrientation(LinearLayout.VERTICAL);
            int padH = LiquidGlassKit.dpInt(context, 14);
            content.setPadding(padH, LiquidGlassKit.dpInt(context, 12), padH, LiquidGlassKit.dpInt(context, 22));
            scroll.addView(content);
            sheetRoot.addView(scroll);

            final List<View> animCards = new ArrayList<>();
            final List<CategorizedBlock> categorizedBlocks = new ArrayList<>();

            // ==================== QUICK ACTION BUTTON BAR (1-TAP CONTROLS) ====================
            LinearLayout quickBar = new LinearLayout(context);
            quickBar.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams qbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            qbLp.bottomMargin = LiquidGlassKit.dpInt(context, 8);
            quickBar.setLayoutParams(qbLp);

            TextView qGroupBtn = createQuickTile(context, en ? "Members" : "Nhóm & TV", false);
            qGroupBtn.setOnClickListener(v -> MemberManagementHook.openManager(context));
            quickBar.addView(qGroupBtn);

            TextView qDriveBtn = createQuickTile(context, en ? "Drive" : "Sao lưu", false);
            qDriveBtn.setOnClickListener(v -> DriveBackupHelper.showDriveBackupBridgeSheet(context, "", null));
            quickBar.addView(qDriveBtn);

            final TextView qShieldBtn = createQuickTile(context,
                en ? "Shield" : "Riêng tư", PrivacyShieldHook.isShieldActive());
            final Runnable[] refreshStatusStripRef = {null};
            qShieldBtn.setOnClickListener(v -> PrivacyShieldHook.toggleFromUi(context, () ->
            {
                boolean on = PrivacyShieldHook.isShieldActive();
                qShieldBtn.setBackground(LiquidGlassKit.createCardSurface(context, 16f, on));
                qShieldBtn.setTextColor(on ? LiquidGlassKit.accent(context) : LiquidGlassKit.textPrimary(context));
                if (refreshStatusStripRef[0] != null) refreshStatusStripRef[0].run();
                Toast.makeText(context, on
                    ? (en ? "Privacy Shield ON" : "Đã bật Chế độ riêng tư")
                    : (en ? "Privacy Shield OFF" : "Đã tắt Chế độ riêng tư"), Toast.LENGTH_SHORT).show();
            }));
            quickBar.addView(qShieldBtn);

            TextView qPinBtn = createQuickTile(context, en ? "PIN Lock" : "Khoá PIN", SecurityLockHelper.isPinConfigured());
            qPinBtn.setOnClickListener(v -> SecurityLockHelper.showPinSetupDialog(context, () ->
            {
                boolean has = SecurityLockHelper.isPinConfigured();
                qPinBtn.setBackground(LiquidGlassKit.createCardSurface(context, 16f, has));
                qPinBtn.setTextColor(has ? LiquidGlassKit.accent(context) : LiquidGlassKit.textPrimary(context));
            }));
            ((LinearLayout.LayoutParams) qPinBtn.getLayoutParams()).rightMargin = 0;
            quickBar.addView(qPinBtn);

            content.addView(quickBar);
            animCards.add(quickBar);

            // Featured Voice DSP & Nuke Voice Studio Card (1-tap Studio + 1-tap NUKE toggle)
            final LinearLayout voiceDspBar = new LinearLayout(context);
            voiceDspBar.setOrientation(LinearLayout.HORIZONTAL);
            voiceDspBar.setGravity(Gravity.CENTER_VERTICAL);
            voiceDspBar.setClickable(true);
            voiceDspBar.setPadding(
                LiquidGlassKit.dpInt(context, 14), LiquidGlassKit.dpInt(context, 12),
                LiquidGlassKit.dpInt(context, 12), LiquidGlassKit.dpInt(context, 12));
            LinearLayout.LayoutParams vdLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            vdLp.bottomMargin = LiquidGlassKit.dpInt(context, 8);
            voiceDspBar.setLayoutParams(vdLp);

            LinearLayout vdTextCol = new LinearLayout(context);
            vdTextCol.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams vdtLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            vdtLp.rightMargin = LiquidGlassKit.dpInt(context, 8);
            vdTextCol.setLayoutParams(vdtLp);

            TextView vdTitle = new TextView(context);
            vdTitle.setText(en ? "Voice DSP · Clone & Nuke" : "Voice DSP · Nhân Bản & Nuke");
            vdTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.2f);
            vdTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            vdTitle.setTextColor(LiquidGlassKit.textPrimary(context));
            vdTextCol.addView(vdTitle);

            final TextView vdSub = new TextView(context);
            vdSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.4f);
            vdSub.setTextColor(LiquidGlassKit.textSecondary(context));
            vdSub.setPadding(0, LiquidGlassKit.dpInt(context, 2), 0, 0);
            vdTextCol.addView(vdSub);
            voiceDspBar.addView(vdTextCol);

            final TextView quickNukePill = new TextView(context);
            quickNukePill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
            quickNukePill.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            quickNukePill.setGravity(Gravity.CENTER);
            quickNukePill.setClickable(true);
            quickNukePill.setPadding(
                LiquidGlassKit.dpInt(context, 10), LiquidGlassKit.dpInt(context, 6),
                LiquidGlassKit.dpInt(context, 10), LiquidGlassKit.dpInt(context, 6));
            LinearLayout.LayoutParams qnLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            qnLp.rightMargin = LiquidGlassKit.dpInt(context, 6);
            quickNukePill.setLayoutParams(qnLp);
            MotionKit.attachLiquidPress(quickNukePill, 0.88f, true);
            voiceDspBar.addView(quickNukePill);

            final TextView vdBadge = new TextView(context);
            vdBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
            vdBadge.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            vdBadge.setPadding(
                LiquidGlassKit.dpInt(context, 10), LiquidGlassKit.dpInt(context, 6),
                LiquidGlassKit.dpInt(context, 10), LiquidGlassKit.dpInt(context, 6));
            voiceDspBar.addView(vdBadge);

            final Runnable refreshVoiceDspBanner = () ->
            {
                boolean dspOn = Config.getVoiceDspEnabled();
                boolean nukeOn = dspOn && Config.getVoiceDspNukeEnabled();
                int modeRgb = VoiceDspSheet.resolveModeAccentRgb();
                voiceDspBar.setBackground(LiquidGlassKit.createTintedCardSurface(context, 18f, modeRgb, dspOn));
                vdSub.setText(VoiceDspSheet.buildSummaryLine(en));

                quickNukePill.setText(nukeOn ? "NUKE ON" : "NUKE");
                quickNukePill.setBackground(nukeOn
                    ? LiquidGlassKit.createTintedPill(context, 11f, 0xEF4444)
                    : LiquidGlassKit.createTintedCardSurface(context, 11f, 0xEF4444, false));
                quickNukePill.setTextColor(nukeOn ? Color.WHITE : 0xFFEF4444);

                vdBadge.setText(dspOn ? VoiceDspSheet.getActiveModeLabel(en) : (en ? "STUDIO" : "MỞ DSP"));
                vdBadge.setBackground(dspOn
                    ? LiquidGlassKit.createTintedPill(context, 11f, modeRgb)
                    : LiquidGlassKit.createPillSurface(context, false));
                vdBadge.setTextColor(dspOn ? Color.WHITE : LiquidGlassKit.textSecondary(context));

                if (refreshStatusStripRef[0] != null) refreshStatusStripRef[0].run();
            };

            refreshStatusStripRef[0] = () ->
            {
                boolean dspOn = Config.getVoiceDspEnabled();
                int modeRgb = VoiceDspSheet.resolveModeAccentRgb();
                stVoiceChip.setText(dspOn
                    ? ("● Voice: " + VoiceDspSheet.getActiveModeLabel(en))
                    : (en ? "● Voice: Off" : "● Voice: Tắt"));
                stVoiceChip.setBackground(dspOn
                    ? LiquidGlassKit.createTintedPill(context, 999f, modeRgb)
                    : LiquidGlassKit.createPillSurface(context, false));
                stVoiceChip.setTextColor(dspOn ? Color.WHITE : LiquidGlassKit.textSecondary(context));

                int opPct = Math.round(Config.getGlassOpacity() * 100f);
                boolean glassOn = Config.getEnableLiquidGlass();
                stGlassChip.setText(glassOn
                    ? ("● Glass " + opPct + "%")
                    : (en ? "● Glass Off" : "● Glass Tắt"));
                stGlassChip.setBackground(LiquidGlassKit.createPillSurface(context, glassOn));
                stGlassChip.setTextColor(glassOn ? LiquidGlassKit.accent(context) : LiquidGlassKit.textSecondary(context));

                boolean shieldOn = PrivacyShieldHook.isShieldActive();
                stShieldChip.setText(shieldOn
                    ? (en ? "● Shield ON" : "● Riêng tư BẬT")
                    : (en ? "● Shield Off" : "● Riêng tư Tắt"));
                stShieldChip.setBackground(LiquidGlassKit.createPillSurface(context, shieldOn));
                stShieldChip.setTextColor(shieldOn ? LiquidGlassKit.accent(context) : LiquidGlassKit.textSecondary(context));

                int totalH = HookHealthRegistry.getTotalCount();
                int okH = HookHealthRegistry.getHealthyCount();
                int failH = HookHealthRegistry.getFailedCount();
                int healthRgb = failH > 0 ? 0xF59E0B : 0x10B981;
                stHealthChip.setText(totalH > 0
                    ? ("● Hooks " + okH + "/" + totalH)
                    : (en ? "● Hooks Ready" : "● Hooks Sẵn sàng"));
                stHealthChip.setBackground(LiquidGlassKit.createTintedCardSurface(context, 999f, healthRgb, failH > 0));
                stHealthChip.setTextColor(failH > 0 ? Color.WHITE : (0xFF000000 | healthRgb));
            };

            refreshVoiceDspBanner.run();
            MotionKit.attachLiquidPress(voiceDspBar, 0.96f, true);
            quickNukePill.setOnClickListener(v ->
            {
                boolean nextNuke = !(Config.getVoiceDspEnabled() && Config.getVoiceDspNukeEnabled());
                Config.setVoiceDspNukeEnabled(nextNuke);
                if (nextNuke)
                {
                    Config.setVoiceDspEnabled(true);
                    if (Config.getVoiceDspGainDb() < 10.0f) Config.setVoiceDspGainDb(16.0f);
                    if (Config.getVoiceDspEqBassDb() < 6.0f) Config.setVoiceDspEqBassDb(10.0f);
                    Config.setVoiceDspNoiseGateDb(-60.0f);
                }
                refreshVoiceDspBanner.run();
                Toast.makeText(context, nextNuke
                    ? (en ? "NUKE VOICE ARMED (Discord Loud Mic)" : "ĐÃ BẬT NUKE VOICE (Mic ồm ồm siêu to)")
                    : (en ? "NUKE VOICE OFF" : "Đã tắt NUKE VOICE"), Toast.LENGTH_SHORT).show();
            });
            voiceDspBar.setOnClickListener(v -> VoiceDspSheet.show(context, refreshVoiceDspBanner));
            stVoiceChip.setOnClickListener(v -> VoiceDspSheet.show(context, refreshVoiceDspBanner));
            content.addView(voiceDspBar);
            animCards.add(voiceDspBar);
            categorizedBlocks.add(new CategorizedBlock(CAT_VOICE_CHAT, null, voiceDspBar));

            // -------------------- SECTION 1: LIQUID GLASS OPACITY, LIGHTING & MOTION --------------------
            TextView lblMotion = addSectionLabel(context, content, en ? "LIQUID GLASS & 120HZ MOTION" : "LIQUID GLASS & HIỆU ỨNG ÁNH SÁNG");
            LinearLayout motionCard = createGlassSectionCard(context, sectionCards);
            addSwitchRow(context, motionCard,
                en ? "Liquid Glass interface" : "Giao diện Liquid Glass",
                en ? "Translucent dock, top bar, input capsule & optical glass menus" : "Thanh điều hướng nổi, khung nhập kính & hộp thoại quang học",
                Config.getEnableLiquidGlass(), enabled ->
                {
                    Config.setEnableLiquidGlass(enabled);
                    if (refreshStatusStripRef[0] != null) refreshStatusStripRef[0].run();
                }, true);

            // Continuous Transparency Slider (0% crystal clear -> 100% solid opaque)
            Runnable syncGlassSliders = addGlassSlidersBlock(context, motionCard, en, () ->
            {
                applyLiveGlassTheme.run();
                if (refreshStatusStripRef[0] != null) refreshStatusStripRef[0].run();
            });
            addCardDivider(context, motionCard);

            addSwitchRow(context, motionCard,
                en ? "120Hz fluid spring motion" : "Hiệu ứng chuyển động 120Hz",
                en ? "Tab parallax, scroll wave, bubble spring launch" : "Chuyển tab parallax, sóng lướt danh sách, bung tin nhắn",
                Config.getEnableFluidAnimations(), Config::setEnableFluidAnimations, true);
            addSwitchRow(context, motionCard,
                en ? "Glass spark burst on send" : "Hiệu ứng hạt kính khi gửi tin",
                en ? "Radiant glass droplets radiating from the Send button" : "Bung vòng sóng và hạt kính sáng khi bấm gửi tin nhắn",
                Config.getEnableSendSpark(), Config::setEnableSendSpark, true);
            addSwitchRow(context, motionCard,
                en ? "120Hz list scroll wave" : "Sóng cuộn danh sách 120Hz",
                en ? "Smooth spring entry when scrolling chats & lists (zero idle jitter)" : "Lướt danh sách và tin nhắn mượt theo quán tính lò xo (không giật khi đứng yên)",
                Config.getEnableListScrollMotion(), Config::setEnableListScrollMotion, true);
            addSwitchRow(context, motionCard,
                en ? "Dialog & popup spring motion" : "Hiệu ứng bung hộp thoại lò xo",
                en ? "Fluid elastic pop-in for native Zalo dialogs & menus" : "Hiệu ứng bật đàn hồi mượt mà cho hộp thoại và menu của Zalo",
                Config.getEnableDialogMotion(), Config::setEnableDialogMotion, true);
            addSegmentedRow(context, motionCard,
                en ? "Motion intensity" : "Cường độ hiệu ứng",
                new String[]{
                    en ? "Subtle" : "Tinh tế",
                    en ? "Vivid" : "Sống động",
                    en ? "Expressive" : "Siêu nổi bật"
                },
                Math.max(0, Math.min(Config.getAnimationIntensity(), 2)),
                Config::setAnimationIntensity,
                false);
            content.addView(motionCard);
            animCards.add(motionCard);
            categorizedBlocks.add(new CategorizedBlock(CAT_VISUAL, lblMotion, motionCard));

            // -------------------- SECTION 2: DEEP UI & PER-COMPONENT COLOR STUDIO --------------------
            TextView lblColor = addSectionLabel(context, content, en ? "DEEP UI COLOR STUDIO" : "TUỲ BIẾN MÀU GIAO DIỆN CHUYÊN SÂU");
            LinearLayout colorStudioCard = createGlassSectionCard(context, sectionCards);
            addDeepColorStudio(context, colorStudioCard, en, applyLiveGlassTheme, syncGlassSliders, brandSub, emblem);
            content.addView(colorStudioCard);
            animCards.add(colorStudioCard);
            categorizedBlocks.add(new CategorizedBlock(CAT_VISUAL, lblColor, colorStudioCard));

            // -------------------- SECTION 3: SECURITY & APP LOCK --------------------
            TextView lblSec = addSectionLabel(context, content, en ? "SECURITY & ACCESS PROTECTION" : "BẢO MẬT & KHOÁ QUYỀN TRUY CẬP");
            LinearLayout secCard = createGlassSectionCard(context, sectionCards);
            final LiquidSwitchView[] appLockSwitchRef = {null};
            appLockSwitchRef[0] = addSwitchRow(context, secCard,
                en ? "Enable zaloXpose Lock" : "Bật khoá bảo mật zaloXpose",
                en ? "Require PIN or Biometric before opening protected controls" : "Yêu cầu mã PIN hoặc vân tay khi mở tính năng bảo mật",
                Config.getAppLockEnabled(), enabled ->
                {
                    if (enabled && !SecurityLockHelper.isPinConfigured())
                    {
                        // Do not persist app_lock_enabled=true before PIN setup succeeds
                        if (appLockSwitchRef[0] != null) appLockSwitchRef[0].setChecked(false, false);
                        SecurityLockHelper.showPinSetupDialog(context, () ->
                        {
                            boolean nowOn = Config.getAppLockEnabled();
                            if (appLockSwitchRef[0] != null) appLockSwitchRef[0].setChecked(nowOn, true);
                            boolean has = SecurityLockHelper.isPinConfigured();
                            qPinBtn.setBackground(LiquidGlassKit.createCardSurface(context, 16f, has));
                            qPinBtn.setTextColor(has ? LiquidGlassKit.accent(context) : LiquidGlassKit.textPrimary(context));
                        });
                    }
                    else if (!enabled && SecurityLockHelper.isLockActive(context))
                    {
                        // Require authentication before disabling an active lock
                        if (appLockSwitchRef[0] != null) appLockSwitchRef[0].setChecked(true, false);
                        android.app.Activity host = (context instanceof android.app.Activity a) ? a : ZaloXposedSettingsMenuHook.getTopActivity();
                        if (host != null && !host.isFinishing() && !host.isDestroyed())
                        {
                            SecurityLockHelper.requireUnlock(host, () ->
                            {
                                Config.setAppLockEnabled(false);
                                if (appLockSwitchRef[0] != null) appLockSwitchRef[0].setChecked(false, true);
                            });
                        }
                    }
                    else
                    {
                        Config.setAppLockEnabled(enabled);
                    }
                }, true);
            addActionRow(context, secCard,
                SecurityLockHelper.isPinConfigured()
                    ? (en ? "Change or remove PIN" : "Đổi hoặc xoá mã PIN")
                    : (en ? "Set up PIN code" : "Thiết lập mã PIN bảo mật"),
                SecurityLockHelper.isPinConfigured()
                    ? (en ? "PBKDF2-SHA256 PIN active (5-attempt lockout)" : "Mã PIN đang bật · khoá tạm 30s khi sai 5 lần")
                    : (en ? "4–32 digit PIN stored as salted hash" : "Mã PIN 4–32 số mã hoá PBKDF2 an toàn"),
                v -> SecurityLockHelper.showPinSetupDialog(context, () ->
                {
                    if (appLockSwitchRef[0] != null) appLockSwitchRef[0].setChecked(Config.getAppLockEnabled(), true);
                    boolean has = SecurityLockHelper.isPinConfigured();
                    qPinBtn.setBackground(LiquidGlassKit.createCardSurface(context, 16f, has));
                    qPinBtn.setTextColor(has ? LiquidGlassKit.accent(context) : LiquidGlassKit.textPrimary(context));
                }), true);
            addSwitchRow(context, secCard,
                en ? "Biometric / Device unlock" : "Mở khoá bằng vân tay / khuôn mặt",
                en ? "Use system fingerprint or face unlock alongside PIN" : "Dùng sinh trắc học thiết bị kèm mã PIN dự phòng",
                Config.getAppLockBiometric(), Config::setAppLockBiometric, true);
            addSwitchRow(context, secCard,
                en ? "Protect Control Center" : "Khoá Trung tâm điều khiển",
                null,
                Config.getAppLockProtectControlCenter(), Config::setAppLockProtectControlCenter, true);
            addSwitchRow(context, secCard,
                en ? "Protect Privacy Shield unlock" : "Khoá khi tắt Chế độ riêng tư",
                en ? "Also disables touch-to-peek while locked" : "Ngăn xem trộm khi nhấn giữ vào tin nhắn đang làm mờ",
                Config.getAppLockProtectPrivacyShield(), Config::setAppLockProtectPrivacyShield, true);
            addSwitchRow(context, secCard,
                en ? "Remember Privacy Shield state" : "Ghi nhớ Chế độ riêng tư khi mở lại app",
                null,
                Config.getPrivacyShieldPersist(), Config::setPrivacyShieldPersist, true);
            addSwitchRow(context, secCard,
                en ? "Enable DNS-over-HTTPS (DoH)" : "Bật DNS-over-HTTPS (DoH)",
                en ? "Keep Zalo encrypted DNS enabled (restart to apply)" : "Giữ kết nối DNS mã hoá an toàn (khởi động lại để áp dụng)",
                Config.getEnableDoh(), Config::setEnableDoh, false);
            content.addView(secCard);
            animCards.add(secCard);
            categorizedBlocks.add(new CategorizedBlock(CAT_PRIVACY, lblSec, secCard));

            // -------------------- SECTION 4: COMMUNITY & GOOGLE DRIVE BACKUP --------------------
            TextView lblMgmt = addSectionLabel(context, content, en ? "COMMUNITY MANAGER & CLOUD BACKUP" : "QUẢN LÝ CỘNG ĐỒNG & SAO LƯU");
            LinearLayout mgmtCard = createGlassSectionCard(context, sectionCards);
            addActionRow(context, mgmtCard,
                en ? "Manage Groups & Communities" : "Quản lý thành viên Nhóm & Cộng đồng",
                en ? "Search, notes, local mute & real owner/admin moderation" : "Tìm kiếm, ghi chú, ẩn cục bộ & quyền Trưởng/Phó nhóm thật",
                v -> MemberManagementHook.openManager(context), true);
            String driveStatus = DriveBackupHelper.getConnectedEmail();
            addActionRow(context, mgmtCard,
                en ? "Google Drive Bridge & Local Backup" : "Sửa sao lưu Google Drive & Sao lưu cục bộ",
                !driveStatus.isEmpty()
                    ? (en ? "Connected: " + driveStatus : "Đã kết nối OAuth2: " + driveStatus)
                    : (en ? "Fix \"An error occurred\" via OAuth2 or 1-tap local ZIP" : "Khắc phục lỗi \"Có lỗi xảy ra\" qua OAuth2 hoặc sao lưu cục bộ"),
                v -> DriveBackupHelper.showDriveBackupBridgeSheet(context, "", null), true);
            addSwitchRow(context, mgmtCard,
                en ? "Restore Google Drive backup menu" : "Hiện mục sao lưu Google Drive trong Zalo",
                en ? "Show Google Drive backup option alongside ZCloud" : "Mở lại tuỳ chọn sao lưu Google Drive trong Cài đặt Zalo",
                Config.getRestoreGoogleDriveBackup(), Config::setRestoreGoogleDriveBackup, false);
            content.addView(mgmtCard);
            animCards.add(mgmtCard);
            categorizedBlocks.add(new CategorizedBlock(CAT_SYSTEM | CAT_VOICE_CHAT, lblMgmt, mgmtCard));

            // -------------------- SECTION 5: COLORS, FONTS & SIZES --------------------
            TextView lblStyle = addSectionLabel(context, content, en ? "TEXT COLOR, FONT & SIZE" : "MÀU CHỮ, PHÔNG CHỮ & CỠ CHỮ");
            LinearLayout styleCard = createGlassSectionCard(context, sectionCards);

            addRtfColorSwatchRow(context, styleCard,
                en ? "Outgoing message color (everyone sees)" : "Màu chữ gửi đi mặc định (ai cũng thấy)",
                en ? "Official Zalo RTF visible on iOS, Android & PC" : "Chuẩn RTF Zalo — người nhận iOS, Android & PC đều thấy",
                true);

            final int[] rtfSizes = {0, 13, 18, 24};
            int curRtfSizeIdx = 0;
            int curRtfSize = Config.getDefaultRtfSize();
            for (int i = 0; i < rtfSizes.length; i++)
            {
                if (rtfSizes[i] == curRtfSize) { curRtfSizeIdx = i; break; }
            }
            addSegmentedRow(context, styleCard,
                en ? "Outgoing size (everyone sees)" : "Cỡ chữ gửi đi mặc định (ai cũng thấy)",
                new String[]{
                    en ? "Default" : "Chuẩn",
                    en ? "Small" : "Nhỏ",
                    en ? "Large" : "Lớn",
                    en ? "XL" : "Rất lớn"
                },
                curRtfSizeIdx,
                idx -> Config.setDefaultRtfSize(rtfSizes[idx]),
                true);

            addChatColorSwatchRow(context, styleCard,
                en ? "Chat screen text color" : "Màu chữ toàn bộ khung chat",
                en ? "Customize message reading color across all chats" : "Đổi màu hiển thị văn bản trong khung hội thoại",
                true);

            final float[] chatScales = {0.85f, 1.0f, 1.12f, 1.25f, 1.40f};
            int curScaleIdx = 1;
            float curScale = Config.getChatFontScale();
            for (int i = 0; i < chatScales.length; i++)
            {
                if (Math.abs(chatScales[i] - curScale) < 0.04f) { curScaleIdx = i; break; }
            }
            addSegmentedRow(context, styleCard,
                en ? "Chat text scale" : "Cỡ chữ hiển thị khung chat",
                new String[]{"85%", "100%", "112%", "125%", "140%"},
                curScaleIdx,
                idx -> Config.setChatFontScale(chatScales[idx]),
                true);

            addSegmentedRow(context, styleCard,
                en ? "Chat font family" : "Phông chữ khung chat",
                new String[]{
                    en ? "Default" : "Mặc định",
                    en ? "Bold" : "Đậm",
                    en ? "Italic" : "Nghiêng",
                    "Serif",
                    "Mono"
                },
                Math.max(0, Math.min(Config.getChatFontFamily(), 4)),
                Config::setChatFontFamily,
                true);

            addActionRow(context, styleCard,
                en ? "Inject Custom Font (.ttf / .otf)" : "Inject Font chữ (.ttf / .otf)",
                io.github.electroheavenvn.zaloxposed.hooks.ui.FontInjectHook.getActiveFontSummary(en),
                v -> io.github.electroheavenvn.zaloxposed.hooks.ui.FontInjectHook.showFontManagerSheet(context), true);

            addUnicodeFontSelectorRow(context, styleCard, false);
            content.addView(styleCard);
            categorizedBlocks.add(new CategorizedBlock(CAT_VISUAL | CAT_VOICE_CHAT, lblStyle, styleCard));

            // -------------------- SECTION 6: UNLIMITED & HIDDEN FEATURES --------------------
            TextView lblUnlock = addSectionLabel(context, content, en ? "UNLIMITED & HIDDEN ZALO FEATURES" : "MỞ KHOÁ GIỚI HẠN & TÍNH NĂNG ẨN");
            LinearLayout unlockCard = createGlassSectionCard(context, sectionCards);
            addSwitchRow(context, unlockCard,
                en ? "Unlimited pinned chats & messages" : "Không giới hạn ghim chat & ghim tin",
                en ? "Bypass Zalo's 5-chat pin cap and pinboard limits" : "Bỏ giới hạn ghim hội thoại và ghim tin nhắn trong nhóm",
                Config.getUnlimitedPin(), Config::setUnlimitedPin, true);
            addSwitchRow(context, unlockCard,
                en ? "Unlimited community joins & creation" : "Không giới hạn tham gia & tạo cộng đồng",
                en ? "Bypass community quota, member & onboarding caps" : "Bỏ giới hạn số lượng tham gia và sở hữu cộng đồng",
                Config.getUnlimitedCommunity(), Config::setUnlimitedCommunity, true);
            addSwitchRow(context, unlockCard,
                en ? "Unlock all hidden Zalo features" : "Mở khoá toàn bộ tính năng ẩn Zalo",
                en ? "Original HD photos, translate, voice-to-text, AI OCR, video filters" : "Ảnh HD gốc, dịch tin, voice-to-text E2EE, AI OCR, filter gọi video",
                Config.getUnlockHiddenFeatures(), Config::setUnlockHiddenFeatures, true);
            addSwitchRow(context, unlockCard,
                en ? "Unlock ZCloud" : "Mở khoá ZCloud",
                en ? "Enable ZCloud menus without increasing cloud quota" : "Mở khoá giao diện ZCloud (không tăng dung lượng máy chủ)",
                Config.getUnlockZCloud(), Config::setUnlockZCloud, true);
            addSwitchRow(context, unlockCard,
                en ? "Restore profile music" : "Phục hồi nhạc nền hồ sơ",
                en ? "Restore classic profile music picker" : "Thay thế tuỳ chọn nhạc hồ sơ ZStyle",
                Config.getRestoreProfileMusic(), Config::setRestoreProfileMusic, true);
            addSwitchRow(context, unlockCard,
                en ? "Extended chat & group menus" : "Mở rộng menu chat & nhóm",
                en ? "Enable hidden grid, right-panel and group settings options" : "Bật toàn bộ tuỳ chọn ẩn trong menu chat và cài đặt nhóm",
                Config.getEnableExtendedGridMenu() && Config.getEnableExtendedGroupRightMenu(),
                enabled ->
                {
                    Config.setEnableExtendedGridMenu(enabled);
                    Config.setEnableExtendedGroupRightMenu(enabled);
                    Config.setEnableExtendedGroupSettingMenu(enabled);
                }, true);
            addSwitchRow(context, unlockCard,
                en ? "Share hidden sticker packs" : "Cho phép chia sẻ bộ sticker ẩn",
                null,
                Config.getEnableShareHiddenStickerPack(), Config::setEnableShareHiddenStickerPack, false);
            content.addView(unlockCard);
            categorizedBlocks.add(new CategorizedBlock(CAT_VOICE_CHAT, lblUnlock, unlockCard));

            // -------------------- SECTION 7: CUSTOM APP WALLPAPER --------------------
            TextView lblBg = addSectionLabel(context, content, en ? "APP WALLPAPER" : "HÌNH NỀN TOÀN ỨNG DỤNG");
            LinearLayout bgCard = createGlassSectionCard(context, sectionCards);
            addSwitchRow(context, bgCard,
                en ? "Enable app wallpaper" : "Bật hình nền ứng dụng",
                en ? "Apply custom background across main screens" : "Hiển thị ảnh nền tuỳ chỉnh trên toàn màn hình chính",
                Config.getEnableBackground(),
                enabled ->
                {
                    Config.setEnableBackground(enabled);
                    CustomBackgroundHook.reloadBackground(context);
                }, true);
            addActionRow(context, bgCard,
                en ? "Select wallpaper from gallery" : "Chọn ảnh nền từ thư viện máy",
                CustomBackgroundHook.hasCustomBackground(context)
                    ? (en ? "Custom photo active — tap to change" : "Đang dùng ảnh riêng — chạm để đổi")
                    : (en ? "Choose an image from device storage" : "Chọn một bức ảnh từ máy của bạn"),
                v ->
                {
                    dismissAction.run();
                    if (callbacks != null) callbacks.onPickWallpaper(context);
                }, true);
            final float[] opacities = {0.15f, 0.25f, 0.40f, 0.60f, 0.85f};
            int curOpIdx = 1;
            float curOp = Config.getBackgroundOpacity();
            for (int i = 0; i < opacities.length; i++)
            {
                if (Math.abs(opacities[i] - curOp) < 0.05f) { curOpIdx = i; break; }
            }
            addSegmentedRow(context, bgCard,
                en ? "Wallpaper opacity" : "Độ rõ hình nền",
                new String[]{"15%", "25%", "40%", "60%", "85%"},
                curOpIdx,
                idx ->
                {
                    Config.setBackgroundOpacity(opacities[idx]);
                    CustomBackgroundHook.reloadBackground(context);
                }, true);
            addActionRow(context, bgCard,
                en ? "Remove custom wallpaper" : "Xoá ảnh nền tuỳ chỉnh",
                en ? "Revert back to clean default surface" : "Gỡ ảnh đã chọn, quay về nền mặc định",
                v ->
                {
                    if (callbacks != null) callbacks.onResetWallpaper(context);
                }, false);
            content.addView(bgCard);
            categorizedBlocks.add(new CategorizedBlock(CAT_VISUAL, lblBg, bgCard));

            // -------------------- SECTION 8: PRIVACY & CHAT UTILITIES --------------------
            TextView lblPrivacy = addSectionLabel(context, content, en ? "PRIVACY & CHAT UTILITIES" : "QUYỀN RIÊNG TƯ & TIỆN ÍCH CHAT");
            LinearLayout privacyCard = createGlassSectionCard(context, sectionCards);
            addActionRow(context, privacyCard,
                en ? "Liquid Glass Sticker Studio" : "Sticker Studio (Liquid Glass & Video)",
                en ? "Create real Liquid Glass / Glassmorphism video GIF & photo stickers" : "Tạo sticker video & ảnh hiệu ứng Liquid Glass, Glassmorphism thật và gửi ngay",
                v -> io.github.electroheavenvn.zaloxposed.hooks.ui.StickerStudioSheet.show(context, null), true);
            addSwitchRow(context, privacyCard,
                en ? "Privacy Shield" : "Chế độ riêng tư (Privacy Shield)",
                en ? "Use top quick button or long-press header to blur messages" : "Bấm nút nhanh ở trên hoặc giữ thanh tiêu đề để làm mờ tin nhắn",
                Config.getEnablePrivacyShield(), Config::setEnablePrivacyShield, true);
            addSwitchRow(context, privacyCard,
                en ? "Allow screenshots everywhere" : "Cho phép chụp màn hình mọi nơi",
                en ? "Bypass FLAG_SECURE in protected chats (PIN windows remain protected)" : "Gỡ chặn chụp ảnh chat bảo mật (cửa sổ PIN vẫn được bảo vệ)",
                Config.getDisableFlagSecure(), Config::setDisableFlagSecure, true);
            addSwitchRow(context, privacyCard,
                en ? "Local message editor & Custom Reaction" : "Sửa tin nhắn tại chỗ & React tuỳ chỉnh",
                en ? "Triple-tap any message or tap \"+\" on reaction bar for custom text/emoji" : "Chạm 3 lần vào tin nhắn hoặc bấm \"+\" thanh react để thả chữ/emoji bất kỳ",
                Config.getEnableClientMessageEditor(), Config::setEnableClientMessageEditor, true);
            addSwitchRow(context, privacyCard,
                en ? "Edit reply quote" : "Sửa trích dẫn khi trả lời",
                en ? "Tap quote bar or type /troll <quote> | <reply>" : "Chạm thanh trích dẫn hoặc gõ /troll <câu giả> | <trả lời>",
                Config.getEnableTrollReply(), Config::setEnableTrollReply, true);
            addSwitchRow(context, privacyCard,
                en ? "Anti-Recall messages" : "Chống thu hồi tin nhắn",
                null,
                Config.getEnableAntiRecall(), Config::setEnableAntiRecall, true);
            addSwitchRow(context, privacyCard,
                en ? "Include my recalled messages" : "Bao gồm tin nhắn tôi thu hồi",
                null,
                Config.getAntiRecallIncludeMe(), Config::setAntiRecallIncludeMe, true);
            addSwitchRow(context, privacyCard,
                en ? "Anti-Delete messages" : "Chống xoá tin nhắn",
                null,
                Config.getEnableAntiDelete(), Config::setEnableAntiDelete, true);
            addSwitchRow(context, privacyCard,
                en ? "Include messages deleted by me" : "Bao gồm tin nhắn tôi đã xoá",
                null,
                Config.getAntiDeleteIncludeMyDeletion(), Config::setAntiDeleteIncludeMyDeletion, true);
            addSwitchRow(context, privacyCard,
                en ? "Hide typing indicator" : "Ẩn trạng thái đang nhập",
                null,
                Config.getEnableSilentTyping(), Config::setEnableSilentTyping, true);
            addSwitchRow(context, privacyCard,
                en ? "Hide \"Seen\" status" : "Ẩn trạng thái Đã xem",
                null,
                Config.getBlockSendSeen(), Config::setBlockSendSeen, true);
            addSwitchRow(context, privacyCard,
                "Mini Chat (Chat Head)",
                en ? "Use Mini Chat instead of Android Bubbles (Android 11+)" : "Thay bong bóng Android bằng Mini Chat (Android 11+)",
                Config.getEnableChatHead(), Config::setEnableChatHead, true);
            addSwitchRow(context, privacyCard,
                en ? "Override disappearing message timer" : "Ghi đè thời gian tin nhắn tự xoá (TTL)",
                null,
                Config.getEnableTTLOverride(), Config::setEnableTTLOverride, true);
            addTtlInputRow(context, privacyCard, en);
            content.addView(privacyCard);
            categorizedBlocks.add(new CategorizedBlock(CAT_VOICE_CHAT | CAT_PRIVACY, lblPrivacy, privacyCard));

            // -------------------- SECTION 9: ADS & TRACKING --------------------
            TextView lblAds = addSectionLabel(context, content, en ? "ADS & TELEMETRY BLOCKER" : "CHẶN QUẢNG CÁO & THEO DÕI");
            LinearLayout adsCard = createGlassSectionCard(context, sectionCards);
            addSwitchRow(context, adsCard, en ? "Hide Media Box" : "Ẩn Media Box", null, Config.getHideMediaBox(), Config::setHideMediaBox, true);
            addSwitchRow(context, adsCard, en ? "Hide Business Box" : "Ẩn Business Box", null, Config.getHideBizBox(), Config::setHideBizBox, true);
            addSwitchRow(context, adsCard, en ? "Hide ZInstant Ads" : "Ẩn quảng cáo ZInstant", null, Config.getHideZInstantAds(), Config::setHideZInstantAds, true);
            addSwitchRow(context, adsCard, en ? "Hide Timeline Ads" : "Ẩn quảng cáo Nhật ký", null, Config.getHideFeedItemZInstantAds(), Config::setHideFeedItemZInstantAds, true);
            addSwitchRow(context, adsCard, en ? "Block ads endpoints" : "Chặn máy chủ quảng cáo", null, Config.getBlockAdsEndpoints(), Config::setBlockAdsEndpoints, true);
            addSwitchRow(context, adsCard, en ? "Disable Firebase logging" : "Tắt ghi nhật ký Firebase", null, Config.getDisableFirebaseLogging(), Config::setDisableFirebaseLogging, true);
            addSwitchRow(context, adsCard, en ? "Disable Zalo tracking" : "Tắt theo dõi của Zalo", null, Config.getDisableZaloTracking(), Config::setDisableZaloTracking, true);
            addSwitchRow(context, adsCard, en ? "Block QoS endpoints" : "Chặn máy chủ QoS", null, Config.getBlockQoSEndpoints(), Config::setBlockQoSEndpoints, false);
            content.addView(adsCard);
            categorizedBlocks.add(new CategorizedBlock(CAT_PRIVACY, lblAds, adsCard));

            // -------------------- SECTION 10: BOTTOM NAVIGATION BAR --------------------
            TextView lblDock = addSectionLabel(context, content, en ? "BOTTOM DOCK TABS" : "TUỲ CHỈNH THANH ĐIỀU HƯỚNG ĐÁY");
            LinearLayout dockCard = createGlassSectionCard(context, sectionCards);
            addSwitchRow(context, dockCard, en ? "Enable bottom bar customization" : "Kích hoạt tuỳ chỉnh thanh đáy", null, Config.getEnableCustomizeBottomRow(), Config::setEnableCustomizeBottomRow, true);
            addSwitchRow(context, dockCard, en ? "Hide Discovery tab" : "Ẩn tab Khám phá", null, Config.getHideDiscoveryTab(), Config::setHideDiscoveryTab, true);
            addSwitchRow(context, dockCard, en ? "Hide Newsfeed tab" : "Ẩn tab Tường nhà", null, Config.getHideNewsFeedTab(), Config::setHideNewsFeedTab, true);
            addSwitchRow(context, dockCard, en ? "Show Groups tab" : "Hiện tab Nhóm", null, Config.getShowGroupsTab(), Config::setShowGroupsTab, true);
            addSwitchRow(context, dockCard, en ? "Show More tab" : "Hiện tab Thêm", null, Config.getShowMoreTab(), Config::setShowMoreTab, false);
            content.addView(dockCard);
            categorizedBlocks.add(new CategorizedBlock(CAT_VISUAL, lblDock, dockCard));

            // -------------------- SECTION 10.5: HOOK HEALTH DIAGNOSTICS --------------------
            TextView lblHealth = addSectionLabel(context, content, en ? "HOOK HEALTH DIAGNOSTICS" : "CHẨN ĐOÁN SỨC KHOẺ HOOK");
            LinearLayout healthCard = buildHookHealthCard(context, sectionCards, en);
            content.addView(healthCard);
            categorizedBlocks.add(new CategorizedBlock(CAT_SYSTEM, lblHealth, healthCard));

            // -------------------- SECTION 11: SYSTEM & CONFIG BACKUP --------------------
            TextView lblSys = addSectionLabel(context, content, en ? "SYSTEM & CONFIG" : "HỆ THỐNG & CẤU HÌNH");
            LinearLayout sysCard = createGlassSectionCard(context, sectionCards);
            addActionRow(context, sysCard,
                en ? "Check for updates (v" + ModUpdateChecker.CURRENT_VERSION + ")"
                   : "Kiểm tra cập nhật (v" + ModUpdateChecker.CURRENT_VERSION + ")",
                en ? "Fetch latest APK directly from GitHub Releases" : "Tự động kiểm tra & tải bản mới từ GitHub Releases",
                v -> ModUpdateChecker.checkManually(context), true);
            addActionRow(context, sysCard,
                en ? "Shortcuts & tips" : "Phím tắt & hướng dẫn sử dụng",
                en ? "Quick commands (/r, /rb, /big, /troll) & custom reactions" : "Lệnh màu chữ (/r, /rb, /big, /troll) và react tuỳ chỉnh",
                v ->
                {
                    if (callbacks != null) callbacks.onShowShortcuts(context);
                }, true);
            addActionRow(context, sysCard,
                en ? "Export configuration (Selective / AES-256)" : "Xuất cấu hình (Chọn lọc / Mã hoá AES-256)",
                en ? "Export All, Visual, Voice DSP or Privacy as JSON or encrypted .zxenc" : "Xuất từng nhóm (Giao diện, Voice DSP, Chat) dưới dạng JSON hoặc .zxenc mã hoá",
                v ->
                {
                    if (callbacks != null) callbacks.onExportConfig(context);
                }, true);
            addActionRow(context, sysCard,
                en ? "Import configuration (.json / .zxenc)" : "Nhập cấu hình (.json / .zxenc)",
                en ? "Restore plain JSON or password-encrypted AES-256-GCM backup" : "Khôi phục tệp JSON hoặc tệp sao lưu mã hoá có mật khẩu",
                v ->
                {
                    dismissAction.run();
                    if (callbacks != null) callbacks.onImportConfig(context);
                }, false);
            content.addView(sysCard);
            categorizedBlocks.add(new CategorizedBlock(CAT_SYSTEM, lblSys, sysCard));

            // Wire pinned category filter strip + live status chip shortcuts
            final Consumer<Integer> selectCategory = catIdx ->
            {
                int mask = catMasks[catIdx];
                for (int i = 0; i < catPills.length; i++)
                {
                    boolean active = (i == catIdx);
                    catPills[i].setBackground(active
                        ? LiquidGlassKit.createAccentPill(context, 13f)
                        : LiquidGlassKit.createPillSurface(context, false));
                    catPills[i].setTextColor(active ? Color.WHITE : LiquidGlassKit.textSecondary(context));
                }
                for (CategorizedBlock blk : categorizedBlocks)
                {
                    int vis = ((blk.categoryMask & mask) != 0) ? View.VISIBLE : View.GONE;
                    if (blk.label != null) blk.label.setVisibility(vis);
                    if (blk.card != null) blk.card.setVisibility(vis);
                }
                scroll.scrollTo(0, 0);
            };
            for (int i = 0; i < catPills.length; i++)
            {
                final int idx = i;
                catPills[i].setOnClickListener(v -> selectCategory.accept(idx));
            }
            stGlassChip.setOnClickListener(v -> selectCategory.accept(1));
            stShieldChip.setOnClickListener(v -> selectCategory.accept(3));
            stHealthChip.setOnClickListener(v -> selectCategory.accept(4));
            selectCategory.accept(0);

            // Primary Liquid Glass Accent Restart Button
            TextView restartBtn = new TextView(context);
            restartBtn.setText(en ? "Restart Zalo to apply changes" : "Khởi động lại Zalo để áp dụng");
            restartBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
            restartBtn.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            restartBtn.setTextColor(Color.WHITE);
            restartBtn.setGravity(Gravity.CENTER);
            restartBtn.setClickable(true);
            restartBtn.setBackground(LiquidGlassKit.createAccentPill(context, 18f));
            accentButtons.add(restartBtn);
            LinearLayout.LayoutParams restartLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, LiquidGlassKit.dpInt(context, 48));
            restartLp.topMargin = LiquidGlassKit.dpInt(context, 16);
            restartBtn.setLayoutParams(restartLp);
            MotionKit.attachLiquidPress(restartBtn, 0.96f, true);
            restartBtn.setOnClickListener(v ->
            {
                if (callbacks != null) callbacks.onRestartApp(context);
            });
            content.addView(restartBtn);

            TextView footerNote = new TextView(context);
            footerNote.setText("zaloXpose by Cale Nguy3n");
            footerNote.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            footerNote.setTextColor(LiquidGlassKit.textTertiary(context));
            footerNote.setGravity(Gravity.CENTER);
            footerNote.setPadding(0, LiquidGlassKit.dpInt(context, 12), 0, LiquidGlassKit.dpInt(context, 4));
            content.addView(footerNote);

            // ==================== Window Configuration ====================
            dialog.setCanceledOnTouchOutside(true);
            dialog.setContentView(sheetRoot);
            dialog.show();

            Window window = dialog.getWindow();
            if (window != null)
            {
                window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                window.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
                window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
                window.setDimAmount(dark ? 0.48f : 0.28f);
                window.setWindowAnimations(0);

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
                {
                    try
                    {
                        window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
                        window.setBackgroundBlurRadius(LiquidGlassKit.dpInt(context,
                            LiquidGlassKit.computeWindowBlurRadiusDp(Config.getGlassOpacity())));
                    }
                    catch (Throwable ignored) {}
                }

                WindowManager.LayoutParams lp = window.getAttributes();
                lp.width = dm.widthPixels - LiquidGlassKit.dpInt(context, 16);
                lp.height = (int) (dm.heightPixels * 0.89f);
                lp.y = LiquidGlassKit.dpInt(context, 10);
                window.setAttributes(lp);
            }

            MotionKit.animateSheetEnter(dialog, sheetRoot, CONTROL_CENTER_BLUR_RADIUS);

            if (Config.getEnableFluidAnimations())
            {
                for (int i = 0; i < Math.min(animCards.size(), 4); i++)
                {
                    MotionKit.animateSpringIn(animCards.get(i), 22f, 0.96f, 340, 45L * (i + 1));
                }
            }
        }
        catch (Throwable t)
        {
            sheetShowing.set(false);
            Logger.e("ZaloXposeControlCenter.show failed", t);
        }
    }

    // ==================== Continuous Liquid Glass Sliders & Presets ====================

    private static Runnable addGlassSlidersBlock(
        Context ctx, LinearLayout card, boolean en, Runnable onStyleChanged)
    {
        LinearLayout block = new LinearLayout(ctx);
        block.setOrientation(LinearLayout.VERTICAL);
        block.setPadding(0, LiquidGlassKit.dpInt(ctx, 10), 0, LiquidGlassKit.dpInt(ctx, 10));

        // 1. Opacity Slider (0% crystal clear -> 100% solid opaque)
        LinearLayout opHeader = new LinearLayout(ctx);
        opHeader.setOrientation(LinearLayout.HORIZONTAL);
        TextView opTitle = new TextView(ctx);
        opTitle.setText(en ? "Glass transparency (Clear → Solid)" : "Độ trong suốt kính (Trong suốt → Đục)");
        opTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.8f);
        opTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        opTitle.setTextColor(LiquidGlassKit.textPrimary(ctx));
        opTitle.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        opHeader.addView(opTitle);

        int initOp = Math.round(Config.getGlassOpacity() * 100f);
        TextView opValue = new TextView(ctx);
        opValue.setText(formatOpacityBadge(initOp, en));
        opValue.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.2f);
        opValue.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        opValue.setTextColor(LiquidGlassKit.accent(ctx));
        opHeader.addView(opValue);
        block.addView(opHeader);

        SeekBar opBar = new SeekBar(ctx);
        opBar.setMax(100);
        opBar.setProgress(initOp);
        opBar.setPadding(LiquidGlassKit.dpInt(ctx, 4), LiquidGlassKit.dpInt(ctx, 8),
            LiquidGlassKit.dpInt(ctx, 4), LiquidGlassKit.dpInt(ctx, 6));
        opBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener()
        {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser)
            {
                opValue.setText(formatOpacityBadge(progress, en));
                if (fromUser)
                {
                    Config.setGlassOpacity(progress / 100f);
                    onStyleChanged.run();
                }
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        block.addView(opBar);

        // 1-tap opacity presets
        HorizontalScrollView presetHsv = new HorizontalScrollView(ctx);
        presetHsv.setHorizontalScrollBarEnabled(false);
        LinearLayout presetRow = new LinearLayout(ctx);
        presetRow.setOrientation(LinearLayout.HORIZONTAL);
        presetHsv.addView(presetRow);

        final int[] presetVals = {10, 42, 72, 100};
        final String[] presetLabels = {
            en ? "Crystal (10%)" : "Kính trong (10%)",
            en ? "Frosted (42%)" : "Kính mờ (42%)",
            en ? "iOS Glass (72%)" : "Chuẩn iOS (72%)",
            en ? "Opaque (100%)" : "Đục đặc (100%)"
        };
        for (int i = 0; i < presetVals.length; i++)
        {
            final int val = presetVals[i];
            TextView pBtn = new TextView(ctx);
            pBtn.setText(presetLabels[i]);
            pBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            pBtn.setTextColor(LiquidGlassKit.textPrimary(ctx));
            pBtn.setPadding(
                LiquidGlassKit.dpInt(ctx, 10), LiquidGlassKit.dpInt(ctx, 5),
                LiquidGlassKit.dpInt(ctx, 10), LiquidGlassKit.dpInt(ctx, 5));
            pBtn.setBackground(LiquidGlassKit.createPillSurface(ctx, false));
            pBtn.setClickable(true);
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            plp.rightMargin = LiquidGlassKit.dpInt(ctx, 6);
            pBtn.setLayoutParams(plp);
            MotionKit.attachLiquidPress(pBtn, 0.90f, true);
            pBtn.setOnClickListener(v ->
            {
                opBar.setProgress(val);
                Config.setGlassOpacity(val / 100f);
                opValue.setText(formatOpacityBadge(val, en));
                onStyleChanged.run();
            });
            presetRow.addView(pBtn);
        }
        LinearLayout.LayoutParams pWrapLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pWrapLp.bottomMargin = LiquidGlassKit.dpInt(ctx, 12);
        presetHsv.setLayoutParams(pWrapLp);
        block.addView(presetHsv);

        // 2. Optical Lighting Intensity Slider (0%..150%)
        LinearLayout ltHeader = new LinearLayout(ctx);
        ltHeader.setOrientation(LinearLayout.HORIZONTAL);
        TextView ltTitle = new TextView(ctx);
        ltTitle.setText(en ? "Optical lighting & Fresnel rim" : "Ánh sáng quang học & viền khúc xạ");
        ltTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.8f);
        ltTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        ltTitle.setTextColor(LiquidGlassKit.textPrimary(ctx));
        ltTitle.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ltHeader.addView(ltTitle);

        int initLight = Math.round(Config.getGlassLightingIntensity() * 100f);
        TextView ltValue = new TextView(ctx);
        ltValue.setText(initLight + "%");
        ltValue.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.2f);
        ltValue.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        ltValue.setTextColor(LiquidGlassKit.accent(ctx));
        ltHeader.addView(ltValue);
        block.addView(ltHeader);

        SeekBar ltBar = new SeekBar(ctx);
        ltBar.setMax(150);
        ltBar.setProgress(initLight);
        ltBar.setPadding(LiquidGlassKit.dpInt(ctx, 4), LiquidGlassKit.dpInt(ctx, 8),
            LiquidGlassKit.dpInt(ctx, 4), LiquidGlassKit.dpInt(ctx, 2));
        ltBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener()
        {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser)
            {
                ltValue.setText(progress + "%");
                if (fromUser)
                {
                    Config.setGlassLightingIntensity(progress / 100f);
                    onStyleChanged.run();
                }
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        block.addView(ltBar);

        card.addView(block);
        return () ->
        {
            int curOp = Math.round(Config.getGlassOpacity() * 100f);
            int curLt = Math.round(Config.getGlassLightingIntensity() * 100f);
            opBar.setProgress(Math.max(0, Math.min(100, curOp)));
            opValue.setText(formatOpacityBadge(curOp, en));
            ltBar.setProgress(Math.max(0, Math.min(150, curLt)));
            ltValue.setText(curLt + "%");
        };
    }

    private static String formatOpacityBadge(int pct, boolean en)
    {
        if (pct <= 20) return pct + "% · " + (en ? "Clear" : "Trong");
        if (pct >= 92) return pct + "% · " + (en ? "Solid" : "Đục");
        return pct + "% · " + (en ? "Glass" : "Kính");
    }

    // ==================== Deep Color Studio (Palettes + Per-Component Colors) ====================

    private static void addDeepColorStudio(
        Context ctx, LinearLayout card, boolean en,
        Runnable onStyleChanged, Runnable syncGlassSliders, TextView brandSub, BrandEmblemView emblem)
    {
        LinearLayout block = new LinearLayout(ctx);
        block.setOrientation(LinearLayout.VERTICAL);
        block.setPadding(0, LiquidGlassKit.dpInt(ctx, 10), 0, LiquidGlassKit.dpInt(ctx, 10));

        // Part A: Curated System-Suggested Palettes
        TextView palTitle = new TextView(ctx);
        palTitle.setText(en ? "System-suggested palettes" : "Bảng màu gợi ý hệ thống");
        palTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        palTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        palTitle.setTextColor(LiquidGlassKit.textPrimary(ctx));
        palTitle.setPadding(0, 0, 0, LiquidGlassKit.dpInt(ctx, 8));
        block.addView(palTitle);

        HorizontalScrollView palScroll = new HorizontalScrollView(ctx);
        palScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout palRow = new LinearLayout(ctx);
        palRow.setOrientation(LinearLayout.HORIZONTAL);
        palScroll.addView(palRow);

        String currentPal = Config.getUiPaletteId();
        final TextView[] palPills = new TextView[LiquidGlassKit.PALETTES.length];
        for (int i = 0; i < LiquidGlassKit.PALETTES.length; i++)
        {
            final int idx = i;
            LiquidGlassKit.PaletteSpec p = LiquidGlassKit.PALETTES[i];
            boolean sel = p.id.equalsIgnoreCase(currentPal);
            TextView pill = new TextView(ctx);
            pill.setText("● " + (en ? p.nameEn : p.nameVi));
            pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.2f);
            pill.setTypeface(Typeface.create("sans-serif-medium", sel ? Typeface.BOLD : Typeface.NORMAL));
            pill.setTextColor(sel ? p.accentLight : LiquidGlassKit.textPrimary(ctx));
            pill.setPadding(
                LiquidGlassKit.dpInt(ctx, 12), LiquidGlassKit.dpInt(ctx, 7),
                LiquidGlassKit.dpInt(ctx, 12), LiquidGlassKit.dpInt(ctx, 7));
            pill.setBackground(LiquidGlassKit.createPillSurface(ctx, sel));
            pill.setClickable(true);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = LiquidGlassKit.dpInt(ctx, 7);
            pill.setLayoutParams(lp);
            MotionKit.attachLiquidPress(pill, 0.90f, true);
            pill.setOnClickListener(v ->
            {
                Config.setUiPaletteId(p.id);
                // Reset individual overrides so the selected system palette shines uniformly
                Config.setUiColorAccent(0);
                Config.setUiColorDock(0);
                Config.setUiColorTopBar(0);
                Config.setUiColorChatBar(0);
                Config.setUiColorSheet(0);
                Config.setUiColorCard(0);
                for (int j = 0; j < palPills.length; j++)
                {
                    boolean active = (j == idx);
                    LiquidGlassKit.PaletteSpec pj = LiquidGlassKit.PALETTES[j];
                    palPills[j].setBackground(LiquidGlassKit.createPillSurface(ctx, active));
                    palPills[j].setTextColor(active ? pj.accentLight : LiquidGlassKit.textPrimary(ctx));
                    palPills[j].setTypeface(Typeface.create("sans-serif-medium", active ? Typeface.BOLD : Typeface.NORMAL));
                }
                brandSub.setTextColor(LiquidGlassKit.accent(ctx));
                brandSub.setBackground(LiquidGlassKit.createPillSurface(ctx, true));
                emblem.refreshTheme();
                onStyleChanged.run();
            });
            palPills[i] = pill;
            palRow.addView(pill);
        }
        block.addView(palScroll);

        // Part B: Per-Component Color Picker
        TextView compTitle = new TextView(ctx);
        compTitle.setText(en ? "Per-component custom color" : "Chỉnh màu từng thành phần");
        compTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        compTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        compTitle.setTextColor(LiquidGlassKit.textPrimary(ctx));
        compTitle.setPadding(0, LiquidGlassKit.dpInt(ctx, 14), 0, LiquidGlassKit.dpInt(ctx, 8));
        block.addView(compTitle);

        final String[] compLabels = {
            en ? "Accent" : "Điểm nhấn",
            en ? "Bottom Dock" : "Thanh đáy",
            en ? "Top Bar" : "Thanh trên",
            en ? "Chat Bar" : "Khung nhập",
            en ? "Sheet" : "Cửa sổ",
            en ? "Card" : "Thẻ kính"
        };
        final int[] activeComp = {0};

        HorizontalScrollView compScroll = new HorizontalScrollView(ctx);
        compScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout compRow = new LinearLayout(ctx);
        compRow.setOrientation(LinearLayout.HORIZONTAL);
        compScroll.addView(compRow);

        final int[] swatches = {
            0,          // Follow palette
            0xFF007AFF, // Apple Blue
            0xFF0068FF, // Zalo Sapphire
            0xFF7C3AED, // Violet
            0xFFE11D48, // Rose
            0xFF059669, // Emerald
            0xFF06B6D4, // Cyan
            0xFFD97706, // Amber Gold
            0xFFEF4444, // Crimson
            0xFF141824, // Deep Obsidian
            0xFF1E293B, // Slate Dark
            0xFFF4F8FF, // Frost White
            0xFFFEF3C7  // Warm Pearl
        };

        HorizontalScrollView swScroll = new HorizontalScrollView(ctx);
        swScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        swLp.topMargin = LiquidGlassKit.dpInt(ctx, 10);
        swScroll.setLayoutParams(swLp);
        LinearLayout swRow = new LinearLayout(ctx);
        swRow.setOrientation(LinearLayout.HORIZONTAL);
        swScroll.addView(swRow);

        EditText hexEt = new EditText(ctx);
        hexEt.setHint("#RRGGBB");
        hexEt.setHintTextColor(LiquidGlassKit.textTertiary(ctx));
        hexEt.setTextColor(LiquidGlassKit.textPrimary(ctx));
        hexEt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        hexEt.setSingleLine(true);
        hexEt.setBackground(LiquidGlassKit.createInputSurface(ctx, 12f));
        hexEt.setPadding(
            LiquidGlassKit.dpInt(ctx, 12), LiquidGlassKit.dpInt(ctx, 8),
            LiquidGlassKit.dpInt(ctx, 12), LiquidGlassKit.dpInt(ctx, 8));

        final View[] dotViews = new View[swatches.length];
        Runnable refreshDots = () ->
        {
            int cur = getComponentColor(activeComp[0]);
            for (int i = 0; i < swatches.length; i++)
            {
                styleColorDot(ctx, dotViews[i], swatches[i], swatches[i] == cur);
            }
            hexEt.setText(cur != 0 ? String.format(Locale.US, "#%06X", cur & 0xFFFFFF) : "");
        };

        for (int i = 0; i < swatches.length; i++)
        {
            final int colorVal = swatches[i];
            View dot = createColorDot(ctx, colorVal, colorVal == getComponentColor(0));
            dot.setOnClickListener(v ->
            {
                setComponentColor(activeComp[0], colorVal);
                refreshDots.run();
                brandSub.setTextColor(LiquidGlassKit.accent(ctx));
                brandSub.setBackground(LiquidGlassKit.createPillSurface(ctx, true));
                emblem.refreshTheme();
                onStyleChanged.run();
            });
            dotViews[i] = dot;
            swRow.addView(dot);
        }

        final TextView[] compPills = new TextView[compLabels.length];
        for (int i = 0; i < compLabels.length; i++)
        {
            final int idx = i;
            TextView pill = new TextView(ctx);
            pill.setText(compLabels[i]);
            pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            pill.setTypeface(Typeface.create("sans-serif-medium", i == 0 ? Typeface.BOLD : Typeface.NORMAL));
            pill.setTextColor(i == 0 ? LiquidGlassKit.accent(ctx) : LiquidGlassKit.textPrimary(ctx));
            pill.setPadding(
                LiquidGlassKit.dpInt(ctx, 11), LiquidGlassKit.dpInt(ctx, 6),
                LiquidGlassKit.dpInt(ctx, 11), LiquidGlassKit.dpInt(ctx, 6));
            pill.setBackground(LiquidGlassKit.createPillSurface(ctx, i == 0));
            pill.setClickable(true);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = LiquidGlassKit.dpInt(ctx, 6);
            pill.setLayoutParams(lp);
            MotionKit.attachLiquidPress(pill, 0.90f, true);
            pill.setOnClickListener(v ->
            {
                activeComp[0] = idx;
                for (int j = 0; j < compPills.length; j++)
                {
                    boolean sel = (j == idx);
                    compPills[j].setBackground(LiquidGlassKit.createPillSurface(ctx, sel));
                    compPills[j].setTextColor(sel ? LiquidGlassKit.accent(ctx) : LiquidGlassKit.textPrimary(ctx));
                    compPills[j].setTypeface(Typeface.create("sans-serif-medium", sel ? Typeface.BOLD : Typeface.NORMAL));
                }
                refreshDots.run();
            });
            compPills[i] = pill;
            compRow.addView(pill);
        }

        block.addView(compScroll);
        block.addView(swScroll);

        // Custom Hex Input + Apply + Reset buttons
        LinearLayout hexRow = new LinearLayout(ctx);
        hexRow.setOrientation(LinearLayout.HORIZONTAL);
        hexRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hLp.topMargin = LiquidGlassKit.dpInt(ctx, 10);
        hexRow.setLayoutParams(hLp);

        LinearLayout.LayoutParams etLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        etLp.rightMargin = LiquidGlassKit.dpInt(ctx, 8);
        hexEt.setLayoutParams(etLp);
        hexRow.addView(hexEt);

        TextView applyHexBtn = new TextView(ctx);
        applyHexBtn.setText(en ? "Apply" : "Áp dụng");
        applyHexBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.2f);
        applyHexBtn.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        applyHexBtn.setTextColor(LiquidGlassKit.accent(ctx));
        applyHexBtn.setPadding(
            LiquidGlassKit.dpInt(ctx, 12), LiquidGlassKit.dpInt(ctx, 8),
            LiquidGlassKit.dpInt(ctx, 12), LiquidGlassKit.dpInt(ctx, 8));
        applyHexBtn.setBackground(LiquidGlassKit.createPillSurface(ctx, true));
        applyHexBtn.setClickable(true);
        LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        aLp.rightMargin = LiquidGlassKit.dpInt(ctx, 6);
        applyHexBtn.setLayoutParams(aLp);
        MotionKit.attachLiquidPress(applyHexBtn, 0.90f, true);
        applyHexBtn.setOnClickListener(v ->
        {
            String raw = hexEt.getText() != null ? hexEt.getText().toString().trim() : "";
            if (raw.isEmpty())
            {
                setComponentColor(activeComp[0], 0);
                refreshDots.run();
                onStyleChanged.run();
                return;
            }
            if (!raw.startsWith("#")) raw = "#" + raw;
            try
            {
                int parsed = Color.parseColor(raw);
                setComponentColor(activeComp[0], parsed);
                refreshDots.run();
                brandSub.setTextColor(LiquidGlassKit.accent(ctx));
                emblem.refreshTheme();
                onStyleChanged.run();
            }
            catch (Throwable ignored)
            {
                Toast.makeText(ctx, en ? "Invalid hex (use #RRGGBB)" : "Mã màu không hợp lệ (vd: #007AFF)", Toast.LENGTH_SHORT).show();
            }
        });
        hexRow.addView(applyHexBtn);

        TextView resetColorsBtn = new TextView(ctx);
        resetColorsBtn.setText(en ? "Reset" : "Mặc định");
        resetColorsBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.2f);
        resetColorsBtn.setTextColor(LiquidGlassKit.textSecondary(ctx));
        resetColorsBtn.setPadding(
            LiquidGlassKit.dpInt(ctx, 11), LiquidGlassKit.dpInt(ctx, 8),
            LiquidGlassKit.dpInt(ctx, 11), LiquidGlassKit.dpInt(ctx, 8));
        resetColorsBtn.setBackground(LiquidGlassKit.createPillSurface(ctx, false));
        resetColorsBtn.setClickable(true);
        MotionKit.attachLiquidPress(resetColorsBtn, 0.90f, true);
        resetColorsBtn.setOnClickListener(v ->
        {
            Config.setUiPaletteId("ios_ice");
            Config.setUiColorAccent(0);
            Config.setUiColorDock(0);
            Config.setUiColorTopBar(0);
            Config.setUiColorChatBar(0);
            Config.setUiColorSheet(0);
            Config.setUiColorCard(0);
            Config.setGlassOpacity(0.72f);
            Config.setGlassLightingIntensity(1.0f);
            for (int j = 0; j < palPills.length; j++)
            {
                LiquidGlassKit.PaletteSpec pj = LiquidGlassKit.PALETTES[j];
                boolean active = "ios_ice".equalsIgnoreCase(pj.id);
                palPills[j].setBackground(LiquidGlassKit.createPillSurface(ctx, active));
                palPills[j].setTextColor(active ? pj.accentLight : LiquidGlassKit.textPrimary(ctx));
                palPills[j].setTypeface(Typeface.create("sans-serif-medium", active ? Typeface.BOLD : Typeface.NORMAL));
            }
            if (syncGlassSliders != null) syncGlassSliders.run();
            refreshDots.run();
            brandSub.setTextColor(LiquidGlassKit.accent(ctx));
            brandSub.setBackground(LiquidGlassKit.createPillSurface(ctx, true));
            emblem.refreshTheme();
            onStyleChanged.run();
            Toast.makeText(ctx, en ? "Reset to iOS Ice default" : "Đã đặt lại màu & kính mặc định", Toast.LENGTH_SHORT).show();
        });
        hexRow.addView(resetColorsBtn);

        block.addView(hexRow);
        card.addView(block);
    }

    private static int getComponentColor(int idx)
    {
        switch (idx)
        {
            case 0: return Config.getUiColorAccent();
            case 1: return Config.getUiColorDock();
            case 2: return Config.getUiColorTopBar();
            case 3: return Config.getUiColorChatBar();
            case 4: return Config.getUiColorSheet();
            case 5: return Config.getUiColorCard();
            default: return 0;
        }
    }

    private static void setComponentColor(int idx, int argb)
    {
        switch (idx)
        {
            case 0: Config.setUiColorAccent(argb); break;
            case 1: Config.setUiColorDock(argb); break;
            case 2: Config.setUiColorTopBar(argb); break;
            case 3: Config.setUiColorChatBar(argb); break;
            case 4: Config.setUiColorSheet(argb); break;
            case 5: Config.setUiColorCard(argb); break;
        }
    }

    // ==================== Reusable Liquid Glass Building Blocks ====================

    private static TextView createQuickTile(Context ctx, String label, boolean active)
    {
        TextView btn = new TextView(ctx);
        btn.setText(label);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.2f);
        btn.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        btn.setTextColor(active ? LiquidGlassKit.accent(ctx) : LiquidGlassKit.textPrimary(ctx));
        btn.setGravity(Gravity.CENTER);
        btn.setClickable(true);
        btn.setSingleLine(true);
        btn.setBackground(LiquidGlassKit.createCardSurface(ctx, 16f, active));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LiquidGlassKit.dpInt(ctx, 42), 1f);
        lp.rightMargin = LiquidGlassKit.dpInt(ctx, 6);
        btn.setLayoutParams(lp);
        MotionKit.attachLiquidPress(btn, 0.92f, true);
        return btn;
    }

    private static final class CategorizedBlock
    {
        final int categoryMask;
        final View label;
        final View card;

        CategorizedBlock(int categoryMask, View label, View card)
        {
            this.categoryMask = categoryMask;
            this.label = label;
            this.card = card;
        }
    }

    private static TextView createStatusPill(Context ctx)
    {
        TextView tv = new TextView(ctx);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tv.setGravity(Gravity.CENTER);
        tv.setClickable(true);
        tv.setSingleLine(true);
        tv.setPadding(
            LiquidGlassKit.dpInt(ctx, 10), LiquidGlassKit.dpInt(ctx, 4),
            LiquidGlassKit.dpInt(ctx, 10), LiquidGlassKit.dpInt(ctx, 4));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = LiquidGlassKit.dpInt(ctx, 6);
        tv.setLayoutParams(lp);
        MotionKit.attachLiquidPress(tv, 0.90f, true);
        return tv;
    }

    private static LinearLayout buildHookHealthCard(Context ctx, List<LinearLayout> sectionCards, boolean en)
    {
        LinearLayout card = createGlassSectionCard(ctx, sectionCards);
        List<HookHealthRegistry.HookStatus> list = HookHealthRegistry.getAll();
        if (list.isEmpty())
        {
            TextView empty = new TextView(ctx);
            empty.setText(en
                ? "All core hooks are waiting for runtime initialization."
                : "Các hook lõi đang hoạt động bình thường.");
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            empty.setTextColor(LiquidGlassKit.textSecondary(ctx));
            empty.setPadding(0, LiquidGlassKit.dpInt(ctx, 10), 0, LiquidGlassKit.dpInt(ctx, 10));
            card.addView(empty);
            return card;
        }

        for (int i = 0; i < list.size(); i++)
        {
            HookHealthRegistry.HookStatus st = list.get(i);
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, LiquidGlassKit.dpInt(ctx, 9), 0, LiquidGlassKit.dpInt(ctx, 9));

            int dotColor = st.healthy ? 0xFF10B981 : 0xFFF59E0B;
            View dot = new View(ctx);
            int dSz = LiquidGlassKit.dpInt(ctx, 8);
            LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(dSz, dSz);
            dLp.rightMargin = LiquidGlassKit.dpInt(ctx, 9);
            dot.setLayoutParams(dLp);
            GradientDrawable dBg = new GradientDrawable();
            dBg.setShape(GradientDrawable.OVAL);
            dBg.setColor(dotColor);
            dot.setBackground(dBg);
            row.addView(dot);

            LinearLayout textCol = new LinearLayout(ctx);
            textCol.setOrientation(LinearLayout.VERTICAL);
            textCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView nameTv = new TextView(ctx);
            nameTv.setText(en ? st.nameEn : st.nameVi);
            nameTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            nameTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            nameTv.setTextColor(LiquidGlassKit.textPrimary(ctx));
            textCol.addView(nameTv);

            if (!st.detail.isEmpty())
            {
                TextView detTv = new TextView(ctx);
                detTv.setText(st.detail);
                detTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
                detTv.setTextColor(LiquidGlassKit.textSecondary(ctx));
                textCol.addView(detTv);
            }
            row.addView(textCol);

            TextView stateBadge = new TextView(ctx);
            stateBadge.setText(st.healthy ? "OK" : (en ? "WARN" : "LỖI"));
            stateBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
            stateBadge.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            stateBadge.setTextColor(st.healthy ? 0xFF10B981 : Color.WHITE);
            stateBadge.setPadding(
                LiquidGlassKit.dpInt(ctx, 8), LiquidGlassKit.dpInt(ctx, 3),
                LiquidGlassKit.dpInt(ctx, 8), LiquidGlassKit.dpInt(ctx, 3));
            stateBadge.setBackground(st.healthy
                ? LiquidGlassKit.createTintedCardSurface(ctx, 10f, 0x10B981, false)
                : LiquidGlassKit.createTintedPill(ctx, 10f, 0xF59E0B));
            row.addView(stateBadge);

            card.addView(row);
            if (i < list.size() - 1) addCardDivider(ctx, card);
        }
        return card;
    }

    private static TextView addSectionLabel(Context ctx, LinearLayout parent, String text)
    {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.2f);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tv.setLetterSpacing(0.06f);
        tv.setTextColor(LiquidGlassKit.textSecondary(ctx));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = LiquidGlassKit.dpInt(ctx, 8);
        lp.topMargin = LiquidGlassKit.dpInt(ctx, parent.getChildCount() == 0 ? 2 : 14);
        lp.bottomMargin = LiquidGlassKit.dpInt(ctx, 6);
        tv.setLayoutParams(lp);
        parent.addView(tv);
        return tv;
    }

    private static LinearLayout createGlassSectionCard(Context ctx, List<LinearLayout> tracker)
    {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(LiquidGlassKit.createCardSurface(ctx, 22f, false));
        card.setPadding(
            LiquidGlassKit.dpInt(ctx, 14),
            LiquidGlassKit.dpInt(ctx, 4),
            LiquidGlassKit.dpInt(ctx, 14),
            LiquidGlassKit.dpInt(ctx, 4));
        card.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        if (tracker != null) tracker.add(card);
        return card;
    }

    private static void addCardDivider(Context ctx, LinearLayout card)
    {
        View div = new View(ctx);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, LiquidGlassKit.dpInt(ctx, 0.6f)));
        div.setLayoutParams(lp);
        div.setBackgroundColor(LiquidGlassKit.isDarkMode(ctx) ? 0x1AFFFFFF : 0x14183258);
        card.addView(div);
    }

    private static LiquidSwitchView addSwitchRow(
        Context ctx, LinearLayout card,
        String title, String subtitle,
        boolean initialValue,
        Consumer<Boolean> onChanged,
        boolean dividerAfter)
    {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, LiquidGlassKit.dpInt(ctx, 11), 0, LiquidGlassKit.dpInt(ctx, 11));
        row.setClickable(true);

        LinearLayout textCol = new LinearLayout(ctx);
        textCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        textLp.rightMargin = LiquidGlassKit.dpInt(ctx, 12);
        textCol.setLayoutParams(textLp);

        TextView titleTv = new TextView(ctx);
        titleTv.setText(title);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        titleTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        titleTv.setTextColor(LiquidGlassKit.textPrimary(ctx));
        textCol.addView(titleTv);

        if (subtitle != null && !subtitle.isEmpty())
        {
            TextView subTv = new TextView(ctx);
            subTv.setText(subtitle);
            subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            subTv.setTextColor(LiquidGlassKit.textSecondary(ctx));
            subTv.setPadding(0, LiquidGlassKit.dpInt(ctx, 2), 0, 0);
            textCol.addView(subTv);
        }

        row.addView(textCol);

        final LiquidSwitchView sw = new LiquidSwitchView(ctx);
        sw.setChecked(initialValue, false);
        row.addView(sw);

        View.OnClickListener toggleAction = v ->
        {
            boolean next = !sw.isChecked();
            sw.setChecked(next, true);
            try { v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); } catch (Throwable ignored) {}
            if (onChanged != null) onChanged.accept(next);
        };
        row.setOnClickListener(toggleAction);
        sw.setOnClickListener(toggleAction);

        card.addView(row);
        if (dividerAfter) addCardDivider(ctx, card);
        return sw;
    }

    private static void addActionRow(
        Context ctx, LinearLayout card,
        String title, String subtitle,
        View.OnClickListener onClick,
        boolean dividerAfter)
    {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, LiquidGlassKit.dpInt(ctx, 12), 0, LiquidGlassKit.dpInt(ctx, 12));
        row.setClickable(true);
        MotionKit.attachLiquidPress(row, 0.975f, true);

        LinearLayout textCol = new LinearLayout(ctx);
        textCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        textLp.rightMargin = LiquidGlassKit.dpInt(ctx, 10);
        textCol.setLayoutParams(textLp);

        TextView titleTv = new TextView(ctx);
        titleTv.setText(title);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        titleTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        titleTv.setTextColor(LiquidGlassKit.textPrimary(ctx));
        textCol.addView(titleTv);

        if (subtitle != null && !subtitle.isEmpty())
        {
            TextView subTv = new TextView(ctx);
            subTv.setText(subtitle);
            subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            subTv.setTextColor(LiquidGlassKit.textSecondary(ctx));
            subTv.setPadding(0, LiquidGlassKit.dpInt(ctx, 2), 0, 0);
            textCol.addView(subTv);
        }

        row.addView(textCol);

        TextView chevron = new TextView(ctx);
        chevron.setText("›");
        chevron.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f);
        chevron.setTextColor(LiquidGlassKit.textTertiary(ctx));
        row.addView(chevron);

        row.setOnClickListener(onClick);
        card.addView(row);
        if (dividerAfter) addCardDivider(ctx, card);
    }

    private static void addSegmentedRow(
        Context ctx, LinearLayout card,
        String title,
        String[] labels,
        int selectedIndex,
        java.util.function.IntConsumer onSelected,
        boolean dividerAfter)
    {
        LinearLayout block = new LinearLayout(ctx);
        block.setOrientation(LinearLayout.VERTICAL);
        block.setPadding(0, LiquidGlassKit.dpInt(ctx, 11), 0, LiquidGlassKit.dpInt(ctx, 11));

        TextView titleTv = new TextView(ctx);
        titleTv.setText(title);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        titleTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        titleTv.setTextColor(LiquidGlassKit.textPrimary(ctx));
        titleTv.setPadding(0, 0, 0, LiquidGlassKit.dpInt(ctx, 8));
        block.addView(titleTv);

        HorizontalScrollView hsv = new HorizontalScrollView(ctx);
        hsv.setHorizontalScrollBarEnabled(false);

        LinearLayout strip = new LinearLayout(ctx);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        hsv.addView(strip);

        final TextView[] pills = new TextView[labels.length];
        for (int i = 0; i < labels.length; i++)
        {
            final int idx = i;
            boolean active = (i == selectedIndex);
            TextView pill = new TextView(ctx);
            pill.setText(labels[i]);
            pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            pill.setTypeface(Typeface.create("sans-serif-medium", active ? Typeface.BOLD : Typeface.NORMAL));
            pill.setTextColor(active ? LiquidGlassKit.accent(ctx) : LiquidGlassKit.textPrimary(ctx));
            pill.setPadding(
                LiquidGlassKit.dpInt(ctx, 13),
                LiquidGlassKit.dpInt(ctx, 7),
                LiquidGlassKit.dpInt(ctx, 13),
                LiquidGlassKit.dpInt(ctx, 7));
            pill.setBackground(LiquidGlassKit.createPillSurface(ctx, active));
            pill.setClickable(true);
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            plp.rightMargin = LiquidGlassKit.dpInt(ctx, 7);
            pill.setLayoutParams(plp);
            MotionKit.attachLiquidPress(pill, 0.91f, true);
            pill.setOnClickListener(v ->
            {
                for (int j = 0; j < pills.length; j++)
                {
                    boolean isSel = (j == idx);
                    pills[j].setBackground(LiquidGlassKit.createPillSurface(ctx, isSel));
                    pills[j].setTextColor(isSel ? LiquidGlassKit.accent(ctx) : LiquidGlassKit.textPrimary(ctx));
                    pills[j].setTypeface(Typeface.create("sans-serif-medium", isSel ? Typeface.BOLD : Typeface.NORMAL));
                }
                if (onSelected != null) onSelected.accept(idx);
            });
            pills[i] = pill;
            strip.addView(pill);
        }

        block.addView(hsv);
        card.addView(block);
        if (dividerAfter) addCardDivider(ctx, card);
    }

    private static void addRtfColorSwatchRow(
        Context ctx, LinearLayout card,
        String title, String subtitle,
        boolean dividerAfter)
    {
        LinearLayout block = new LinearLayout(ctx);
        block.setOrientation(LinearLayout.VERTICAL);
        block.setPadding(0, LiquidGlassKit.dpInt(ctx, 11), 0, LiquidGlassKit.dpInt(ctx, 11));

        TextView titleTv = new TextView(ctx);
        titleTv.setText(title);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        titleTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        titleTv.setTextColor(LiquidGlassKit.textPrimary(ctx));
        block.addView(titleTv);

        TextView subTv = new TextView(ctx);
        subTv.setText(subtitle);
        subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.8f);
        subTv.setTextColor(LiquidGlassKit.textSecondary(ctx));
        subTv.setPadding(0, LiquidGlassKit.dpInt(ctx, 2), 0, LiquidGlassKit.dpInt(ctx, 9));
        block.addView(subTv);

        final String[] codes = {
            OutgoingRtfState.COLOR_NONE,
            OutgoingRtfState.COLOR_RED,
            OutgoingRtfState.COLOR_ORANGE,
            OutgoingRtfState.COLOR_YELLOW,
            OutgoingRtfState.COLOR_GREEN,
            OutgoingRtfState.COLOR_RAINBOW,
            OutgoingRtfState.COLOR_BLUE,
            OutgoingRtfState.COLOR_PURPLE
        };
        final int[] previewColors = {
            0x00000000,
            0xFFDB342E,
            0xFFF27806,
            0xFFF7B503,
            0xFF15A85F,
            -1,
            0xFF0068FF,
            0xFFA855F7
        };

        String current = Config.getDefaultRtfColor();
        HorizontalScrollView hsv = new HorizontalScrollView(ctx);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        hsv.addView(row);

        final View[] dots = new View[codes.length];
        for (int i = 0; i < codes.length; i++)
        {
            final int idx = i;
            boolean active = codes[i].equalsIgnoreCase(current != null ? current : "");
            View dot = createColorDot(ctx, previewColors[i], active);
            dot.setOnClickListener(v ->
            {
                Config.setDefaultRtfColor(codes[idx]);
                for (int j = 0; j < dots.length; j++)
                {
                    styleColorDot(ctx, dots[j], previewColors[j], j == idx);
                }
            });
            dots[i] = dot;
            row.addView(dot);
        }

        block.addView(hsv);
        card.addView(block);
        if (dividerAfter) addCardDivider(ctx, card);
    }

    private static void addChatColorSwatchRow(
        Context ctx, LinearLayout card,
        String title, String subtitle,
        boolean dividerAfter)
    {
        LinearLayout block = new LinearLayout(ctx);
        block.setOrientation(LinearLayout.VERTICAL);
        block.setPadding(0, LiquidGlassKit.dpInt(ctx, 11), 0, LiquidGlassKit.dpInt(ctx, 11));

        TextView titleTv = new TextView(ctx);
        titleTv.setText(title);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        titleTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        titleTv.setTextColor(LiquidGlassKit.textPrimary(ctx));
        block.addView(titleTv);

        TextView subTv = new TextView(ctx);
        subTv.setText(subtitle);
        subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.8f);
        subTv.setTextColor(LiquidGlassKit.textSecondary(ctx));
        subTv.setPadding(0, LiquidGlassKit.dpInt(ctx, 2), 0, LiquidGlassKit.dpInt(ctx, 9));
        block.addView(subTv);

        final int[] colors = {
            0, 0xFF007AFF, 0xFF8B5CF6, 0xFFEC4899, 0xFF10B981,
            0xFFF97316, 0xFFEF4444, 0xFF06B6D4, 0xFFF5F8FF
        };

        int current = Config.getChatTextColor();
        HorizontalScrollView hsv = new HorizontalScrollView(ctx);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        hsv.addView(row);

        final View[] dots = new View[colors.length];
        for (int i = 0; i < colors.length; i++)
        {
            final int idx = i;
            boolean active = (colors[i] == current);
            View dot = createColorDot(ctx, colors[i], active);
            dot.setOnClickListener(v ->
            {
                Config.setChatTextColor(colors[idx]);
                for (int j = 0; j < dots.length; j++)
                {
                    styleColorDot(ctx, dots[j], colors[j], j == idx);
                }
            });
            dots[i] = dot;
            row.addView(dot);
        }

        block.addView(hsv);
        card.addView(block);
        if (dividerAfter) addCardDivider(ctx, card);
    }

    private static View createColorDot(Context ctx, int color, boolean active)
    {
        TextView dot = new TextView(ctx);
        int size = LiquidGlassKit.dpInt(ctx, 34);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
        lp.rightMargin = LiquidGlassKit.dpInt(ctx, 9);
        dot.setLayoutParams(lp);
        dot.setGravity(Gravity.CENTER);
        dot.setClickable(true);
        dot.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        dot.setTypeface(Typeface.DEFAULT_BOLD);
        styleColorDot(ctx, dot, color, active);
        MotionKit.attachLiquidPress(dot, 0.86f, true);
        return dot;
    }

    private static void styleColorDot(Context ctx, View view, int color, boolean active)
    {
        if (!(view instanceof TextView dot)) return;
        boolean dark = LiquidGlassKit.isDarkMode(ctx);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        if (color == 0)
        {
            bg.setColor(dark ? 0x2AFFFFFF : 0x160F2447);
            dot.setText("∅");
            dot.setTextColor(LiquidGlassKit.textSecondary(ctx));
        }
        else if (color == -1)
        {
            bg.setColors(new int[]{0xFFDB342E, 0xFFF27806, 0xFFF7B503, 0xFF15A85F});
            bg.setOrientation(GradientDrawable.Orientation.TL_BR);
            dot.setText(active ? "✓" : "");
            dot.setTextColor(Color.WHITE);
        }
        else
        {
            bg.setColor(color);
            dot.setText(active ? "✓" : "");
            int lum = (Color.red(color) * 299 + Color.green(color) * 587 + Color.blue(color) * 114) / 1000;
            dot.setTextColor(lum > 180 ? 0xFF0E1320 : Color.WHITE);
        }

        int strokeW = LiquidGlassKit.dpInt(ctx, active ? 2.5f : 1f);
        int strokeCol = active ? LiquidGlassKit.accent(ctx) : (dark ? 0x44FFFFFF : 0x33183258);
        bg.setStroke(strokeW, strokeCol);
        dot.setBackground(bg);
    }

    private static void addUnicodeFontSelectorRow(Context ctx, LinearLayout card, boolean dividerAfter)
    {
        final String[] styles = {
            FontHelper.STYLE_NONE, FontHelper.STYLE_BOLD, FontHelper.STYLE_ITALIC,
            FontHelper.STYLE_BOLD_ITALIC, FontHelper.STYLE_SCRIPT, FontHelper.STYLE_GOTHIC,
            FontHelper.STYLE_MONO, FontHelper.STYLE_BUBBLE
        };
        final String[] labels = {
            "Mặc định", "Đậm 𝐗", "Nghiêng 𝑋", "Đậm nghiêng 𝑿",
            "Viết tay 𝓧", "Gothic 𝖃", "Mono 𝚇", "Tròn Ⓧ"
        };

        String current = Config.getDefaultFontStyle();
        int selected = 0;
        for (int i = 0; i < styles.length; i++)
        {
            if (styles[i].equalsIgnoreCase(current)) { selected = i; break; }
        }

        addSegmentedRow(ctx, card,
            Utils.IsEnglish() ? "Default Unicode font" : "Kiểu chữ Unicode mặc định",
            labels, selected, idx -> Config.setDefaultFontStyle(styles[idx]), dividerAfter);
    }

    private static void addTtlInputRow(Context ctx, LinearLayout card, boolean en)
    {
        LinearLayout block = new LinearLayout(ctx);
        block.setOrientation(LinearLayout.VERTICAL);
        block.setPadding(0, LiquidGlassKit.dpInt(ctx, 8), 0, LiquidGlassKit.dpInt(ctx, 11));

        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        TextView label = new TextView(ctx);
        label.setText(en ? "TTL (ms)" : "Thời gian TTL (ms)");
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        label.setTextColor(LiquidGlassKit.textSecondary(ctx));
        label.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(label);

        EditText et = new EditText(ctx);
        et.setInputType(InputType.TYPE_CLASS_NUMBER);
        et.setImeOptions(EditorInfo.IME_ACTION_DONE);
        et.setText(String.valueOf(Config.getTTL()));
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        et.setTextColor(LiquidGlassKit.textPrimary(ctx));
        et.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        et.setSingleLine(true);
        et.setBackground(LiquidGlassKit.createInputSurface(ctx, 12f));
        et.setPadding(
            LiquidGlassKit.dpInt(ctx, 12), LiquidGlassKit.dpInt(ctx, 7),
            LiquidGlassKit.dpInt(ctx, 12), LiquidGlassKit.dpInt(ctx, 7));
        et.setLayoutParams(new LinearLayout.LayoutParams(
            LiquidGlassKit.dpInt(ctx, 130), ViewGroup.LayoutParams.WRAP_CONTENT));
        et.setOnEditorActionListener((v, actionId, ev) ->
        {
            if (actionId == EditorInfo.IME_ACTION_DONE)
            {
                try
                {
                    Config.setTTL(Long.parseLong(v.getText().toString().trim()));
                    Toast.makeText(ctx, en ? "TTL saved" : "Đã lưu thời gian TTL", Toast.LENGTH_SHORT).show();
                }
                catch (Throwable ignored) {}
                v.clearFocus();
                return true;
            }
            return false;
        });
        row.addView(et);
        block.addView(row);

        // Button-first TTL quick presets
        HorizontalScrollView hsv = new HorizontalScrollView(ctx);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hLp.topMargin = LiquidGlassKit.dpInt(ctx, 8);
        hsv.setLayoutParams(hLp);
        LinearLayout strip = new LinearLayout(ctx);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        hsv.addView(strip);

        final long[] ttlVals = {0L, 10_000L, 60_000L, 3_600_000L, 86_400_000L};
        final String[] ttlLabels = {en ? "Off" : "Tắt", "10s", "1p", "1h", "24h"};
        for (int i = 0; i < ttlVals.length; i++)
        {
            final long ms = ttlVals[i];
            TextView pill = new TextView(ctx);
            pill.setText(ttlLabels[i]);
            pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.8f);
            pill.setTextColor(LiquidGlassKit.textPrimary(ctx));
            pill.setPadding(
                LiquidGlassKit.dpInt(ctx, 11), LiquidGlassKit.dpInt(ctx, 5),
                LiquidGlassKit.dpInt(ctx, 11), LiquidGlassKit.dpInt(ctx, 5));
            pill.setBackground(LiquidGlassKit.createPillSurface(ctx, Config.getTTL() == ms));
            pill.setClickable(true);
            LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            pLp.rightMargin = LiquidGlassKit.dpInt(ctx, 6);
            pill.setLayoutParams(pLp);
            MotionKit.attachLiquidPress(pill, 0.90f, true);
            pill.setOnClickListener(v ->
            {
                Config.setTTL(ms);
                et.setText(String.valueOf(ms));
                Toast.makeText(ctx, (en ? "TTL set: " : "Đã đặt TTL: ") + ttlLabels[getIndex(ttlVals, ms)], Toast.LENGTH_SHORT).show();
            });
            strip.addView(pill);
        }
        block.addView(hsv);
        card.addView(block);
    }

    private static int getIndex(long[] arr, long val)
    {
        for (int i = 0; i < arr.length; i++) if (arr[i] == val) return i;
        return 0;
    }

    // ==================== Zero-Allocation 120Hz Liquid Glass Switch ====================

    private static final class LiquidSwitchView extends View
    {
        private boolean checked = false;
        private float progress = 0f;
        private float stretch = 0f;
        private ValueAnimator anim;

        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint trackRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint thumbSheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF trackRect = new RectF();
        private final RectF thumbRect = new RectF();

        private final int wPx;
        private final int hPx;
        private final float padPx;
        private final boolean dark;

        LiquidSwitchView(Context ctx)
        {
            super(ctx);
            this.dark = LiquidGlassKit.isDarkMode(ctx);
            this.wPx = LiquidGlassKit.dpInt(ctx, 50f);
            this.hPx = LiquidGlassKit.dpInt(ctx, 29f);
            this.padPx = LiquidGlassKit.dp(ctx, 2.8f);

            trackRimPaint.setStyle(Paint.Style.STROKE);
            trackRimPaint.setStrokeWidth(LiquidGlassKit.dp(ctx, 1f));
            thumbPaint.setColor(Color.WHITE);
            setClickable(true);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec)
        {
            setMeasuredDimension(wPx, hPx);
        }

        boolean isChecked() { return checked; }

        void setChecked(boolean value, boolean animate)
        {
            this.checked = value;
            float target = value ? 1f : 0f;
            if (anim != null) anim.cancel();
            if (!animate)
            {
                progress = target;
                stretch = 0f;
                invalidate();
                return;
            }
            float start = progress;
            anim = ValueAnimator.ofFloat(start, target);
            anim.setDuration(260);
            anim.setInterpolator(MotionKit.SPRING_SNAPPY);
            anim.addUpdateListener(a ->
            {
                progress = Math.max(0f, Math.min(1f, (float) a.getAnimatedValue()));
                float frac = a.getAnimatedFraction();
                stretch = (float) Math.sin(frac * Math.PI);
                invalidate();
            });
            anim.start();
        }

        @Override
        protected void onDraw(Canvas canvas)
        {
            float r = hPx * 0.5f;
            trackRect.set(0.5f, 0.5f, wPx - 0.5f, hPx - 0.5f);

            int accent = LiquidGlassKit.accent(getContext());
            int offBg = dark ? 0x36FFFFFF : 0x26183258;
            int onBg = LiquidGlassKit.withAlpha(accent, dark ? 0xEE : 0xF2);
            trackPaint.setColor(blendArgb(offBg, onBg, progress));
            canvas.drawRoundRect(trackRect, r, r, trackPaint);

            int offRim = dark ? 0x44FFFFFF : 0x30183258;
            int onRim = LiquidGlassKit.withAlpha(LiquidGlassKit.resolveCausticRimRgb(), 0x99);
            trackRimPaint.setColor(blendArgb(offRim, onRim, progress));
            canvas.drawRoundRect(trackRect, r, r, trackRimPaint);

            float thumbH = hPx - padPx * 2f;
            float extraW = stretch * LiquidGlassKit.dp(getContext(), 5.5f);
            float thumbW = thumbH + extraW;
            float travel = wPx - padPx * 2f - thumbW;
            float left = padPx + travel * progress;
            thumbRect.set(left, padPx, left + thumbW, padPx + thumbH);
            float thumbR = thumbH * 0.5f;

            if (progress > 0.05f)
            {
                thumbSheenPaint.setColor(LiquidGlassKit.withAlpha(accent, Math.round(progress * 70f)));
                canvas.drawRoundRect(
                    thumbRect.left - 1.5f, thumbRect.top + 1.5f,
                    thumbRect.right + 1.5f, thumbRect.bottom + 2f,
                    thumbR, thumbR, thumbSheenPaint);
            }

            canvas.drawRoundRect(thumbRect, thumbR, thumbR, thumbPaint);
        }

        private static int blendArgb(int c1, int c2, float t)
        {
            int a = Math.round(Color.alpha(c1) + (Color.alpha(c2) - Color.alpha(c1)) * t);
            int r = Math.round(Color.red(c1) + (Color.red(c2) - Color.red(c1)) * t);
            int g = Math.round(Color.green(c1) + (Color.green(c2) - Color.green(c1)) * t);
            int b = Math.round(Color.blue(c1) + (Color.blue(c2) - Color.blue(c1)) * t);
            return Color.argb(a, r, g, b);
        }
    }

    // ==================== Sculpted Mini Liquid Glass Z Emblem ====================

    private static final class BrandEmblemView extends View
    {
        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint domePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint zPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path zPath = new Path();
        private int curW = 0, curH = 0;

        BrandEmblemView(Context ctx)
        {
            super(ctx);
            rimPaint.setStyle(Paint.Style.STROKE);
            rimPaint.setStrokeWidth(LiquidGlassKit.dp(ctx, 1.3f));
            zPaint.setStyle(Paint.Style.STROKE);
            zPaint.setStrokeCap(Paint.Cap.ROUND);
            zPaint.setStrokeJoin(Paint.Join.ROUND);
            zPaint.setColor(Color.WHITE);
        }

        void refreshTheme()
        {
            if (curW > 0 && curH > 0)
            {
                rebuildEmblemShaders(curW, curH);
                invalidate();
            }
        }

        private void rebuildEmblemShaders(int w, int h)
        {
            int accent = LiquidGlassKit.accent(getContext());
            int topC = LiquidGlassKit.withAlpha(LiquidGlassKit.shiftLuminance(accent, 1.18f), 0xFF);
            int midC = LiquidGlassKit.withAlpha(accent, 0xFF);
            int botC = LiquidGlassKit.withAlpha(LiquidGlassKit.shiftLuminance(accent, 0.72f), 0xFF);

            bgPaint.setShader(new LinearGradient(0, 0, w, h,
                new int[]{topC, midC, botC},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            domePaint.setShader(new RadialGradient(w * 0.35f, h * 0.15f, w * 0.85f,
                new int[]{0x88FFFFFF, 0x18FFFFFF, Color.TRANSPARENT},
                new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
            rimPaint.setShader(new LinearGradient(0, 0, w, h,
                new int[]{0xDDFFFFFF, 0x33FFFFFF, LiquidGlassKit.withAlpha(LiquidGlassKit.resolveCausticRimRgb(), 0x88)},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh)
        {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w <= 0 || h <= 0) return;
            curW = w;
            curH = h;
            rect.set(1f, 1f, w - 1f, h - 1f);
            rebuildEmblemShaders(w, h);
            zPaint.setStrokeWidth(w * 0.125f);

            zPath.reset();
            zPath.moveTo(w * 0.30f, h * 0.31f);
            zPath.lineTo(w * 0.70f, h * 0.31f);
            zPath.lineTo(w * 0.30f, h * 0.69f);
            zPath.lineTo(w * 0.70f, h * 0.69f);
        }

        @Override
        protected void onDraw(Canvas canvas)
        {
            float r = rect.width() * 0.28f;
            canvas.drawRoundRect(rect, r, r, bgPaint);
            canvas.drawRoundRect(rect, r, r, domePaint);
            canvas.drawRoundRect(rect, r, r, rimPaint);
            canvas.drawPath(zPath, zPaint);
        }
    }
}
