package com.geezee.api.deliveries.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/** Customer delivery code + unguessable rider link token. */
public final class DeliveryHandoffSupport {
    private static final SecureRandom RANDOM = new SecureRandom();

    private DeliveryHandoffSupport() {}

    public static String newDeliveryCode() {
        return Integer.toString(1000 + RANDOM.nextInt(9000));
    }

    public static String newRiderToken() {
        byte[] bytes = new byte[24];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public static String hashRiderToken(String token) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    public static boolean deliveryCodeMatches(String expected, String entered) {
        if (expected == null || entered == null) return false;
        String a = expected.trim();
        String b = entered.trim();
        if (!a.matches("\\d{4}") || !b.matches("\\d{4}")) return false;
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }
}