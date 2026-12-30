package com.geezee.api.payments.service;

import com.geezee.api.admin.finance.domain.RefundCommand;
import com.geezee.api.ledger.service.LedgerService;
import com.geezee.api.ledger.web.LedgerResponses.AdminRefundResult;
import com.geezee.api.orders.domain.OrderRows.Order;
import com.geezee.api.orders.repository.OrderRepository;
import com.geezee.api.orders.service.OrdersService;
import com.geezee.api.payments.domain.RefundRecord;
import com.geezee.api.payments.domain.RefundSplit;
import com.geezee.api.payments.domain.RefundSplitCalculator;
import com.geezee.api.payments.repository.RefundRepository;
import com.geezee.api.payments.service.PaystackClient.PaystackRefundException;
import com.geezee.api.payments.service.PaystackClient.RefundUnconfirmedException;
import com.geezee.api.web.ApiStatusException;
import com.geezee.api.web.BadRequestException;
import java.util.Locale;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class RefundService {
    private static final Logger LOG = LoggerFactory.getLogger(RefundService.class);
    private static final int UNCONFIRMED_MINUTES = 2;

    private final LedgerService ledger;
    private final PaystackClient paystack;
    private final RefundRepository refunds;
    private final OrderRepository orders;
    private final RefundUpdates updates;
    private final TransactionTemplate tx;

    public RefundService(LedgerService ledger, PaystackClient paystack, RefundRepository refunds, OrderRepository orders,
            RefundUpdates updates, TransactionTemplate tx) {
        this.ledger = ledger;
        this.paystack = paystack;
        this.refunds = refunds;
        this.orders = orders;
        this.updates = updates;
        this.tx = tx;
    }

    /** Paystack is called with no transaction open: the refund is saved first, so every outcome leaves a record. */
    public AdminRefundResult create(RefundCommand body, String actor) {
        validateDeductionShape(body);
        var order = orders.find(body.orderId());
        String method = resolveMethod(body.method(), order);
        if ("manual_transfer".equals(method)) {
            settleUnconfirmed(body.orderId());
            var posted = tx.execute(t -> ledger.postRefund(split(body), body.orderId(), actor, body.note()));
            return AdminRefundResult.from(posted, method, "processed");
        }
        paystack.ensureConfigured();
        settleUnconfirmed(body.orderId());
        String refundId = UUID.randomUUID().toString();
        tx.executeWithoutResult(t -> {
            var split = split(body);
            refunds.insert(new RefundRecord(refundId, body.orderId(), split.productRefundKobo(), split.shippingRefundKobo(),
                    split.withheldProductKobo(), split.deductionKind(), split.deductionValue(), null, actor, trimmed(body.note()),
                    method, "pending", split.netRefundKobo(), null, null));
        });
        send(refunds.findById(refundId).orElseThrow(), order);
        var saved = refunds.findById(refundId).orElseThrow();
        return new AdminRefundResult(refundId, method, saved.status(), saved.productRefundKobo(), saved.shippingRefundKobo(),
                saved.withheldProductKobo(), saved.netRefundKobo(), saved.paystackRefundId());
    }

    /** Holds the order, so two refunds cannot both be checked against the same remainder. */
    private RefundSplit split(RefundCommand body) {
        var context = ledger.context(body.orderId(), true);
        if (refunds.hasOpenRefund(body.orderId()))
            throw new BadRequestException("This order already has a refund in progress. If it needs attention, resolve it in Paystack first");
        return RefundSplitCalculator.compute(context.productRemainingKobo(), context.shippingRemainingKobo(),
                body.product(), body.shipping() == null ? 0 : body.shipping(), deductionKind(body), deductionValue(body));
    }

    private void send(RefundRecord refund, Order order) {
        // By id: the order's reference can be for a later payment link than the one that was paid.
        String transaction = order.paystackTransactionId();
        if (transaction == null || transaction.isBlank())
            transaction = order.paystackReference() == null || order.paystackReference().isBlank() ? order.id() : order.paystackReference();
        try {
            var sent = paystack.refund(refund.id(), transaction, refund.netRefundKobo(), refund.note(),
                    "Order " + OrdersService.orderNumber(order.id()));
            updates.apply(refund.id(), sent.id(), RefundUpdates.status(sent.status()), "Paystack could not complete the refund");
        } catch (PaystackRefundException ex) {
            updates.apply(refund.id(), null, "failed", ex.getMessage());
            throw new ApiStatusException(HttpStatus.BAD_REQUEST, ex.getMessage());
        } catch (RefundUnconfirmedException ex) {
            LOG.warn("Paystack did not confirm refund {}", refund.id());
            // Not finding it proves nothing this soon, so it stays pending and blocks another refund.
            try { lookUp(refund); }
            catch (ApiStatusException down) { LOG.warn("Could not look up refund {}", refund.id()); }
        }
    }

    private boolean lookUp(RefundRecord refund) {
        var found = paystack.findRefund(refund.id());
        found.ifPresent(row -> updates.apply(refund.id(), row.id(), RefundUpdates.status(row.status()),
                "Paystack could not complete the refund"));
        return found.isPresent();
    }

    /** Clears an earlier refund that Paystack never received, so it does not block the order for good. */
    private void settleUnconfirmed(String orderId) {
        refunds.findUnconfirmed(orderId).filter(refund -> refunds.olderThan(refund.id(), UNCONFIRMED_MINUTES)).ifPresent(refund -> {
            if (!lookUp(refund)) updates.apply(refund.id(), null, "failed", "Paystack never received this refund");
        });
    }

    private static void validateDeductionShape(RefundCommand body) {
        var product = body.product();
        var shipping = body.shipping();
        var fixed = body.fixed();
        var percent = body.percent();
        if (product != null && (percent != null || fixed != null))
            throw new BadRequestException("Use productRefundKobo or a deduction helper, not both");
        if (percent != null && fixed != null) throw new BadRequestException("Use only one product deduction mode");
        if (product == null && percent == null && fixed == null && (shipping == null || shipping == 0))
            throw new BadRequestException("Specify product refund, deduction, or shipping refund");
    }

    private static String deductionKind(RefundCommand body) {
        if (body.percent() != null) return "percent";
        if (body.fixed() != null) return "fixed";
        return "none";
    }

    private static Number deductionValue(RefundCommand body) {
        if (body.percent() != null) return body.percent();
        if (body.fixed() != null) return body.fixed();
        return null;
    }

    private static String resolveMethod(String requested, Order order) {
        if (requested != null && !requested.isBlank()) {
            String normalized = requested.trim().toLowerCase(Locale.ROOT);
            if ("paystack".equals(normalized) || "manual_transfer".equals(normalized)) return normalized;
            throw new BadRequestException("Invalid refund method");
        }
        if (order == null || !"paid".equals(order.status())) throw new BadRequestException("Order not found or not paid");
        if (order.paystackTransactionId() != null && !order.paystackTransactionId().isBlank()) return "paystack";
        return "manual_transfer";
    }

    private static String trimmed(String note) { return note == null || note.isBlank() ? null : note.trim(); }
}