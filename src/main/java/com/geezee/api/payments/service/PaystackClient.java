package com.geezee.api.payments.service;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.geezee.api.orders.domain.OrderRows.Order;
import com.geezee.api.payments.domain.PaystackTypes.*;
import tools.jackson.databind.JsonNode;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import com.geezee.api.config.GeezeeProperties;
import com.geezee.api.web.ApiStatusException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import org.springframework.http.HttpStatus;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

@Component
public class PaystackClient {
    private static final int MAX_REFUND_PAGES = 20;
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
                // The default would pick up Afterburner from the Lambda adapter, which cannot write these private records.
                .configureMessageConverters(c -> c.registerDefaults().withJsonConverter(new JacksonJsonHttpMessageConverter(JsonMapper.builder().build())))
                .defaultHeaders(h -> { if (!config.paystack().secret().isBlank()) h.setBearerAuth(config.paystack().secret()); })
                .build();
    }

    public String initialize(Order order, String reference, int amountKobo) {
        ensureConfigured();
        try {
            var rsp = http.post().uri("/transaction/initialize").body(new InitializeRequest(order.customerEmail(), amountKobo, reference, "NGN", callbackUrl(),
                    new Metadata(order.id(), order.customerName())))
                    .retrieve().body(JsonNode.class);
            if (rsp == null || !rsp.path("status").asBoolean(false) || rsp.path("data").path("authorization_url").asString("").isBlank())
                throw new ApiStatusException(HttpStatus.BAD_GATEWAY, "Paystack initialize failed");
            return rsp.path("data").path("authorization_url").asString("");
        } catch (RestClientResponseException ex) {
            if (ex.getResponseBodyAsString().toLowerCase(Locale.ROOT).contains("duplicate")) throw new DuplicateReferenceException();
            throw new ApiStatusException(HttpStatus.BAD_GATEWAY, "Paystack initialize failed");
        } catch (RestClientException ex) {
            throw new ApiStatusException(HttpStatus.BAD_GATEWAY, "Paystack initialize failed");
        }
    }

    /** Paystack takes each reference once, even when the first attempt was abandoned or declined. */
    public static final class DuplicateReferenceException extends RuntimeException {}

    public Verification verify(String reference) { return transaction("/transaction/verify/{reference}", reference); }

    /** By Paystack's own id, which stays the same whatever reference the order has now. */
    public Verification transaction(String id) { return transaction("/transaction/{id}", id); }

    private Verification transaction(String uri, String key) {
        if (config.paystack().secret().isBlank()) return null;
        try {
            var rsp = http.get().uri(uri, key).retrieve().body(JsonNode.class);
            if (rsp == null || !rsp.path("status").asBoolean(false) || !rsp.path("data").isObject()) return null;
            var data = rsp.path("data");
            return new Verification(data.path("status").asString(""),
                    data.path("amount").isIntegralNumber() ? data.path("amount").asLong(0) : null,
                    data.path("id").isValueNode() ? data.path("id").asString("") : null, fee(data));
        } catch (RestClientException ex) { return null; }
    }

    /** What Paystack charged for a payment, or null when it leaves it out or the figure makes no sense. */
    static Integer fee(JsonNode payment) {
        try {
            var fee = new BigDecimal(payment.path("fees").asString("")).setScale(0, RoundingMode.HALF_UP);
            var amount = new BigDecimal(payment.path("amount").asString(""));
            return fee.signum() < 0 || fee.compareTo(amount) > 0 ? null : fee.intValueExact();
        } catch (ArithmeticException | NumberFormatException ex) { return null; }
    }

    /** Paystack accepts each {@code reference} once, so sending it again can never refund twice. */
    public PaystackRefund refund(String reference, String transaction, int amountKobo, String customerNote, String merchantNote) {
        ensureConfigured();
        try {
            var rsp = http.post().uri("/refund")
                    .body(new RefundRequest(reference, transaction, amountKobo, "NGN", customerNote, merchantNote))
                    .retrieve().body(JsonNode.class);
            if (rsp == null) throw new RefundUnconfirmedException();
            if (!rsp.path("status").asBoolean(false)) throw new PaystackRefundException(rsp.path("message").asString("Paystack refund failed"));
            var refund = refundRow(rsp.path("data"));
            if (refund.id().isEmpty()) throw new RefundUnconfirmedException();
            return refund;
        } catch (RestClientResponseException ex) {
            int code = ex.getStatusCode().value();
            // A conflict means the reference is already in use, so the refund exists.
            if (code >= 500 || code == 408 || code == 409) throw new RefundUnconfirmedException();
            throw new PaystackRefundException(extractMessage(ex));
        } catch (RestClientException ex) {
            throw new RefundUnconfirmedException();
        }
    }

    /** Empty only when Paystack answers that it has no such refund. */
    public Optional<PaystackRefund> findRefund(String reference) {
        return refundPage("/refund?reference={reference}", reference).rows().stream()
                .filter(row -> row.reference().equals(reference)).findFirst();
    }

    /** Paystack documents no filter by transaction, so this reads every refund since the order was placed. */
    public List<PaystackRefund> refundsFor(String transaction, Instant since) {
        var result = new ArrayList<PaystackRefund>();
        for (int page = 1, count = 1; page <= count && page <= MAX_REFUND_PAGES; page++) {
            var found = refundPage("/refund?perPage=100&page={page}&from={from}", page, since);
            found.rows().stream().filter(row -> row.transaction().equals(transaction)).forEach(result::add);
            count = found.pageCount();
        }
        return result;
    }

    private RefundPage refundPage(String uri, Object... variables) {
        ensureConfigured();
        try {
            var rsp = http.get().uri(uri, variables).retrieve().body(JsonNode.class);
            if (rsp == null || !rsp.path("status").asBoolean(false) || !rsp.path("data").isArray())
                throw new ApiStatusException(HttpStatus.BAD_GATEWAY, "Paystack refund lookup failed");
            var rows = new ArrayList<PaystackRefund>();
            for (var row : rsp.path("data")) rows.add(refundRow(row));
            return new RefundPage(rows, rsp.path("meta").path("pageCount").asInt(1));
        } catch (RestClientException ex) {
            throw new ApiStatusException(HttpStatus.BAD_GATEWAY, "Paystack refund lookup failed");
        }
    }

    private static PaystackRefund refundRow(JsonNode row) {
        var transaction = row.path("transaction");
        return new PaystackRefund(row.path("id").asString(""), row.path("reference").asString(""),
                (transaction.isObject() ? transaction.path("id") : transaction).asString(""),
                row.path("amount").asLong(0), row.path("status").asString(""));
    }

    private record RefundPage(List<PaystackRefund> rows, int pageCount) {}

    /** Paystack refused, so no money will move. */
    public static final class PaystackRefundException extends RuntimeException {
        public PaystackRefundException(String message) { super(message); }
    }

    /** No clear answer, so the refund may or may not exist. */
    public static final class RefundUnconfirmedException extends RuntimeException {}

    private static String extractMessage(RestClientResponseException ex) {
        try {
            var node = new ObjectMapper().readTree(ex.getResponseBodyAsString());
            var message = node.path("message").asString("");
            if (!message.isBlank()) return message;
        } catch (JacksonException ignored) { /* body was not JSON */ }
        return "Paystack refund failed";
    }

    public List<Settlement> settlements(int requestedPageSize, int maxPages) {
        ensureConfigured();
        var result = new ArrayList<Settlement>();
        try {
            for (int page = 1, count = 1; page <= count && page <= maxPages; page++) {
                var rsp = http.get().uri("/settlement?status=success&perPage={perPage}&page={page}",
                        Math.min(requestedPageSize,100),page).retrieve().body(JsonNode.class);
                if (rsp == null || !rsp.path("status").asBoolean(false) || !rsp.path("data").isArray()) break;
                for (var row : rsp.path("data")) {
                    if (!"success".equals(row.path("status").asString(""))) continue;
                    var processed = row.path("total_processed");
                    if (processed.isMissingNode() || processed.isNull()) processed = row.path("total_amount");
                    var fees = row.path("total_fees");
                    result.add(new Settlement(row.path("id").asString(""), processed.asString(""),
                            fees.isMissingNode() || fees.isNull() ? null : fees.asString(""), row.path("effective_amount").asString(""),
                            hasDeductions(row.path("deductions"))));
                }
                count = Math.max(1,rsp.path("meta").path("pageCount").asInt(1));
            }
        } catch (RestClientException ex) {
            throw new ApiStatusException(HttpStatus.BAD_GATEWAY, "Paystack settlement sync failed");
        }
        return result;
    }

    private static boolean hasDeductions(JsonNode value) {
        return value.isContainer() ? !value.isEmpty() : !List.of("", "0", "0.0", "null").contains(value.asString(""));
    }

    private record Metadata(String orderId, String customerName) {}

    private record InitializeRequest(String email, int amount, String reference, String currency,
            @JsonProperty("callback_url") String callbackUrl, Metadata metadata) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    private record RefundRequest(String reference, String transaction, int amount, String currency, @JsonProperty("customer_note") String customerNote,
            @JsonProperty("merchant_note") String merchantNote) {}

    public void ensureConfigured() {
        if (config.paystack().secret().isBlank()) {
            throw new ApiStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Paystack is not configured");
        }
    }

    private String callbackUrl() {
        String base = config.paystack().callbackBaseUrl();
        return (base.isBlank() ? "http://localhost:3000" : base.replaceFirst("/$","")) + "/checkout/complete";
    }
}
