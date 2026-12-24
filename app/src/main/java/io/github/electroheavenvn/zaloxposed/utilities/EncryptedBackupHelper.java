package io.github.electroheavenvn.zaloxposed.utilities;

import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Password-based AES-256-GCM authenticated encryption for zaloXpose configuration backups.
 * Uses PBKDF2-HMAC-SHA256 (120,000 iterations) + 128-bit salt + 96-bit IV + 128-bit GCM tag.
 */
public final class EncryptedBackupHelper
{
    private EncryptedBackupHelper() {}

    public static final String FORMAT_ID = "zaloXpose-enc-v1";
    public static final int MIN_PASSPHRASE_LENGTH = 6;
    public static final int MAX_PASSPHRASE_LENGTH = 256;
    public static final int MAX_PLAINTEXT_BYTES = 2 * 1024 * 1024;
    public static final int MAX_ENVELOPE_CHARS = 4 * 1024 * 1024;
    private static final String KDF_ALGORITHM = "PBKDF2WithHmacSHA256";
    private static final int DEFAULT_ITERATIONS = 120_000;
    private static final int MIN_ITERATIONS = 10_000;
    private static final int MAX_ITERATIONS = 300_000;
    private static final int SALT_BYTES = 16;
    private static final int MAX_SALT_BYTES = 64;
    private static final int IV_BYTES = 12;
    private static final int GCM_TAG_BITS = 128;
    private static final int KEY_BITS = 256;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    public static boolean isEncryptedEnvelope(String raw)
    {
        if (raw == null || raw.length() > MAX_ENVELOPE_CHARS) return false;
        String trimmed = raw.trim();
        if (!trimmed.startsWith("{") || !trimmed.contains(FORMAT_ID)) return false;
        try
        {
            JSONObject obj = new JSONObject(trimmed);
            return FORMAT_ID.equals(obj.optString("format", ""))
                && obj.has("salt") && obj.has("iv") && obj.has("ct");
        }
        catch (Throwable ignored)
        {
            return false;
        }
    }

    public static String encryptToEnvelope(String plaintextUtf8, char[] passphrase)
    {
        if (plaintextUtf8 == null || passphrase == null
            || passphrase.length < MIN_PASSPHRASE_LENGTH
            || passphrase.length > MAX_PASSPHRASE_LENGTH)
        {
            return null;
        }
        byte[] keyBytes = null;
        byte[] plainBytes = null;
        try
        {
            plainBytes = plaintextUtf8.getBytes(StandardCharsets.UTF_8);
            if (plainBytes.length > MAX_PLAINTEXT_BYTES)
            {
                return null;
            }
            byte[] salt = new byte[SALT_BYTES];
            byte[] iv = new byte[IV_BYTES];
            SECURE_RANDOM.nextBytes(salt);
            SECURE_RANDOM.nextBytes(iv);

            keyBytes = deriveKey(passphrase, salt, DEFAULT_ITERATIONS);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(keyBytes, "AES"), new GCMParameterSpec(GCM_TAG_BITS, iv));
            byte[] aad = FORMAT_ID.getBytes(StandardCharsets.UTF_8);
            cipher.updateAAD(aad);
            byte[] ct = cipher.doFinal(plainBytes);

            Base64.Encoder b64 = Base64.getEncoder();
            JSONObject env = new JSONObject();
            env.put("format", FORMAT_ID);
            env.put("kdf", KDF_ALGORITHM);
            env.put("iter", DEFAULT_ITERATIONS);
            env.put("salt", b64.encodeToString(salt));
            env.put("iv", b64.encodeToString(iv));
            env.put("ct", b64.encodeToString(ct));
            return env.toString(2);
        }
        catch (Throwable t)
        {
            Logger.e("EncryptedBackupHelper.encryptToEnvelope failed", t);
            return null;
        }
        finally
        {
            if (keyBytes != null) Arrays.fill(keyBytes, (byte) 0);
            if (plainBytes != null) Arrays.fill(plainBytes, (byte) 0);
        }
    }

    public static String decryptEnvelope(String envelopeJson, char[] passphrase)
    {
        if (envelopeJson == null || envelopeJson.length() > MAX_ENVELOPE_CHARS
            || passphrase == null
            || passphrase.length < MIN_PASSPHRASE_LENGTH
            || passphrase.length > MAX_PASSPHRASE_LENGTH)
        {
            return null;
        }
        byte[] keyBytes = null;
        byte[] plain = null;
        try
        {
            JSONObject env = new JSONObject(envelopeJson);
            if (!FORMAT_ID.equals(env.optString("format", ""))) return null;
            String kdf = env.optString("kdf", KDF_ALGORITHM);
            if (!KDF_ALGORITHM.equals(kdf)) return null;

            int iter = env.optInt("iter", -1);
            if (iter < MIN_ITERATIONS || iter > MAX_ITERATIONS) return null;

            String saltStr = env.getString("salt");
            String ivStr = env.getString("iv");
            String ctStr = env.getString("ct");
            if (saltStr.length() > 128 || ivStr.length() > 32 || ctStr.length() > MAX_ENVELOPE_CHARS)
                return null;

            Base64.Decoder b64 = Base64.getDecoder();
            byte[] salt = b64.decode(saltStr);
            byte[] iv = b64.decode(ivStr);
            byte[] ct = b64.decode(ctStr);
            if (salt.length < SALT_BYTES || salt.length > MAX_SALT_BYTES
                || iv.length != IV_BYTES
                || ct.length < 16 || ct.length > MAX_PLAINTEXT_BYTES + 32)
            {
                return null;
            }

            keyBytes = deriveKey(passphrase, salt, iter);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(keyBytes, "AES"), new GCMParameterSpec(GCM_TAG_BITS, iv));
            cipher.updateAAD(FORMAT_ID.getBytes(StandardCharsets.UTF_8));
            plain = cipher.doFinal(ct);
            return new String(plain, StandardCharsets.UTF_8);
        }
        catch (Throwable ignored)
        {
            return null;
        }
        finally
        {
            if (keyBytes != null) Arrays.fill(keyBytes, (byte) 0);
            if (plain != null) Arrays.fill(plain, (byte) 0);
        }
    }

    private static byte[] deriveKey(char[] passphrase, byte[] salt, int iterations) throws Exception
    {
        PBEKeySpec spec = new PBEKeySpec(passphrase, salt, iterations, KEY_BITS);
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
}
