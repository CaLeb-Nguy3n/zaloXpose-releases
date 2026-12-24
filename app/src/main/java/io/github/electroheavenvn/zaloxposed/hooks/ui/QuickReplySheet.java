package io.github.electroheavenvn.zaloxposed.hooks.ui;

import android.annotation.SuppressLint;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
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
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import io.github.electroheavenvn.zaloxposed.utilities.Config;
import io.github.electroheavenvn.zaloxposed.utilities.LiquidGlassKit;
import io.github.electroheavenvn.zaloxposed.utilities.MotionKit;
import io.github.electroheavenvn.zaloxposed.utilities.SecretMessageHelper;

import java.util.ArrayList;
import java.util.List;

/**
 * Floating Liquid Glass sheet for Quick Replies, Special Text Generators,
 * and Zero-Width Secret Message encoding/decoding.
 */
@SuppressLint("SetTextI18n")
public final class QuickReplySheet
{
    private static final java.util.concurrent.atomic.AtomicBoolean showing = new java.util.concurrent.atomic.AtomicBoolean(false);

    private QuickReplySheet() {}

    public static void show(Context context, EditText targetEditText, int initialTab)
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

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(LiquidGlassKit.dpInt(context, 2), 0, 0, LiquidGlassKit.dpInt(context, 12));

        TextView titleTv = new TextView(context);
        titleTv.setText("Tiện ích tin nhắn");
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f);
        titleTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        titleTv.setTextColor(LiquidGlassKit.textPrimary(context));
        titleTv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        header.addView(titleTv);

        TextView cardBtn = new TextView(context);
        cardBtn.setText("Thẻ TB");
        cardBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        cardBtn.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        cardBtn.setTextColor(LiquidGlassKit.accent(context));
        cardBtn.setGravity(Gravity.CENTER);
        cardBtn.setPadding(
            LiquidGlassKit.dpInt(context, 11),
            LiquidGlassKit.dpInt(context, 6),
            LiquidGlassKit.dpInt(context, 11),
            LiquidGlassKit.dpInt(context, 6));
        cardBtn.setBackground(LiquidGlassKit.createPillSurface(context, true));
        LinearLayout.LayoutParams cbLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cbLp.rightMargin = LiquidGlassKit.dpInt(context, 8);
        cardBtn.setLayoutParams(cbLp);
        MotionKit.attachLiquidPress(cardBtn, 0.92f, true);
        cardBtn.setOnClickListener(v ->
        {
            dismissSheet.run();
            targetEditText.postDelayed(() -> SystemCardSheet.show(context, targetEditText), 170);
        });
        header.addView(cardBtn);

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

        // 2. Segmented Glass Pill Tabs
        LinearLayout segBar = new LinearLayout(context);
        segBar.setOrientation(LinearLayout.HORIZONTAL);
        segBar.setPadding(
            LiquidGlassKit.dpInt(context, 3),
            LiquidGlassKit.dpInt(context, 3),
            LiquidGlassKit.dpInt(context, 3),
            LiquidGlassKit.dpInt(context, 3));
        segBar.setBackground(LiquidGlassKit.createInputSurface(context, 14f));
        LinearLayout.LayoutParams segLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        segLp.bottomMargin = LiquidGlassKit.dpInt(context, 12);
        segBar.setLayoutParams(segLp);

        String[] tabNames = {"Tin mẫu", "Tạo chữ", "Tin ẩn"};
        final TextView[] tabViews = new TextView[3];

        // 3. Tab Content Container
        final LinearLayout tabBody = new LinearLayout(context);
        tabBody.setOrientation(LinearLayout.VERTICAL);
        int bodyHeight = (int) (screenHeight * 0.42);
        tabBody.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, bodyHeight));

        final Runnable[] renderTab = new Runnable[3];

        final int[] activeTab = {Math.max(0, Math.min(initialTab, 2))};
        final Runnable refreshTabs = () ->
        {
            for (int i = 0; i < 3; i++)
            {
                boolean sel = (i == activeTab[0]);
                tabViews[i].setBackground(sel ? LiquidGlassKit.createCardSurface(context, 11f, true) : null);
                tabViews[i].setTextColor(sel ? LiquidGlassKit.accent(context) : LiquidGlassKit.textSecondary(context));
                tabViews[i].setTypeface(Typeface.create("sans-serif-medium", sel ? Typeface.BOLD : Typeface.NORMAL));
            }
            tabBody.removeAllViews();
            renderTab[activeTab[0]].run();
            MotionKit.animateSpringIn(tabBody, 8f, 0.985f, 220, 0);
        };

        for (int i = 0; i < 3; i++)
        {
            final int idx = i;
            TextView tv = new TextView(context);
            tv.setText(tabNames[i]);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            tv.setGravity(Gravity.CENTER);
            tv.setClickable(true);
            tv.setLayoutParams(new LinearLayout.LayoutParams(0, LiquidGlassKit.dpInt(context, 34), 1f));
            MotionKit.attachLiquidPress(tv, 0.95f, true);
            tv.setOnClickListener(v ->
            {
                if (activeTab[0] != idx)
                {
                    activeTab[0] = idx;
                    refreshTabs.run();
                }
            });
            tabViews[i] = tv;
            segBar.addView(tv);
        }
        root.addView(segBar);
        root.addView(tabBody);

        // ==================== TAB 0: QUICK REPLIES ====================
        renderTab[0] = () ->
        {
            LinearLayout addRow = new LinearLayout(context);
            addRow.setOrientation(LinearLayout.HORIZONTAL);
            addRow.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams arLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            arLp.bottomMargin = LiquidGlassKit.dpInt(context, 10);
            addRow.setLayoutParams(arLp);

            EditText addEt = createGlassInput(context, "Thêm tin nhắn mẫu mới...");
            LinearLayout.LayoutParams etLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            etLp.rightMargin = LiquidGlassKit.dpInt(context, 8);
            addEt.setLayoutParams(etLp);
            addRow.addView(addEt);

            TextView addBtn = new TextView(context);
            addBtn.setText("Lưu");
            addBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            addBtn.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            addBtn.setTextColor(Color.WHITE);
            addBtn.setGravity(Gravity.CENTER);
            addBtn.setClickable(true);
            addBtn.setBackground(LiquidGlassKit.createAccentPill(context, 14f));
            addBtn.setPadding(LiquidGlassKit.dpInt(context, 16), 0, LiquidGlassKit.dpInt(context, 16), 0);
            addBtn.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, LiquidGlassKit.dpInt(context, 42)));
            MotionKit.attachLiquidPress(addBtn, 0.92f, true);
            addRow.addView(addBtn);

            tabBody.addView(addRow);

            ScrollView scroll = new ScrollView(context);
            scroll.setVerticalScrollBarEnabled(false);
            scroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            LinearLayout listBox = new LinearLayout(context);
            listBox.setOrientation(LinearLayout.VERTICAL);
            scroll.addView(listBox);
            tabBody.addView(scroll);

            final Runnable[] rebuildList = new Runnable[1];
            rebuildList[0] = () ->
            {
                listBox.removeAllViews();
                List<String> items = new ArrayList<>(Config.getQuickReplies());
                for (int i = 0; i < items.size(); i++)
                {
                    final int pos = i;
                    final String text = items.get(i);

                    LinearLayout row = new LinearLayout(context);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setPadding(
                        LiquidGlassKit.dpInt(context, 14),
                        LiquidGlassKit.dpInt(context, 10),
                        LiquidGlassKit.dpInt(context, 10),
                        LiquidGlassKit.dpInt(context, 10));
                    row.setBackground(LiquidGlassKit.createCardSurface(context, 14f, false));
                    row.setClickable(true);
                    LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    rlp.bottomMargin = LiquidGlassKit.dpInt(context, 8);
                    row.setLayoutParams(rlp);

                    TextView tv = new TextView(context);
                    tv.setText(text);
                    tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
                    tv.setTextColor(LiquidGlassKit.textPrimary(context));
                    tv.setMaxLines(2);
                    tv.setEllipsize(TextUtils.TruncateAt.END);
                    tv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                    row.addView(tv);

                    TextView delBtn = new TextView(context);
                    delBtn.setText("✕");
                    delBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
                    delBtn.setTextColor(LiquidGlassKit.textTertiary(context));
                    delBtn.setGravity(Gravity.CENTER);
                    int delSize = LiquidGlassKit.dpInt(context, 26);
                    LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(delSize, delSize);
                    dlp.leftMargin = LiquidGlassKit.dpInt(context, 8);
                    delBtn.setLayoutParams(dlp);
                    delBtn.setBackground(LiquidGlassKit.createPillSurface(context, false));
                    MotionKit.attachLiquidPress(delBtn, 0.85f, true);
                    delBtn.setOnClickListener(v ->
                    {
                        List<String> updated = new ArrayList<>(Config.getQuickReplies());
                        if (pos >= 0 && pos < updated.size())
                        {
                            updated.remove(pos);
                            Config.setQuickReplies(updated);
                            rebuildList[0].run();
                        }
                    });
                    row.addView(delBtn);

                    MotionKit.attachLiquidPress(row, 0.97f, true);
                    row.setOnClickListener(v ->
                    {
                        targetEditText.setText(text);
                        targetEditText.setSelection(text.length());
                        dismissSheet.run();
                    });
                    listBox.addView(row);
                }
            };
            rebuildList[0].run();

            addBtn.setOnClickListener(v ->
            {
                String val = addEt.getText().toString().trim();
                if (val.isEmpty()) return;
                List<String> updated = new ArrayList<>(Config.getQuickReplies());
                updated.add(0, val);
                Config.setQuickReplies(updated);
                addEt.setText("");
                rebuildList[0].run();
            });
        };

        // ==================== TAB 1: SPECIAL TEXT GENERATORS ====================
        renderTab[1] = () ->
        {
            String seed = targetEditText.getText().toString().trim();
            final EditText srcEt = createGlassInput(context, "Nhập nội dung để biến đổi...");
            if (!seed.isEmpty()) srcEt.setText(seed);
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sLp.bottomMargin = LiquidGlassKit.dpInt(context, 10);
            srcEt.setLayoutParams(sLp);
            tabBody.addView(srcEt);

            ScrollView scroll = new ScrollView(context);
            scroll.setVerticalScrollBarEnabled(false);
            scroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            LinearLayout opts = new LinearLayout(context);
            opts.setOrientation(LinearLayout.VERTICAL);

            String[][] specs = {
                {"stair", "Chữ bậc thang", "Tăng dần từng chữ theo từng dòng"},
                {"wave", "Sóng chữ", "Lượn sóng đều sang phải rồi quay lại"},
                {"spaced", "Giãn cách ký tự", "Tạo khoảng trống giữa mỗi chữ cái"},
                {"rep5", "Lặp 5 dòng", "Nhân bản nội dung thành 5 dòng liền nhau"},
                {"rep10", "Lặp 10 dòng", "Nhân bản nội dung thành 10 dòng liền nhau"}
            };

            for (String[] sp : specs)
            {
                LinearLayout item = new LinearLayout(context);
                item.setOrientation(LinearLayout.VERTICAL);
                item.setPadding(
                    LiquidGlassKit.dpInt(context, 14),
                    LiquidGlassKit.dpInt(context, 11),
                    LiquidGlassKit.dpInt(context, 14),
                    LiquidGlassKit.dpInt(context, 11));
                item.setBackground(LiquidGlassKit.createCardSurface(context, 14f, false));
                item.setClickable(true);
                LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                ilp.bottomMargin = LiquidGlassKit.dpInt(context, 8);
                item.setLayoutParams(ilp);

                TextView t1 = new TextView(context);
                t1.setText(sp[1]);
                t1.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
                t1.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                t1.setTextColor(LiquidGlassKit.textPrimary(context));
                item.addView(t1);

                TextView t2 = new TextView(context);
                t2.setText(sp[2]);
                t2.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
                t2.setTextColor(LiquidGlassKit.textSecondary(context));
                t2.setPadding(0, LiquidGlassKit.dpInt(context, 2), 0, 0);
                item.addView(t2);

                final String mode = sp[0];
                MotionKit.attachLiquidPress(item, 0.97f, true);
                item.setOnClickListener(v ->
                {
                    String base = srcEt.getText().toString().trim();
                    if (base.isEmpty()) base = "Xin chào";
                    String out;
                    switch (mode)
                    {
                        case "stair": out = SecretMessageHelper.makeStaircase(base); break;
                        case "wave": out = SecretMessageHelper.makeWave(base); break;
                        case "spaced": out = SecretMessageHelper.makeSpaced(base); break;
                        case "rep5": out = SecretMessageHelper.makeRepeat(base, 5); break;
                        default: out = SecretMessageHelper.makeRepeat(base, 10); break;
                    }
                    targetEditText.setText(out);
                    targetEditText.setSelection(out.length());
                    dismissSheet.run();
                });

                opts.addView(item);
            }

            scroll.addView(opts);
            tabBody.addView(scroll);
        };

        // ==================== TAB 2: SECRET MESSAGE (ZERO-WIDTH) ====================
        renderTab[2] = () ->
        {
            TextView desc = new TextView(context);
            desc.setText("Giấu nội dung bí mật bên trong một tin nhắn bình thường. Chỉ máy cài bản mod này mới đọc được phần ẩn.");
            desc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            desc.setTextColor(LiquidGlassKit.textSecondary(context));
            desc.setPadding(LiquidGlassKit.dpInt(context, 2), 0, 0, LiquidGlassKit.dpInt(context, 10));
            tabBody.addView(desc);

            TextView l1 = createSmallLabel(context, "Tin nhắn hiển thị bên ngoài");
            tabBody.addView(l1);
            final EditText coverEt = createGlassInput(context, "Ví dụ: Tối nay ăn gì?");
            String existing = targetEditText.getText().toString().trim();
            if (!existing.isEmpty()) coverEt.setText(SecretMessageHelper.stripSecret(existing));
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cLp.bottomMargin = LiquidGlassKit.dpInt(context, 12);
            coverEt.setLayoutParams(cLp);
            tabBody.addView(coverEt);

            TextView l2 = createSmallLabel(context, "Nội dung bí mật ẩn bên trong");
            tabBody.addView(l2);
            final EditText secretEt = createGlassInput(context, "Nhập tin nhắn muốn giấu...");
            LinearLayout.LayoutParams secLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            secLp.bottomMargin = LiquidGlassKit.dpInt(context, 16);
            secretEt.setLayoutParams(secLp);
            tabBody.addView(secretEt);

            TextView encodeBtn = new TextView(context);
            encodeBtn.setText("Chèn tin nhắn ẩn");
            encodeBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            encodeBtn.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            encodeBtn.setTextColor(Color.WHITE);
            encodeBtn.setGravity(Gravity.CENTER);
            encodeBtn.setClickable(true);
            encodeBtn.setBackground(LiquidGlassKit.createAccentPill(context, 14f));
            encodeBtn.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, LiquidGlassKit.dpInt(context, 44)));
            MotionKit.attachLiquidPress(encodeBtn, 0.96f, true);
            encodeBtn.setOnClickListener(v ->
            {
                String cover = coverEt.getText().toString().trim();
                String secret = secretEt.getText().toString();
                if (cover.isEmpty()) cover = "Chào bạn";
                if (secret.isEmpty()) return;
                String encoded = SecretMessageHelper.encode(cover, secret);
                targetEditText.setText(encoded);
                targetEditText.setSelection(encoded.length());
                dismissSheet.run();
            });
            tabBody.addView(encodeBtn);
        };

        refreshTabs.run();

        dialog.setCanceledOnTouchOutside(true);
        LiquidGlassKit.showFloatingGlassSheetSafely(dialog, root);
        if (!dialog.isShowing()) showing.set(false);
    }

    /**
     * Sleek Liquid Glass reveal sheet for decoded zero-width secret messages.
     */
    public static void showSecretRevealSheet(Context context, String coverText, String secretText)
    {
        if (context == null || secretText == null) return;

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

        TextView titleTv = new TextView(context);
        titleTv.setText("Nội dung ẩn");
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f);
        titleTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        titleTv.setTextColor(LiquidGlassKit.textPrimary(context));
        titleTv.setPadding(LiquidGlassKit.dpInt(context, 2), 0, 0, LiquidGlassKit.dpInt(context, 10));
        dragHeader.addView(titleTv);

        MotionKit.attachSwipeToDismiss(dragHeader, root, dismissSheet);
        root.addView(dragHeader);

        TextView secretTv = new TextView(context);
        secretTv.setText(secretText);
        secretTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
        secretTv.setTextColor(LiquidGlassKit.textPrimary(context));
        secretTv.setPadding(
            LiquidGlassKit.dpInt(context, 14),
            LiquidGlassKit.dpInt(context, 14),
            LiquidGlassKit.dpInt(context, 14),
            LiquidGlassKit.dpInt(context, 14));
        secretTv.setBackground(LiquidGlassKit.createCardSurface(context, 16f, true));
        root.addView(secretTv);

        if (coverText != null && !coverText.trim().isEmpty())
        {
            TextView coverNote = new TextView(context);
            coverNote.setText("Vỏ bọc: " + coverText.trim());
            coverNote.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            coverNote.setTextColor(LiquidGlassKit.textSecondary(context));
            coverNote.setPadding(LiquidGlassKit.dpInt(context, 2), LiquidGlassKit.dpInt(context, 8), 0, 0);
            root.addView(coverNote);
        }

        LinearLayout footer = new LinearLayout(context);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setPadding(0, LiquidGlassKit.dpInt(context, 16), 0, 0);

        TextView copyBtn = new TextView(context);
        copyBtn.setText("Sao chép");
        copyBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        copyBtn.setTextColor(LiquidGlassKit.textPrimary(context));
        copyBtn.setGravity(Gravity.CENTER);
        copyBtn.setClickable(true);
        copyBtn.setBackground(LiquidGlassKit.createCardSurface(context, 14f, false));
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, LiquidGlassKit.dpInt(context, 42), 1f);
        lp1.rightMargin = LiquidGlassKit.dpInt(context, 4);
        copyBtn.setLayoutParams(lp1);
        MotionKit.attachLiquidPress(copyBtn, 0.94f, true);
        copyBtn.setOnClickListener(v ->
        {
            try
            {
                ClipboardManager cm = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("secret", secretText));
            }
            catch (Throwable ignored) {}
            dismissSheet.run();
        });
        footer.addView(copyBtn);

        TextView okBtn = new TextView(context);
        okBtn.setText("Đóng");
        okBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        okBtn.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        okBtn.setTextColor(Color.WHITE);
        okBtn.setGravity(Gravity.CENTER);
        okBtn.setClickable(true);
        okBtn.setBackground(LiquidGlassKit.createAccentPill(context, 14f));
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, LiquidGlassKit.dpInt(context, 42), 1f);
        lp2.leftMargin = LiquidGlassKit.dpInt(context, 4);
        okBtn.setLayoutParams(lp2);
        MotionKit.attachLiquidPress(okBtn, 0.94f, true);
        okBtn.setOnClickListener(v -> dismissSheet.run());
        footer.addView(okBtn);

        root.addView(footer);

        dialog.setCanceledOnTouchOutside(true);
        LiquidGlassKit.showFloatingGlassSheetSafely(dialog, root);
        if (!dialog.isShowing()) showing.set(false);
    }

    private static TextView createSmallLabel(Context ctx, String text)
    {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tv.setTextColor(LiquidGlassKit.textSecondary(ctx));
        tv.setPadding(LiquidGlassKit.dpInt(ctx, 2), 0, 0, LiquidGlassKit.dpInt(ctx, 5));
        return tv;
    }

    private static EditText createGlassInput(Context ctx, String hint)
    {
        EditText et = new EditText(ctx);
        et.setHint(hint);
        et.setTextColor(LiquidGlassKit.textPrimary(ctx));
        et.setHintTextColor(LiquidGlassKit.textTertiary(ctx));
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        et.setPadding(
            LiquidGlassKit.dpInt(ctx, 13),
            LiquidGlassKit.dpInt(ctx, 10),
            LiquidGlassKit.dpInt(ctx, 13),
            LiquidGlassKit.dpInt(ctx, 10));
        et.setBackground(LiquidGlassKit.createInputSurface(ctx, 14f));
        return et;
    }
}
