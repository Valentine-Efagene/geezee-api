package com.geezee.api.deliveries.web;

import com.geezee.api.auth.domain.SessionUser;
import com.geezee.api.deliveries.service.DeliveriesService;
import com.geezee.api.deliveries.web.DeliveryResponses.*;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
class AdminDeliveriesController {
    private final DeliveriesService deliveries;
    AdminDeliveriesController(DeliveriesService deliveries) { this.deliveries = deliveries; }

    @GetMapping("/admin/deliveries")
    List<Listed> list(@RequestParam(defaultValue = "false") boolean done) { return deliveries.list(done); }

    @PutMapping("/admin/orders/{orderId}/delivery")
    Saved update(@PathVariable String orderId, @Valid @RequestBody DeliveryUpdateRequest body,
                 @AuthenticationPrincipal SessionUser user) {
        return deliveries.update(orderId, body.update(), user.id());
    }

    /** Replaces the rider's link. The customer's code stays the same. */
    @PostMapping("/admin/orders/{orderId}/delivery/rider-link")
    RiderLinkChanged newRiderLink(@PathVariable String orderId) { return deliveries.newRiderLink(orderId); }

    @DeleteMapping("/admin/orders/{orderId}/delivery/rider-link")
    RiderLinkChanged revokeRiderLink(@PathVariable String orderId) { return deliveries.revokeRiderLink(orderId); }

    /** For mistakes: skips the usual order of statuses, but needs a reason. */
    @PostMapping("/admin/orders/{orderId}/delivery/correction")
    Saved correct(@PathVariable String orderId, @Valid @RequestBody DeliveryCorrectionRequest body,
                  @AuthenticationPrincipal SessionUser user) {
        return deliveries.correct(orderId, body.correction(), user.id());
    }
}
