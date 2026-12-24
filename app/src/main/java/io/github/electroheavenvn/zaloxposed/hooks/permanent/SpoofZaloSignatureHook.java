package io.github.electroheavenvn.zaloxposed.hooks.permanent;

import android.annotation.SuppressLint;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;
import android.util.Base64;

import io.github.electroheavenvn.zaloxposed.Common;
import io.github.electroheavenvn.zaloxposed.hooks.BaseHook;
import io.github.electroheavenvn.zaloxposed.utilities.Logger;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.security.MessageDigest;
import java.util.Arrays;

/**
 * Spoofs Zalo's in-process PackageInfo signatures / SigningInfo to the official
 * CN=zingtalk 417-byte X.509 certificate so libnative_utils.so (InitializeConfig /
 * AESUtils) and Zalo SDK checks pass cleanly on re-signed NPatch builds without
 * binary-patching .so files or bundling origin.apk.
 */
public class SpoofZaloSignatureHook extends BaseHook
{
    private static final int FLAG_GET_SIGNATURES = 0x40;
    private static final int FLAG_GET_SIGNING_CERTIFICATES = 0x08000000;

    // Official com.zing.zalo (CN=zingtalk) X.509 DER certificate (417 bytes, SHA-256 d86efe15...fa25df)
    public static final String OFFICIAL_ZALO_CERT_BASE64 =
        "MIIBnTCCAQagAwIBAgIETxeJcTANBgkqhkiG9w0BAQUFADATMREwDwYDVQQDEwh6aW5ndGFsazAeFw0x" +
        "MjAxMTkwMzA5MzdaFw0zNzAxMTIwMzA5MzdaMBMxETAPBgNVBAMTCHppbmd0YWxrMIGfMA0GCSqGSIb3" +
        "DQEBAQUAA4GNADCBiQKBgQDY3IburM2Nf+ciORo6GuA0CCskrwymMkTS/xLMn9pNapwb3/XFh8ZIrD6Z" +
        "5UhSylLO4BIDy5n1lFk6seAjvNimvpseBWw95zYxxW+F9e2FduhQ9n3bygALUzhIHfI4oNJ8KTueKLaa" +
        "ziTJySYwYyI4MglMhSAQAbe+fyEHpFKDXwIDAQABMA0GCSqGSIb3DQEBBQUAA4GBAK69ivJ/wxeLYILR" +
        "23pfZqrR21XIIxRcXdIf5yHiKfkLdwJzhlRDK1xehmf0mV6dIGrbfSbD23DyyXFjjUS3YkFt9dUQoIUm" +
        "7ZH90cHo5nUdiDLsMhVMEWgOZH5gXA6GEnAscFJDJKYRQkxpxNPkOidWVR7sX05N6WYzEZTHRISh";

    private static volatile byte[] sCertBytes;
    private static volatile byte[] sCertSha256;
    private static volatile Signature sOfficialSignature;

    public static byte[] getOfficialCertBytes()
    {
        byte[] bytes = sCertBytes;
        if (bytes == null)
        {
            bytes = java.util.Base64.getDecoder().decode(OFFICIAL_ZALO_CERT_BASE64);
            sCertBytes = bytes;
        }
        return bytes;
    }

    public static byte[] getOfficialCertSha256()
    {
        byte[] digest = sCertSha256;
        if (digest == null)
        {
            try
            {
                digest = MessageDigest.getInstance("SHA-256").digest(getOfficialCertBytes());
                sCertSha256 = digest;
            }
            catch (Throwable ignored)
            {
                return new byte[0];
            }
        }
        return digest;
    }

    private static Signature getOfficialSignature()
    {
        Signature sig = sOfficialSignature;
        if (sig == null)
        {
            byte[] der;
            try
            {
                der = Base64.decode(OFFICIAL_ZALO_CERT_BASE64, Base64.DEFAULT);
            }
            catch (Throwable ignored)
            {
                der = getOfficialCertBytes();
            }
            sig = new Signature(der);
            sOfficialSignature = sig;
        }
        return sig;
    }

    @SuppressLint("PrivateApi")
    @Override
    public void hook() throws Throwable
    {
        Class<?> apmClass;
        try
        {
            apmClass = Class.forName("android.app.ApplicationPackageManager", false, classLoader);
        }
        catch (Throwable t)
        {
            Logger.e("ApplicationPackageManager not found: " + t.getMessage());
            return;
        }

        int hookedCount = 0;
        for (Method m : apmClass.getDeclaredMethods())
        {
            String name = m.getName();
            if ("getPackageInfo".equals(name) || "getPackageInfoAsUser".equals(name))
            {
                Class<?>[] params = m.getParameterTypes();
                if (params.length >= 2 && params[0] == String.class)
                {
                    hookGetPackageInfo(m);
                    hookedCount++;
                }
            }
            else if ("hasSigningCertificate".equals(name))
            {
                Class<?>[] params = m.getParameterTypes();
                if (params.length == 3 && params[0] == String.class && params[1] == byte[].class && params[2] == int.class)
                {
                    hookHasSigningCertificate(m);
                    hookedCount++;
                }
            }
        }
        Logger.i("SpoofZaloSignatureHook hooked " + hookedCount + " PackageManager methods");
    }

    private void hookGetPackageInfo(Method method)
    {
        try
        {
            module.hook(method).setPriority(100).intercept(chain ->
            {
                Object res = chain.proceed();
                if (!(res instanceof PackageInfo pi))
                    return res;
                Object arg0 = chain.getArg(0);
                String targetPkg = Common.getPackageName();
                if (!(arg0 instanceof String reqPkg))
                    return res;
                if (!reqPkg.equals(targetPkg) && !"com.zing.zalo".equals(reqPkg))
                    return res;

                long flags = extractFlags(chain.getArg(1));
                patchPackageInfo(pi, flags);
                return pi;
            });
        }
        catch (Throwable t)
        {
            Logger.e("Failed to hook " + method + ": " + t.getMessage());
        }
    }

    private void hookHasSigningCertificate(Method method)
    {
        try
        {
            module.hook(method).setPriority(100).intercept(chain ->
            {
                Object arg0 = chain.getArg(0);
                String targetPkg = Common.getPackageName();
                if (arg0 instanceof String reqPkg && (reqPkg.equals(targetPkg) || "com.zing.zalo".equals(reqPkg)))
                {
                    Object arg1 = chain.getArg(1);
                    Object arg2 = chain.getArg(2);
                    if (arg1 instanceof byte[] cert && arg2 instanceof Integer type)
                    {
                        if (type == PackageManager.CERT_INPUT_RAW_X509 && Arrays.equals(cert, getOfficialCertBytes()))
                            return true;
                        if (type == PackageManager.CERT_INPUT_SHA256 && Arrays.equals(cert, getOfficialCertSha256()))
                            return true;
                    }
                }
                return chain.proceed();
            });
        }
        catch (Throwable t)
        {
            Logger.e("Failed to hook " + method + ": " + t.getMessage());
        }
    }

    private static long extractFlags(Object flagArg)
    {
        if (flagArg instanceof Number n)
            return n.longValue();
        if (flagArg != null)
        {
            try
            {
                Method getValue = flagArg.getClass().getMethod("getValue");
                Object val = getValue.invoke(flagArg);
                if (val instanceof Number n)
                    return n.longValue();
            }
            catch (Throwable ignored) {}
        }
        return 0L;
    }

    @SuppressWarnings("deprecation")
    private static void patchPackageInfo(PackageInfo pi, long flags)
    {
        try
        {
            Signature sig = getOfficialSignature();
            boolean wantLegacy = (flags & FLAG_GET_SIGNATURES) != 0 || pi.signatures != null;
            if (wantLegacy)
            {
                pi.signatures = new Signature[] { sig };
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
            {
                boolean wantSigningInfo = (flags & FLAG_GET_SIGNING_CERTIFICATES) != 0 || pi.signingInfo != null;
                if (wantSigningInfo && pi.signingInfo != null)
                {
                    patchSigningInfo(pi.signingInfo, sig);
                }
            }
        }
        catch (Throwable t)
        {
            Logger.e("patchPackageInfo failed: " + t.getMessage());
        }
    }

    private static void patchSigningInfo(Object signingInfo, Signature sig)
    {
        try
        {
            Field detailsField = findFieldByName(signingInfo.getClass(), "mSigningDetails");
            if (detailsField == null)
                return;
            detailsField.setAccessible(true);
            Object details = detailsField.get(signingInfo);
            if (details == null)
                return;
            Signature[] spoofed = new Signature[] { sig };
            Field sigsField = findFieldByName(details.getClass(), "mSignatures");
            if (sigsField != null)
            {
                sigsField.setAccessible(true);
                sigsField.set(details, spoofed);
            }
            Field pastField = findFieldByName(details.getClass(), "mPastSigningCertificates");
            if (pastField != null)
            {
                pastField.setAccessible(true);
                if (pastField.get(details) != null)
                    pastField.set(details, spoofed);
            }
        }
        catch (Throwable ignored) {}
    }

    private static Field findFieldByName(Class<?> cls, String name)
    {
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass())
        {
            try
            {
                return c.getDeclaredField(name);
            }
            catch (NoSuchFieldException ignored) {}
        }
        return null;
    }
}
