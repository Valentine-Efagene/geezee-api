package com.geezee.api.orders.web;

import com.geezee.api.auth.domain.SessionUser;
import com.geezee.api.orders.service.OrdersService;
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
    OrdersController(OrdersService orders, UnpaidOrders unpaid) { this.orders = orders; this.unpaid = unpaid; }

    @PostMapping("/checkout")
    @ResponseStatus(HttpStatus.CREATED)
    Checkout checkout(@Valid @RequestBody CheckoutRequest body, @AuthenticationPrincipal SessionUser user) {
        unpaid.release();
        return orders.checkout(body.command(), user);
    }

    @PostMapping("/orders/{id}/payment")
    @ResponseStatus(HttpStatus.CREATED)
    Payment payment(@PathVariable String id, @Valid @RequestBody StartPaymentRequest body) {
        return orders.startPayment(id, body.paymentAccessToken());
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
