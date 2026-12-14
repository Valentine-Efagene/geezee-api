package com.geezee.api.payments.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.geezee.api.config.GeezeeProperties;
import com.geezee.api.orders.service.OrdersService;
import com.geezee.api.web.ApiStatusException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public class PaystackWebhookService {
    private final GeezeeProperties config;
    private final OrdersService orders;
    private final ObjectMapper json;

    public PaystackWebhookService(GeezeeProperties config, OrdersService orders, ObjectMapper json) {
        this.config = config; this.orders = orders; this.json = json;
    }

    public void receive(byte[] raw, String signature) {
        if (!valid(raw, signature, config.paystack().secret())) {
            throw new ApiStatusException(HttpStatus.UNAUTHORIZED, "Unauthorized");
        }
        JsonNode event;
        try { event = json.readTree(raw); }
        catch (IOException ex) { return; }
        if (event == null || !event.isObject()) return;
        var payload = event.path("data");
        String ref = payload.path("reference").asText("");
        if (ref.isEmpty()) return;
        String kind = event.path("event").asText();
        String id = payload.path("id").asText("unknown");
        String key = kind + ":" + id;
        if ("charge.success".equals(kind) && "success".equals(payload.path("status").asText())) {
            long amount;
            try { amount = new java.math.BigDecimal(payload.path("amount").asText()).longValueExact(); }
            catch (RuntimeException ex) { return; }
            orders.paid(key,ref,amount,id);
        } else if ("charge.failed".equals(kind)) orders.cancel(key,ref);
    }

    public static boolean valid(byte[] raw, String signature, String secret) {
        if (signature == null || secret == null || secret.isEmpty()) return false;
        signature = signature.trim();
        if (!signature.matches("[0-9a-f]{128}")) return false;
        try {
            var mac = Mac.getInstance("HmacSHA512");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8),"HmacSHA512"));
            return MessageDigest.isEqual(mac.doFinal(raw),HexFormat.of().parseHex(signature));
        } catch (IllegalArgumentException ex) { return false; }
        catch (GeneralSecurityException ex) { throw new IllegalStateException(ex); }
    }
}
