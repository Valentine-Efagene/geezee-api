package com.geezee.api.orders.web;

import com.geezee.api.auth.domain.SessionUser;
import com.geezee.api.orders.service.CancellationService;
import com.geezee.api.orders.service.OrdersService;
import com.geezee.api.orders.service.ReceiptService;
import com.geezee.api.orders.service.UnpaidOrders;
import com.geezee.api.orders.web.OrderResponses.*;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
class OrdersController {
    private final OrdersService orders;
    private final UnpaidOrders unpaid;
    private final CancellationService cancellations;
    private final ReceiptService receipts;
    OrdersController(OrdersService orders, UnpaidOrders unpaid, CancellationService cancellations, ReceiptService receipts) {
        this.orders = orders; this.unpaid = unpaid; this.cancellations = cancellations; this.receipts = receipts;
    }

    @PostMapping("/checkout")
    @ResponseStatus(HttpStatus.CREATED)
    Checkout checkout(@Valid @RequestBody CheckoutRequest body, @AuthenticationPrincipal SessionUser user) {
        unpaid.release();
        var previous = body.previous();
        if (previous != null) orders.confirmUnpaid(previous, user);
        return orders.checkout(body.command(), user, previous);
    }

    @PostMapping("/orders/{id}/payment")
    @ResponseStatus(HttpStatus.CREATED)
    Payment payment(@PathVariable String id, @Valid @RequestBody OrderAccessRequest body,
                    @AuthenticationPrincipal SessionUser user) {
        return orders.startPayment(id, body.paymentAccessToken(), user);
    }

    /** Cancels an unpaid order, or asks the shop to cancel a paid one. */
    @PostMapping("/orders/{id}/cancel")
    PublicOrder cancel(@PathVariable String id, @Valid @RequestBody CancelOrderRequest body, @AuthenticationPrincipal SessionUser user) {
        cancellations.cancel(id, body.paymentAccessToken(), user, body.reason());
        return orders.view(id, null, body.paymentAccessToken(), user);
    }

    @PostMapping("/orders/{id}/receipt")
    Receipt receipt(@PathVariable String id, @Valid @RequestBody OrderAccessRequest body, @AuthenticationPrincipal SessionUser user) {
        return receipts.receipt(id, body.paymentAccessToken(), user);
    }

    @GetMapping("/orders/by-reference/{reference}")
    PublicOrder byReference(@PathVariable String reference, @RequestParam(required = false) String phone) {
        return orders.view(reference, phone, null, null);
    }

    @PostMapping("/orders/view")
    PublicOrder view(@Valid @RequestBody ViewOrderRequest body, @AuthenticationPrincipal SessionUser user) {
        return orders.view(body.reference(), body.phone(), body.paymentAccessToken(), user);
    }

    @PostMapping("/orders/track")
    TrackedOrder track(@Valid @RequestBody TrackOrderRequest body, @AuthenticationPrincipal SessionUser user) {
        return orders.track(body.orderNumber(), body.phone(), body.paymentAccessToken(), user);
    }

    @GetMapping("/orders/mine")
    List<PublicOrder> mine(@AuthenticationPrincipal SessionUser user) { return orders.mine(user.id()); }
}
