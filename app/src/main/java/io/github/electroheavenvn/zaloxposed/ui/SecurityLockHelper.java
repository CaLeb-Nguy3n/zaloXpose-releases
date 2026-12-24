package io.github.electroheavenvn.zaloxposed.ui;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.hardware.fingerprint.FingerprintManager;
import android.os.Build;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import io.github.electroheavenvn.zaloxposed.utilities.Config;
import io.github.electroheavenvn.zaloxposed.utilities.LiquidGlassKit;
import io.github.electroheavenvn.zaloxposed.utilities.Logger;
import io.github.electroheavenvn.zaloxposed.utilities.MotionKit;
import io.github.electroheavenvn.zaloxposed.utilities.Utils;

import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicInteger;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * App-level PIN (PBKDF2-HMAC-SHA256) and platform BiometricPrompt access lock.
 */
@SuppressLint("SetTextI18n")
public final class SecurityLockHelper
{
    private SecurityLockHelper() {}

    private static final String HASH_PREFIX = "v1";
    private static final int PBKDF2_ITERATIONS = 100_000;
    private static final int MAX_PBKDF2_ITERATIONS = 300_000;
    private static final int SALT_BYTES = 16;
    private static final int HASH_BITS = 256;
    private static final int MIN_PIN_LEN = 4;
    private static final int MAX_PIN_LEN = 32;
    private static final int MAX_FAILED_ATTEMPTS = 5;
    private static final long BASE_LOCKOUT_DURATION_MS = 30_000L;
    private static final long MAX_LOCKOUT_DURATION_MS = 15L * 60L * 1000L;
    private static final int MAX_LOCKOUT_LEVEL = 5;

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final Object LOCKOUT_LOCK = new Object();
    private static final AtomicInteger pinDialogDepth = new AtomicInteger(0);
    private static volatile WeakReference<Window> activePinWindow = new WeakReference<>(null);
    private static int failedAttempts = 0;
    private static int lockoutLevel = 0;
    private static long lockoutUntilMs = 0L;

    private static long nowMonotonicMs()
    {
        try
        {
            long elapsed = SystemClock.elapsedRealtime();
            if (elapsed > 0L) return elapsed;
        }
        catch (Throwable ignored) {}
        return System.nanoTime() / 1_000_000L;
    }

    public static long getRemainingLockoutSeconds()
    {
        synchronized (LOCKOUT_LOCK)
        {
            long now = nowMonotonicMs();
            if (now >= lockoutUntilMs) return 0L;
            return Math.max(1L, (lockoutUntilMs - now + 999L) / 1000L);
        }
    }

    public static int getFailedAttempts()
    {
        synchronized (LOCKOUT_LOCK)
        {
            return failedAttempts;
        }
    }

    public static int getLockoutLevel()
    {
        synchronized (LOCKOUT_LOCK)
        {
            return lockoutLevel;
        }
    }

    public static long computeLockoutDurationMs(int level)
    {
        int clamped = Math.max(0, Math.min(level, MAX_LOCKOUT_LEVEL));
        long dur = BASE_LOCKOUT_DURATION_MS << clamped;
        return Math.min(dur, MAX_LOCKOUT_DURATION_MS);
    }

    public static void resetLockoutForTest()
    {
        synchronized (LOCKOUT_LOCK)
        {
            failedAttempts = 0;
            lockoutLevel = 0;
            lockoutUntilMs = 0L;
        }
    }

    public static boolean isLockActive(Context context)
    {
        if (!Config.getAppLockEnabled()) return false;
        if (isPinConfigured()) return true;
        return Config.getAppLockBiometric() && canUseBiometric(context, false);
    }

    private static Activity unwrapActivity(Context ctx)
    {
        Context c = ctx;
        while (c instanceof ContextWrapper)
        {
            if (c instanceof Activity a) return a;
            c = ((ContextWrapper) c).getBaseContext();
        }
        return null;
    }

    public static boolean isPinDialogActive()
    {
        return pinDialogDepth.get() > 0;
    }

    public static boolean isProtectedWindow(Object window)
    {
        if (window == null) return false;
        Window active = activePinWindow.get();
        return active != null && active == window;
    }

    public static boolean isPinConfigured()
    {
        return parseStoredHash(Config.getAppLockPinHash()) != null;
    }

    public static boolean setPin(String pin)
    {
        if (pin == null) return false;
        String trimmed = pin.trim();
        if (trimmed.length() < MIN_PIN_LEN || trimmed.length() > MAX_PIN_LEN)
            return false;

        char[] pinChars = trimmed.toCharArray();
        byte[] hash = null;
        try
        {
            byte[] salt = new byte[SALT_BYTES];
            SECURE_RANDOM.nextBytes(salt);
            hash = derivePbkdf2(pinChars, salt, PBKDF2_ITERATIONS);
            String encoded = HASH_PREFIX + "$" + PBKDF2_ITERATIONS + "$"
                + Base64.getEncoder().encodeToString(salt) + "$"
                + Base64.getEncoder().encodeToString(hash);
            Config.setAppLockPinHash(encoded);
            synchronized (LOCKOUT_LOCK)
            {
                failedAttempts = 0;
                lockoutLevel = 0;
                lockoutUntilMs = 0L;
            }
            return true;
        }
        catch (Exception e)
        {
            Logger.e("SecurityLockHelper.setPin failed", e);
            return false;
        }
        finally
        {
            Arrays.fill(pinChars, '\0');
            if (hash != null) Arrays.fill(hash, (byte) 0);
        }
    }

    public static boolean verifyPin(String pin)
    {
        synchronized (LOCKOUT_LOCK)
        {
            if (nowMonotonicMs() < lockoutUntilMs)
                return false;
        }
        if (pin == null) return false;
        String trimmed = pin.trim();
        if (trimmed.isEmpty() || trimmed.length() > MAX_PIN_LEN) return false;

        ParsedHash parsed = parseStoredHash(Config.getAppLockPinHash());
        if (parsed == null) return false;

        char[] pinChars = trimmed.toCharArray();
        byte[] candidate = null;
        try
        {
            candidate = derivePbkdf2(pinChars, parsed.salt, parsed.iterations);
            boolean matched = MessageDigest.isEqual(candidate, parsed.hash);
            synchronized (LOCKOUT_LOCK)
            {
                if (matched)
                {
                    failedAttempts = 0;
                    lockoutLevel = 0;
                    lockoutUntilMs = 0L;
                }
                else
                {
                    failedAttempts++;
                    if (failedAttempts >= MAX_FAILED_ATTEMPTS)
                    {
                        long duration = computeLockoutDurationMs(lockoutLevel);
                        lockoutUntilMs = nowMonotonicMs() + duration;
                        if (lockoutLevel < MAX_LOCKOUT_LEVEL) lockoutLevel++;
                        failedAttempts = 0;
                    }
                }
            }
            return matched;
        }
        catch (Exception e)
        {
            Logger.e("SecurityLockHelper.verifyPin failed", e);
            return false;
        }
        finally
        {
            Arrays.fill(pinChars, '\0');
            if (candidate != null) Arrays.fill(candidate, (byte) 0);
            Arrays.fill(parsed.hash, (byte) 0);
        }
    }

    public static void clearPin()
    {
        Config.setAppLockPinHash("");
        Config.setAppLockEnabled(false);
        synchronized (LOCKOUT_LOCK)
        {
            failedAttempts = 0;
            lockoutLevel = 0;
            lockoutUntilMs = 0L;
        }
    }

    public static void showPinSetupDialog(Context context, Runnable onUpdated)
    {
        if (context == null) return;
        Activity host = unwrapActivity(context);
        if (host == null || host.isFinishing() || host.isDestroyed()) return;
        if (isPinConfigured())
        {
            // Require authenticating the current PIN/biometric before changing or removing it.
            showPinDialog(host, () -> openPinSetupSheet(host, onUpdated));
            return;
        }
        openPinSetupSheet(host, onUpdated);
    }

    private static void openPinSetupSheet(Activity context, Runnable onUpdated)
    {
        if (context == null || context.isFinishing() || context.isDestroyed()) return;
        if (isPinDialogActive()) return;
        boolean depthIncremented = false;
        Window win = null;
        try
        {
            boolean en = Utils.IsEnglish();
            boolean hasExisting = isPinConfigured();
            DisplayMetrics dm = context.getResources().getDisplayMetrics();
            int sheetWidth = dm.widthPixels - LiquidGlassKit.dpInt(context, 20);

            Dialog dialog = new Dialog(context);
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

            win = dialog.getWindow();
            final Window fWin = win;
            if (win != null)
            {
                activePinWindow = new WeakReference<>(win);
                win.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            }
            pinDialogDepth.incrementAndGet();
            depthIncremented = true;

            dialog.setOnDismissListener(d ->
            {
                int depth = pinDialogDepth.decrementAndGet();
                if (depth < 0) pinDialogDepth.set(0);
                Window current = activePinWindow.get();
                if (current == fWin) activePinWindow.clear();
            });

            LinearLayout root = new LinearLayout(context);
            root.setOrientation(LinearLayout.VERTICAL);
            int padH = LiquidGlassKit.dpInt(context, 18);
            root.setPadding(padH, LiquidGlassKit.dpInt(context, 12), padH, LiquidGlassKit.dpInt(context, 18));
            root.setMinimumWidth(sheetWidth);
            root.setBackground(LiquidGlassKit.createSheetSurface(context, 28f));

            View handle = new View(context);
            LinearLayout.LayoutParams handleLp = new LinearLayout.LayoutParams(
                LiquidGlassKit.dpInt(context, 38), LiquidGlassKit.dpInt(context, 4));
            handleLp.gravity = Gravity.CENTER_HORIZONTAL;
            handleLp.bottomMargin = LiquidGlassKit.dpInt(context, 12);
            handle.setLayoutParams(handleLp);
            GradientDrawable handleBg = new GradientDrawable();
            handleBg.setCornerRadius(LiquidGlassKit.dp(context, 10));
            handleBg.setColor(LiquidGlassKit.handleColor(context));
            handle.setBackground(handleBg);
            root.addView(handle);

            TextView title = new TextView(context);
            title.setText(hasExisting
                ? (en ? "Change zaloXpose PIN" : "Đổi mã PIN zaloXpose")
                : (en ? "Set zaloXpose PIN" : "Thiết lập mã PIN zaloXpose"));
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f);
            title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            title.setTextColor(LiquidGlassKit.textPrimary(context));
            root.addView(title);

            TextView subtitle = new TextView(context);
            subtitle.setText(en
                ? "Protects Control Center & Privacy Shield (PBKDF2-SHA256)"
                : "Bảo vệ Trung tâm điều khiển & Privacy Shield (mã hoá PBKDF2)");
            subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            subtitle.setTextColor(LiquidGlassKit.textSecondary(context));
            subtitle.setPadding(0, LiquidGlassKit.dpInt(context, 3), 0, LiquidGlassKit.dpInt(context, 12));
            root.addView(subtitle);

            EditText pin1 = new EditText(context);
            pin1.setHint(en ? "New PIN (4–32 digits)" : "Mã PIN mới (4–32 số)");
            pin1.setHintTextColor(LiquidGlassKit.textTertiary(context));
            pin1.setTextColor(LiquidGlassKit.textPrimary(context));
            pin1.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
            pin1.setSingleLine(true);
            pin1.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
            pin1.setPadding(
                LiquidGlassKit.dpInt(context, 14), LiquidGlassKit.dpInt(context, 11),
                LiquidGlassKit.dpInt(context, 14), LiquidGlassKit.dpInt(context, 11));
            pin1.setBackground(LiquidGlassKit.createInputSurface(context, 14f));
            root.addView(pin1);

            EditText pin2 = new EditText(context);
            pin2.setHint(en ? "Confirm PIN" : "Nhập lại mã PIN");
            pin2.setHintTextColor(LiquidGlassKit.textTertiary(context));
            pin2.setTextColor(LiquidGlassKit.textPrimary(context));
            pin2.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
            pin2.setSingleLine(true);
            pin2.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
            pin2.setPadding(
                LiquidGlassKit.dpInt(context, 14), LiquidGlassKit.dpInt(context, 11),
                LiquidGlassKit.dpInt(context, 14), LiquidGlassKit.dpInt(context, 11));
            pin2.setBackground(LiquidGlassKit.createInputSurface(context, 14f));
            LinearLayout.LayoutParams p2Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            p2Lp.topMargin = LiquidGlassKit.dpInt(context, 10);
            pin2.setLayoutParams(p2Lp);
            root.addView(pin2);

            TextView errorTv = new TextView(context);
            errorTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            errorTv.setTextColor(LiquidGlassKit.destructive(context));
            errorTv.setPadding(0, LiquidGlassKit.dpInt(context, 8), 0, 0);
            errorTv.setVisibility(View.GONE);
            root.addView(errorTv);

            Runnable dismissSheet = () ->
                MotionKit.animateSheetDismiss(dialog, root, LiquidGlassKit.DEFAULT_SHEET_BLUR_RADIUS);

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
            LinearLayout.LayoutParams lpCancel = new LinearLayout.LayoutParams(0, LiquidGlassKit.dpInt(context, 44), 1f);
            lpCancel.rightMargin = LiquidGlassKit.dpInt(context, 6);
            cancelBtn.setLayoutParams(lpCancel);
            MotionKit.attachLiquidPress(cancelBtn, 0.94f, true);
            cancelBtn.setOnClickListener(v -> dismissSheet.run());
            footer.addView(cancelBtn);

            TextView saveBtn = new TextView(context);
            saveBtn.setText(en ? "Save PIN" : "Lưu mã PIN");
            saveBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            saveBtn.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            saveBtn.setTextColor(Color.WHITE);
            saveBtn.setGravity(Gravity.CENTER);
            saveBtn.setClickable(true);
            saveBtn.setBackground(LiquidGlassKit.createAccentPill(context, 14f));
            LinearLayout.LayoutParams lpSave = new LinearLayout.LayoutParams(0, LiquidGlassKit.dpInt(context, 44), 1.3f);
            lpSave.leftMargin = LiquidGlassKit.dpInt(context, 6);
            saveBtn.setLayoutParams(lpSave);
            MotionKit.attachLiquidPress(saveBtn, 0.94f, true);
            saveBtn.setOnClickListener(v ->
            {
                String a = pin1.getText() != null ? pin1.getText().toString().trim() : "";
                String b = pin2.getText() != null ? pin2.getText().toString().trim() : "";
                if (a.length() < MIN_PIN_LEN || a.length() > MAX_PIN_LEN)
                {
                    errorTv.setText(en ? "PIN must be 4–32 digits." : "Mã PIN cần từ 4 đến 32 ký tự.");
                    errorTv.setVisibility(View.VISIBLE);
                    return;
                }
                if (!MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8)))
                {
                    errorTv.setText(en ? "PIN confirmation does not match." : "Mã PIN xác nhận không khớp.");
                    errorTv.setVisibility(View.VISIBLE);
                    return;
                }
                pin1.setText("");
                pin2.setText("");
                saveBtn.setEnabled(false);
                errorTv.setVisibility(View.GONE);
                new Thread(() ->
                {
                    boolean saved = setPin(a);
                    new Handler(Looper.getMainLooper()).post(() ->
                    {
                        saveBtn.setEnabled(true);
                        if (saved)
                        {
                            Config.setAppLockEnabled(true);
                            if (dialog.isShowing()) dismissSheet.run();
                            android.widget.Toast.makeText(context.getApplicationContext(),
                                en ? "PIN saved & App Lock enabled" : "Đã lưu mã PIN và bật khoá bảo mật",
                                android.widget.Toast.LENGTH_SHORT).show();
                            if (onUpdated != null) onUpdated.run();
                        }
                        else if (dialog.isShowing())
                        {
                            errorTv.setText(en ? "Failed to save PIN." : "Không thể lưu mã PIN.");
                            errorTv.setVisibility(View.VISIBLE);
                        }
                    });
                }, "zxp-pin-save").start();
            });
            footer.addView(saveBtn);
            root.addView(footer);

            if (hasExisting)
            {
                TextView clearBtn = new TextView(context);
                clearBtn.setText(en ? "Remove PIN & disable lock" : "Xoá mã PIN & tắt khoá");
                clearBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
                clearBtn.setTextColor(LiquidGlassKit.destructive(context));
                clearBtn.setGravity(Gravity.CENTER);
                clearBtn.setClickable(true);
                clearBtn.setPadding(0, LiquidGlassKit.dpInt(context, 12), 0, LiquidGlassKit.dpInt(context, 2));
                MotionKit.attachLiquidPress(clearBtn, 0.95f, true);
                clearBtn.setOnClickListener(v ->
                {
                    clearPin();
                    dismissSheet.run();
                    android.widget.Toast.makeText(context,
                        en ? "PIN removed" : "Đã xoá mã PIN",
                        android.widget.Toast.LENGTH_SHORT).show();
                    if (onUpdated != null) onUpdated.run();
                });
                root.addView(clearBtn);
            }

            dialog.setCanceledOnTouchOutside(true);
            dialog.setContentView(root);
            dialog.show();
            depthIncremented = false;
            LiquidGlassKit.configureFloatingGlassSheet(dialog, root);
        }
        catch (Throwable t)
        {
            if (depthIncremented)
            {
                int depth = pinDialogDepth.decrementAndGet();
                if (depth < 0) pinDialogDepth.set(0);
                if (activePinWindow.get() == win) activePinWindow.clear();
            }
            Logger.e("showPinSetupDialog failed", t);
        }
    }

    public static void requireUnlock(Activity activity, Runnable onUnlocked)
    {
        if (onUnlocked == null) return;
        if (!Config.getAppLockEnabled())
        {
            onUnlocked.run();
            return;
        }

        boolean hasPin = isPinConfigured();
        boolean canBio = Config.getAppLockBiometric() && canUseBiometric(activity, hasPin);
        if (!hasPin && !canBio)
        {
            onUnlocked.run();
            return;
        }
        if (activity == null || activity.isFinishing() || activity.isDestroyed())
            return;

        if (canBio)
        {
            showBiometricPrompt(activity, hasPin, onUnlocked);
        }
        else
        {
            showPinDialog(activity, onUnlocked);
        }
    }

    @SuppressWarnings("deprecation")
    private static boolean canUseBiometric(Context context, boolean hasPin)
    {
        if (context == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.P)
            return false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
        {
            try
            {
                BiometricManager bm = context.getSystemService(BiometricManager.class);
                if (bm == null) return false;
                int authenticators = (!hasPin && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
                    ? (BiometricManager.Authenticators.BIOMETRIC_STRONG
                        | BiometricManager.Authenticators.BIOMETRIC_WEAK
                        | BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                    : (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                        ? (BiometricManager.Authenticators.BIOMETRIC_STRONG | BiometricManager.Authenticators.BIOMETRIC_WEAK)
                        : 0);
                int status = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                    ? bm.canAuthenticate(authenticators)
                    : bm.canAuthenticate();
                return status == BiometricManager.BIOMETRIC_SUCCESS;
            }
            catch (Throwable ignored)
            {
                return false;
            }
        }
        // API 28 (Android 9): verify fingerprint hardware & enrollment to avoid permanent lockout
        try
        {
            if (!context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_FINGERPRINT))
                return false;
            FingerprintManager fm = context.getSystemService(FingerprintManager.class);
            return fm != null && fm.isHardwareDetected() && fm.hasEnrolledFingerprints();
        }
        catch (Throwable ignored)
        {
            return false;
        }
    }

    private static void showBiometricPrompt(Activity activity, boolean hasPin, Runnable onUnlocked)
    {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P)
        {
            if (hasPin) showPinDialog(activity, onUnlocked);
            return;
        }
        try
        {
            boolean en = Utils.IsEnglish();
            BiometricPrompt.Builder builder = new BiometricPrompt.Builder(activity)
                .setTitle(en ? "Unlock zaloXpose" : "Mở khoá zaloXpose")
                .setSubtitle(en ? "Verify your identity to continue" : "Xác thực danh tính để tiếp tục");

            if (!hasPin && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
            {
                builder.setAllowedAuthenticators(
                    BiometricManager.Authenticators.BIOMETRIC_STRONG
                        | BiometricManager.Authenticators.BIOMETRIC_WEAK
                        | BiometricManager.Authenticators.DEVICE_CREDENTIAL);
            }
            else
            {
                String negativeText = hasPin
                    ? (en ? "Use PIN" : "Dùng mã PIN")
                    : (en ? "Cancel" : "Huỷ");
                builder.setNegativeButton(negativeText, activity.getMainExecutor(), (dialog, which) ->
                {
                    if (hasPin)
                    {
                        new Handler(Looper.getMainLooper()).post(() -> showPinDialog(activity, onUnlocked));
                    }
                });
            }

            BiometricPrompt prompt = builder.build();
            CancellationSignal signal = new CancellationSignal();
            prompt.authenticate(signal, activity.getMainExecutor(), new BiometricPrompt.AuthenticationCallback()
            {
                @Override
                public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result)
                {
                    synchronized (LOCKOUT_LOCK)
                    {
                        failedAttempts = 0;
                        lockoutLevel = 0;
                        lockoutUntilMs = 0L;
                    }
                    new Handler(Looper.getMainLooper()).post(() ->
                    {
                        if (!activity.isFinishing() && !activity.isDestroyed())
                            onUnlocked.run();
                    });
                }

                @Override
                public void onAuthenticationError(int errorCode, CharSequence errString)
                {
                    if (hasPin && errorCode != BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED
                        && errorCode != BiometricPrompt.BIOMETRIC_ERROR_CANCELED)
                    {
                        new Handler(Looper.getMainLooper()).post(() -> showPinDialog(activity, onUnlocked));
                    }
                }
            });
        }
        catch (Throwable t)
        {
            Logger.e("BiometricPrompt failed", t);
            if (hasPin)
                showPinDialog(activity, onUnlocked);
        }
    }

    public static void showPinDialog(Activity activity, Runnable onUnlocked)
    {
        if (activity == null || activity.isFinishing() || activity.isDestroyed() || onUnlocked == null)
            return;
        if (isPinDialogActive())
            return;

        boolean depthIncremented = false;
        Window win = null;
        try
        {
            boolean en = Utils.IsEnglish();
            DisplayMetrics dm = activity.getResources().getDisplayMetrics();
            int sheetWidth = dm.widthPixels - LiquidGlassKit.dpInt(activity, 20);

            Dialog dialog = new Dialog(activity);
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

            win = dialog.getWindow();
            final Window fWin = win;
            if (win != null)
            {
                activePinWindow = new WeakReference<>(win);
                win.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            }
            pinDialogDepth.incrementAndGet();
            depthIncremented = true;

            dialog.setOnDismissListener(d ->
            {
                int depth = pinDialogDepth.decrementAndGet();
                if (depth < 0) pinDialogDepth.set(0);
                Window current = activePinWindow.get();
                if (current == fWin)
                    activePinWindow.clear();
            });

            LinearLayout root = new LinearLayout(activity);
            root.setOrientation(LinearLayout.VERTICAL);
            int padH = LiquidGlassKit.dpInt(activity, 18);
            root.setPadding(padH, LiquidGlassKit.dpInt(activity, 12), padH, LiquidGlassKit.dpInt(activity, 18));
            root.setMinimumWidth(sheetWidth);
            root.setBackground(LiquidGlassKit.createSheetSurface(activity, 28f));

            View handle = new View(activity);
            LinearLayout.LayoutParams handleLp = new LinearLayout.LayoutParams(
                LiquidGlassKit.dpInt(activity, 38), LiquidGlassKit.dpInt(activity, 4));
            handleLp.gravity = Gravity.CENTER_HORIZONTAL;
            handleLp.bottomMargin = LiquidGlassKit.dpInt(activity, 12);
            handle.setLayoutParams(handleLp);
            GradientDrawable handleBg = new GradientDrawable();
            handleBg.setCornerRadius(LiquidGlassKit.dp(activity, 10));
            handleBg.setColor(LiquidGlassKit.handleColor(activity));
            handle.setBackground(handleBg);
            root.addView(handle);

            TextView title = new TextView(activity);
            title.setText(en ? "Enter PIN" : "Nhập mã PIN");
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f);
            title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            title.setTextColor(LiquidGlassKit.textPrimary(activity));
            root.addView(title);

            TextView subtitle = new TextView(activity);
            subtitle.setText(en ? "zaloXpose protection is enabled" : "Bảo mật zaloXpose đang bật");
            subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            subtitle.setTextColor(LiquidGlassKit.textSecondary(activity));
            subtitle.setPadding(0, LiquidGlassKit.dpInt(activity, 3), 0, LiquidGlassKit.dpInt(activity, 12));
            root.addView(subtitle);

            EditText pinInput = new EditText(activity);
            pinInput.setHint(en ? "PIN (4–32 characters)" : "Mã PIN (4–32 ký tự)");
            pinInput.setHintTextColor(LiquidGlassKit.textTertiary(activity));
            pinInput.setTextColor(LiquidGlassKit.textPrimary(activity));
            pinInput.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
            pinInput.setSingleLine(true);
            pinInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
            pinInput.setPadding(
                LiquidGlassKit.dpInt(activity, 14),
                LiquidGlassKit.dpInt(activity, 12),
                LiquidGlassKit.dpInt(activity, 14),
                LiquidGlassKit.dpInt(activity, 12));
            pinInput.setBackground(LiquidGlassKit.createInputSurface(activity, 14f));
            root.addView(pinInput);

            TextView errorTv = new TextView(activity);
            errorTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            errorTv.setTextColor(LiquidGlassKit.destructive(activity));
            errorTv.setPadding(0, LiquidGlassKit.dpInt(activity, 8), 0, 0);
            errorTv.setVisibility(View.GONE);
            root.addView(errorTv);

            LinearLayout footer = new LinearLayout(activity);
            footer.setOrientation(LinearLayout.HORIZONTAL);
            footer.setPadding(0, LiquidGlassKit.dpInt(activity, 14), 0, 0);

            Runnable dismissSheet = () ->
                MotionKit.animateSheetDismiss(dialog, root, LiquidGlassKit.DEFAULT_SHEET_BLUR_RADIUS);

            TextView cancelBtn = new TextView(activity);
            cancelBtn.setText(en ? "Cancel" : "Huỷ");
            cancelBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            cancelBtn.setTextColor(LiquidGlassKit.textSecondary(activity));
            cancelBtn.setGravity(Gravity.CENTER);
            cancelBtn.setClickable(true);
            cancelBtn.setBackground(LiquidGlassKit.createCardSurface(activity, 14f, false));
            LinearLayout.LayoutParams lpCancel = new LinearLayout.LayoutParams(0, LiquidGlassKit.dpInt(activity, 44), 1f);
            lpCancel.rightMargin = LiquidGlassKit.dpInt(activity, 6);
            cancelBtn.setLayoutParams(lpCancel);
            MotionKit.attachLiquidPress(cancelBtn, 0.94f, true);
            cancelBtn.setOnClickListener(v -> dismissSheet.run());
            footer.addView(cancelBtn);

            TextView unlockBtn = new TextView(activity);
            unlockBtn.setText(en ? "Unlock" : "Mở khoá");
            unlockBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            unlockBtn.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            unlockBtn.setTextColor(Color.WHITE);
            unlockBtn.setGravity(Gravity.CENTER);
            unlockBtn.setClickable(true);
            unlockBtn.setBackground(LiquidGlassKit.createAccentPill(activity, 14f));
            LinearLayout.LayoutParams lpUnlock = new LinearLayout.LayoutParams(0, LiquidGlassKit.dpInt(activity, 44), 1.3f);
            lpUnlock.leftMargin = LiquidGlassKit.dpInt(activity, 6);
            unlockBtn.setLayoutParams(lpUnlock);
            MotionKit.attachLiquidPress(unlockBtn, 0.94f, true);
            unlockBtn.setOnClickListener(v ->
            {
                long remainSec = getRemainingLockoutSeconds();
                if (remainSec > 0L)
                {
                    errorTv.setText(en
                        ? "Too many attempts. Try again in " + remainSec + "s."
                        : "Sai quá nhiều lần. Thử lại sau " + remainSec + " giây.");
                    errorTv.setVisibility(View.VISIBLE);
                    return;
                }

                String entered = pinInput.getText() != null ? pinInput.getText().toString() : "";
                unlockBtn.setEnabled(false);
                new Thread(() ->
                {
                    boolean ok = verifyPin(entered);
                    long lockedSec = getRemainingLockoutSeconds();
                    int attempts = getFailedAttempts();
                    new Handler(Looper.getMainLooper()).post(() ->
                    {
                        unlockBtn.setEnabled(true);
                        if (ok)
                        {
                            if (dialog.isShowing()) dismissSheet.run();
                            if (!activity.isFinishing() && !activity.isDestroyed())
                                onUnlocked.run();
                            return;
                        }
                        if (!dialog.isShowing()) return;
                        pinInput.setText("");
                        if (lockedSec > 0L)
                        {
                            errorTv.setText(en
                                ? "Too many wrong PIN attempts. Locked for " + lockedSec + "s."
                                : "Nhập sai quá 5 lần. Tạm khoá " + lockedSec + " giây.");
                        }
                        else
                        {
                            errorTv.setText(en
                                ? "Incorrect PIN (" + attempts + "/" + MAX_FAILED_ATTEMPTS + ")"
                                : "Mã PIN không đúng (" + attempts + "/" + MAX_FAILED_ATTEMPTS + ")");
                        }
                        errorTv.setVisibility(View.VISIBLE);
                    });
                }, "zxp-pin-verify").start();
            });
            footer.addView(unlockBtn);
            root.addView(footer);

            dialog.setOnDismissListener(d ->
            {
                pinInput.setText("");
                int depth = pinDialogDepth.decrementAndGet();
                if (depth < 0) pinDialogDepth.set(0);
                Window current = activePinWindow.get();
                if (current == fWin)
                    activePinWindow.clear();
            });
            dialog.setCanceledOnTouchOutside(true);
            dialog.setContentView(root);
            dialog.show();
            depthIncremented = false;
            LiquidGlassKit.configureFloatingGlassSheet(dialog, root);
        }
        catch (Throwable t)
        {
            if (depthIncremented)
            {
                int depth = pinDialogDepth.decrementAndGet();
                if (depth < 0) pinDialogDepth.set(0);
                if (activePinWindow.get() == win) activePinWindow.clear();
            }
            Logger.e("showPinDialog failed", t);
        }
    }

    private static byte[] derivePbkdf2(char[] password, byte[] salt, int iterations) throws Exception
    {
        PBEKeySpec spec = new PBEKeySpec(password, salt, iterations, HASH_BITS);
        try
        {
            SecretKeyFactory skf = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
            return skf.generateSecret(spec).getEncoded();
        }
        finally
        {
            spec.clearPassword();
        }
    }

    private static ParsedHash parseStoredHash(String stored)
    {
        if (stored == null || stored.isEmpty()) return null;
        String[] parts = stored.split("\\$");
        if (parts.length != 4 || !HASH_PREFIX.equals(parts[0]))
            return null;
        try
        {
            int iterations = Integer.parseInt(parts[1]);
            if (iterations < 10_000 || iterations > MAX_PBKDF2_ITERATIONS) return null;
            byte[] salt = Base64.getDecoder().decode(parts[2].getBytes(StandardCharsets.UTF_8));
            byte[] hash = Base64.getDecoder().decode(parts[3].getBytes(StandardCharsets.UTF_8));
            if (salt.length < 8 || hash.length < 16) return null;
            return new ParsedHash(iterations, salt, hash);
        }
        catch (Exception ignored)
        {
            return null;
        }
    }

    private record ParsedHash(int iterations, byte[] salt, byte[] hash) {}
}
