package io.github.electroheavenvn.zaloxposed.hooks.ui;

import android.annotation.SuppressLint;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import io.github.electroheavenvn.zaloxposed.utilities.LiquidGlassKit;
import io.github.electroheavenvn.zaloxposed.utilities.MotionKit;
import io.github.electroheavenvn.zaloxposed.utilities.SystemCardRenderer;
import io.github.electroheavenvn.zaloxposed.utilities.SystemCardState;

/**
 * Floating Liquid Glass HD System Banner Card Studio.
 * Shows the EXACT live-rendered HD banner preview (1:1 identical to what everyone sees in chat).
 */
@SuppressLint("SetTextI18n")
public final class SystemCardSheet
{
    private static final java.util.concurrent.atomic.AtomicBoolean showing = new java.util.concurrent.atomic.AtomicBoolean(false);

    private SystemCardSheet() {}

    public static void show(Context context, EditText targetEditText)
    {
        if (context == null || targetEditText == null) return;
        if (!showing.compareAndSet(false, true)) return;

        DisplayMetrics dm = context.getResources().getDisplayMetrics();
        int sheetWidth = dm.widthPixels - LiquidGlassKit.dpInt(context, 20);
        int screenHeight = dm.heightPixels;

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

        // 1. Drag Header
        LinearLayout dragHeader = new LinearLayout(context);
        dragHeader.setOrientation(LinearLayout.VERTICAL);

        View handle = new View(context);
        LinearLayout.LayoutParams handleLp = new LinearLayout.LayoutParams(
            LiquidGlassKit.dpInt(context, 38), LiquidGlassKit.dpInt(context, 4));
        handleLp.gravity = Gravity.CENTER_HORIZONTAL;
        handleLp.topMargin = LiquidGlassKit.dpInt(context, 2);
        handleLp.bottomMargin = LiquidGlassKit.dpInt(context, 10);
        handle.setLayoutParams(handleLp);
        GradientDrawable handleBg = new GradientDrawable();
        handleBg.setCornerRadius(LiquidGlassKit.dp(context, 10));
        handleBg.setColor(LiquidGlassKit.handleColor(context));
        handle.setBackground(handleBg);
        dragHeader.addView(handle);

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(LiquidGlassKit.dpInt(context, 2), 0, 0, LiquidGlassKit.dpInt(context, 10));

        TextView titleTv = new TextView(context);
        titleTv.setText("Thẻ thông báo hệ thống");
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

        // Scrollable Body
        ScrollView scroll = new ScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, (int) (screenHeight * 0.62f)));
        LinearLayout body = new LinearLayout(context);
        body.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(body);
        root.addView(scroll);

        // 2. Real 1:1 Rendered HD Preview ImageView
        final SystemCardState.Preset init = SystemCardState.PRESETS[0];
        final String[] activeIcon = {init.iconType};
        final int[] activeColors = {init.bannerStartColor, init.bannerEndColor};

        final ImageView previewIv = new ImageView(context);
        previewIv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        previewIv.setClipToOutline(true);
        final float previewCorner = LiquidGlassKit.dp(context, 18f);
        previewIv.setOutlineProvider(new ViewOutlineProvider()
        {
            @Override
            public void getOutline(View view, Outline outline)
            {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), previewCorner);
            }
        });
        int prevW = sheetWidth - padH * 2;
        int prevH = Math.round(prevW * (780f / 1200f));
        LinearLayout.LayoutParams prevLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, Math.min(prevH, LiquidGlassKit.dpInt(context, 210)));
        prevLp.bottomMargin = LiquidGlassKit.dpInt(context, 12);
        previewIv.setLayoutParams(prevLp);
        body.addView(previewIv);

        // 3. Preset Chips Strip
        body.addView(createFieldLabel(context, "CHỌN MẪU THẺ"));

        HorizontalScrollView presetScroll = new HorizontalScrollView(context);
        presetScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout.LayoutParams psLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        psLp.bottomMargin = LiquidGlassKit.dpInt(context, 10);
        presetScroll.setLayoutParams(psLp);

        LinearLayout presetRow = new LinearLayout(context);
        presetRow.setOrientation(LinearLayout.HORIZONTAL);
        presetScroll.addView(presetRow);
        body.addView(presetScroll);

        // 4. Editable Glass Fields
        body.addView(createFieldLabel(context, "TIÊU ĐỀ CHÍNH"));
        final EditText etTitle = createGlassField(context, init.title, "Bạn trở thành trưởng nhóm");
        body.addView(etTitle);

        body.addView(createFieldLabel(context, "NỘI DUNG MÔ TẢ"));
        final EditText etDesc = createGlassField(context, init.description, "Me Tim đã trao lại quyền trưởng nhóm cho bạn...");
        body.addView(etDesc);

        body.addView(createFieldLabel(context, "CHỮ CHÂN THẺ (ĐỂ TRỐNG NẾU MUỐN TRỐNG NHƯ ẢNH)"));
        final EditText etFooter = createGlassField(context, init.source, "Quản lý nhóm (hoặc để trống)");
        body.addView(etFooter);

        final Bitmap[] currentPreviewBmp = {null};
        final android.os.Handler previewHandler = new android.os.Handler(android.os.Looper.getMainLooper());
        final Runnable refreshPreview = () ->
        {
            SystemCardState.CardSpec spec = new SystemCardState.CardSpec(
                SystemCardState.MODE_HD_BANNER_PHOTO,
                etTitle.getText().toString(),
                etDesc.getText().toString(),
                etFooter.getText().toString(),
                activeIcon[0],
                activeColors[0],
                activeColors[1]
            );
            Bitmap next = SystemCardRenderer.renderBitmap(context, spec, 600, 390);
            currentPreviewBmp[0] = next;
            previewIv.setImageBitmap(next);
            // Do not synchronously recycle previous Bitmap while RenderThread may still draw it (API 26+ NativeAllocationRegistry reclaims it safely).
        };
        final Runnable schedulePreview = () ->
        {
            previewHandler.removeCallbacks(refreshPreview);
            previewHandler.postDelayed(refreshPreview, 90L);
        };
        refreshPreview.run();

        dialog.setOnDismissListener(d ->
        {
            showing.set(false);
            previewHandler.removeCallbacksAndMessages(null);
            previewIv.setImageDrawable(null);
            currentPreviewBmp[0] = null;
        });

        TextWatcher liveWatcher = new TextWatcher()
        {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void afterTextChanged(Editable s) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { schedulePreview.run(); }
        };
        etTitle.addTextChangedListener(liveWatcher);
        etDesc.addTextChangedListener(liveWatcher);
        etFooter.addTextChangedListener(liveWatcher);

        // Populate preset chips
        final TextView[] chips = new TextView[SystemCardState.PRESETS.length];
        for (int i = 0; i < SystemCardState.PRESETS.length; i++)
        {
            final int idx = i;
            final SystemCardState.Preset p = SystemCardState.PRESETS[i];
            boolean active = (i == 0);
            TextView chip = new TextView(context);
            chip.setText(p.chipLabel);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            chip.setTypeface(Typeface.create("sans-serif-medium", active ? Typeface.BOLD : Typeface.NORMAL));
            chip.setTextColor(active ? LiquidGlassKit.accent(context) : LiquidGlassKit.textPrimary(context));
            chip.setPadding(
                LiquidGlassKit.dpInt(context, 13),
                LiquidGlassKit.dpInt(context, 7),
                LiquidGlassKit.dpInt(context, 13),
                LiquidGlassKit.dpInt(context, 7));
            chip.setBackground(LiquidGlassKit.createPillSurface(context, active));
            chip.setClickable(true);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.rightMargin = LiquidGlassKit.dpInt(context, 7);
            chip.setLayoutParams(clp);
            MotionKit.attachLiquidPress(chip, 0.90f, true);
            chip.setOnClickListener(v ->
            {
                for (int j = 0; j < chips.length; j++)
                {
                    boolean isSel = (j == idx);
                    chips[j].setBackground(LiquidGlassKit.createPillSurface(context, isSel));
                    chips[j].setTextColor(isSel ? LiquidGlassKit.accent(context) : LiquidGlassKit.textPrimary(context));
                    chips[j].setTypeface(Typeface.create("sans-serif-medium", isSel ? Typeface.BOLD : Typeface.NORMAL));
                }
                activeIcon[0] = p.iconType;
                activeColors[0] = p.bannerStartColor;
                activeColors[1] = p.bannerEndColor;
                etTitle.setText(p.title);
                etDesc.setText(p.description);
                etFooter.setText(p.source);
                schedulePreview.run();
            });
            chips[i] = chip;
            presetRow.addView(chip);
        }

        // 5. Primary Action Button
        TextView armBtn = new TextView(context);
        armBtn.setText("Nạp thẻ HD vào khung chat");
        armBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        armBtn.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        armBtn.setTextColor(Color.WHITE);
        armBtn.setGravity(Gravity.CENTER);
        armBtn.setClickable(true);
        armBtn.setBackground(LiquidGlassKit.createAccentPill(context, 16f));
        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, LiquidGlassKit.dpInt(context, 46));
        btnLp.topMargin = LiquidGlassKit.dpInt(context, 10);
        armBtn.setLayoutParams(btnLp);
        MotionKit.attachLiquidPress(armBtn, 0.96f, true);
        armBtn.setOnClickListener(v ->
        {
            String t = etTitle.getText().toString().trim();
            if (t.isEmpty()) t = "Bạn trở thành trưởng nhóm";
            String d = etDesc.getText().toString().trim();
            String f = etFooter.getText().toString().trim();

            SystemCardState.armCard(new SystemCardState.CardSpec(
                SystemCardState.MODE_HD_BANNER_PHOTO, t, d, f, activeIcon[0], activeColors[0], activeColors[1]));

            if (targetEditText.getText() == null || targetEditText.getText().toString().trim().isEmpty())
            {
                targetEditText.setText(t);
                targetEditText.setSelection(targetEditText.getText().length());
            }

            Toast.makeText(context, "Đã nạp thẻ HD — bấm Gửi ngay!", Toast.LENGTH_SHORT).show();
            dismissSheet.run();
        });
        root.addView(armBtn);

        dialog.setCanceledOnTouchOutside(true);
        LiquidGlassKit.showFloatingGlassSheetSafely(dialog, root);
        if (!dialog.isShowing()) showing.set(false);
    }

    private static TextView createFieldLabel(Context ctx, String text)
    {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.8f);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tv.setLetterSpacing(0.05f);
        tv.setTextColor(LiquidGlassKit.textSecondary(ctx));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = LiquidGlassKit.dpInt(ctx, 4);
        lp.topMargin = LiquidGlassKit.dpInt(ctx, 4);
        lp.bottomMargin = LiquidGlassKit.dpInt(ctx, 4);
        tv.setLayoutParams(lp);
        return tv;
    }

    private static EditText createGlassField(Context ctx, String initial, String hint)
    {
        EditText et = new EditText(ctx);
        et.setText(initial);
        et.setHint(hint);
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.8f);
        et.setTextColor(LiquidGlassKit.textPrimary(ctx));
        et.setHintTextColor(LiquidGlassKit.textTertiary(ctx));
        et.setSingleLine(true);
        et.setPadding(
            LiquidGlassKit.dpInt(ctx, 13),
            LiquidGlassKit.dpInt(ctx, 10),
            LiquidGlassKit.dpInt(ctx, 13),
            LiquidGlassKit.dpInt(ctx, 10));
        et.setBackground(LiquidGlassKit.createInputSurface(ctx, 14f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = LiquidGlassKit.dpInt(ctx, 6);
        et.setLayoutParams(lp);
        return et;
    }
}
