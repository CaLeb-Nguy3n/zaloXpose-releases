package io.github.electroheavenvn.zaloxposed.hooks.ui;

import android.annotation.SuppressLint;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import io.github.electroheavenvn.zaloxposed.utilities.Config;
import io.github.electroheavenvn.zaloxposed.utilities.FontHelper;
import io.github.electroheavenvn.zaloxposed.utilities.LiquidGlassKit;
import io.github.electroheavenvn.zaloxposed.utilities.MotionKit;
import io.github.electroheavenvn.zaloxposed.utilities.OutgoingRtfState;

import java.util.ArrayList;
import java.util.List;

/**
 * Liquid Glass Rich Text & Unicode Studio.
 * Top section controls NATIVE Zalo RTF (Real Color, Rainbow, Font Size, Bold/Italic/Underline/Strike)
 * visible to ALL recipients on iOS, Android, and PC!
 */
@SuppressLint("SetTextI18n")
public final class FontMenuDialog
{
    private static final java.util.concurrent.atomic.AtomicBoolean showing = new java.util.concurrent.atomic.AtomicBoolean(false);

    private FontMenuDialog() {}

    public static void show(Context context, EditText targetEditText)
    {
        if (context == null || targetEditText == null) return;
        if (!showing.compareAndSet(false, true)) return;

        DisplayMetrics dm = context.getResources().getDisplayMetrics();
        int sheetWidth = dm.widthPixels - LiquidGlassKit.dpInt(context, 20);
        int screenHeight = dm.heightPixels;

        final Dialog dialog = new Dialog(context);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setOnDismissListener(d -> showing.set(false));

        final LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        int padH = LiquidGlassKit.dpInt(context, 16);
        root.setPadding(padH, LiquidGlassKit.dpInt(context, 10), padH, LiquidGlassKit.dpInt(context, 16));
        root.setMinimumWidth(sheetWidth);
        root.setBackground(LiquidGlassKit.createSheetSurface(context, 28f));

        final Runnable dismissSheet = () ->
            MotionKit.animateSheetDismiss(dialog, root, LiquidGlassKit.DEFAULT_SHEET_BLUR_RADIUS);

        // 1. Drag Header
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

        LinearLayout headerRow = new LinearLayout(context);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        headerRow.setPadding(LiquidGlassKit.dpInt(context, 2), 0, 0, LiquidGlassKit.dpInt(context, 12));

        TextView titleTv = new TextView(context);
        titleTv.setText("Kiểu chữ & Màu sắc");
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f);
        titleTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        titleTv.setTextColor(LiquidGlassKit.textPrimary(context));
        titleTv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        headerRow.addView(titleTv);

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
        headerRow.addView(closeBtn);

        dragHeader.addView(headerRow);

        // Quick Tools Shortcut Strip (Card, Sticker, Voice DSP, Quick Reply)
        HorizontalScrollView quickToolsScroll = new HorizontalScrollView(context);
        quickToolsScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout.LayoutParams qtsLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        qtsLp.bottomMargin = LiquidGlassKit.dpInt(context, 10);
        quickToolsScroll.setLayoutParams(qtsLp);

        LinearLayout quickToolsRow = new LinearLayout(context);
        quickToolsRow.setOrientation(LinearLayout.HORIZONTAL);

        String[] quickLabels = {"Control Center", "Inject Font", "Voice DSP", "Thẻ TB", "Sticker", "Tiện ích"};
        Runnable[] quickActions = {
            () -> io.github.electroheavenvn.zaloxposed.hooks.custommenu.ZaloXposedSettingsMenuHook.openControlCenter(context),
            () -> FontInjectHook.showFontManagerSheet(context),
            () -> VoiceDspSheet.show(context, null),
            () -> SystemCardSheet.show(context, targetEditText),
            () -> StickerStudioSheet.show(context, targetEditText),
            () -> QuickReplySheet.show(context, targetEditText, 0)
        };
        for (int i = 0; i < quickLabels.length; i++)
        {
            final Runnable act = quickActions[i];
            boolean voiceHighlight = (i == 2 && Config.getVoiceDspEnabled());
            boolean fontHighlight = (i == 1 && Config.getFontInjectEnabled());
            boolean highlight = voiceHighlight || fontHighlight;
            TextView pill = new TextView(context);
            if (voiceHighlight)
                pill.setText("Voice · " + VoiceDspSheet.getActiveModeLabel(false));
            else if (fontHighlight)
                pill.setText("Font · " + FontInjectHook.getActiveFontSummary(false));
            else
                pill.setText(quickLabels[i]);
            pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            pill.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            pill.setTextColor(highlight ? Color.WHITE : LiquidGlassKit.accent(context));
            pill.setGravity(Gravity.CENTER);
            pill.setClickable(true);
            pill.setPadding(
                LiquidGlassKit.dpInt(context, 12),
                LiquidGlassKit.dpInt(context, 6),
                LiquidGlassKit.dpInt(context, 12),
                LiquidGlassKit.dpInt(context, 6));
            pill.setBackground(voiceHighlight
                ? LiquidGlassKit.createTintedPill(context, 14f, VoiceDspSheet.resolveModeAccentRgb())
                : (fontHighlight
                    ? LiquidGlassKit.createAccentPill(context, 14f)
                    : LiquidGlassKit.createPillSurface(context, true)));
            LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            pLp.rightMargin = LiquidGlassKit.dpInt(context, 7);
            pill.setLayoutParams(pLp);
            MotionKit.attachLiquidPress(pill, 0.92f, true);
            pill.setOnClickListener(v ->
            {
                dismissSheet.run();
                targetEditText.postDelayed(act, 170);
            });
            quickToolsRow.addView(pill);
        }
        quickToolsScroll.addView(quickToolsRow);
        dragHeader.addView(quickToolsScroll);

        MotionKit.attachSwipeToDismiss(dragHeader, root, dismissSheet);
        root.addView(dragHeader);

        // 2. Live Preview Well
        final String originalText = targetEditText.getText().toString();
        final String previewSeed = originalText.isEmpty() ? "Xin chào Zalo" : originalText;

        final TextView previewTv = new TextView(context);
        previewTv.setText(previewSeed);
        previewTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
        previewTv.setTextColor(LiquidGlassKit.textPrimary(context));
        previewTv.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        previewTv.setMaxLines(2);
        previewTv.setEllipsize(TextUtils.TruncateAt.END);
        previewTv.setPadding(
            LiquidGlassKit.dpInt(context, 14),
            LiquidGlassKit.dpInt(context, 12),
            LiquidGlassKit.dpInt(context, 14),
            LiquidGlassKit.dpInt(context, 12));
        previewTv.setBackground(LiquidGlassKit.createInputSurface(context, 16f));
        previewTv.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(previewTv);

        final Runnable updatePreviewVisuals = () ->
        {
            int col = OutgoingRtfState.getPreviewColorInt(LiquidGlassKit.textPrimary(context));
            previewTv.setTextColor(col);
            int sz = OutgoingRtfState.getFontSize();
            previewTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sz > 0 ? Math.min(24f, Math.max(12f, sz)) : 16f);
            int style = Typeface.NORMAL;
            if (OutgoingRtfState.isBold() && OutgoingRtfState.isItalic()) style = Typeface.BOLD_ITALIC;
            else if (OutgoingRtfState.isBold()) style = Typeface.BOLD;
            else if (OutgoingRtfState.isItalic()) style = Typeface.ITALIC;
            previewTv.setTypeface(Typeface.create(Typeface.SANS_SERIF, style));

            int flags = previewTv.getPaintFlags() & ~(Paint.UNDERLINE_TEXT_FLAG | Paint.STRIKE_THRU_TEXT_FLAG);
            if (OutgoingRtfState.isUnderline()) flags |= Paint.UNDERLINE_TEXT_FLAG;
            if (OutgoingRtfState.isStrike()) flags |= Paint.STRIKE_THRU_TEXT_FLAG;
            previewTv.setPaintFlags(flags);

            // Also live-tint the actual chat EditText so the user sees their color right away
            if (!OutgoingRtfState.getColor().isEmpty())
            {
                targetEditText.setTextColor(col);
            }

            previewTv.animate().cancel();
            previewTv.setAlpha(0.65f);
            previewTv.setScaleX(0.985f);
            previewTv.setScaleY(0.985f);
            previewTv.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(200).setInterpolator(MotionKit.FLUID_DECEL).start();
        };
        updatePreviewVisuals.run();

        // 3. Scrollable Area
        ScrollView scrollView = new ScrollView(context);
        int maxScrollH = (int) (screenHeight * 0.48);
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, maxScrollH);
        scrollLp.topMargin = LiquidGlassKit.dpInt(context, 12);
        scrollView.setLayoutParams(scrollLp);
        scrollView.setVerticalScrollBarEnabled(false);

        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);

        // ==================== SECTION A: NATIVE ZALO RTF COLOR (EVERYONE SEES!) ====================
        content.addView(createSectionLabel(context, "Màu chữ thật (iOS / Android / PC đều thấy)"));

        final String[] rtfColors = {
            OutgoingRtfState.COLOR_NONE,
            OutgoingRtfState.COLOR_RED,
            OutgoingRtfState.COLOR_ORANGE,
            OutgoingRtfState.COLOR_YELLOW,
            OutgoingRtfState.COLOR_GREEN,
            OutgoingRtfState.COLOR_RAINBOW,
            OutgoingRtfState.COLOR_BLUE,
            OutgoingRtfState.COLOR_PURPLE,
            OutgoingRtfState.COLOR_PINK
        };
        final String[] rtfColorNames = {
            "Mặc định", "Đỏ", "Cam", "Vàng", "Xanh lá", "Cầu vồng", "Xanh dương", "Tím", "Hồng"
        };
        final int[] rtfPreviewDots = {
            0xFF8E95A3, 0xFFDB342E, 0xFFF27806, 0xFFF7B503, 0xFF15A85F, 0xFFFF5E7E, 0xFF0068FF, 0xFFA855F7, 0xFFEC4899
        };

        HorizontalScrollView rtfColorScroll = new HorizontalScrollView(context);
        rtfColorScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout rtfColorRow = new LinearLayout(context);
        rtfColorRow.setOrientation(LinearLayout.HORIZONTAL);
        rtfColorRow.setPadding(0, LiquidGlassKit.dpInt(context, 2), 0, LiquidGlassKit.dpInt(context, 6));

        final List<LinearLayout> rtfColorChips = new ArrayList<>();
        for (int i = 0; i < rtfColors.length; i++)
        {
            final String code = rtfColors[i];
            boolean sel = code.equals(OutgoingRtfState.getColor());
            final LinearLayout chip = createColorChip(context, rtfColorNames[i], rtfPreviewDots[i], sel);
            rtfColorChips.add(chip);
            chip.setOnClickListener(v ->
            {
                OutgoingRtfState.setColor(code);
                for (LinearLayout c : rtfColorChips)
                {
                    c.setBackground(LiquidGlassKit.createPillSurface(context, c == chip));
                }
                updatePreviewVisuals.run();
            });
            rtfColorRow.addView(chip);
        }
        rtfColorScroll.addView(rtfColorRow);
        content.addView(rtfColorScroll);

        // ==================== SECTION B: NATIVE RTF SIZE & FORMAT ====================
        TextView fmtLabel = createSectionLabel(context, "Cỡ chữ & Định dạng thật (Chuẩn dấu tiếng Việt)");
        fmtLabel.setPadding(LiquidGlassKit.dpInt(context, 2), LiquidGlassKit.dpInt(context, 10), 0, LiquidGlassKit.dpInt(context, 6));
        content.addView(fmtLabel);

        HorizontalScrollView sizeScroll = new HorizontalScrollView(context);
        sizeScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout sizeRow = new LinearLayout(context);
        sizeRow.setOrientation(LinearLayout.HORIZONTAL);
        sizeRow.setPadding(0, LiquidGlassKit.dpInt(context, 2), 0, LiquidGlassKit.dpInt(context, 6));

        final int[] sizes = {0, 13, 18, 24};
        final String[] sizeLabels = {"Cỡ chuẩn", "Nhỏ", "Lớn", "Rất lớn"};
        final List<TextView> sizePills = new ArrayList<>();
        for (int i = 0; i < sizes.length; i++)
        {
            final int szVal = sizes[i];
            boolean active = (OutgoingRtfState.getFontSize() == szVal);
            TextView pill = createCompactPill(context, sizeLabels[i], active);
            sizePills.add(pill);
            pill.setOnClickListener(v ->
            {
                OutgoingRtfState.setFontSize(szVal);
                for (TextView p : sizePills)
                {
                    p.setBackground(LiquidGlassKit.createPillSurface(context, p == pill));
                    p.setTextColor(p == pill ? LiquidGlassKit.accent(context) : LiquidGlassKit.textPrimary(context));
                }
                updatePreviewVisuals.run();
            });
            sizeRow.addView(pill);
        }

        // B / I / U / S + Sticky toggles right in the same clean row
        TextView bPill = createCompactPill(context, "B", OutgoingRtfState.isBold());
        bPill.setTypeface(Typeface.DEFAULT_BOLD);
        bPill.setOnClickListener(v ->
        {
            boolean nv = !OutgoingRtfState.isBold();
            OutgoingRtfState.setBold(nv);
            bPill.setBackground(LiquidGlassKit.createPillSurface(context, nv));
            bPill.setTextColor(nv ? LiquidGlassKit.accent(context) : LiquidGlassKit.textPrimary(context));
            updatePreviewVisuals.run();
        });
        sizeRow.addView(bPill);

        TextView iPill = createCompactPill(context, "I", OutgoingRtfState.isItalic());
        iPill.setTypeface(Typeface.create(Typeface.SERIF, Typeface.ITALIC));
        iPill.setOnClickListener(v ->
        {
            boolean nv = !OutgoingRtfState.isItalic();
            OutgoingRtfState.setItalic(nv);
            iPill.setBackground(LiquidGlassKit.createPillSurface(context, nv));
            iPill.setTextColor(nv ? LiquidGlassKit.accent(context) : LiquidGlassKit.textPrimary(context));
            updatePreviewVisuals.run();
        });
        sizeRow.addView(iPill);

        TextView uPill = createCompactPill(context, "U", OutgoingRtfState.isUnderline());
        uPill.setPaintFlags(uPill.getPaintFlags() | Paint.UNDERLINE_TEXT_FLAG);
        uPill.setOnClickListener(v ->
        {
            boolean nv = !OutgoingRtfState.isUnderline();
            OutgoingRtfState.setUnderline(nv);
            uPill.setBackground(LiquidGlassKit.createPillSurface(context, nv));
            uPill.setTextColor(nv ? LiquidGlassKit.accent(context) : LiquidGlassKit.textPrimary(context));
            updatePreviewVisuals.run();
        });
        sizeRow.addView(uPill);

        TextView sPill = createCompactPill(context, "S", OutgoingRtfState.isStrike());
        sPill.setPaintFlags(sPill.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
        sPill.setOnClickListener(v ->
        {
            boolean nv = !OutgoingRtfState.isStrike();
            OutgoingRtfState.setStrike(nv);
            sPill.setBackground(LiquidGlassKit.createPillSurface(context, nv));
            sPill.setTextColor(nv ? LiquidGlassKit.accent(context) : LiquidGlassKit.textPrimary(context));
            updatePreviewVisuals.run();
        });
        sizeRow.addView(sPill);

        TextView stickyPill = createCompactPill(context, "Giữ kiểu", OutgoingRtfState.isStickyMode());
        stickyPill.setOnClickListener(v ->
        {
            boolean nv = !OutgoingRtfState.isStickyMode();
            OutgoingRtfState.setStickyMode(nv);
            stickyPill.setBackground(LiquidGlassKit.createPillSurface(context, nv));
            stickyPill.setTextColor(nv ? LiquidGlassKit.accent(context) : LiquidGlassKit.textPrimary(context));
        });
        sizeRow.addView(stickyPill);

        sizeScroll.addView(sizeRow);
        content.addView(sizeScroll);

        // ==================== SECTION C: UNICODE FONTS ====================
        TextView fontLabel = createSectionLabel(context, "Phông chữ nghệ thuật (Unicode)");
        fontLabel.setPadding(LiquidGlassKit.dpInt(context, 2), LiquidGlassKit.dpInt(context, 12), 0, LiquidGlassKit.dpInt(context, 8));
        content.addView(fontLabel);

        final String[][] fonts = {
            {FontHelper.STYLE_BOLD, "Đậm", "𝐗𝐢𝐧 𝐜𝐡𝐚̀𝐨"},
            {FontHelper.STYLE_ITALIC, "Nghiêng", "𝑋𝑖𝑛 𝑐ℎ𝑎̀𝑜"},
            {FontHelper.STYLE_BOLD_ITALIC, "Đậm nghiêng", "𝑿𝒊𝒏 𝒄𝒉𝒂̀𝒐"},
            {FontHelper.STYLE_SCRIPT, "Viết tay", "𝓧𝓲𝓷 𝓬𝓱𝓪̀𝓸"},
            {FontHelper.STYLE_GOTHIC, "Gothic", "𝖃𝖎𝖓 𝖈𝖍𝖆̀𝖔"},
            {FontHelper.STYLE_MONO, "Đơn cách", "𝚇𝚒𝚗 𝚌𝚑𝚊̀𝚘"},
            {FontHelper.STYLE_BUBBLE, "Bong bóng", "Ⓧⓘⓝ ⓒⓗⓐ̀ⓞ"},
            {FontHelper.STYLE_STRIKE, "Gạch ngang", "X̶i̶n̶ ̶c̶h̶à̶o̶"},
            {FontHelper.STYLE_UNDERLINE, "Gạch chân", "X̲i̲n̲ ̲c̲h̲à̲o̲"},
            {FontHelper.STYLE_FLIP, "Đảo ngược", "oɐɥɔ uıX"},
            {FontHelper.STYLE_REGIONAL, "Chữ khối", "🇿 🇦 🇱 🇴"},
            {FontHelper.STYLE_UPPER, "IN HOA", "XIN CHÀO"},
            {FontHelper.STYLE_LOWER, "chữ thường", "xin chào"}
        };

        GridLayout grid = new GridLayout(context);
        grid.setColumnCount(2);
        grid.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        int gap = LiquidGlassKit.dpInt(context, 4);
        int cardWidth = (sheetWidth - (padH * 2) - (gap * 4)) / 2;
        final List<View> fontCards = new ArrayList<>();

        for (String[] fInfo : fonts)
        {
            final String styleKey = fInfo[0];
            final LinearLayout card = createFontCard(context, cardWidth, gap, fInfo[2], fInfo[1]);
            fontCards.add(card);
            card.setOnClickListener(v ->
            {
                for (View fc : fontCards)
                {
                    fc.setBackground(LiquidGlassKit.createCardSurface(context, 16f, fc == card));
                }
                String cur = targetEditText.getText().toString();
                if (cur.isEmpty()) cur = "Xin chào";
                String converted = FontHelper.transform(cur, styleKey);
                targetEditText.setText(converted);
                targetEditText.setSelection(converted.length());
                previewTv.setText(converted);
                updatePreviewVisuals.run();
            });
            grid.addView(card);
        }
        content.addView(grid);

        scrollView.addView(content);
        root.addView(scrollView);

        // 4. Footer Bar
        LinearLayout footer = new LinearLayout(context);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setPadding(0, LiquidGlassKit.dpInt(context, 12), 0, 0);

        TextView resetBtn = createFooterPill(context, "Đặt lại", LiquidGlassKit.destructive(context), false);
        resetBtn.setOnClickListener(v ->
        {
            OutgoingRtfState.clearAll();
            for (int i = 0; i < rtfColorChips.size(); i++)
                rtfColorChips.get(i).setBackground(LiquidGlassKit.createPillSurface(context, i == 0));
            for (int i = 0; i < sizePills.size(); i++)
            {
                sizePills.get(i).setBackground(LiquidGlassKit.createPillSurface(context, i == 0));
                sizePills.get(i).setTextColor(i == 0 ? LiquidGlassKit.accent(context) : LiquidGlassKit.textPrimary(context));
            }
            for (View fc : fontCards) fc.setBackground(LiquidGlassKit.createCardSurface(context, 16f, false));
            bPill.setBackground(LiquidGlassKit.createPillSurface(context, false));
            iPill.setBackground(LiquidGlassKit.createPillSurface(context, false));
            uPill.setBackground(LiquidGlassKit.createPillSurface(context, false));
            sPill.setBackground(LiquidGlassKit.createPillSurface(context, false));

            String restored = originalText.isEmpty() ? FontHelper.stripThemes(targetEditText.getText().toString()) : originalText;
            targetEditText.setText(restored);
            targetEditText.setSelection(restored.length());
            targetEditText.setTextColor(LiquidGlassKit.textPrimary(context));
            previewTv.setText(restored.isEmpty() ? "Xin chào Zalo" : restored);
            updatePreviewVisuals.run();
        });
        footer.addView(resetBtn);

        TextView trollBtn = createFooterPill(context, "Sửa trích dẫn", LiquidGlassKit.textPrimary(context), false);
        trollBtn.setOnClickListener(v ->
        {
            String cur = targetEditText.getText().toString();
            String res = "/troll Câu giả | " + (cur.isEmpty() ? "Câu trả lời" : cur);
            targetEditText.setText(res);
            targetEditText.setSelection(res.indexOf('|'));
            dismissSheet.run();
        });
        footer.addView(trollBtn);

        TextView doneBtn = createFooterPill(context, "Xong", Color.WHITE, true);
        doneBtn.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        doneBtn.setOnClickListener(v -> dismissSheet.run());
        footer.addView(doneBtn);

        root.addView(footer);

        dialog.setCanceledOnTouchOutside(true);
        LiquidGlassKit.showFloatingGlassSheetSafely(dialog, root);
        if (!dialog.isShowing()) showing.set(false);
    }

    private static TextView createSectionLabel(Context ctx, String text)
    {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tv.setTextColor(LiquidGlassKit.textSecondary(ctx));
        tv.setPadding(LiquidGlassKit.dpInt(ctx, 2), 0, 0, LiquidGlassKit.dpInt(ctx, 6));
        return tv;
    }

    private static LinearLayout createColorChip(Context ctx, String label, int dotColor, boolean active)
    {
        LinearLayout chip = new LinearLayout(ctx);
        chip.setOrientation(LinearLayout.HORIZONTAL);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setPadding(
            LiquidGlassKit.dpInt(ctx, 10),
            LiquidGlassKit.dpInt(ctx, 7),
            LiquidGlassKit.dpInt(ctx, 12),
            LiquidGlassKit.dpInt(ctx, 7));
        chip.setBackground(LiquidGlassKit.createPillSurface(ctx, active));
        chip.setClickable(true);

        View dot = new View(ctx);
        int dotSize = LiquidGlassKit.dpInt(ctx, 10);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dotSize, dotSize);
        dotLp.rightMargin = LiquidGlassKit.dpInt(ctx, 7);
        dot.setLayoutParams(dotLp);
        GradientDrawable dotBg = new GradientDrawable();
        dotBg.setShape(GradientDrawable.OVAL);
        dotBg.setColor(dotColor);
        dot.setBackground(dotBg);
        chip.addView(dot);

        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tv.setTextColor(LiquidGlassKit.textPrimary(ctx));
        chip.addView(tv);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = LiquidGlassKit.dpInt(ctx, 8);
        chip.setLayoutParams(lp);

        MotionKit.attachLiquidPress(chip, 0.92f, true);
        return chip;
    }

    private static TextView createCompactPill(Context ctx, String text, boolean active)
    {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tv.setTextColor(active ? LiquidGlassKit.accent(ctx) : LiquidGlassKit.textPrimary(ctx));
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(
            LiquidGlassKit.dpInt(ctx, 12),
            LiquidGlassKit.dpInt(ctx, 7),
            LiquidGlassKit.dpInt(ctx, 12),
            LiquidGlassKit.dpInt(ctx, 7));
        tv.setBackground(LiquidGlassKit.createPillSurface(ctx, active));
        tv.setClickable(true);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = LiquidGlassKit.dpInt(ctx, 7);
        tv.setLayoutParams(lp);
        MotionKit.attachLiquidPress(tv, 0.92f, true);
        return tv;
    }

    private static LinearLayout createFontCard(Context ctx, int width, int margin, String sample, String label)
    {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER);
        card.setPadding(
            LiquidGlassKit.dpInt(ctx, 8),
            LiquidGlassKit.dpInt(ctx, 10),
            LiquidGlassKit.dpInt(ctx, 8),
            LiquidGlassKit.dpInt(ctx, 10));
        card.setBackground(LiquidGlassKit.createCardSurface(ctx, 16f, false));
        card.setClickable(true);

        TextView sampleTv = new TextView(ctx);
        sampleTv.setText(sample);
        sampleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        sampleTv.setTextColor(LiquidGlassKit.textPrimary(ctx));
        sampleTv.setGravity(Gravity.CENTER);
        sampleTv.setSingleLine(true);
        card.addView(sampleTv);

        TextView labelTv = new TextView(ctx);
        labelTv.setText(label);
        labelTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        labelTv.setTextColor(LiquidGlassKit.textSecondary(ctx));
        labelTv.setGravity(Gravity.CENTER);
        labelTv.setPadding(0, LiquidGlassKit.dpInt(ctx, 2), 0, 0);
        card.addView(labelTv);

        GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
        lp.width = width;
        lp.height = LiquidGlassKit.dpInt(ctx, 56);
        lp.setMargins(margin, margin, margin, margin);
        card.setLayoutParams(lp);

        MotionKit.attachLiquidPress(card, 0.95f, true);
        return card;
    }

    private static TextView createFooterPill(Context ctx, String text, int textColor, boolean isPrimary)
    {
        TextView btn = new TextView(ctx);
        btn.setText(text);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        btn.setTextColor(textColor);
        btn.setGravity(Gravity.CENTER);
        btn.setClickable(true);
        btn.setBackground(isPrimary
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
