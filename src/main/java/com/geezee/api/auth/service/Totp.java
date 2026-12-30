package com.geezee.api.auth.service;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** Six-digit codes from an authenticator app (RFC 6238: SHA-1, 30 seconds). */
public final class Totp {
    private static final String BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private Totp() {}

    public static long step(Instant now) { return now.getEpochSecond() / 30; }

    public static String code(byte[] secret, long step) {
        try {
            var mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(secret, "HmacSHA1"));
            var hash = mac.doFinal(ByteBuffer.allocate(8).putLong(step).array());
            int number = ByteBuffer.wrap(hash).getInt(hash[hash.length - 1] & 15) & Integer.MAX_VALUE;
            return String.format("%06d", number % 1_000_000);
        } catch (GeneralSecurityException ex) { throw new IllegalStateException(ex); }
    }

    /** The step this code belongs to, allowing a phone clock up to 30 seconds out, or -1. */
    static long match(byte[] secret, String code, Instant now) {
        long found = -1;
        for (long step = step(now) - 1; step <= step(now) + 1; step++)
            if (MessageDigest.isEqual(code(secret, step).getBytes(), code.getBytes())) found = step;
        return found;
    }

    static String base32(byte[] bytes) {
        var out = new StringBuilder();
        int buffer = 0, bits = 0;
        for (byte b : bytes) {
            buffer = buffer << 8 | b & 255;
            bits += 8;
            while (bits >= 5) { out.append(BASE32.charAt(buffer >> bits - 5 & 31)); bits -= 5; }
        }
        if (bits > 0) out.append(BASE32.charAt(buffer << 5 - bits & 31));
        return out.toString();
    }

    public static byte[] fromBase32(String text) {
        var out = new ByteArrayOutputStream();
        int buffer = 0, bits = 0;
        for (char c : text.toCharArray()) {
            buffer = buffer << 5 | BASE32.indexOf(c);
            bits += 5;
            if (bits >= 8) { out.write(buffer >> bits - 8); bits -= 8; }
        }
        return out.toByteArray();
    }
}
