package com.subham.ai;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/** Password-encrypted backup, portable to another phone. Pure Java so it can be tested off-device. */
final class BackupCrypto {
    private static final String MAGIC = "SUBHAM1:";

    private static SecretKeySpec derive(String password, byte[] salt) throws Exception {
        PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, 120_000, 256);
        return new SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded(), "AES");
    }

    static String seal(String text, String password) throws Exception {
        byte[] salt = new byte[16], iv = new byte[12];
        SecureRandom r = new SecureRandom();
        r.nextBytes(salt);
        r.nextBytes(iv);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, derive(password, salt), new GCMParameterSpec(128, iv));
        byte[] data = c.doFinal(text.getBytes(StandardCharsets.UTF_8));
        byte[] all = new byte[28 + data.length];
        System.arraycopy(salt, 0, all, 0, 16);
        System.arraycopy(iv, 0, all, 16, 12);
        System.arraycopy(data, 0, all, 28, data.length);
        return MAGIC + Base64.getEncoder().encodeToString(all);
    }

    static String open(String sealed, String password) throws Exception {
        if (!sealed.startsWith(MAGIC)) throw new IllegalArgumentException("Not a Subham backup");
        byte[] all = Base64.getDecoder().decode(sealed.substring(MAGIC.length()).trim());
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, derive(password, Arrays.copyOfRange(all, 0, 16)),
                new GCMParameterSpec(128, Arrays.copyOfRange(all, 16, 28)));
        return new String(c.doFinal(all, 28, all.length - 28), StandardCharsets.UTF_8);
    }
}
