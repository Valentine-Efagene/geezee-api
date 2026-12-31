package com.geezee.api.payments.service;

import com.geezee.api.admin.finance.domain.RefundCommand;
import com.geezee.api.ledger.service.LedgerService;
import com.geezee.api.ledger.web.LedgerResponses.AdminRefundResult;
import com.geezee.api.orders.domain.OrderRows.Order;
import com.geezee.api.orders.repository.OrderPaymentRepository;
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
import java.util.ArrayList;
import java.util.List;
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
    private final OrderPaymentRepository payments;
    private final RefundUpdates updates;
    private final TransactionTemplate tx;

    public RefundService(LedgerService ledger, PaystackClient paystack, RefundRepository refunds, OrderRepository orders,
            OrderPaymentRepository payments, RefundUpdates updates, TransactionTemplate tx) {
        this.ledger = ledger;
        this.paystack = paystack;
        this.refunds = refunds;
        this.orders = orders;
        this.payments = payments;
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
        var ids = tx.execute(t -> insert(body.orderId(), split(body), actor, body.note()));
        return sendAll(ids, order);
    }

    /**
     * Gives back what was paid on an order that never became a sale, less {@code keepKobo}. Counts what is already on its
     * way, so it can be repeated until every payment has been sent back.
     */
    public void returnDeposits(Order order, int keepKobo, String actor, String note) {
        paystack.ensureConfigured();
        settleUnconfirmed(order.id());
        var ids = tx.execute(t -> {
            orders.lock(order.id());
            long owed = payments.paidTotal(order.id()) - (long) keepKobo - refunds.committed(order.id());
            if (owed <= 0) return List.<String>of();
            int amount = Math.toIntExact(owed);
            return insert(order.id(), new RefundSplit(amount, 0, 0, amount, "none", null), actor, note);
        });
        if (!ids.isEmpty()) sendAll(ids, order);
    }

    /** Paystack refunds one payment at a time, so this saves a refund for each payment it takes, newest first. */
    private List<String> insert(String orderId, RefundSplit split, String actor, String note) {
        var paid = payments.paid(orderId).stream().filter(p -> p.transaction() != null).toList();
        if (paid.isEmpty()) throw new BadRequestException("This order has no Paystack payment to refund");
        var ids = new ArrayList<String>();
        int left = split.netRefundKobo(), product = split.productRefundKobo();
        for (int i = 0; i < paid.size() && left > 0; i++) {
            var payment = paid.get(i);
            // The last one takes the rest, so Paystack has the final say if a payment was already refunded elsewhere.
            int amount = i == paid.size() - 1 ? left
                    : (int) Math.min(left, Math.max(0, payment.amountKobo() - refunds.committedOf(payment.id())));
            if (amount == 0) continue;
            int ofProduct = Math.min(amount, product);
            boolean first = ids.isEmpty();
            String id = UUID.randomUUID().toString();
            refunds.insert(new RefundRecord(id, orderId, ofProduct, amount - ofProduct, first ? split.withheldProductKobo() : 0,
                    first ? split.deductionKind() : "none", first ? split.deductionValue() : null, null, actor, trimmed(note),
                    "paystack", "pending", amount, null, null, payment.id()));
            ids.add(id);
            left -= amount;
            product -= ofProduct;
        }
        return ids;
    }

    /** One that fails, for any reason, does not stop the others. The first failure is reported once all have been tried. */
    private AdminRefundResult sendAll(List<String> ids, Order order) {
        RuntimeException refused = null;
        for (var id : ids) {
            try { send(refunds.findById(id).orElseThrow(), order); }
            catch (RuntimeException ex) { if (refused == null) refused = ex; }
        }
        if (refused != null) throw refused;
        var saved = ids.stream().map(id -> refunds.findById(id).orElseThrow()).toList();
        var shown = saved.stream().filter(r -> "failed".equals(r.status())).findFirst()
                .or(() -> saved.stream().filter(r -> !"processed".equals(r.status())).findFirst()).orElse(saved.get(0));
        return new AdminRefundResult(shown.id(), "paystack", shown.status(), saved.stream().mapToInt(RefundRecord::productRefundKobo).sum(),
                saved.stream().mapToInt(RefundRecord::shippingRefundKobo).sum(), saved.stream().mapToInt(RefundRecord::withheldProductKobo).sum(),
                saved.stream().mapToInt(RefundRecord::netRefundKobo).sum(), shown.paystackRefundId());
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
        String transaction = payments.paid(order.id()).stream().filter(p -> p.id().equals(refund.paymentId())).findFirst().orElseThrow().transaction();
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
        refunds.findUnconfirmed(orderId).stream().filter(refund -> refunds.olderThan(refund.id(), UNCONFIRMED_MINUTES)).forEach(refund -> {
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

    private String resolveMethod(String requested, Order order) {
        if (requested != null && !requested.isBlank()) {
            String normalized = requested.trim().toLowerCase(Locale.ROOT);
            if ("paystack".equals(normalized) || "manual_transfer".equals(normalized)) return normalized;
            throw new BadRequestException("Invalid refund method");
        }
        if (order == null || !"paid".equals(order.status())) throw new BadRequestException("Order not found or not paid");
        if (payments.paid(order.id()).stream().anyMatch(p -> p.transaction() != null)) return "paystack";
        return "manual_transfer";
    }

    private static String trimmed(String note) { return note == null || note.isBlank() ? null : note.trim(); }
}