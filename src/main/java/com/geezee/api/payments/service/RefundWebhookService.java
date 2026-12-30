package com.geezee.api.payments.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.geezee.api.ledger.service.LedgerService;
import com.geezee.api.orders.domain.OrderRows.Order;
import com.geezee.api.orders.repository.OrderRepository;
import com.geezee.api.payments.domain.PaystackTypes.PaystackRefund;
import com.geezee.api.payments.domain.RefundRecord;
import com.geezee.api.payments.repository.RefundRepository;
import com.geezee.api.web.ApiStatusException;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Most refund events name the transaction but not the refund, and {@code refund_reference} is the bank's, not ours.
 * So unless an event carries an id we know, it only prompts us to read that transaction's refunds from Paystack.
 */
@Service
public class RefundWebhookService {
    private static final Logger LOG = LoggerFactory.getLogger(RefundWebhookService.class);
    private static final String DEFAULT_MESSAGE = "Paystack could not complete the refund";

    private final RefundRepository refunds;
    private final LedgerService ledger;
    private final OrderRepository orders;
    private final PaystackClient paystack;
    private final RefundUpdates updates;
    private final TransactionTemplate tx;

    public RefundWebhookService(RefundRepository refunds, LedgerService ledger, OrderRepository orders,
            PaystackClient paystack, RefundUpdates updates, TransactionTemplate tx) {
        this.refunds = refunds;
        this.ledger = ledger;
        this.orders = orders;
        this.paystack = paystack;
        this.updates = updates;
        this.tx = tx;
    }

    /** Throws when the event cannot be settled yet, so that Paystack sends it again. */
    public void receive(String kind, JsonNode data) {
        String status = RefundUpdates.status(kind.substring("refund.".length()));
        String id = data.path("id").asText("");
        var known = id.isEmpty() ? Optional.<RefundRecord>empty() : refunds.findByPaystackRefundId(id);
        if (known.isPresent()) {
            updates.apply(known.get().id(), id, status, data.path("message").asText(DEFAULT_MESSAGE));
            return;
        }
        String reference = transactionReference(data);
        var order = reference.isEmpty() ? null : orders.resolve(reference, false);
        if (order == null) {
            LOG.error("Paystack {} event for unknown transaction {}", kind, reference);
            return;
        }
        if (order.paystackTransactionId() == null) throw retry("Order " + order.id() + " is not paid yet");
        var rows = paystack.refundsFor(order.paystackTransactionId(), order.createdAt());
        for (var row : rows) sync(order, row);
        if (!"processed".equals(status) || rows.stream().anyMatch(row -> shows(row, id, data))) return;
        var transaction = paystack.verify(reference);
        if (transaction != null && transaction.transaction() != null
                && !transaction.transaction().equals(order.paystackTransactionId())) {
            // The order was paid twice and the extra payment was returned. That one was never booked.
            LOG.warn("Paystack refunded transaction {}, which is not the one that paid for order {}", reference, order.id());
            return;
        }
        throw retry("Paystack does not list the processed refund for " + reference + " yet");
    }

    private void sync(Order order, PaystackRefund row) {
        String status = RefundUpdates.status(row.status());
        String refundId = tx.execute(t -> {
            orders.lock(order.id());
            var ours = match(order.id(), row);
            if (ours.isPresent()) return ours.get().id();
            return "failed".equals(status) ? null : recordDashboardRefund(order.id(), row);
        });
        if (refundId != null) updates.apply(refundId, row.id(), status, DEFAULT_MESSAGE);
    }

    private Optional<RefundRecord> match(String orderId, PaystackRefund row) {
        var byId = refunds.findByPaystackRefundId(row.id());
        if (byId.isPresent()) return byId;
        if (!row.reference().isEmpty())
            return refunds.findById(row.reference()).filter(refund -> refund.orderId().equals(orderId));
        return refunds.findUnconfirmed(orderId).filter(refund -> refund.netRefundKobo() == row.amount());
    }

    /** Never books more than is left on the order. Any excess is noted for the owner to look into. */
    private String recordDashboardRefund(String orderId, PaystackRefund row) {
        int net = Math.toIntExact(row.amount());
        var left = ledger.context(orderId);
        int shipping = Math.min(net, Math.max(0, left.shippingRemainingKobo()));
        int product = Math.min(net - shipping, Math.max(0, left.productRemainingKobo()));
        int excess = net - shipping - product;
        String note = "Started in the Paystack dashboard";
        if (excess > 0) {
            LOG.error("Paystack refund {} is {} kobo more than was left on order {}", row.id(), excess, orderId);
            note += ". ₦" + java.math.BigDecimal.valueOf(excess, 2) + " more than was left on the order, so that part is not in the books";
        }
        String id = UUID.randomUUID().toString();
        refunds.insert(new RefundRecord(id, orderId, product, shipping, 0, "none", null, null, null, note,
                "paystack", "pending", net, row.id(), null));
        return id;
    }

    private static boolean shows(PaystackRefund row, String id, JsonNode event) {
        if (!"processed".equals(RefundUpdates.status(row.status()))) return false;
        return id.isEmpty() ? row.amount() == event.path("amount").asLong(-1) : row.id().equals(id);
    }

    private static String transactionReference(JsonNode data) {
        String documented = data.path("transaction_reference").asText("");
        return documented.isEmpty() ? data.path("transaction").path("reference").asText("") : documented;
    }

    private static ApiStatusException retry(String reason) {
        LOG.warn("Refund event left for Paystack to resend: {}", reason);
        return new ApiStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Refund is not ready to record");
    }
}
