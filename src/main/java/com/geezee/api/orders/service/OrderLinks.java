package com.geezee.api.orders.service;

import com.geezee.api.config.GeezeeProperties;
import com.geezee.api.orders.domain.OrderRows.Order;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

/**
 * The key in links to one order: {@code v1.<expiry>.<signature>}. The order id is signed but not sent, so a key cannot be
 * moved to another order. Until it expires it stands in for the buyer, delivery code included.
 */
@Component
public class OrderLinks {
    /** Covers the longest delivery, another try, and time to leave a review. */
    static final Duration LIFETIME = Duration.ofDays(30);
    private static final Pattern KEY = Pattern.compile("v1\\.(\\d{1,12})\\.([A-Za-z0-9_-]{43})");
    private final GeezeeProperties config;

    public OrderLinks(GeezeeProperties config) { this.config = config; }

    /** For emails. The key comes after the #, which browsers keep to themselves, so it stays out of server logs. */
    public String trackingUrl(Order order) {
        return config.storeUrl() + "/track?order=" + OrdersService.orderNumber(order.id()) + "#key=" + key(order.id(), Instant.now().plus(LIFETIME));
    }

    /** For the page the buyer is on. Dated from the order, so asking again never makes it last longer. Null once that has passed. */
    String pageKey(Order order) {
        var expires = order.createdAt().plus(LIFETIME);
        return Instant.now().isBefore(expires) ? key(order.id(), expires) : null;
    }

    public String key(String orderId, Instant expires) {
        long seconds = expires.getEpochSecond();
        return "v1." + seconds + "." + sign(orderId, seconds);
    }

    /** False for a key that is altered, expired or for another order. */
    public boolean opens(String orderId, String key) {
        if (key == null) return false;
        var parts = KEY.matcher(key);
        if (!parts.matches()) return false;
        long seconds = Long.parseLong(parts.group(1));
        return MessageDigest.isEqual(sign(orderId, seconds).getBytes(StandardCharsets.US_ASCII), parts.group(2).getBytes(StandardCharsets.US_ASCII))
                && Instant.now().getEpochSecond() < seconds;
    }

    private String sign(String orderId, long expires) {
        var secret = config.auth().secret();
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32)
            throw new IllegalStateException("JWT_SECRET must be at least 32 bytes");
        try {
            var mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            // The spaces keep this apart from sign-in tokens, which are signed with the same secret.
            return Base64.getUrlEncoder().withoutPadding().encodeToString(
                    mac.doFinal(("order link " + orderId + " " + expires).getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException ex) { throw new IllegalStateException(ex); }
    }
}
