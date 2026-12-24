package io.github.electroheavenvn.zaloxposed.hooks.ui;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.animation.LinearInterpolator;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import io.github.electroheavenvn.zaloxposed.utilities.Config;
import io.github.electroheavenvn.zaloxposed.utilities.LiquidGlassKit;
import io.github.electroheavenvn.zaloxposed.utilities.Logger;
import io.github.electroheavenvn.zaloxposed.utilities.MotionKit;
import io.github.electroheavenvn.zaloxposed.utilities.Utils;
import io.github.electroheavenvn.zaloxposed.utilities.VoiceDspProcessor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Elevated Liquid Glass Voice DSP & Clone Studio Sheet (v1.3.0).
 *
 * Features:
 *  - Live animated spectrum visualizer reflecting active Voice Mode, EQ curve & Nuke pulse
 *  - Tab 0 (Nhân bản & Nuke): Master switch, NUKE VOICE (Discord loud mic) overdrive card +
 *    intensity slider, 2x2 Voice Clone cards (Woman / Man / Boy / Encrypted Synth), Studio presets
 *  - Tab 1 (EQ & Tinh chỉnh): Morph strength + 6 continuous sliders (Gain, Gate, Bass, Mid, Treble, Pitch)
 *  - Tab 2 (Phần cứng FX): Android hardware NS / AEC / AGC controls with Nuke override status
 */
@SuppressLint("SetTextI18n")
public final class VoiceDspSheet
{
    private static final int NUKE_CRIMSON = 0xEF4444;

    private VoiceDspSheet() {}

    public static String getActiveModeLabel(boolean en)
    {
        if (!Config.getVoiceDspEnabled())
        {
            return en ? "OFF" : "TẮT";
        }
        String mode = Config.getVoiceDspMode();
        String base;
        switch (mode)
        {
            case VoiceDspProcessor.MODE_WOMAN:
                base = en ? "Woman" : "Phụ nữ";
                break;
            case VoiceDspProcessor.MODE_MAN:
                base = en ? "Man" : "Đàn ông";
                break;
            case VoiceDspProcessor.MODE_BOY:
                base = en ? "Boy" : "Cậu bé";
                break;
            case VoiceDspProcessor.MODE_SYNTH_ENCRYPTED:
                base = en ? "Encrypted Synth" : "Tổng hợp mã hoá";
                break;
            default:
                VoiceDspProcessor.PresetSpec p = VoiceDspProcessor.findPreset(Config.getVoiceDspPreset());
                base = p != null ? (en ? p.nameEn : p.nameVi) : (en ? "Custom" : "Tuỳ chỉnh");
                break;
        }
        if (Config.getVoiceDspNukeEnabled())
        {
            return VoiceDspProcessor.MODE_NORMAL.equals(mode) ? "NUKE VOICE" : ("NUKE + " + base);
        }
        return base;
    }

    public static String buildSummaryLine(boolean en)
    {
        if (!Config.getVoiceDspEnabled())
        {
            return en ? "Off — Woman / Man / Boy / Encrypted Synth & Nuke Loud Mic"
                      : "Đang tắt — Nhân bản giọng (Nữ/Nam/Cậu bé/Mã hoá) & Nuke Voice";
        }
        if (Config.getVoiceDspNukeEnabled())
        {
            int pct = Math.round(Config.getVoiceDspNukeIntensity() * 100f);
            return String.format(Locale.US, "%s · %s %d%% · Gain %+.0fdB",
                getActiveModeLabel(en),
                en ? "Overdrive" : "Công suất",
                pct,
                Config.getVoiceDspGainDb());
        }
        return String.format(Locale.US, "%s · Gain %+.1fdB · Pitch %.2f×",
            getActiveModeLabel(en), Config.getVoiceDspGainDb(), Config.getVoiceDspPitch());
    }

    public static int resolveModeAccentRgb()
    {
        if (!Config.getVoiceDspEnabled()) return 0x64748B;
        if (Config.getVoiceDspNukeEnabled()) return NUKE_CRIMSON;
        switch (Config.getVoiceDspMode())
        {
            case VoiceDspProcessor.MODE_WOMAN: return 0xEC4899;
            case VoiceDspProcessor.MODE_MAN: return 0x2563EB;
            case VoiceDspProcessor.MODE_BOY: return 0x10B981;
            case VoiceDspProcessor.MODE_SYNTH_ENCRYPTED: return 0x8B5CF6;
            default:
                VoiceDspProcessor.PresetSpec p = VoiceDspProcessor.findPreset(Config.getVoiceDspPreset());
                return p != null ? p.accentRgb : 0x0EA5E9;
        }
    }

    public static void show(Context context, Runnable onChanged)
    {
        if (context == null) return;
        try
        {
            boolean en = Utils.IsEnglish();
            DisplayMetrics dm = context.getResources().getDisplayMetrics();
            int sheetWidth = dm.widthPixels - LiquidGlassKit.dpInt(context, 16);
            int maxBodyH = (int) (dm.heightPixels * 0.62f);

            Dialog dialog = new Dialog(context);
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

            LinearLayout root = new LinearLayout(context);
            root.setOrientation(LinearLayout.VERTICAL);
            int padH = LiquidGlassKit.dpInt(context, 15);
            root.setPadding(padH, LiquidGlassKit.dpInt(context, 10), padH, LiquidGlassKit.dpInt(context, 15));
            root.setMinimumWidth(sheetWidth);
            root.setBackground(LiquidGlassKit.createSheetSurface(context, 28f));

            Runnable dismissSheet = () ->
                MotionKit.animateSheetDismiss(dialog, root, LiquidGlassKit.DEFAULT_SHEET_BLUR_RADIUS);

            // 1. Drag Handle + Header
            LinearLayout dragHeader = new LinearLayout(context);
            dragHeader.setOrientation(LinearLayout.VERTICAL);

            View handle = new View(context);
            LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(
                LiquidGlassKit.dpInt(context, 40), LiquidGlassKit.dpInt(context, 4));
            hLp.gravity = Gravity.CENTER_HORIZONTAL;
            hLp.bottomMargin = LiquidGlassKit.dpInt(context, 10);
            handle.setLayoutParams(hLp);
            GradientDrawable hBg = new GradientDrawable();
            hBg.setCornerRadius(LiquidGlassKit.dp(context, 10));
            hBg.setColor(LiquidGlassKit.handleColor(context));
            handle.setBackground(hBg);
            dragHeader.addView(handle);

            LinearLayout header = new LinearLayout(context);
            header.setOrientation(LinearLayout.HORIZONTAL);
            header.setGravity(Gravity.CENTER_VERTICAL);
            header.setPadding(LiquidGlassKit.dpInt(context, 2), 0, 0, LiquidGlassKit.dpInt(context, 8));

            LinearLayout titleCol = new LinearLayout(context);
            titleCol.setOrientation(LinearLayout.VERTICAL);
            titleCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView titleTv = new TextView(context);
            titleTv.setText(en ? "Voice DSP & Clone Studio" : "Voice DSP & Nhân Bản Giọng");
            titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18.5f);
            titleTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            titleTv.setTextColor(LiquidGlassKit.textPrimary(context));
            titleCol.addView(titleTv);

            final TextView statusTv = new TextView(context);
            statusTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.6f);
            statusTv.setTextColor(LiquidGlassKit.accent(context));
            statusTv.setPadding(0, LiquidGlassKit.dpInt(context, 2), 0, 0);
            titleCol.addView(statusTv);
            header.addView(titleCol);

            TextView closeBtn = new TextView(context);
            closeBtn.setText("✕");
            closeBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            closeBtn.setTypeface(Typeface.DEFAULT_BOLD);
            closeBtn.setTextColor(LiquidGlassKit.textSecondary(context));
            closeBtn.setGravity(Gravity.CENTER);
            int cSz = LiquidGlassKit.dpInt(context, 32);
            closeBtn.setLayoutParams(new LinearLayout.LayoutParams(cSz, cSz));
            closeBtn.setBackground(LiquidGlassKit.createPillSurface(context, false));
            MotionKit.attachLiquidPress(closeBtn, 0.88f, true);
            closeBtn.setOnClickListener(v -> dismissSheet.run());
            header.addView(closeBtn);

            dragHeader.addView(header);
            MotionKit.attachSwipeToDismiss(dragHeader, root, dismissSheet);
            root.addView(dragHeader);

            // 2. Live Animated Spectrum Preview Banner
            final VoiceSpectrumPreviewView visualizer = new VoiceSpectrumPreviewView(context, en);
            LinearLayout.LayoutParams visLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, LiquidGlassKit.dpInt(context, 66));
            visLp.bottomMargin = LiquidGlassKit.dpInt(context, 10);
            visualizer.setLayoutParams(visLp);
            root.addView(visualizer);

            // 3. Direct 3-Tab Segmented Bar
            LinearLayout tabBar = new LinearLayout(context);
            tabBar.setOrientation(LinearLayout.HORIZONTAL);
            tabBar.setBackground(LiquidGlassKit.createCardSurface(context, 16f, false));
            int tp = LiquidGlassKit.dpInt(context, 4);
            tabBar.setPadding(tp, tp, tp, tp);
            LinearLayout.LayoutParams tbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tbLp.bottomMargin = LiquidGlassKit.dpInt(context, 10);
            tabBar.setLayoutParams(tbLp);

            String[] tabLabels = en
                ? new String[]{"Voice & Nuke", "EQ & Tune", "Hardware FX"}
                : new String[]{"Giọng & Nuke", "EQ & Tinh chỉnh", "Phần cứng FX"};
            final TextView[] tabBtns = new TextView[3];
            for (int i = 0; i < 3; i++)
            {
                TextView tb = new TextView(context);
                tb.setText(tabLabels[i]);
                tb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.2f);
                tb.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                tb.setGravity(Gravity.CENTER);
                tb.setClickable(true);
                tb.setPadding(
                    LiquidGlassKit.dpInt(context, 8), LiquidGlassKit.dpInt(context, 7),
                    LiquidGlassKit.dpInt(context, 8), LiquidGlassKit.dpInt(context, 7));
                LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (i < 2) bLp.rightMargin = LiquidGlassKit.dpInt(context, 4);
                tb.setLayoutParams(bLp);
                MotionKit.attachLiquidPress(tb, 0.94f, true);
                tabBtns[i] = tb;
                tabBar.addView(tb);
            }
            root.addView(tabBar);

            // 4. Scrollable Multi-Tab Body
            ScrollView scroll = new ScrollView(context);
            scroll.setVerticalScrollBarEnabled(false);
            scroll.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, maxBodyH));

            LinearLayout bodyHost = new LinearLayout(context);
            bodyHost.setOrientation(LinearLayout.VERTICAL);

            final LinearLayout tabVoiceNuke = new LinearLayout(context);
            tabVoiceNuke.setOrientation(LinearLayout.VERTICAL);
            final LinearLayout tabEqTune = new LinearLayout(context);
            tabEqTune.setOrientation(LinearLayout.VERTICAL);
            final LinearLayout tabHwFx = new LinearLayout(context);
            tabHwFx.setOrientation(LinearLayout.VERTICAL);
            tabEqTune.setVisibility(View.GONE);
            tabHwFx.setVisibility(View.GONE);

            bodyHost.addView(tabVoiceNuke);
            bodyHost.addView(tabEqTune);
            bodyHost.addView(tabHwFx);
            scroll.addView(bodyHost);
            root.addView(scroll);

            final boolean[] syncingUi = {false};
            final SliderRow[] sliderRows = new SliderRow[8]; // 0=NukeInt, 1=Morph, 2=Gain, 3=Gate, 4=Bass, 5=Mid, 6=Treble, 7=Pitch
            final TextView[] hwTogglePills = new TextView[3];
            final List<CloneCardHolder> cloneCards = new ArrayList<>();
            final List<StudioPillHolder> studioPills = new ArrayList<>();
            final LinearLayout[] nukeCardRef = {null};
            final TextView[] nukeToggleRef = {null};
            final TextView[] hwNukeNoticeRef = {null};
            final TextView[] masterToggleRef = {null};

            final Runnable syncAllUi = () ->
            {
                syncingUi[0] = true;
                boolean dspOn = Config.getVoiceDspEnabled();
                boolean nukeOn = Config.getVoiceDspNukeEnabled();
                String curMode = Config.getVoiceDspMode();
                String curPreset = Config.getVoiceDspPreset();

                statusTv.setText(buildSummaryLine(en));
                statusTv.setTextColor(nukeOn && dspOn ? (0xFF000000 | NUKE_CRIMSON) : LiquidGlassKit.accent(context));
                visualizer.invalidate();

                if (masterToggleRef[0] != null)
                {
                    updateTogglePill(context, masterToggleRef[0], dspOn, en, LiquidGlassKit.accent(context));
                }
                if (nukeCardRef[0] != null)
                {
                    nukeCardRef[0].setBackground(LiquidGlassKit.createTintedCardSurface(context, 18f, NUKE_CRIMSON, nukeOn && dspOn));
                }
                if (nukeToggleRef[0] != null)
                {
                    updateTogglePill(context, nukeToggleRef[0], nukeOn, en, 0xFF000000 | NUKE_CRIMSON);
                }
                if (hwNukeNoticeRef[0] != null)
                {
                    hwNukeNoticeRef[0].setVisibility(nukeOn && dspOn ? View.VISIBLE : View.GONE);
                }

                for (CloneCardHolder h : cloneCards)
                {
                    boolean active = dspOn && h.spec.voiceMode.equalsIgnoreCase(curMode);
                    h.card.setBackground(LiquidGlassKit.createTintedCardSurface(context, 16f, h.spec.accentRgb, active));
                    h.badge.setText(active ? (en ? "ACTIVE" : "ĐANG DÙNG") : (en ? "SELECT" : "CHỌN"));
                    h.badge.setBackground(active
                        ? LiquidGlassKit.createTintedPill(context, 10f, h.spec.accentRgb)
                        : LiquidGlassKit.createPillSurface(context, false));
                    h.badge.setTextColor(active ? Color.WHITE : LiquidGlassKit.textSecondary(context));
                }

                for (StudioPillHolder sh : studioPills)
                {
                    boolean sel = dspOn && !nukeOn && sh.spec.id.equalsIgnoreCase(curPreset);
                    sh.pill.setBackground(sel
                        ? LiquidGlassKit.createTintedPill(context, 13f, sh.spec.accentRgb)
                        : LiquidGlassKit.createPillSurface(context, false));
                    sh.pill.setTextColor(sel ? Color.WHITE : LiquidGlassKit.textPrimary(context));
                }

                if (sliderRows[0] != null) sliderRows[0].setFromFloat(Config.getVoiceDspNukeIntensity() * 100f);
                if (sliderRows[1] != null) sliderRows[1].setFromFloat(Config.getVoiceDspMorphStrength() * 100f);
                if (sliderRows[2] != null) sliderRows[2].setFromFloat(Config.getVoiceDspGainDb());
                if (sliderRows[3] != null) sliderRows[3].setFromFloat(Config.getVoiceDspNoiseGateDb());
                if (sliderRows[4] != null) sliderRows[4].setFromFloat(Config.getVoiceDspEqBassDb());
                if (sliderRows[5] != null) sliderRows[5].setFromFloat(Config.getVoiceDspEqMidDb());
                if (sliderRows[6] != null) sliderRows[6].setFromFloat(Config.getVoiceDspEqTrebleDb());
                if (sliderRows[7] != null) sliderRows[7].setFromFloat(Config.getVoiceDspPitch());

                if (hwTogglePills[0] != null) updateTogglePill(context, hwTogglePills[0], Config.getVoiceDspHwNs(), en, LiquidGlassKit.accent(context));
                if (hwTogglePills[1] != null) updateTogglePill(context, hwTogglePills[1], Config.getVoiceDspHwAec(), en, LiquidGlassKit.accent(context));
                if (hwTogglePills[2] != null) updateTogglePill(context, hwTogglePills[2], Config.getVoiceDspHwAgc(), en, LiquidGlassKit.accent(context));

                syncingUi[0] = false;
            };

            // ==================== TAB 0: VOICE CLONE & NUKE VOICE ====================
            // 0A. Master Enable Card
            LinearLayout masterCard = createCard(context);
            masterToggleRef[0] = addToggleRow(context, masterCard,
                en ? "Enable Voice DSP Engine" : "Bật bộ xử lý giọng nói (Voice DSP)",
                en ? "Real-time AudioRecord PCM16 processing for voice & calls"
                   : "Xử lý mic trực tiếp cho tin nhắn thoại & cuộc gọi Zalo",
                Config.getVoiceDspEnabled(),
                enabled ->
                {
                    Config.setVoiceDspEnabled(enabled);
                    syncAllUi.run();
                    if (onChanged != null) onChanged.run();
                });
            tabVoiceNuke.addView(masterCard);

            // 0B. NUKE VOICE Overdrive Card (Discord Loud Mic)
            LinearLayout nukeCard = new LinearLayout(context);
            nukeCard.setOrientation(LinearLayout.VERTICAL);
            int np = LiquidGlassKit.dpInt(context, 13);
            nukeCard.setPadding(np, LiquidGlassKit.dpInt(context, 11), np, LiquidGlassKit.dpInt(context, 11));
            LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            nLp.bottomMargin = LiquidGlassKit.dpInt(context, 10);
            nukeCard.setLayoutParams(nLp);
            nukeCardRef[0] = nukeCard;

            nukeToggleRef[0] = addToggleRow(context, nukeCard,
                "NUKE VOICE · Loud Mic Discord",
                en ? "Extreme sub-bass boom, heavy static & brickwall overdrive (auto-bypasses HW NS)"
                   : "Ồm ồm siêu to, kích bass nặng & nhiễu mic quá tải (tự tắt lọc ồn máy)",
                Config.getVoiceDspNukeEnabled(),
                nukeOn ->
                {
                    Config.setVoiceDspNukeEnabled(nukeOn);
                    if (nukeOn)
                    {
                        Config.setVoiceDspEnabled(true);
                        if (Config.getVoiceDspGainDb() < 6.0f || Config.getVoiceDspGainDb() > 14.0f)
                            Config.setVoiceDspGainDb(10.0f);
                        if (Config.getVoiceDspEqBassDb() < 2.0f || Config.getVoiceDspEqBassDb() > 7.0f)
                            Config.setVoiceDspEqBassDb(4.0f);
                        if (Config.getVoiceDspEqMidDb() < 4.0f)
                            Config.setVoiceDspEqMidDb(6.0f);
                        Config.setVoiceDspNoiseGateDb(-60.0f);
                    }
                    syncAllUi.run();
                    if (onChanged != null) onChanged.run();
                });

            sliderRows[0] = addSliderRow(context, nukeCard,
                en ? "Nuke Boom & Overload Power" : "Cường độ Ồm ồm & Siêu to (Nuke)",
                10.0f, 100.0f, 2.0f, Config.getVoiceDspNukeIntensity() * 100f,
                v -> String.format(Locale.US, "%.0f%%", v),
                v ->
                {
                    if (!syncingUi[0])
                    {
                        Config.setVoiceDspNukeIntensity(v / 100f);
                        if (!Config.getVoiceDspNukeEnabled())
                        {
                            Config.setVoiceDspNukeEnabled(true);
                            Config.setVoiceDspEnabled(true);
                        }
                        syncAllUi.run();
                        if (onChanged != null) onChanged.run();
                    }
                });
            tabVoiceNuke.addView(nukeCard);

            // 0C. 2x2 Voice Clone Cards Grid (Woman, Man, Boy, Encrypted Synth)
            TextView cloneHeading = createSectionLabel(context,
                en ? "VOICE CLONE & ENCRYPTED SYNTH" : "NHÂN BẢN GIỌNG NÓI & TỔNG HỢP MÃ HOÁ");
            cloneHeading.setPadding(LiquidGlassKit.dpInt(context, 4), LiquidGlassKit.dpInt(context, 2), 0, LiquidGlassKit.dpInt(context, 6));
            tabVoiceNuke.addView(cloneHeading);

            List<VoiceDspProcessor.PresetSpec> cloneSpecs = new ArrayList<>();
            List<VoiceDspProcessor.PresetSpec> studioSpecs = new ArrayList<>();
            for (VoiceDspProcessor.PresetSpec spec : VoiceDspProcessor.PRESETS)
            {
                if (spec.isCloneCard) cloneSpecs.add(spec);
                else if (!"nuke".equals(spec.id)) studioSpecs.add(spec);
            }

            for (int r = 0; r < cloneSpecs.size(); r += 2)
            {
                LinearLayout row = new LinearLayout(context);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rLp.bottomMargin = LiquidGlassKit.dpInt(context, 8);
                row.setLayoutParams(rLp);

                for (int c = 0; c < 2 && (r + c) < cloneSpecs.size(); c++)
                {
                    final VoiceDspProcessor.PresetSpec spec = cloneSpecs.get(r + c);
                    LinearLayout card = new LinearLayout(context);
                    card.setOrientation(LinearLayout.VERTICAL);
                    card.setClickable(true);
                    int cp = LiquidGlassKit.dpInt(context, 12);
                    card.setPadding(cp, LiquidGlassKit.dpInt(context, 10), cp, LiquidGlassKit.dpInt(context, 10));
                    LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                    if (c == 0) cLp.rightMargin = LiquidGlassKit.dpInt(context, 8);
                    card.setLayoutParams(cLp);

                    LinearLayout topLine = new LinearLayout(context);
                    topLine.setOrientation(LinearLayout.HORIZONTAL);
                    topLine.setGravity(Gravity.CENTER_VERTICAL);

                    View colorDot = new View(context);
                    int dSz = LiquidGlassKit.dpInt(context, 9);
                    LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(dSz, dSz);
                    dLp.rightMargin = LiquidGlassKit.dpInt(context, 6);
                    colorDot.setLayoutParams(dLp);
                    GradientDrawable dBg = new GradientDrawable();
                    dBg.setShape(GradientDrawable.OVAL);
                    dBg.setColor(0xFF000000 | spec.accentRgb);
                    colorDot.setBackground(dBg);
                    topLine.addView(colorDot);

                    TextView nameTv = new TextView(context);
                    nameTv.setText(en ? spec.nameEn : spec.nameVi);
                    nameTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
                    nameTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                    nameTv.setTextColor(LiquidGlassKit.textPrimary(context));
                    nameTv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                    topLine.addView(nameTv);
                    card.addView(topLine);

                    TextView descTv = new TextView(context);
                    descTv.setText(en ? spec.descEn : spec.descVi);
                    descTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
                    descTv.setTextColor(LiquidGlassKit.textSecondary(context));
                    descTv.setPadding(0, LiquidGlassKit.dpInt(context, 4), 0, LiquidGlassKit.dpInt(context, 8));
                    card.addView(descTv);

                    TextView badge = new TextView(context);
                    badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
                    badge.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                    badge.setGravity(Gravity.CENTER);
                    badge.setPadding(
                        LiquidGlassKit.dpInt(context, 10), LiquidGlassKit.dpInt(context, 4),
                        LiquidGlassKit.dpInt(context, 10), LiquidGlassKit.dpInt(context, 4));
                    badge.setLayoutParams(new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                    card.addView(badge);

                    MotionKit.attachLiquidPress(card, 0.94f, true);
                    card.setOnClickListener(v ->
                    {
                        boolean alreadyActive = Config.getVoiceDspEnabled()
                            && spec.voiceMode.equalsIgnoreCase(Config.getVoiceDspMode());
                        boolean keepNuke = Config.getVoiceDspNukeEnabled();
                        if (alreadyActive)
                        {
                            Config.setVoiceDspMode(VoiceDspProcessor.MODE_NORMAL);
                            Config.setVoiceDspPitch(1.0f);
                            Config.setVoiceDspPreset(keepNuke ? "nuke" : "natural");
                        }
                        else
                        {
                            VoiceDspProcessor.applyPresetToConfig(spec.id);
                            Config.setVoiceDspEnabled(true);
                            // Preserve Nuke stacking if user already turned Nuke ON
                            if (keepNuke) Config.setVoiceDspNukeEnabled(true);
                        }
                        syncAllUi.run();
                        if (onChanged != null) onChanged.run();
                    });

                    cloneCards.add(new CloneCardHolder(spec, card, badge));
                    row.addView(card);
                }
                tabVoiceNuke.addView(row);
            }

            // 0D. Studio / Pro Presets Card
            LinearLayout studioCard = createCard(context);
            studioCard.addView(createSectionLabel(context, en ? "STUDIO & CALL PRESETS" : "CẤU HÌNH PHÒNG THU & GỌI THOẠI"));
            HorizontalScrollView studioScroll = new HorizontalScrollView(context);
            studioScroll.setHorizontalScrollBarEnabled(false);
            LinearLayout studioRow = new LinearLayout(context);
            studioRow.setOrientation(LinearLayout.HORIZONTAL);
            studioRow.setPadding(0, LiquidGlassKit.dpInt(context, 6), 0, LiquidGlassKit.dpInt(context, 2));

            for (VoiceDspProcessor.PresetSpec spec : studioSpecs)
            {
                TextView pill = new TextView(context);
                pill.setText(en ? spec.nameEn : spec.nameVi);
                pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.2f);
                pill.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                pill.setClickable(true);
                pill.setPadding(
                    LiquidGlassKit.dpInt(context, 13), LiquidGlassKit.dpInt(context, 7),
                    LiquidGlassKit.dpInt(context, 13), LiquidGlassKit.dpInt(context, 7));
                LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                pLp.rightMargin = LiquidGlassKit.dpInt(context, 7);
                pill.setLayoutParams(pLp);
                MotionKit.attachLiquidPress(pill, 0.92f, true);
                pill.setOnClickListener(v ->
                {
                    VoiceDspProcessor.applyPresetToConfig(spec.id);
                    Config.setVoiceDspEnabled(true);
                    syncAllUi.run();
                    if (onChanged != null) onChanged.run();
                });
                studioPills.add(new StudioPillHolder(spec, pill));
                studioRow.addView(pill);
            }
            studioScroll.addView(studioRow);
            studioCard.addView(studioScroll);
            tabVoiceNuke.addView(studioCard);

            // ==================== TAB 1: EQ & FINE-TUNING ====================
            LinearLayout eqCard = createCard(context);
            eqCard.addView(createSectionLabel(context, en ? "MORPH, GAIN, GATE, 3-BAND EQ & PITCH" : "TINH CHỈNH NHÂN BẢN, EQ & CAO ĐỘ"));

            Runnable markCustomAndNotify = () ->
            {
                if (!"custom".equalsIgnoreCase(Config.getVoiceDspPreset()))
                {
                    Config.setVoiceDspPreset("custom");
                }
                syncAllUi.run();
                if (onChanged != null) onChanged.run();
            };

            sliderRows[1] = addSliderRow(context, eqCard,
                en ? "Voice Clone / Synth Strength" : "Độ đậm nhân bản / mã hoá giọng",
                0.0f, 100.0f, 5.0f, Config.getVoiceDspMorphStrength() * 100f,
                v -> String.format(Locale.US, "%.0f%%", v),
                v -> { if (!syncingUi[0]) { Config.setVoiceDspMorphStrength(v / 100f); syncAllUi.run(); if (onChanged != null) onChanged.run(); } });

            sliderRows[2] = addSliderRow(context, eqCard,
                en ? "Mic Gain" : "Khuếch đại Mic (Gain)",
                -12.0f, 18.0f, 0.5f, Config.getVoiceDspGainDb(),
                v -> String.format(Locale.US, "%+.1f dB", v),
                v -> { if (!syncingUi[0]) { Config.setVoiceDspGainDb(v); markCustomAndNotify.run(); } });

            sliderRows[3] = addSliderRow(context, eqCard,
                en ? "Noise Gate" : "Cổng lọc ồn (Noise Gate)",
                -60.0f, -20.0f, 1.0f, Config.getVoiceDspNoiseGateDb(),
                v -> v <= -59.5f ? (en ? "Off" : "Tắt") : String.format(Locale.US, "%.0f dB", v),
                v -> { if (!syncingUi[0]) { Config.setVoiceDspNoiseGateDb(v); markCustomAndNotify.run(); } });

            sliderRows[4] = addSliderRow(context, eqCard,
                en ? "EQ Bass (180 Hz)" : "Âm trầm (Bass · 180 Hz)",
                -12.0f, 12.0f, 0.5f, Config.getVoiceDspEqBassDb(),
                v -> String.format(Locale.US, "%+.1f dB", v),
                v -> { if (!syncingUi[0]) { Config.setVoiceDspEqBassDb(v); markCustomAndNotify.run(); } });

            sliderRows[5] = addSliderRow(context, eqCard,
                en ? "EQ Mid / Presence (2.2 kHz)" : "Giọng nói (Mid · 2.2 kHz)",
                -12.0f, 12.0f, 0.5f, Config.getVoiceDspEqMidDb(),
                v -> String.format(Locale.US, "%+.1f dB", v),
                v -> { if (!syncingUi[0]) { Config.setVoiceDspEqMidDb(v); markCustomAndNotify.run(); } });

            sliderRows[6] = addSliderRow(context, eqCard,
                en ? "EQ Treble / Air (6.5 kHz)" : "Độ sáng (Treble · 6.5 kHz)",
                -12.0f, 12.0f, 0.5f, Config.getVoiceDspEqTrebleDb(),
                v -> String.format(Locale.US, "%+.1f dB", v),
                v -> { if (!syncingUi[0]) { Config.setVoiceDspEqTrebleDb(v); markCustomAndNotify.run(); } });

            sliderRows[7] = addSliderRow(context, eqCard,
                en ? "Voice Pitch (0.65× – 1.55×)" : "Cao độ giọng (Pitch · 0.65× – 1.55×)",
                0.65f, 1.55f, 0.01f, Config.getVoiceDspPitch(),
                v -> Math.abs(v - 1.0f) < 0.01f
                    ? (en ? "1.00× (Normal)" : "1.00× (Gốc)")
                    : String.format(Locale.US, "%.2f×", v),
                v -> { if (!syncingUi[0]) { Config.setVoiceDspPitch(v); markCustomAndNotify.run(); } });

            tabEqTune.addView(eqCard);

            // ==================== TAB 2: HARDWARE AUDIO FX ====================
            TextView nukeNotice = new TextView(context);
            nukeNotice.setText(en
                ? "NUKE VOICE is active: Android hardware NS / AEC / AGC are temporarily bypassed automatically so the device chip won't suppress loud bass & rumble."
                : "NUKE VOICE đang bật: 3 bộ lọc phần cứng bên dưới tạm tự động bỏ qua để chip máy không nén âm ồm ồm & tiếng lớn.");
            nukeNotice.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            nukeNotice.setTextColor(0xFF000000 | NUKE_CRIMSON);
            nukeNotice.setBackground(LiquidGlassKit.createTintedCardSurface(context, 14f, NUKE_CRIMSON, true));
            nukeNotice.setPadding(
                LiquidGlassKit.dpInt(context, 12), LiquidGlassKit.dpInt(context, 10),
                LiquidGlassKit.dpInt(context, 12), LiquidGlassKit.dpInt(context, 10));
            LinearLayout.LayoutParams nnLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            nnLp.bottomMargin = LiquidGlassKit.dpInt(context, 10);
            nukeNotice.setLayoutParams(nnLp);
            hwNukeNoticeRef[0] = nukeNotice;
            tabHwFx.addView(nukeNotice);

            LinearLayout hwCard = createCard(context);
            hwCard.addView(createSectionLabel(context, en ? "ANDROID HARDWARE AUDIO FX" : "BỘ LỌC PHẦN CỨNG ANDROID"));

            hwTogglePills[0] = addToggleRow(context, hwCard,
                en ? "Hardware Noise Suppressor" : "Khử nhiễu phần cứng (NS)",
                en ? "Uses device DSP chip to cut background hiss" : "Dùng chip âm thanh máy giảm tiếng quạt / tạp âm",
                Config.getVoiceDspHwNs(),
                v -> { Config.setVoiceDspHwNs(v); syncAllUi.run(); if (onChanged != null) onChanged.run(); });

            addDivider(context, hwCard);
            hwTogglePills[1] = addToggleRow(context, hwCard,
                en ? "Acoustic Echo Canceler" : "Chống vọng âm (AEC)",
                en ? "Prevents speaker feedback during calls" : "Giảm tiếng dội lại từ loa ngoài khi gọi thoại",
                Config.getVoiceDspHwAec(),
                v -> { Config.setVoiceDspHwAec(v); syncAllUi.run(); if (onChanged != null) onChanged.run(); });

            addDivider(context, hwCard);
            hwTogglePills[2] = addToggleRow(context, hwCard,
                en ? "Auto Gain Control" : "Tự cân bằng âm lượng (AGC)",
                en ? "Normalizes quiet and loud speech automatically" : "Tự nâng giọng nhỏ và giữ mức âm lượng ổn định",
                Config.getVoiceDspHwAgc(),
                v -> { Config.setVoiceDspHwAgc(v); syncAllUi.run(); if (onChanged != null) onChanged.run(); });

            tabHwFx.addView(hwCard);

            // Tab switching handler
            final View[] tabPanels = {tabVoiceNuke, tabEqTune, tabHwFx};
            final java.util.function.Consumer<Integer> selectTab = idx ->
            {
                for (int i = 0; i < 3; i++)
                {
                    boolean active = (i == idx);
                    tabPanels[i].setVisibility(active ? View.VISIBLE : View.GONE);
                    tabBtns[i].setBackground(active ? LiquidGlassKit.createAccentPill(context, 12f) : null);
                    tabBtns[i].setTextColor(active ? Color.WHITE : LiquidGlassKit.textSecondary(context));
                }
                scroll.scrollTo(0, 0);
            };
            for (int i = 0; i < 3; i++)
            {
                final int idx = i;
                tabBtns[i].setOnClickListener(v -> selectTab.accept(idx));
            }
            selectTab.accept(0);
            syncAllUi.run();

            // 5. Footer
            LinearLayout footer = new LinearLayout(context);
            footer.setOrientation(LinearLayout.HORIZONTAL);
            footer.setPadding(0, LiquidGlassKit.dpInt(context, 12), 0, 0);

            TextView resetBtn = createFooterBtn(context, en ? "Reset" : "Mặc định", LiquidGlassKit.textSecondary(context), false);
            resetBtn.setOnClickListener(v ->
            {
                VoiceDspProcessor.applyPresetToConfig("natural");
                Config.setVoiceDspNukeEnabled(false);
                syncAllUi.run();
                if (onChanged != null) onChanged.run();
                Toast.makeText(context, en ? "Voice DSP reset to Natural" : "Đã đặt lại Voice DSP về Tự nhiên", Toast.LENGTH_SHORT).show();
            });
            footer.addView(resetBtn);

            TextView doneBtn = createFooterBtn(context, en ? "Done" : "Xong", Color.WHITE, true);
            doneBtn.setOnClickListener(v -> dismissSheet.run());
            footer.addView(doneBtn);
            root.addView(footer);

            dialog.setCanceledOnTouchOutside(true);
            dialog.setContentView(root);
            LiquidGlassKit.showFloatingGlassSheetSafely(dialog, root);
        }
        catch (Throwable t)
        {
            Logger.e("VoiceDspSheet.show failed", t);
        }
    }

    // ==================== Live Animated Voice Spectrum Preview ====================

    private static final class VoiceSpectrumPreviewView extends View
    {
        private static final int BARS = 28;
        private final boolean en;
        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint peakPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rectF = new RectF();
        private final RectF barF = new RectF();
        private float phase = 0f;
        private ValueAnimator animator = null;

        VoiceSpectrumPreviewView(Context ctx, boolean en)
        {
            super(ctx);
            this.en = en;
            textPaint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 10.5f, ctx.getResources().getDisplayMetrics()));
            textPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        }

        @Override
        protected void onAttachedToWindow()
        {
            super.onAttachedToWindow();
            if (animator != null) animator.cancel();
            animator = ValueAnimator.ofFloat(0f, (float) (Math.PI * 2.0));
            animator.setDuration(1900);
            animator.setRepeatCount(ValueAnimator.INFINITE);
            animator.setInterpolator(new LinearInterpolator());
            animator.addUpdateListener(a ->
            {
                phase = (float) a.getAnimatedValue();
                invalidate();
            });
            animator.start();
        }

        @Override
        protected void onDetachedFromWindow()
        {
            super.onDetachedFromWindow();
            if (animator != null)
            {
                animator.cancel();
                animator = null;
            }
        }

        @Override
        protected void onDraw(Canvas canvas)
        {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            boolean dark = LiquidGlassKit.isDarkMode(getContext());
            boolean enabled = Config.getVoiceDspEnabled();
            boolean nuke = enabled && Config.getVoiceDspNukeEnabled();
            String mode = Config.getVoiceDspMode();
            int accentRgb = resolveModeAccentRgb();

            float r = LiquidGlassKit.dp(getContext(), 16f);
            rectF.set(0, 0, w, h);
            bgPaint.setColor(dark ? 0x66121622 : 0x55E9F0FA);
            canvas.drawRoundRect(rectF, r, r, bgPaint);

            float padH = LiquidGlassKit.dp(getContext(), 12f);
            float topTextY = LiquidGlassKit.dp(getContext(), 16f);
            textPaint.setColor(0xFF000000 | accentRgb);
            textPaint.setTextAlign(Paint.Align.LEFT);
            canvas.drawText(getActiveModeLabel(en).toUpperCase(Locale.ROOT), padH, topTextY, textPaint);

            textPaint.setColor(LiquidGlassKit.textSecondary(getContext()));
            textPaint.setTextAlign(Paint.Align.RIGHT);
            String metric = nuke
                ? String.format(Locale.US, "BOOM %d%% · CLIP 0dBFS", Math.round(Config.getVoiceDspNukeIntensity() * 100f))
                : String.format(Locale.US, "GAIN %+.1fdB · PITCH %.2f×", Config.getVoiceDspGainDb(), Config.getVoiceDspPitch());
            canvas.drawText(metric, w - padH, topTextY, textPaint);

            float usableW = w - padH * 2f;
            float step = usableW / BARS;
            float barW = Math.max(LiquidGlassKit.dp(getContext(), 3f), step * 0.56f);
            float baseY = h - LiquidGlassKit.dp(getContext(), 9f);
            float maxBarH = h - LiquidGlassKit.dp(getContext(), 28f);

            int topColor = nuke ? 0xFFF97316 : (0xFF000000 | accentRgb);
            int botColor = nuke ? 0xFFDC2626 : (0x99000000 | accentRgb);
            barPaint.setShader(new LinearGradient(0, baseY - maxBarH, 0, baseY, topColor, botColor, Shader.TileMode.CLAMP));
            peakPaint.setColor(nuke ? 0xFFFEE2E2 : (0xCC000000 | accentRgb));

            float bassBoost = (Config.getVoiceDspEqBassDb() + 12f) / 24f;
            float midBoost = (Config.getVoiceDspEqMidDb() + 12f) / 24f;
            float trebBoost = (Config.getVoiceDspEqTrebleDb() + 12f) / 24f;
            float gainNorm = (Config.getVoiceDspGainDb() + 12f) / 30f;
            float nukeInt = Config.getVoiceDspNukeIntensity();

            for (int i = 0; i < BARS; i++)
            {
                float u = i / (float) (BARS - 1);
                float level;
                if (!enabled)
                {
                    level = 0.08f + 0.04f * (float) Math.sin(phase + i * 0.45f);
                }
                else if (nuke)
                {
                    // Chaotic overloaded bass-heavy bars slamming the ceiling
                    float bassWeight = (u < 0.45f) ? 1.0f : 0.82f;
                    float jitter = 0.5f + 0.5f * (float) Math.sin(phase * 4f + i * 1.9f);
                    level = Math.min(1.0f, (0.58f + 0.42f * nukeInt) * bassWeight + 0.18f * jitter);
                }
                else
                {
                    float band = u < 0.33f ? bassBoost : (u < 0.66f ? midBoost : trebBoost);
                    float wave;
                    if (VoiceDspProcessor.MODE_SYNTH_ENCRYPTED.equals(mode))
                    {
                        // Stepped digital vocoder bars
                        float raw = 0.5f + 0.5f * (float) Math.sin(phase * 2f + (i / 2) * 1.1f);
                        wave = Math.round(raw * 4f) / 4f;
                    }
                    else if (VoiceDspProcessor.MODE_WOMAN.equals(mode) || VoiceDspProcessor.MODE_BOY.equals(mode))
                    {
                        float tilt = 0.55f + 0.45f * u;
                        wave = tilt * (0.45f + 0.45f * (float) Math.sin(phase * 2f + i * 0.65f));
                    }
                    else if (VoiceDspProcessor.MODE_MAN.equals(mode))
                    {
                        float tilt = 1.0f - 0.42f * u;
                        wave = tilt * (0.48f + 0.44f * (float) Math.sin(phase + i * 0.48f));
                    }
                    else
                    {
                        wave = 0.42f + 0.42f * (float) Math.sin(phase + i * 0.55f);
                    }
                    level = Math.max(0.10f, Math.min(0.95f, wave * (0.48f + 0.35f * band + 0.25f * gainNorm)));
                }

                float bh = Math.max(LiquidGlassKit.dp(getContext(), 3f), maxBarH * level);
                float left = padH + i * step + (step - barW) * 0.5f;
                barF.set(left, baseY - bh, left + barW, baseY);
                canvas.drawRoundRect(barF, barW * 0.5f, barW * 0.5f, barPaint);

                if (nuke && level >= 0.88f)
                {
                    canvas.drawRect(left, baseY - maxBarH - LiquidGlassKit.dp(getContext(), 2f),
                        left + barW, baseY - maxBarH, peakPaint);
                }
            }
        }
    }

    private static final class CloneCardHolder
    {
        final VoiceDspProcessor.PresetSpec spec;
        final LinearLayout card;
        final TextView badge;

        CloneCardHolder(VoiceDspProcessor.PresetSpec spec, LinearLayout card, TextView badge)
        {
            this.spec = spec;
            this.card = card;
            this.badge = badge;
        }
    }

    private static final class StudioPillHolder
    {
        final VoiceDspProcessor.PresetSpec spec;
        final TextView pill;

        StudioPillHolder(VoiceDspProcessor.PresetSpec spec, TextView pill)
        {
            this.spec = spec;
            this.pill = pill;
        }
    }

    // ==================== Reusable Sheet Controls ====================

    private static LinearLayout createCard(Context ctx)
    {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(LiquidGlassKit.createCardSurface(ctx, 18f, false));
        int p = LiquidGlassKit.dpInt(ctx, 13);
        card.setPadding(p, LiquidGlassKit.dpInt(ctx, 11), p, LiquidGlassKit.dpInt(ctx, 11));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = LiquidGlassKit.dpInt(ctx, 10);
        card.setLayoutParams(lp);
        return card;
    }

    private static TextView createSectionLabel(Context ctx, String text)
    {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tv.setTextColor(LiquidGlassKit.textSecondary(ctx));
        tv.setPadding(0, 0, 0, LiquidGlassKit.dpInt(ctx, 4));
        return tv;
    }

    private static void addDivider(Context ctx, LinearLayout parent)
    {
        View div = new View(ctx);
        div.setBackgroundColor(LiquidGlassKit.isDarkMode(ctx) ? 0x1FFFFFFF : 0x14000000);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1);
        lp.topMargin = LiquidGlassKit.dpInt(ctx, 8);
        lp.bottomMargin = LiquidGlassKit.dpInt(ctx, 8);
        div.setLayoutParams(lp);
        parent.addView(div);
    }

    private static TextView addToggleRow(Context ctx, LinearLayout parent,
        String title, String subtitle, boolean initialOn, java.util.function.Consumer<Boolean> onToggle)
    {
        boolean en = Utils.IsEnglish();
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, LiquidGlassKit.dpInt(ctx, 3), 0, LiquidGlassKit.dpInt(ctx, 3));

        LinearLayout textCol = new LinearLayout(ctx);
        textCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tcLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tcLp.rightMargin = LiquidGlassKit.dpInt(ctx, 10);
        textCol.setLayoutParams(tcLp);

        TextView tTv = new TextView(ctx);
        tTv.setText(title);
        tTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        tTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tTv.setTextColor(LiquidGlassKit.textPrimary(ctx));
        textCol.addView(tTv);

        if (subtitle != null && !subtitle.isEmpty())
        {
            TextView sTv = new TextView(ctx);
            sTv.setText(subtitle);
            sTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.4f);
            sTv.setTextColor(LiquidGlassKit.textSecondary(ctx));
            sTv.setPadding(0, LiquidGlassKit.dpInt(ctx, 2), 0, 0);
            textCol.addView(sTv);
        }
        row.addView(textCol);

        TextView pill = new TextView(ctx);
        pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        pill.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        pill.setGravity(Gravity.CENTER);
        pill.setClickable(true);
        pill.setMinWidth(LiquidGlassKit.dpInt(ctx, 56));
        pill.setPadding(
            LiquidGlassKit.dpInt(ctx, 12), LiquidGlassKit.dpInt(ctx, 6),
            LiquidGlassKit.dpInt(ctx, 12), LiquidGlassKit.dpInt(ctx, 6));
        updateTogglePill(ctx, pill, initialOn, en, LiquidGlassKit.accent(ctx));
        MotionKit.attachLiquidPress(pill, 0.90f, true);
        pill.setOnClickListener(v ->
        {
            boolean next = !Boolean.TRUE.equals(pill.getTag());
            onToggle.accept(next);
        });
        row.addView(pill);
        parent.addView(row);
        return pill;
    }

    private static void updateTogglePill(Context ctx, TextView pill, boolean on, boolean en, int activeColor)
    {
        pill.setTag(on);
        pill.setText(on ? (en ? "ON" : "BẬT") : (en ? "OFF" : "TẮT"));
        pill.setBackground(on
            ? LiquidGlassKit.createTintedPill(ctx, 12f, activeColor)
            : LiquidGlassKit.createPillSurface(ctx, false));
        pill.setTextColor(on ? Color.WHITE : LiquidGlassKit.textSecondary(ctx));
    }

    private static final class SliderRow
    {
        final SeekBar bar;
        final TextView badge;
        final float min;
        final float step;
        final java.util.function.Function<Float, String> formatter;

        SliderRow(SeekBar bar, TextView badge, float min, float step,
            java.util.function.Function<Float, String> formatter)
        {
            this.bar = bar;
            this.badge = badge;
            this.min = min;
            this.step = step;
            this.formatter = formatter;
        }

        void setFromFloat(float value)
        {
            int prog = Math.round((value - min) / step);
            prog = Math.max(0, Math.min(bar.getMax(), prog));
            bar.setProgress(prog);
            badge.setText(formatter.apply(min + prog * step));
        }
    }

    private static SliderRow addSliderRow(Context ctx, LinearLayout parent,
        String label, float min, float max, float step, float initial,
        java.util.function.Function<Float, String> formatter,
        java.util.function.Consumer<Float> onChanged)
    {
        LinearLayout top = new LinearLayout(ctx);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams topLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        topLp.topMargin = LiquidGlassKit.dpInt(ctx, 8);
        top.setLayoutParams(topLp);

        TextView lbl = new TextView(ctx);
        lbl.setText(label);
        lbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        lbl.setTextColor(LiquidGlassKit.textPrimary(ctx));
        lbl.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        top.addView(lbl);

        TextView badge = new TextView(ctx);
        badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.6f);
        badge.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        badge.setTextColor(LiquidGlassKit.accent(ctx));
        badge.setPadding(
            LiquidGlassKit.dpInt(ctx, 9), LiquidGlassKit.dpInt(ctx, 3),
            LiquidGlassKit.dpInt(ctx, 9), LiquidGlassKit.dpInt(ctx, 3));
        badge.setBackground(LiquidGlassKit.createPillSurface(ctx, true));
        top.addView(badge);
        parent.addView(top);

        int steps = Math.max(1, Math.round((max - min) / step));
        SeekBar bar = new SeekBar(ctx);
        bar.setMax(steps);
        bar.setPadding(
            LiquidGlassKit.dpInt(ctx, 4), LiquidGlassKit.dpInt(ctx, 6),
            LiquidGlassKit.dpInt(ctx, 4), LiquidGlassKit.dpInt(ctx, 2));

        SliderRow row = new SliderRow(bar, badge, min, step, formatter);
        row.setFromFloat(initial);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener()
        {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser)
            {
                float val = min + progress * step;
                badge.setText(formatter.apply(val));
                if (fromUser) onChanged.accept(val);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        parent.addView(bar);
        return row;
    }

    private static TextView createFooterBtn(Context ctx, String text, int textColor, boolean primary)
    {
        TextView btn = new TextView(ctx);
        btn.setText(text);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        btn.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        btn.setTextColor(textColor);
        btn.setGravity(Gravity.CENTER);
        btn.setClickable(true);
        btn.setBackground(primary
            ? LiquidGlassKit.createAccentPill(ctx, 14f)
            : LiquidGlassKit.createCardSurface(ctx, 14f, false));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            0, LiquidGlassKit.dpInt(ctx, 42), 1f);
        lp.leftMargin = LiquidGlassKit.dpInt(ctx, 4);
        lp.rightMargin = LiquidGlassKit.dpInt(ctx, 4);
        btn.setLayoutParams(lp);
        MotionKit.attachLiquidPress(btn, 0.94f, true);
        return btn;
    }
}
