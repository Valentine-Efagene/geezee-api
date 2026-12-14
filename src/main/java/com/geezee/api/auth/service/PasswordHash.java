package com.geezee.api.auth.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.text.Normalizer;
import java.util.Base64;
import java.util.regex.Pattern;
import org.bouncycastle.crypto.generators.SCrypt;

final class PasswordHash {
    private static final Pattern PHC = Pattern.compile("\\$scrypt\\$ln=(\\d{1,2}),r=(\\d{1,3}),p=(\\d{1,3})\\$([A-Za-z0-9+/]{16,})\\$([A-Za-z0-9+/]{16,})");
    static final SecureRandom RANDOM = new SecureRandom();

    static String hash(String password, int logN) {
        var salt = new byte[16];
        RANDOM.nextBytes(salt);
        var enc = Base64.getEncoder().withoutPadding();
        return "$scrypt$ln=" + logN + ",r=8,p=1$" + enc.encodeToString(salt)
                + "$" + enc.encodeToString(derive(password, salt, logN, 8, 1, 32, true));
    }

    static boolean verify(String password, String stored) {
        if (stored == null) return false;
        var dec = Base64.getDecoder();
        try {
            if (stored.startsWith("scrypt:")) {
                var p = stored.split(":", -1);
                return p.length == 3 && MessageDigest.isEqual(dec.decode(p[2]),
                        derive(password, dec.decode(p[1]), 14, 8, 1, 64, false));
            }
            var m = PHC.matcher(stored);
            if (!m.matches()) return false;
            int logN = Integer.parseInt(m.group(1)), r = Integer.parseInt(m.group(2)), p = Integer.parseInt(m.group(3));
            var salt = dec.decode(m.group(4));
            var expected = dec.decode(m.group(5));
            if (logN < 10 || logN > 22 || r < 1 || p < 1 || 128L * (1L << logN) * r > 256L * 1024 * 1024
                    || (1L << logN) * r * p > (1L << 22) || salt.length > 64 || expected.length > 64) return false;
            return MessageDigest.isEqual(expected, derive(password, salt, logN, r, p, expected.length, true));
        } catch (IllegalArgumentException ex) { return false; }
    }

    private static byte[] derive(String password, byte[] salt, int logN, int r, int p, int length, boolean normalize) {
        var input = normalize ? Normalizer.normalize(password, Normalizer.Form.NFKC) : password;
        return SCrypt.generate(input.getBytes(StandardCharsets.UTF_8), salt, 1 << logN, r, p, length);
    }
}
