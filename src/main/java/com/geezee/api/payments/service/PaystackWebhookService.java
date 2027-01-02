package com.geezee.api.payments.service;

import tools.jackson.databind.JsonNode;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import com.geezee.api.config.GeezeeProperties;
import com.geezee.api.orders.service.OrdersService;
import com.geezee.api.payments.repository.PaymentInboxRepository;
import com.geezee.api.web.ApiStatusException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public class PaystackWebhookService {
    private static final Duration SIGNATURE_MAX_AGE = Duration.ofSeconds(300);

    private final GeezeeProperties config;
    private final OrdersService orders;
    private final RefundWebhookService refunds;
    private final PaymentInboxRepository inbox;
    private final ObjectMapper json;
    private final Clock clock = Clock.systemUTC();

    @Autowired
    public PaystackWebhookService(GeezeeProperties config, OrdersService orders, RefundWebhookService refunds,
            PaymentInboxRepository inbox, ObjectMapper json) {
        this.config = config;
        this.orders = orders;
        this.refunds = refunds;
        this.inbox = inbox;
        this.json = json;
    }

    public void receive(byte[] raw, String paystackSignature) {
        var signingSecret = trim(config.paystack().webhookSigningSecret());
        if (signingSecret == null
                || paystackSignature == null
                || paystackSignature.isBlank()
                || !validPaystackSignature(raw, paystackSignature, signingSecret, clock)) {
            throw new ApiStatusException(HttpStatus.UNAUTHORIZED, "Unauthorized");
        }
        JsonNode event;
        try {
            event = json.readTree(raw);
        } catch (JacksonException ex) {
            return;
        }
        if (event == null || !event.isObject()) return;
        String kind = event.path("event").asString("");
        if (kind.isBlank()) return;
        var payload = event.path("data");
        if (kind.startsWith("refund.")) {
            // Not in the inbox: these often have no id, and applying one twice changes nothing.
            refunds.receive(kind, payload);
            return;
        }
        String id = payload.path("id").asString(payload.path("reference").asString(""));
        if (id.isEmpty()) return;
        String key = kind + ":" + id;
        if (inbox.seen(key)) return;
        process(kind, id, payload);
        // Last, so a failure above leaves Paystack's next attempt to do the work. Both handlers are safe to repeat.
        inbox.record(key);
    }

    private void process(String kind, String id, JsonNode payload) {
        String ref = payload.path("reference").asString("");
        if (ref.isEmpty()) return;
        if ("charge.success".equals(kind) && "success".equals(payload.path("status").asString(""))) {
            long amount;
            try {
                amount = new java.math.BigDecimal(payload.path("amount").asString("")).longValueExact();
            } catch (RuntimeException ex) {
                return;
            }
            orders.paid(ref, amount, id, PaystackClient.fee(payload));
        } else if ("charge.failed".equals(kind)) orders.cancel(ref);
    }

    private static String trim(String value) {
        if (value == null) return null;
        var trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /** Paystack {@code Paystack-Signature} header (HMAC-SHA512 of {@code t + '.' + raw body}, keyed with {@code whsec_*}). */
    public static boolean validPaystackSignature(byte[] raw, String header, String signingSecret, Clock clock) {
        if (header == null || signingSecret == null || signingSecret.isEmpty()) return false;
        long timestamp = -1;
        List<String> signatures = new ArrayList<>();
        for (String part : header.split(",")) {
            var segment = part.trim();
            if (segment.startsWith("t=")) {
                try {
                    timestamp = Long.parseLong(segment.substring(2).trim());
                } catch (NumberFormatException ex) {
                    return false;
                }
            } else if (segment.startsWith("v1=")) {
                var rest = segment.substring(3);
                int colon = rest.indexOf(':');
                if (colon >= 0 && colon < rest.length() - 1) {
                    signatures.add(rest.substring(colon + 1).trim().toLowerCase(Locale.ROOT));
                }
            }
        }
        if (timestamp < 0 || signatures.isEmpty()) return false;
        long now = clock.instant().getEpochSecond();
        if (Math.abs(now - timestamp) > SIGNATURE_MAX_AGE.getSeconds()) return false;
        byte[] computed;
        try {
            computed = hmacTimestamped(timestamp, raw, signingSecret);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException(ex);
        }
        return signatures.stream().anyMatch(sig -> matchesHex(computed, sig));
    }

    public static String formatPaystackSignatureHeader(long timestamp, byte[] raw, String signingSecret) {
        try {
            var hex = HexFormat.of().formatHex(hmacTimestamped(timestamp, raw, signingSecret));
            return "t=" + timestamp + ",v1=whk_geezee:" + hex;
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static boolean matchesHex(byte[] computed, String hexSignature) {
        if (!hexSignature.matches("[0-9a-f]{128}")) return false;
        try {
            return MessageDigest.isEqual(computed, HexFormat.of().parseHex(hexSignature));
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    private static byte[] hmacTimestamped(long timestamp, byte[] raw, String signingSecret)
            throws GeneralSecurityException {
        var mac = Mac.getInstance("HmacSHA512");
        mac.init(new SecretKeySpec(signingSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA512"));
        mac.update(Long.toString(timestamp).getBytes(StandardCharsets.UTF_8));
        mac.update((byte) '.');
        mac.update(raw);
        return mac.doFinal();
    }
}