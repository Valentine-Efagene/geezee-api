package com.geezee.api.payments.service;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.geezee.api.orders.domain.OrderRows.Order;
import com.geezee.api.payments.domain.PaystackTypes.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import com.geezee.api.config.GeezeeProperties;
import com.geezee.api.web.ApiStatusException;
import java.time.Duration;
import org.springframework.http.HttpStatus;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

@Component
public class PaystackClient {
    private final GeezeeProperties config;
    private final RestClient http;

    public PaystackClient(GeezeeProperties config) {
        this.config = config;
        var apiKey = config.paystack().secret();
        if (!apiKey.isBlank() && apiKey.startsWith("sk_")) {
            throw new IllegalStateException(
                    "PAYSTACK_SECRET_KEY must be a restricted key (rk_*), not a legacy secret key (sk_*)");
        }
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(10));
        this.http = RestClient.builder().baseUrl(config.paystack().apiUrl()).requestFactory(factory)
                .defaultHeaders(h -> { if (!config.paystack().secret().isBlank()) h.setBearerAuth(config.paystack().secret()); })
                .build();
    }

    public String initialize(Order order, String reference) {
        ensureConfigured();
        try {
            var rsp = http.post().uri("/transaction/initialize").body(new InitializeRequest(order.customerEmail(), order.totalKobo(), reference, "NGN", callbackUrl(),
                    new Metadata(order.id(), order.customerName())))
                    .retrieve().body(JsonNode.class);
            if (rsp == null || !rsp.path("status").asBoolean() || rsp.path("data").path("authorization_url").asText().isBlank())
                throw new ApiStatusException(HttpStatus.BAD_GATEWAY, "Paystack initialize failed");
            return rsp.path("data").path("authorization_url").asText();
        } catch (RestClientResponseException ex) {
            if (ex.getResponseBodyAsString().toLowerCase(Locale.ROOT).contains("duplicate")) throw new DuplicateReferenceException();
            throw new ApiStatusException(HttpStatus.BAD_GATEWAY, "Paystack initialize failed");
        } catch (RestClientException ex) {
            throw new ApiStatusException(HttpStatus.BAD_GATEWAY, "Paystack initialize failed");
        }
    }

    /** Paystack takes each reference once, even when the first attempt was abandoned or declined. */
    public static final class DuplicateReferenceException extends RuntimeException {}

    public Verification verify(String reference) {
        if (config.paystack().secret().isBlank()) return null;
        try {
            var rsp = http.get().uri("/transaction/verify/{reference}", reference).retrieve().body(JsonNode.class);
            if (rsp == null || !rsp.path("status").asBoolean() || !rsp.path("data").isObject()) return null;
            var data = rsp.path("data");
            return new Verification(data.path("status").asText(),
                    data.path("amount").isIntegralNumber() ? data.path("amount").asLong() : null,
                    data.path("id").isValueNode() ? data.path("id").asText() : null);
        } catch (RestClientException ex) { return null; }
    }

    public RefundResponse refund(String transactionReference, int amountKobo, String customerNote, String merchantNote) {
        ensureConfigured();
        try {
            var rsp = http.post().uri("/refund").body(new RefundRequest(transactionReference, amountKobo, "NGN", customerNote, merchantNote))
                    .retrieve().body(JsonNode.class);
            if (rsp == null) throw new ApiStatusException(HttpStatus.BAD_GATEWAY, "Paystack refund failed");
            var data = rsp.path("data");
            String message = rsp.path("message").asText(rsp.path("data").path("message").asText("Paystack refund failed"));
            if (!rsp.path("status").asBoolean()) throw new PaystackRefundException(message);
            return new RefundResponse(data.path("id").asText(""), data.path("status").asText(""), message);
        } catch (PaystackRefundException ex) {
            throw ex;
        } catch (RestClientResponseException ex) {
            throw new PaystackRefundException(extractMessage(ex));
        } catch (RestClientException ex) {
            throw new ApiStatusException(HttpStatus.BAD_GATEWAY, "Paystack refund failed");
        }
    }

    public static final class PaystackRefundException extends RuntimeException {
        public PaystackRefundException(String message) { super(message); }
    }

    private static String extractMessage(RestClientResponseException ex) {
        try {
            var node = new ObjectMapper().readTree(ex.getResponseBodyAsString());
            var message = node.path("message").asText("");
            if (!message.isBlank()) return message;
        } catch (IOException ignored) { /* body was not JSON */ }
        return "Paystack refund failed";
    }

    public List<Settlement> settlements(int requestedPageSize, int maxPages) {
        ensureConfigured();
        var result = new ArrayList<Settlement>();
        try {
            for (int page = 1, count = 1; page <= count && page <= maxPages; page++) {
                var rsp = http.get().uri("/settlement?status=success&perPage={perPage}&page={page}",
                        Math.min(requestedPageSize,100),page).retrieve().body(JsonNode.class);
                if (rsp == null || !rsp.path("status").asBoolean() || !rsp.path("data").isArray()) break;
                for (var row : rsp.path("data")) {
                    if (!"success".equals(row.path("status").asText())) continue;
                    var processed = row.path("total_processed");
                    if (processed.isMissingNode() || processed.isNull()) processed = row.path("total_amount");
                    var fees = row.path("total_fees");
                    result.add(new Settlement(row.path("id").asText(""), processed.asText(),
                            fees.isMissingNode() || fees.isNull() ? null : fees.asText(), row.path("effective_amount").asText()));
                }
                count = Math.max(1,rsp.path("meta").path("pageCount").asInt(1));
            }
        } catch (RestClientException ex) {
            throw new ApiStatusException(HttpStatus.BAD_GATEWAY, "Paystack settlement sync failed");
        }
        return result;
    }

    private record Metadata(String orderId, String customerName) {}

    private record InitializeRequest(String email, int amount, String reference, String currency,
            @JsonProperty("callback_url") String callbackUrl, Metadata metadata) {}

    private record RefundRequest(String transaction, int amount, String currency, @JsonProperty("customer_note") String customerNote,
            @JsonProperty("merchant_note") String merchantNote) {}

    private void ensureConfigured() {
        if (config.paystack().secret().isBlank()) {
            throw new ApiStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Paystack is not configured");
        }
    }

    private String callbackUrl() {
        String base = config.paystack().callbackBaseUrl();
        return (base.isBlank() ? "http://localhost:3000" : base.replaceFirst("/$","")) + "/checkout/complete";
    }
}
