package com.geezee.api.orders.service;

import com.geezee.api.notifications.service.TransactionalEmailService;
import com.geezee.api.orders.repository.OrderRepository;
import com.geezee.api.preorders.repository.PreOrderRepository;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** Tells people that the piece they pre-ordered is here. Some are sent when stock is added, the rest as people browse. */
@Service
public class ArrivalEmails {
    private static final Logger LOG = LoggerFactory.getLogger(ArrivalEmails.class);
    private static final int WHILE_BROWSING = 3, AFTER_STOCKING = 40;
    private final PreOrderRepository preOrders;
    private final OrderRepository orders;
    private final OrderPlans plans;
    private final OrderLinks links;
    private final TransactionalEmailService email;

    public ArrivalEmails(PreOrderRepository preOrders, OrderRepository orders, OrderPlans plans, OrderLinks links, TransactionalEmailService email) {
        this.preOrders = preOrders; this.orders = orders; this.plans = plans; this.links = links; this.email = email;
    }

    void sendSome() { send(WHILE_BROWSING); }

    /** Never a reason for saving stock to fail. */
    public void sendAfterStocking() {
        try { send(AFTER_STOCKING); }
        catch (RuntimeException ex) { LOG.warn("Could not send pre-order arrival emails", ex); }
    }

    private void send(int limit) {
        for (var id : preOrders.takeArrived(limit)) {
            var order = orders.find(id);
            var plan = plans.view(order);
            boolean owes = plan != null && plan.nextAmountKobo() != null;
            email.sendTemplateSafe("preorder_arrived", order.customerEmail(), Map.of("greeting", OrdersService.greeting(order),
                    "orderNumber", OrdersService.orderNumber(id), "orderItems", OrdersService.itemNames(orders.items(id)),
                    "message", !owes ? order.pickup() ? "It is fully paid. We will email you when you can collect it."
                                    : "It is fully paid, so we are getting it ready to send."
                            : "We are holding it for you. Pay the " + OrdersService.naira(plan.outstandingKobo())
                                    + " that is left and we will " + (order.pickup() ? "have it ready to collect." : "send it."),
                    "trackingUrl", links.trackingUrl(order)));
        }
    }
}
