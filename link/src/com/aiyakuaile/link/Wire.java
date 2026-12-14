package com.aiyakuaile.link;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.Base64;
import javax.crypto.*;
import javax.crypto.spec.*;

public final class Wire {
    public static final int PORT = 41786;
    private static final SecureRandom RNG = new SecureRandom();

    public static byte[] random(int n) {
        byte[] bytes = new byte[n];
        RNG.nextBytes(bytes);
        return bytes;
    }

    private static Cipher cipher(int mode, String key, byte[] challenge, boolean reply, byte[] iv)
            throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, new SecretKeySpec(Base64.getDecoder().decode(key), "AES"),
                new GCMParameterSpec(128, iv));
        cipher.updateAAD(challenge);
        cipher.updateAAD(new byte[]{1, (byte)(reply ? 1 : 0)});
        return cipher;
    }

    public static void send(OutputStream out, String key, byte[] challenge, boolean reply, String payload)
            throws IOException, GeneralSecurityException {
        byte[] iv = random(12);
        byte[] data = cipher(Cipher.ENCRYPT_MODE,key,challenge,reply,iv)
                .doFinal(payload.getBytes(StandardCharsets.UTF_8));
        if (data.length > 32768) throw new IOException("frame too large");
        DataOutputStream d = new DataOutputStream(new BufferedOutputStream(out));
        d.write(iv);
        d.writeShort(data.length);
        d.write(data);
        d.flush();
    }

    public static String read(InputStream in, String key, byte[] challenge, boolean reply)
            throws IOException, GeneralSecurityException {
        DataInputStream d = new DataInputStream(new BufferedInputStream(in));
        byte[] iv = new byte[12];
        d.readFully(iv);
        int n = d.readUnsignedShort();
        if (n < 16 || n > 32768) throw new IOException("invalid frame");
        byte[] data = new byte[n];
        d.readFully(data);
        return new String(cipher(Cipher.DECRYPT_MODE,key,challenge,reply,iv).doFinal(data),
                StandardCharsets.UTF_8);
    }
}
