package com.geezee.api.payments.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.geezee.api.ledger.service.LedgerService;
import com.geezee.api.orders.repository.OrderRepository;
import com.geezee.api.payments.domain.RefundRecord;
import com.geezee.api.payments.domain.RefundSplit;
import com.geezee.api.payments.repository.RefundRepository;
import java.util.Locale;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RefundWebhookService {
    private static final Logger LOG = LoggerFactory.getLogger(RefundWebhookService.class);

    private final RefundRepository refunds;
    private final LedgerService ledger;
    private final OrderRepository orders;
    private final RefundNotificationService notifications;

    public RefundWebhookService(RefundRepository refunds, LedgerService ledger, OrderRepository orders,
            RefundNotificationService notifications) {
        this.refunds = refunds;
        this.ledger = ledger;
        this.orders = orders;
        this.notifications = notifications;
    }

    @Transactional
    public void receive(String kind, JsonNode data) {
        String paystackRefundId = data.path("id").asText("");
        if (paystackRefundId.isEmpty()) return;
        String status = mapStatus(kind, data.path("status").asText(""));
        String transactionReference = transactionReference(data);
        var existing = refunds.findByPaystackRefundId(paystackRefundId);
        if (existing.isEmpty() && transactionReference != null) {
            var order = orders.resolve(transactionReference, false);
            if (order != null) existing = refunds.findOpenByOrderAndTransaction(order.id());
            if (existing.isPresent() && existing.get().paystackRefundId() == null)
                refunds.updatePaystackId(existing.get().id(), paystackRefundId);
        }
        if (existing.isPresent()) {
            updateExisting(existing.get(), status, data);
            return;
        }
        if (!"processed".equals(status) || transactionReference == null) return;
        recordDashboardRefund(data, transactionReference, paystackRefundId);
    }

    private void updateExisting(RefundRecord record, String status, JsonNode data) {
        if ("processed".equals(record.status())) return;
        if ("processed".equals(status)) {
            String entry = ledger.postStoredRefund(record);
            refunds.updateStatus(record.id(), "processed", entry);
            notifications.refundProcessed(record.orderId(), record.netRefundKobo());
            return;
        }
        if ("failed".equals(status) || "needs_attention".equals(status)) {
            String message = data.path("message").asText(data.path("gateway_response").asText("Refund failed"));
            refunds.recordFailure(record.id(), status, message);
        } else if ("processing".equals(status)) {
            refunds.updateStatus(record.id(), "processing", null);
        } else if ("pending".equals(status)) {
            refunds.updateStatus(record.id(), "pending", null);
        }
    }

    private void recordDashboardRefund(JsonNode data, String transactionReference, String paystackRefundId) {
        var order = orders.resolve(transactionReference, true);
        if (order == null) {
            LOG.error("Paystack refund {} references unknown transaction {}", paystackRefundId, transactionReference);
            return;
        }
        if (refunds.findByPaystackRefundId(paystackRefundId).isPresent()) return;
        long amount = readAmount(data);
        if (amount <= 0 || amount > Integer.MAX_VALUE) return;
        int net = (int) amount;
        var caps = ledger.context(order.id());
        int shipping = Math.min(net, Math.max(0, caps.shippingRemainingKobo()));
        int product = net - shipping;
        if (product > caps.productRemainingKobo()) {
            product = Math.min(product, caps.productRemainingKobo());
            shipping = net - product;
        }
        if (product < 0) product = 0;
        if (shipping < 0) shipping = 0;
        String refundId = UUID.randomUUID().toString();
        var split = new RefundSplit(product, shipping, 0, net, "none", null);
        ledger.insertExternalPaystackRefund(refundId, order.id(), split, paystackRefundId);
        notifications.refundProcessed(order.id(), net);
    }

    private static String mapStatus(String kind, String payloadStatus) {
        if (kind.startsWith("refund.")) return kind.substring("refund.".length()).replace('-', '_');
        return switch (payloadStatus.toLowerCase(Locale.ROOT)) {
            case "processed" -> "processed";
            case "processing" -> "processing";
            case "failed" -> "failed";
            case "needs-attention", "needs_attention" -> "needs_attention";
            default -> "pending";
        };
    }

    private static String transactionReference(JsonNode data) {
        String direct = data.path("reference").asText("");
        if (!direct.isEmpty()) return direct;
        return data.path("transaction").path("reference").asText(null);
    }

    private static long readAmount(JsonNode data) {
        try {
            return new java.math.BigDecimal(data.path("amount").asText("0")).longValueExact();
        } catch (RuntimeException ex) {
            return data.path("amount").asLong(0);
        }
    }
}