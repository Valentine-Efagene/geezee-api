package com.geezee.api.admin.orders.web;

import com.geezee.api.admin.orders.service.AdminOrdersService;
import com.geezee.api.admin.orders.web.AdminOrderResponses.*;
import com.geezee.api.ledger.service.LedgerService;
import com.geezee.api.ledger.web.LedgerResponses.RefundContext;
import com.geezee.api.auth.domain.SessionUser;
import com.geezee.api.orders.service.CancellationService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/admin/orders")
class AdminOrdersController {
    private final AdminOrdersService orders;
    private final LedgerService ledger;
    private final CancellationService cancellations;
    AdminOrdersController(AdminOrdersService orders, LedgerService ledger, CancellationService cancellations) {
        this.orders = orders; this.ledger = ledger; this.cancellations = cancellations;
    }

    @GetMapping List<Paid> paid() { return orders.paid(); }
    @GetMapping("/part-paid") List<PartPaid> partPaid() { return orders.partPaid(); }
    @GetMapping("/{orderId}") Details details(@PathVariable String orderId) { return orders.details(orderId); }
    @GetMapping("/{orderId}/refund-context") RefundContext context(@PathVariable String orderId) { return ledger.context(orderId); }

    /** Approving refunds what is left on the order and puts its pieces back on sale. */
    @PostMapping("/{orderId}/cancellation")
    Details decide(@PathVariable String orderId, @Valid @RequestBody CancellationDecisionRequest body, @AuthenticationPrincipal SessionUser user) {
        cancellations.decide(orderId, body.approve(), body.note(), user.id());
        return orders.details(orderId);
    }

    /** Before it is sent out. An unpaid order's pieces are let go; a paid one is also refunded. */
    @PostMapping("/{orderId}/cancel")
    Details cancel(@PathVariable String orderId, @Valid @RequestBody ShopCancellationRequest body, @AuthenticationPrincipal SessionUser user) {
        cancellations.cancelByShop(orderId, body.reason(), body.note(), user.id());
        return orders.details(orderId);
    }
}
