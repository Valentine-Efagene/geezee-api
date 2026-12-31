package com.geezee.api.preorders.web;

import com.geezee.api.orders.service.ArrivalEmails;
import com.geezee.api.preorders.repository.PreOrderRepository.Wanted;
import com.geezee.api.preorders.service.PreOrders;
import com.geezee.api.preorders.service.PreOrders.Arrived;
import com.geezee.api.web.ApiTime;
import com.geezee.api.web.RequestFields.Int;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/admin/to-stock")
class AdminPreOrdersController {
    private final PreOrders preOrders;
    private final ArrivalEmails emails;
    AdminPreOrdersController(PreOrders preOrders, ArrivalEmails emails) { this.preOrders = preOrders; this.emails = emails; }

    record StockArrivedRequest(@Int @NotNull @Min(1) @Max(10000) Integer quantity) {}

    /** {@code slots} are the people waiting; {@code fullyPaid} of them owe nothing more. */
    record ToStock(String variantId, String productId, String productName, boolean comingSoon, String variantLabel, String imageUrl,
            int slots, int fullyPaid, long paidKobo, long outstandingKobo, String waitingSince) {
        static ToStock from(Wanted w) {
            return new ToStock(w.variantId(), w.productId(), w.productName(), "coming_soon".equals(w.productStatus()), w.variantLabel(), w.imageUrl(),
                    w.slots(), w.fullyPaid(), w.paidKobo(), w.outstandingKobo(), ApiTime.iso(w.oldest()));
        }
    }

    @GetMapping List<ToStock> list() { return preOrders.wanted().stream().map(ToStock::from).toList(); }

    /** The pieces go to the people waiting first. The rest go on sale. */
    @PostMapping("/{variantId}/arrived")
    Arrived arrived(@PathVariable String variantId, @Valid @RequestBody StockArrivedRequest body) {
        var result = preOrders.stockArrived(variantId, body.quantity());
        emails.sendAfterStocking();
        return result;
    }
}
