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
import com.geezee.api.orders.repository.OrderRepository;
import com.geezee.api.payments.repository.RefundRepository;
import com.geezee.api.payments.service.RefundService;
import com.geezee.api.web.ApiStatusException;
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
    private final OrdersService orders;
    private final OrderRepository rows;
    private final CancellationRepository cancellations;
    private final DeliveryRepository deliveries;
    private final RefundService refunds;
    private final RefundRepository refundRows;
    private final LedgerService ledger;
    private final TransactionalEmailService email;
    private final GeezeeProperties config;
    private final TransactionTemplate tx;
    private final OrderLinks links;

    public CancellationService(OrdersService orders, OrderRepository rows, CancellationRepository cancellations,
            DeliveryRepository deliveries, RefundService refunds, RefundRepository refundRows, LedgerService ledger,
            TransactionalEmailService email, GeezeeProperties config, TransactionTemplate tx, OrderLinks links) {
        this.orders = orders; this.rows = rows; this.cancellations = cancellations; this.deliveries = deliveries;
        this.refunds = refunds; this.refundRows = refundRows; this.ledger = ledger;
        this.email = email; this.config = config; this.tx = tx; this.links = links;
    }

    public void cancel(String id, String token, SessionUser user, String reason) {
        var order = orders.requireBuyer(id, token, user);
        if ("cancelled".equals(order.status())) throw conflict("This order is already cancelled");
        if ("placed".equals(order.status())) {
            if (!orders.cancelUnpaid(order))
                throw conflict("Your payment for this order has just arrived. Reload the page to see its status");
            return;
        }
        String why = reason == null || reason.isBlank() ? null : reason.trim();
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

    /** The refund goes first: if Paystack turns it down, the request stays open and can be approved again. */
    public void decide(String id, boolean approve, String note, String actor) {
        var request = cancellations.find(id);
        if (request == null) throw new NotFoundException("This order has no cancellation request");
        if (!request.open()) throw conflict("This request was already " + request.status());
        String message = note == null || note.isBlank() ? null : note.trim();
        if (approve) refundRemainder(id, actor);
        tx.executeWithoutResult(t -> {
            rows.lock(id);
            if (!cancellations.decide(id, approve ? "approved" : "declined", message, actor))
                throw conflict("This request was already decided");
            if (approve) for (var item : rows.quantitiesToRestock(id)) rows.restock(item);
        });
        tellCustomer(rows.find(id), approve ? "Your order has been cancelled" : "We could not cancel your order",
                approve ? "Your refund is on its way. We will email you when it has been processed."
                        : "Your order is going ahead as planned.", message);
    }

    private void refundRemainder(String id, String actor) {
        var order = rows.find(id);
        // The money may already be on its way back: from the refunds page, or an approval that was cut short.
        if (refundRows.committed(id) >= order.totalKobo()) return;
        var left = ledger.context(id);
        var sent = refunds.create(new RefundCommand(id, left.productRemainingKobo(), left.shippingRemainingKobo(), null, null,
                "Cancelled by the customer", null), actor);
        if ("failed".equals(sent.status()))
            throw new ApiStatusException(HttpStatus.BAD_GATEWAY, "Paystack could not complete the refund. Try again");
    }

    private boolean stillInShop(String id) { return canStillCancel(deliveries.find(id) == null ? null : deliveries.find(id).status()); }

    static boolean canStillCancel(DeliveryStatus status) {
        return status == null || List.of(DeliveryStatus.PREPARING, DeliveryStatus.READY_FOR_PICKUP, DeliveryStatus.RETURNED_TO_STORE).contains(status);
    }

    private void tellCustomer(Order order, String headline, String message, String note) {
        email.sendTemplateSafe("cancellation_update", order.customerEmail(), Map.of("greeting", OrdersService.greeting(order),
                "orderNumber", OrdersService.orderNumber(order.id()), "statusHeadline", headline, "message", message,
                "note", note == null ? "" : note, "trackingUrl", links.trackingUrl(order)));
    }

    private static ApiStatusException conflict(String message) { return new ApiStatusException(HttpStatus.CONFLICT, message); }
}
