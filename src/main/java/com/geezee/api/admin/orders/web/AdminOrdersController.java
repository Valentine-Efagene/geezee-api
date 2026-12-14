package com.geezee.api.admin.orders.web;

import com.geezee.api.admin.orders.service.AdminOrdersService;
import com.geezee.api.admin.orders.web.AdminOrderResponses.*;
import com.geezee.api.ledger.service.LedgerService;
import com.geezee.api.ledger.web.LedgerResponses.RefundContext;
import java.util.List;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/admin/orders")
class AdminOrdersController {
    private final AdminOrdersService orders;
    private final LedgerService ledger;
    AdminOrdersController(AdminOrdersService orders, LedgerService ledger) { this.orders = orders; this.ledger = ledger; }

    @GetMapping List<Paid> paid() { return orders.paid(); }
    @GetMapping("/{orderId}") Details details(@PathVariable String orderId) { return orders.details(orderId); }
    @GetMapping("/{orderId}/refund-context") RefundContext context(@PathVariable String orderId) { return ledger.context(orderId); }
}
