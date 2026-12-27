package com.clientcaller.app;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.security.SecureRandom;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/** The vault's backup file: the items and their files as a zip, sealed with a password the user chooses
 *  (PBKDF2-HMAC-SHA256 -> AES-256-GCM). Layout: "ONITV1" + salt(16) + iv(12) + sealed zip. Plain Java, no Android. */
final class VaultBox {
    private VaultBox() { }

    private static final byte[] MAGIC = {'O', 'N', 'I', 'T', 'V', '1'};
    private static final int ROUNDS = 150000;

    private static SecretKeySpec key(char[] pw, byte[] salt) throws Exception {
        byte[] k = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(new PBEKeySpec(pw, salt, ROUNDS, 256)).getEncoded();
        return new SecretKeySpec(k, "AES");
    }

    static byte[] pack(Map<String, byte[]> files, char[] pw) throws Exception {
        ByteArrayOutputStream zipped = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(zipped)) {
            for (Map.Entry<String, byte[]> e : files.entrySet()) {
                z.putNextEntry(new ZipEntry(e.getKey()));
                z.write(e.getValue());
                z.closeEntry();
            }
        }
        SecureRandom r = new SecureRandom();
        byte[] salt = new byte[16], iv = new byte[12];
        r.nextBytes(salt);
        r.nextBytes(iv);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, key(pw, salt), new GCMParameterSpec(128, iv));
        byte[] ct = c.doFinal(zipped.toByteArray());
        ByteArrayOutputStream out = new ByteArrayOutputStream(ct.length + 40);
        out.write(MAGIC);
        out.write(salt);
        out.write(iv);
        out.write(ct);
        return out.toByteArray();
    }

    /** The files of a backup; throws when the file is not a vault backup or the password is wrong. */
    static Map<String, byte[]> unpack(byte[] data, char[] pw) throws Exception {
        if (data == null || data.length < MAGIC.length + 28 + 16) throw new IllegalArgumentException("not a vault file");
        for (int i = 0; i < MAGIC.length; i++) if (data[i] != MAGIC[i]) throw new IllegalArgumentException("not a vault file");
        byte[] salt = java.util.Arrays.copyOfRange(data, MAGIC.length, MAGIC.length + 16);
        byte[] iv = java.util.Arrays.copyOfRange(data, MAGIC.length + 16, MAGIC.length + 28);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, key(pw, salt), new GCMParameterSpec(128, iv));
        byte[] zipped = c.doFinal(data, MAGIC.length + 28, data.length - MAGIC.length - 28);
        Map<String, byte[]> out = new LinkedHashMap<>();
        try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(zipped))) {
            byte[] buf = new byte[65536];
            for (ZipEntry e; (e = z.getNextEntry()) != null; ) {
                ByteArrayOutputStream b = new ByteArrayOutputStream();
                for (int n; (n = z.read(buf)) > 0; ) b.write(buf, 0, n);
                out.put(e.getName(), b.toByteArray());
            }
        }
        return out;
    }

    /** One blob sealed with a raw 32-byte key (the vault's own files on the phone): iv(12) + sealed bytes. */
    static byte[] seal(byte[] key32, byte[] plain) throws Exception {
        byte[] iv = new byte[12];
        new SecureRandom().nextBytes(iv);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key32, "AES"), new GCMParameterSpec(128, iv));
        byte[] ct = c.doFinal(plain);
        byte[] out = new byte[12 + ct.length];
        System.arraycopy(iv, 0, out, 0, 12);
        System.arraycopy(ct, 0, out, 12, ct.length);
        return out;
    }

    static byte[] open(byte[] key32, byte[] sealed) throws Exception {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key32, "AES"), new GCMParameterSpec(128, sealed, 0, 12));
        return c.doFinal(sealed, 12, sealed.length - 12);
    }
}
