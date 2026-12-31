package com.geezee.api.orders.service;

import com.geezee.api.admin.finance.domain.RefundCommand;
import com.geezee.api.auth.domain.SessionUser;
import com.geezee.api.config.GeezeeProperties;
import com.geezee.api.deliveries.domain.DeliveryStatus;
import com.geezee.api.deliveries.repository.DeliveryRepository;
import com.geezee.api.ledger.service.LedgerService;
import com.geezee.api.notifications.service.TransactionalEmailService;
import com.geezee.api.orders.domain.OrderRows.Order;
import com.geezee.api.orders.repository.CancellationRepository;
import com.geezee.api.orders.repository.OrderPaymentRepository;
import com.geezee.api.orders.repository.OrderRepository;
import com.geezee.api.orders.web.OrderResponses.CancellationTerms;
import com.geezee.api.payments.repository.RefundRepository;
import com.geezee.api.payments.service.RefundService;
import com.geezee.api.preorders.service.PreOrders;
import com.geezee.api.web.ApiStatusException;
import com.geezee.api.web.BadRequestException;
import com.geezee.api.web.NotFoundException;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * An unpaid order is cancelled at once. A paid one waits for the shop: the parcel may already be with a courier that
 * nobody has recorded yet, and Paystack can leave a refund unfinished, so a person decides before money goes back.
 */
@Service
public class CancellationService {
    private static final String CANCELLED = "Your order has been cancelled";
    private static final String PARTLY_SENT = "Only part of the refund was sent. Approve the cancellation below to send the rest";
    private final OrdersService orders;
    private final OrderRepository rows;
    private final CancellationRepository cancellations;
    private final DeliveryRepository deliveries;
    private final RefundService refunds;
    private final RefundRepository refundRows;
    private final LedgerService ledger;
    private final OrderPaymentRepository payments;
    private final OrderPlans plans;
    private final PreOrders preOrders;
    private final TransactionalEmailService email;
    private final GeezeeProperties config;
    private final TransactionTemplate tx;
    private final OrderLinks links;

    public CancellationService(OrdersService orders, OrderRepository rows, CancellationRepository cancellations,
            DeliveryRepository deliveries, RefundService refunds, RefundRepository refundRows, LedgerService ledger,
            TransactionalEmailService email, GeezeeProperties config, TransactionTemplate tx, OrderLinks links,
            OrderPaymentRepository payments, OrderPlans plans, PreOrders preOrders) {
        this.orders = orders; this.rows = rows; this.cancellations = cancellations; this.deliveries = deliveries;
        this.refunds = refunds; this.refundRows = refundRows; this.ledger = ledger;
        this.email = email; this.config = config; this.tx = tx; this.links = links;
        this.payments = payments; this.plans = plans; this.preOrders = preOrders;
    }

    public void cancel(String id, String token, SessionUser user, String reason) {
        var order = orders.requireBuyer(id, token, user);
        if ("cancelled".equals(order.status())) throw conflict("This order is already cancelled");
        if ("placed".equals(order.status())) {
            if (!orders.cancelUnpaid(order))
                throw conflict("Your payment for this order has just arrived. Reload the page to see its status");
            return;
        }
        String why = trimmed(reason);
        tx.executeWithoutResult(t -> {
            rows.lock(id);
            if (!stillInShop(id)) throw conflict("This order has already been sent out, so it can no longer be cancelled");
            if (refundRows.committed(id) >= order.totalKobo()) throw conflict("This order has already been refunded");
            if (!cancellations.request(id, why)) throw conflict("You have already asked to cancel this order");
        });
        tellCustomer(order, "We have your request to cancel", "We will check it and email you our answer.", null);
        var variables = Map.of("orderNumber", OrdersService.orderNumber(id), "customerName", order.customerName(),
                "totalFormatted", OrdersService.naira(order.totalKobo()), "reason", why == null ? "None given" : why,
                "orderUrl", config.storeUrl() + "/admin/orders/" + id);
        for (String to : orders.ownerEmails()) email.sendTemplateSafe("cancellation_request", to, variables);
    }

    /**
     * The shop cancels without being asked. While the refund is being sent the order cannot go out; if it fails, nothing
     * has changed.
     */
    public void cancelByShop(String id, String reason, String note, String actor) {
        if (reason.isBlank()) throw new BadRequestException("Add a reason for cancelling");
        var order = rows.find(id);
        if (order == null) throw new NotFoundException("Order not found");
        if ("cancelled".equals(order.status())) throw conflict("This order is already cancelled");
        String why = reason.trim(), message = trimmed(note);
        if ("placed".equals(order.status())) {
            if (!orders.cancelUnpaid(order, () -> cancellations.unpaidByShop(id, why, message, actor)))
                throw conflict("The payment for this order has just arrived. Reload the page, then cancel it to refund the customer");
            tellCustomer(order, CANCELLED, "It was not paid for, so there is nothing to refund.", message);
            return;
        }
        tx.executeWithoutResult(t -> {
            rows.lock(id);
            if (!stillInShop(id)) throw conflict("This order has already been sent out, so it can no longer be cancelled");
            if (!cancellations.startByShop(id, why, actor)) throw conflict(cancellations.find(id).approved()
                    ? "This order is already cancelled" : "A cancellation is already waiting for this order. Approve or decline that instead");
        });
        long before = refundRows.committed(id);
        try { refundRemainder(id, false, actor, "Cancelled by the shop"); }
        catch (RuntimeException ex) {
            // One payment of several may have gone back, and then the order cannot carry on.
            if (!order.plan().full() && refundRows.committed(id) > before) throw conflict(PARTLY_SENT);
            tx.executeWithoutResult(t -> { cancellations.dropByShop(id); carryOn(id); });
            throw ex;
        }
        finish(id, message, actor);
    }

    public boolean canCancelByShop(Order order) {
        if (!List.of("paid", "part_paid").contains(order.status())) return "placed".equals(order.status());
        var cancellation = cancellations.find(order.id());
        return stillInShop(order.id()) && (cancellation == null || "declined".equals(cancellation.status()));
    }

    /** The refund goes first: if Paystack turns it down, the request stays open and can be approved again. */
    public void decide(String id, boolean approve, String note, String actor) {
        var request = cancellations.find(id);
        if (request == null) throw new NotFoundException("This order has no cancellation request");
        if (!request.open()) throw conflict("This request was already " + request.status());
        String message = trimmed(note);
        if (approve) {
            refundRemainder(id, !request.byShop(), actor, request.byShop() ? "Cancelled by the shop" : "Cancelled by the customer");
            finish(id, message, actor);
            return;
        }
        var order = rows.find(id);
        if ("cancelled".equals(order.status())) throw conflict("This order is already cancelled. Approve this to send back the payment that came in later");
        if (!order.plan().full() && refundRows.committed(id) > 0) throw conflict("Part of the refund was already sent, so finish cancelling this order");
        if (request.byShop()) {
            // The customer was never told, so there is nothing to take back.
            if (refundRows.committed(id) >= rows.find(id).totalKobo()) throw conflict("The refund was already sent, so finish cancelling this order");
            tx.executeWithoutResult(t -> { cancellations.dropByShop(id); carryOn(id); });
            return;
        }
        tx.executeWithoutResult(t -> {
            if (!cancellations.decide(id, "declined", message, actor)) throw conflict("This request was already decided");
            carryOn(id);
        });
        tellCustomer(rows.find(id), "We could not cancel your order", "Your order is going ahead as planned.", message);
    }

    private void finish(String id, String note, String actor) {
        tx.executeWithoutResult(t -> {
            var order = rows.lock(id);
            if (!cancellations.decide(id, "approved", note, actor)) throw conflict("This request was already decided");
            // Already cancelled means only a later payment was sent back.
            if ("cancelled".equals(order.status())) return;
            if ("part_paid".equals(order.status())) rows.cancel(id);
            preOrders.release(id);
            if (!"part_paid".equals(order.status())) return;
            var fee = order.plan().cancellationFeeKobo();
            if (fee != null) ledger.postCancellationFee(id, fee);
        });
        tellCustomer(rows.find(id), CANCELLED, refundMessage(rows.find(id)), note);
    }

    /** The order is going ahead after all. A pre-order that was passed over meanwhile takes what has come in. */
    private void carryOn(String id) {
        rows.setCancellationFee(id, null);
        preOrders.allocateFor(id);
    }

    private static String trimmed(String text) { return text == null || text.isBlank() ? null : text.trim(); }

    private String refundMessage(Order order) {
        var fee = order.plan().cancellationFeeKobo();
        if (fee == null || fee == 0) return "Your refund is on its way. We will email you when it has been processed.";
        long back = refundRows.committed(order.id());
        return back == 0 ? "The cancellation fee of " + OrdersService.naira(fee) + " covers what you had paid, so there is nothing to refund."
                : "Your refund of " + OrdersService.naira(back) + " is on its way, after a cancellation fee of " + OrdersService.naira(fee)
                        + ". We will email you when it has been processed.";
    }

    /** What cancelling a part-paid order now would keep and give back. Null for any other order. */
    public CancellationTerms terms(Order order) {
        if (!"part_paid".equals(order.status())) return null;
        var open = cancellations.find(order.id());
        int fee = plans.fee(order, open != null && open.open() && !open.byShop());
        return new CancellationTerms(fee, (int) (payments.paidTotal(order.id()) - fee - refundRows.committed(order.id())));
    }

    private void refundRemainder(String id, boolean byCustomer, String actor, String note) {
        var order = rows.find(id);
        if (ledger.holdsDeposit(id)) {
            int fee = plans.fee(order, byCustomer);
            // Fixed before any money moves, so trying again after a failure keeps the same amount.
            rows.setCancellationFee(id, fee);
            refunds.returnDeposits(order, fee, actor, note);
            return;
        }
        // The money may already be on its way back: from the refunds page, or an approval that was cut short.
        if (refundRows.committed(id) >= order.totalKobo()) return;
        var left = ledger.context(id);
        var sent = refunds.create(new RefundCommand(id, left.productRemainingKobo(), left.shippingRemainingKobo(), null, null,
                note, null), actor);
        if ("failed".equals(sent.status()))
            throw new ApiStatusException(HttpStatus.BAD_GATEWAY, "Paystack could not complete the refund. Try again");
    }

    private boolean stillInShop(String id) { return canStillCancel(deliveries.find(id) == null ? null : deliveries.find(id).status()); }

    static boolean canStillCancel(DeliveryStatus status) {
        return status == null || List.of(DeliveryStatus.PREPARING, DeliveryStatus.READY_FOR_PICKUP, DeliveryStatus.RETURNED_TO_STORE).contains(status);
    }

    private void tellCustomer(Order order, String headline, String message, String note) {
        if (order.customerEmail() == null || order.customerEmail().isBlank()) return;
        email.sendTemplateSafe("cancellation_update", order.customerEmail(), Map.of("greeting", OrdersService.greeting(order),
                "orderNumber", OrdersService.orderNumber(order.id()), "statusHeadline", headline, "message", message,
                "note", note == null ? "" : note, "trackingUrl", links.trackingUrl(order)));
    }

    private static ApiStatusException conflict(String message) { return new ApiStatusException(HttpStatus.CONFLICT, message); }
}
