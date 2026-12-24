package io.github.electroheavenvn.zaloxposed.hooks.ui;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.graphics.Typeface;
import android.graphics.drawable.AnimatedImageDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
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
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import io.github.electroheavenvn.zaloxposed.hooks.custommenu.ZaloXposedSettingsMenuHook;
import io.github.electroheavenvn.zaloxposed.utilities.Config;
import io.github.electroheavenvn.zaloxposed.utilities.LiquidGlassKit;
import io.github.electroheavenvn.zaloxposed.utilities.Logger;
import io.github.electroheavenvn.zaloxposed.utilities.MotionKit;
import io.github.electroheavenvn.zaloxposed.utilities.StickerMakerHelper;
import io.github.electroheavenvn.zaloxposed.utilities.Utils;

import java.io.File;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Liquid Glass & Glassmorphism Sticker Studio:
 * Create optical Liquid Glass / frosted Glassmorphism / Crystal Lens PNG stickers from Photos
 * or smooth 12.5fps looping animated GIF89a stickers from Videos, preview animated stickers live
 * inside Glassmorphism cards, and send directly into the active Zalo chat.
 */
@SuppressLint("SetTextI18n")
public final class StickerStudioSheet
{
    private StickerStudioSheet() {}

    public static final int REQUEST_CODE_PICK_STICKER_PHOTO = 4291;
    public static final int REQUEST_CODE_PICK_STICKER_VIDEO = 4292;

    private static volatile int pendingShape = StickerMakerHelper.SHAPE_ROUNDED;
    private static volatile String pendingCaption = "";
    private static volatile WeakReference<EditText> pendingChatInputRef = new WeakReference<>(null);

    public static void show(Context context, EditText chatInputOrNull)
    {
        if (context == null) return;
        pendingChatInputRef = new WeakReference<>(chatInputOrNull);

        try
        {
            boolean en = Utils.IsEnglish();
            DisplayMetrics dm = context.getResources().getDisplayMetrics();
            int sheetWidth = dm.widthPixels - LiquidGlassKit.dpInt(context, 20);

            Dialog dialog = new Dialog(context);
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

            LinearLayout root = new LinearLayout(context);
            root.setOrientation(LinearLayout.VERTICAL);
            int padH = LiquidGlassKit.dpInt(context, 16);
            root.setPadding(padH, LiquidGlassKit.dpInt(context, 10), padH, LiquidGlassKit.dpInt(context, 16));
            root.setMinimumWidth(sheetWidth);
            root.setBackground(LiquidGlassKit.createSheetSurface(context, 28f));

            Runnable dismissSheet = () ->
                MotionKit.animateSheetDismiss(dialog, root, LiquidGlassKit.DEFAULT_SHEET_BLUR_RADIUS);

            // Handle + Header
            View handle = new View(context);
            LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(
                LiquidGlassKit.dpInt(context, 38), LiquidGlassKit.dpInt(context, 4));
            hLp.gravity = Gravity.CENTER_HORIZONTAL;
            hLp.bottomMargin = LiquidGlassKit.dpInt(context, 10);
            handle.setLayoutParams(hLp);
            GradientDrawable hBg = new GradientDrawable();
            hBg.setCornerRadius(LiquidGlassKit.dp(context, 10));
            hBg.setColor(LiquidGlassKit.handleColor(context));
            handle.setBackground(hBg);
            root.addView(handle);

            LinearLayout header = new LinearLayout(context);
            header.setOrientation(LinearLayout.HORIZONTAL);
            header.setGravity(Gravity.CENTER_VERTICAL);
            header.setPadding(LiquidGlassKit.dpInt(context, 2), 0, 0, LiquidGlassKit.dpInt(context, 10));

            LinearLayout tCol = new LinearLayout(context);
            tCol.setOrientation(LinearLayout.VERTICAL);
            tCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView titleTv = new TextView(context);
            titleTv.setText(en ? "Liquid Glass Sticker Studio" : "Sticker Studio · Liquid Glass");
            titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17.5f);
            titleTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            titleTv.setTextColor(LiquidGlassKit.textPrimary(context));
            tCol.addView(titleTv);

            TextView subTv = new TextView(context);
            subTv.setText(en
                ? "Optical Liquid Glass & frosted Glassmorphism photo/video stickers"
                : "Tạo sticker ảnh & video (GIF động) hiệu ứng kính lỏng & Glassmorphism");
            subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.8f);
            subTv.setTextColor(LiquidGlassKit.textSecondary(context));
            tCol.addView(subTv);
            header.addView(tCol);

            TextView closeBtn = new TextView(context);
            closeBtn.setText("✕");
            closeBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            closeBtn.setTypeface(Typeface.DEFAULT_BOLD);
            closeBtn.setTextColor(LiquidGlassKit.textSecondary(context));
            closeBtn.setGravity(Gravity.CENTER);
            int cSz = LiquidGlassKit.dpInt(context, 30);
            closeBtn.setLayoutParams(new LinearLayout.LayoutParams(cSz, cSz));
            closeBtn.setBackground(LiquidGlassKit.createPillSurface(context, false));
            MotionKit.attachLiquidPress(closeBtn, 0.88f, true);
            closeBtn.setOnClickListener(v -> dismissSheet.run());
            header.addView(closeBtn);
            MotionKit.attachSwipeToDismiss(header, root, dismissSheet);
            root.addView(header);

            ScrollView scroll = new ScrollView(context);
            scroll.setVerticalScrollBarEnabled(false);
            scroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                Math.min(LiquidGlassKit.dpInt(context, 490), (int) (dm.heightPixels * 0.70f))));

            LinearLayout body = new LinearLayout(context);
            body.setOrientation(LinearLayout.VERTICAL);
            scroll.addView(body);
            root.addView(scroll);

            // Options Glassmorphism Card
            LinearLayout optCard = new LinearLayout(context);
            optCard.setOrientation(LinearLayout.VERTICAL);
            optCard.setBackground(LiquidGlassKit.createGlassmorphismSurface(context, 18f, false));
            optCard.setPadding(
                LiquidGlassKit.dpInt(context, 12), LiquidGlassKit.dpInt(context, 10),
                LiquidGlassKit.dpInt(context, 12), LiquidGlassKit.dpInt(context, 12));

            // Row 1: Liquid Glass / Glassmorphism Style Selector Pills
            TextView styleLbl = new TextView(context);
            styleLbl.setText(en ? "GLASS FRAME STYLE" : "CHẤT LIỆU KÍNH STICKER");
            styleLbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
            styleLbl.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            styleLbl.setTextColor(LiquidGlassKit.textSecondary(context));
            styleLbl.setPadding(LiquidGlassKit.dpInt(context, 2), 0, 0, LiquidGlassKit.dpInt(context, 6));
            optCard.addView(styleLbl);

            HorizontalScrollView styleScroll = new HorizontalScrollView(context);
            styleScroll.setHorizontalScrollBarEnabled(false);
            LinearLayout styleRow = new LinearLayout(context);
            styleRow.setOrientation(LinearLayout.HORIZONTAL);
            styleRow.setGravity(Gravity.CENTER_VERTICAL);

            final int[] styleCodes = {
                StickerMakerHelper.STYLE_LIQUID_GLASS,
                StickerMakerHelper.STYLE_FROSTED_GLASS,
                StickerMakerHelper.STYLE_CRYSTAL_LENS,
                StickerMakerHelper.STYLE_WHITE_BORDER,
                StickerMakerHelper.STYLE_NONE
            };
            final String[] styleNames = {
                "Liquid Glass",
                "Glassmorphism",
                "Crystal Lens",
                en ? "White border" : "Viền trắng",
                en ? "None" : "Không viền"
            };
            final TextView[] stylePills = new TextView[styleCodes.length];
            int currentStyle = Config.getStickerGlassStyle();
            for (int i = 0; i < styleCodes.length; i++)
            {
                final int code = styleCodes[i];
                boolean sel = (currentStyle == code);
                TextView p = createOptionPill(context, styleNames[i], sel);
                p.setOnClickListener(v ->
                {
                    Config.setStickerGlassStyle(code);
                    for (int j = 0; j < stylePills.length; j++)
                    {
                        updateOptionPill(context, stylePills[j], styleCodes[j] == code);
                    }
                    MotionKit.animateGlassShimmer(p);
                });
                stylePills[i] = p;
                styleRow.addView(p);
            }
            styleScroll.addView(styleRow);
            optCard.addView(styleScroll);

            // Row 2: Shape Pills + Animated Sheen Toggle Pill
            HorizontalScrollView shapeScroll = new HorizontalScrollView(context);
            shapeScroll.setHorizontalScrollBarEnabled(false);
            LinearLayout.LayoutParams shsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            shsLp.topMargin = LiquidGlassKit.dpInt(context, 8);
            shapeScroll.setLayoutParams(shsLp);

            LinearLayout shapeRow = new LinearLayout(context);
            shapeRow.setOrientation(LinearLayout.HORIZONTAL);
            shapeRow.setGravity(Gravity.CENTER_VERTICAL);

            final String[] shapes = {
                en ? "Rounded" : "Bo góc",
                en ? "Circle" : "Hình tròn",
                en ? "Square" : "Vuông"
            };
            final TextView[] shapePills = new TextView[shapes.length];
            for (int i = 0; i < shapes.length; i++)
            {
                final int idx = i;
                boolean sel = (pendingShape == i);
                TextView p = createOptionPill(context, shapes[i], sel);
                p.setOnClickListener(v ->
                {
                    pendingShape = idx;
                    for (int j = 0; j < shapePills.length; j++)
                    {
                        updateOptionPill(context, shapePills[j], j == idx);
                    }
                });
                shapePills[i] = p;
                shapeRow.addView(p);
            }

            // Animated Specular Glass Sheen Toggle Pill
            boolean sheenInit = Config.getStickerGlassSheen();
            TextView sheenPill = createOptionPill(context, en ? "✦ Live sheen" : "✦ Ánh kính động", sheenInit);
            sheenPill.setOnClickListener(v ->
            {
                boolean nv = !Config.getStickerGlassSheen();
                Config.setStickerGlassSheen(nv);
                updateOptionPill(context, sheenPill, nv);
                if (nv) MotionKit.animateGlassShimmer(sheenPill);
            });
            shapeRow.addView(sheenPill);
            shapeScroll.addView(shapeRow);
            optCard.addView(shapeScroll);

            // Optional caption input
            EditText capEt = new EditText(context);
            capEt.setHint(en ? "Optional frosted glass caption..." : "Chữ trong thẻ kính mờ (tuỳ chọn)...");
            capEt.setText(pendingCaption);
            capEt.setHintTextColor(LiquidGlassKit.textTertiary(context));
            capEt.setTextColor(LiquidGlassKit.textPrimary(context));
            capEt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            capEt.setSingleLine(true);
            capEt.setInputType(InputType.TYPE_CLASS_TEXT);
            capEt.setBackground(LiquidGlassKit.createInputSurface(context, 12f));
            capEt.setPadding(
                LiquidGlassKit.dpInt(context, 12), LiquidGlassKit.dpInt(context, 8),
                LiquidGlassKit.dpInt(context, 12), LiquidGlassKit.dpInt(context, 8));
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cLp.topMargin = LiquidGlassKit.dpInt(context, 10);
            capEt.setLayoutParams(cLp);
            optCard.addView(capEt);

            // 2 Big Action Buttons: Pick Photo & Pick Video
            LinearLayout pickRow = new LinearLayout(context);
            pickRow.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams prLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            prLp.topMargin = LiquidGlassKit.dpInt(context, 10);
            pickRow.setLayoutParams(prLp);

            TextView photoBtn = new TextView(context);
            photoBtn.setText(en ? "From Photo" : "Tạo từ Ảnh");
            photoBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.8f);
            photoBtn.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            photoBtn.setTextColor(Color.WHITE);
            photoBtn.setGravity(Gravity.CENTER);
            photoBtn.setClickable(true);
            photoBtn.setBackground(LiquidGlassKit.createAccentPill(context, 14f));
            LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(0, LiquidGlassKit.dpInt(context, 44), 1f);
            pbLp.rightMargin = LiquidGlassKit.dpInt(context, 5);
            photoBtn.setLayoutParams(pbLp);
            MotionKit.attachLiquidPress(photoBtn, 0.94f, true);
            photoBtn.setOnClickListener(v ->
            {
                pendingCaption = capEt.getText() != null ? capEt.getText().toString().trim() : "";
                dismissSheet.run();
                launchPicker(context, "image/*", REQUEST_CODE_PICK_STICKER_PHOTO);
            });
            pickRow.addView(photoBtn);

            TextView videoBtn = new TextView(context);
            videoBtn.setText(en ? "From Video (GIF)" : "Tạo từ Video");
            videoBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.8f);
            videoBtn.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            videoBtn.setTextColor(LiquidGlassKit.accent(context));
            videoBtn.setGravity(Gravity.CENTER);
            videoBtn.setClickable(true);
            videoBtn.setBackground(LiquidGlassKit.createCardSurface(context, 14f, true));
            LinearLayout.LayoutParams vbLp = new LinearLayout.LayoutParams(0, LiquidGlassKit.dpInt(context, 44), 1f);
            vbLp.leftMargin = LiquidGlassKit.dpInt(context, 5);
            videoBtn.setLayoutParams(vbLp);
            MotionKit.attachLiquidPress(videoBtn, 0.94f, true);
            videoBtn.setOnClickListener(v ->
            {
                pendingCaption = capEt.getText() != null ? capEt.getText().toString().trim() : "";
                dismissSheet.run();
                launchPicker(context, "video/*", REQUEST_CODE_PICK_STICKER_VIDEO);
            });
            pickRow.addView(videoBtn);
            optCard.addView(pickRow);
            body.addView(optCard);

            // Saved Personal Stickers Section
            TextView libHeader = new TextView(context);
            libHeader.setText(en
                ? "MY STICKERS (TAP TO SEND · HOLD TO DELETE)"
                : "BỘ STICKER CỦA TÔI (CHẠM ĐỂ GỬI · NHẤN GIỮ ĐỂ XOÁ)");
            libHeader.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
            libHeader.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            libHeader.setTextColor(LiquidGlassKit.textSecondary(context));
            libHeader.setPadding(LiquidGlassKit.dpInt(context, 4), LiquidGlassKit.dpInt(context, 14), 0, LiquidGlassKit.dpInt(context, 8));
            body.addView(libHeader);

            GridLayout grid = new GridLayout(context);
            grid.setColumnCount(3);
            body.addView(grid);

            final AtomicInteger gridGeneration = new AtomicInteger(0);
            final AtomicBoolean sheetDismissed = new AtomicBoolean(false);
            final List<Drawable> liveAnimations = Collections.synchronizedList(new ArrayList<>());

            Runnable stopLiveAnimations = () ->
            {
                synchronized (liveAnimations)
                {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
                    {
                        for (Drawable d : liveAnimations)
                        {
                            if (d instanceof AnimatedImageDrawable anim)
                            {
                                try { anim.stop(); } catch (Throwable ignored) {}
                            }
                        }
                    }
                    liveAnimations.clear();
                }
            };
            dialog.setOnDismissListener(d ->
            {
                sheetDismissed.set(true);
                stopLiveAnimations.run();
            });

            Runnable[] renderGrid = new Runnable[1];
            renderGrid[0] = () ->
            {
                final int myGen = gridGeneration.incrementAndGet();
                stopLiveAnimations.run();
                grid.removeAllViews();
                List<File> stickers = StickerMakerHelper.listSavedStickers(context);
                if (stickers.isEmpty())
                {
                    TextView empty = new TextView(context);
                    empty.setText(en
                        ? "No custom stickers yet. Pick a photo or video above!"
                        : "Chưa có sticker nào. Hãy chọn ảnh hoặc video ở trên để tạo!");
                    empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
                    empty.setTextColor(LiquidGlassKit.textSecondary(context));
                    empty.setPadding(LiquidGlassKit.dpInt(context, 8), LiquidGlassKit.dpInt(context, 14), 0, LiquidGlassKit.dpInt(context, 14));
                    grid.addView(empty);
                    return;
                }

                int cellSize = (sheetWidth - LiquidGlassKit.dpInt(context, 56)) / 3;
                final Handler mainHandler = new Handler(Looper.getMainLooper());
                final List<ImageView> thumbTargets = new ArrayList<>();
                final List<File> thumbFiles = new ArrayList<>();

                for (File f : stickers)
                {
                    FrameLayout tile = new FrameLayout(context);
                    tile.setBackground(LiquidGlassKit.createGlassmorphismSurface(context, 16f, false));
                    GridLayout.LayoutParams glp = new GridLayout.LayoutParams();
                    glp.width = cellSize;
                    glp.height = cellSize;
                    int m = LiquidGlassKit.dpInt(context, 4);
                    glp.setMargins(m, m, m, m);
                    tile.setLayoutParams(glp);
                    tile.setClickable(true);
                    MotionKit.attachLiquidPress(tile, 0.92f, true);

                    ImageView iv = new ImageView(context);
                    iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                    int p = LiquidGlassKit.dpInt(context, 6);
                    iv.setPadding(p, p, p, p);
                    iv.setLayoutParams(new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                    thumbTargets.add(iv);
                    thumbFiles.add(f);
                    tile.addView(iv);

                    if (StickerMakerHelper.isAnimatedSticker(f))
                    {
                        TextView gifTag = new TextView(context);
                        gifTag.setText(Build.VERSION.SDK_INT >= Build.VERSION_CODES.P ? "LIQUID" : "GIF");
                        gifTag.setTextSize(TypedValue.COMPLEX_UNIT_SP, 8.8f);
                        gifTag.setTypeface(Typeface.DEFAULT_BOLD);
                        gifTag.setTextColor(Color.WHITE);
                        gifTag.setPadding(LiquidGlassKit.dpInt(context, 5), LiquidGlassKit.dpInt(context, 1.5f),
                            LiquidGlassKit.dpInt(context, 5), LiquidGlassKit.dpInt(context, 1.5f));
                        gifTag.setBackground(LiquidGlassKit.createAccentPill(context, 8f));
                        FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                            Gravity.TOP | Gravity.END);
                        tlp.topMargin = LiquidGlassKit.dpInt(context, 5);
                        tlp.rightMargin = LiquidGlassKit.dpInt(context, 5);
                        gifTag.setLayoutParams(tlp);
                        tile.addView(gifTag);
                    }

                    tile.setOnClickListener(v ->
                    {
                        EditText chatInput = pendingChatInputRef.get();
                        if (chatInput != null)
                        {
                            dismissSheet.run();
                            sendStickerInChat(context, chatInput, f);
                        }
                        else
                        {
                            Context appCtx = context.getApplicationContext() != null ? context.getApplicationContext() : context;
                            new Thread(() ->
                            {
                                String saved = StickerMakerHelper.exportToGallery(appCtx, f);
                                mainHandler.post(() -> Toast.makeText(context, saved != null
                                    ? (en ? "Saved to " + saved : "Đã lưu ra thư viện: " + saved)
                                    : (en ? "Open a chat and tap Aa -> Sticker to send" : "Mở khung chat -> bấm Aa -> Sticker để gửi"),
                                    Toast.LENGTH_LONG).show());
                            }, "zxp-sticker-export").start();
                        }
                    });

                    tile.setOnLongClickListener(v ->
                    {
                        if (f.delete())
                        {
                            Toast.makeText(context, en ? "Sticker deleted" : "Đã xoá sticker", Toast.LENGTH_SHORT).show();
                            renderGrid[0].run();
                        }
                        return true;
                    });

                    grid.addView(tile);
                }

                // Decode live animated GIFs (API 28+) or sampled static thumbnails off the UI thread
                new Thread(() ->
                {
                    for (int i = 0; i < thumbFiles.size(); i++)
                    {
                        if (gridGeneration.get() != myGen || sheetDismissed.get()) return;
                        File file = thumbFiles.get(i);
                        ImageView target = thumbTargets.get(i);

                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && StickerMakerHelper.isAnimatedSticker(file))
                        {
                            Drawable animDrawable = decodeAnimatedPreview(file, cellSize);
                            if (animDrawable != null)
                            {
                                mainHandler.post(() ->
                                {
                                    if (gridGeneration.get() == myGen && !sheetDismissed.get() && target.isAttachedToWindow())
                                    {
                                        target.setImageDrawable(animDrawable);
                                        if (animDrawable instanceof AnimatedImageDrawable aid)
                                        {
                                            liveAnimations.add(aid);
                                            aid.start();
                                        }
                                    }
                                });
                                continue;
                            }
                        }

                        Bitmap thumb = decodeThumb(file, cellSize);
                        if (thumb == null) continue;
                        mainHandler.post(() ->
                        {
                            if (gridGeneration.get() == myGen && !sheetDismissed.get() && target.isAttachedToWindow())
                            {
                                target.setImageBitmap(thumb);
                            }
                        });
                    }
                }, "zxp-sticker-thumbs").start();
            };
            renderGrid[0].run();

            dialog.setCanceledOnTouchOutside(true);
            LiquidGlassKit.showFloatingGlassSheetSafely(dialog, root);
        }
        catch (Throwable t)
        {
            Logger.e("StickerStudioSheet.show failed", t);
        }
    }

    private static TextView createOptionPill(Context ctx, String text, boolean active)
    {
        TextView p = new TextView(ctx);
        p.setText(text);
        p.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        p.setPadding(
            LiquidGlassKit.dpInt(ctx, 10), LiquidGlassKit.dpInt(ctx, 6),
            LiquidGlassKit.dpInt(ctx, 10), LiquidGlassKit.dpInt(ctx, 6));
        p.setClickable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = LiquidGlassKit.dpInt(ctx, 6);
        p.setLayoutParams(lp);
        updateOptionPill(ctx, p, active);
        MotionKit.attachLiquidPress(p, 0.90f, true);
        return p;
    }

    private static void updateOptionPill(Context ctx, TextView p, boolean active)
    {
        p.setBackground(LiquidGlassKit.createPillSurface(ctx, active));
        p.setTextColor(active ? LiquidGlassKit.accent(ctx) : LiquidGlassKit.textPrimary(ctx));
        p.setTypeface(Typeface.create("sans-serif-medium", active ? Typeface.BOLD : Typeface.NORMAL));
    }

    private static Drawable decodeAnimatedPreview(File file, int targetPx)
    {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null;
        try
        {
            int req = Math.max(64, targetPx);
            ImageDecoder.Source source = ImageDecoder.createSource(file);
            return ImageDecoder.decodeDrawable(source, (decoder, info, src) ->
                decoder.setTargetSize(req, req));
        }
        catch (Throwable ignored)
        {
            return null;
        }
    }

    public static void handlePickedMedia(Context context, Uri uri, boolean isVideo)
    {
        if (context == null || uri == null) return;
        boolean en = Utils.IsEnglish();
        int glassStyle = Config.getStickerGlassStyle();
        boolean animatedSheen = Config.getStickerGlassSheen();

        Toast.makeText(context,
            isVideo
                ? (en ? "Rendering Liquid Glass animated GIF sticker..." : "Đang tạo sticker video kính lỏng (GIF)...")
                : (en ? "Rendering Liquid Glass photo sticker..." : "Đang tạo sticker ảnh kính lỏng..."),
            Toast.LENGTH_SHORT).show();

        int shape = pendingShape;
        String caption = pendingCaption;

        new Thread(() ->
        {
            File created = isVideo
                ? StickerMakerHelper.createVideoSticker(context, uri, shape, glassStyle, animatedSheen, caption)
                : StickerMakerHelper.createPhotoSticker(context, uri, shape, glassStyle, caption);

            new Handler(Looper.getMainLooper()).post(() ->
            {
                if (created != null && created.isFile())
                {
                    Toast.makeText(context,
                        en ? "Sticker created! Tap to send." : "Đã tạo sticker xong!",
                        Toast.LENGTH_SHORT).show();
                    EditText chatInput = pendingChatInputRef.get();
                    if (chatInput != null && chatInput.isAttachedToWindow())
                    {
                        sendStickerInChat(context, chatInput, created);
                    }
                    else
                    {
                        Activity top = ZaloXposedSettingsMenuHook.getTopActivity();
                        if (top != null) show(top, null);
                    }
                }
                else
                {
                    Toast.makeText(context,
                        en ? "Failed to create sticker from selected media." : "Không thể tạo sticker từ tệp đã chọn.",
                        Toast.LENGTH_SHORT).show();
                }
            });
        }, "zxp-sticker-maker").start();
    }

    private static void sendStickerInChat(Context ctx, EditText chatInput, File stickerFile)
    {
        boolean anim = StickerMakerHelper.isAnimatedSticker(stickerFile);
        int dim = anim ? StickerMakerHelper.VIDEO_STICKER_SIZE : StickerMakerHelper.PHOTO_STICKER_SIZE;
        StickerMakerHelper.armForSend(stickerFile, dim, dim);

        // Place a clean trigger token and click Zalo's Send button if reachable
        try
        {
            if (chatInput.getText() == null || chatInput.getText().length() == 0)
            {
                chatInput.setText(" ");
            }
            View root = chatInput.getRootView();
            int sendId = ctx.getResources().getIdentifier("new_chat_input_btn_chat_send", "id", ctx.getPackageName());
            View sendBtn = (root != null && sendId != 0) ? root.findViewById(sendId) : null;
            if (sendBtn != null)
            {
                sendBtn.postDelayed(sendBtn::performClick, 90);
            }
            else
            {
                Toast.makeText(ctx,
                    Utils.IsEnglish() ? "Sticker armed — tap Send!" : "Sticker đã sẵn sàng — bấm Gửi!",
                    Toast.LENGTH_SHORT).show();
            }
        }
        catch (Throwable t)
        {
            Logger.e("sendStickerInChat failed", t);
        }
    }

    private static void launchPicker(Context ctx, String mimeType, int reqCode)
    {
        Activity act = unwrapActivity(ctx);
        if (act == null) act = ZaloXposedSettingsMenuHook.getTopActivity();
        if (act == null) return;
        try
        {
            Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
            intent.setType(mimeType);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            act.startActivityForResult(intent, reqCode);
        }
        catch (Throwable t)
        {
            Logger.e("launchPicker failed", t);
        }
    }

    private static Bitmap decodeThumb(File file, int targetPx)
    {
        try
        {
            int req = Math.max(64, targetPx);
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getAbsolutePath(), bounds);
            int maxDim = Math.max(bounds.outWidth, bounds.outHeight);
            if (maxDim <= 0) return null;
            int sample = 1;
            while (maxDim / (sample * 2) >= req) sample *= 2;
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = Math.max(1, sample);
            return BitmapFactory.decodeFile(file.getAbsolutePath(), o);
        }
        catch (Throwable ignored)
        {
            return null;
        }
    }

    private static Activity unwrapActivity(Context context)
    {
        Context ctx = context;
        while (ctx instanceof ContextWrapper)
        {
            if (ctx instanceof Activity a) return a;
            ctx = ((ContextWrapper) ctx).getBaseContext();
        }
        return null;
    }
}
