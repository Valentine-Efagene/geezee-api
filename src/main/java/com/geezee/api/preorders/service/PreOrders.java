package com.geezee.api.preorders.service;

import com.geezee.api.orders.domain.OrderRows.Order;
import com.geezee.api.orders.domain.OrderRows.Variant;
import com.geezee.api.preorders.repository.PreOrderRepository;
import com.geezee.api.preorders.repository.PreOrderRepository.Wanted;
import com.geezee.api.web.NotFoundException;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.TreeSet;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Everywhere stock goes up, it goes through here, so people who pre-ordered get their piece before it is on sale.
 * Options are always locked in the order of their ids, as at checkout.
 */
@Service
public class PreOrders {
    private final PreOrderRepository rows;

    public PreOrders(PreOrderRepository rows) { this.rows = rows; }

    /** A piece the shop does not have yet: sold out, or coming soon. */
    public static boolean outOfReach(Variant v) {
        return v.priceKobo() > 0 && ("coming_soon".equals(v.productStatus()) || "published".equals(v.productStatus()) && v.stock() <= 0);
    }

    /** Shares out the stock of these options, longest-waiting first. Returns how many pieces went to pre-orders. */
    @Transactional
    public int allocate(Collection<String> variants) {
        int given = 0;
        for (var variant : new TreeSet<>(variants)) {
            var stock = rows.lockStock(variant);
            for (int left = stock == null ? 0 : stock; left > 0 && rows.giveNext(variant); left--) {
                rows.changeStock(variant, -1);
                given++;
            }
        }
        return given;
    }

    /** For an order that is waiting again, or whose first payment is in. */
    public void allocateFor(String orderId) { allocate(rows.variants(orderId)); }

    /** Puts back what a cancelled order holds, then passes it on. Call it once the order is marked as cancelled. */
    @Transactional
    public void release(String orderId) {
        var variants = rows.variants(orderId);
        // Before reading what it holds, so a piece being given to it right now is counted.
        variants.forEach(rows::lockStock);
        for (var held : rows.allocated(orderId)) rows.changeStock(held.variantId(), held.quantity());
        rows.takeBack(orderId);
        allocate(variants);
    }

    public record Arrived(int toPreOrders, int onSale) {}

    @Transactional
    public Arrived stockArrived(String variant, int quantity) {
        if (rows.lockStock(variant) == null) throw new NotFoundException("Option not found");
        rows.changeStock(variant, quantity);
        int given = allocate(List.of(variant));
        return new Arrived(given, quantity - given);
    }

    public List<Wanted> wanted() { return rows.wanted(); }

    public int slots() { return rows.slots(); }

    public boolean waiting(Order order) { return preOrder(order) && rows.waiting(order.id()); }

    /** When it could be sent: paid for and in the shop. Null until then. */
    public Instant readyAt(Order order) {
        if (!preOrder(order) || order.paidAt() == null) return order.paidAt();
        if (rows.waiting(order.id())) return null;
        var arrived = rows.arrivedAt(order.id());
        return arrived.isAfter(order.paidAt()) ? arrived : order.paidAt();
    }

    private static boolean preOrder(Order order) { return "preorder".equals(order.plan().kind()); }
}
