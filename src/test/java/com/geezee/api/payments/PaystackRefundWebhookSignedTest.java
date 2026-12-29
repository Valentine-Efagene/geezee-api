package com.geezee.api.payments;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.geezee.api.e2e.support.ApiE2eTest;
import com.geezee.api.e2e.support.ApiJourney;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@ApiJourney(title = "Paystack refund webhooks", purpose = "Signed refund events update refund rows without double booking.")
class PaystackRefundWebhookSignedTest extends ApiE2eTest {
    private static final int PRICE = 10_000_000;
    @Test @DisplayName("refund.failed does not create a journal entry")
    void failedRefundEvent() throws Exception {
        var admin = adminToken();
        var variant = post("/admin/products", product("fail-wig", "published", variant("fw-18", PRICE, 5)), admin).expect(201)
                .body().path("variants").get(0).path("id").asText();
        var placed = post("/checkout", order(variant, 1)).expect(201).body();
        var orderId = placed.path("orderId").asText();
        var reference = placed.path("paystackReference").asText();
        webhook("charge.success", "success", reference, PRICE + DELIVERY_FEE, 880, null).expect(200);
        var created = post("/admin/finance/refunds", Map.of("orderId", orderId, "productRefundKobo", 500_000, "method", "PAYSTACK"),
                admin).expect(201).body();
        signedWebhook(Map.of("event", "refund.failed", "data",
                Map.of("id", Long.parseLong(created.path("paystackRefundId").asText()), "status", "failed", "message", "Insufficient balance",
                        "transaction", Map.of("reference", reference)))).expect(200);
        assertEquals("failed", db.queryForObject("select status::text from order_refunds where id=?", String.class,
                created.path("refundId").asText()));
        assertNull(db.queryForObject("select journal_entry_id from order_refunds where id=?", String.class,
                created.path("refundId").asText()));
    }
}