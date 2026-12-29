package com.geezee.api.payments.service;

import com.geezee.api.notifications.service.TransactionalEmailService;
import com.geezee.api.orders.domain.OrderRows.Order;
import com.geezee.api.orders.repository.OrderRepository;
import com.geezee.api.orders.service.OrdersService;
import com.geezee.api.web.ApiTime;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Service;

@Service
public class RefundNotificationService {
    private final TransactionalEmailService email;
    private final OrderRepository orders;

    public RefundNotificationService(TransactionalEmailService email, OrderRepository orders) {
        this.email = email;
        this.orders = orders;
    }

    public void refundProcessed(String orderId, int netRefundKobo) {
        Order order = orders.find(orderId);
        if (order == null) return;
        var formatter = new java.text.DecimalFormat("#,##0.##", java.text.DecimalFormatSymbols.getInstance(Locale.US));
        email.sendTemplateSafe("refund_processed", order.customerEmail(), Map.of(
                "greeting", OrdersService.greeting(order),
                "orderNumber", OrdersService.orderNumber(orderId),
                "refundFormatted", "₦" + formatter.format(netRefundKobo / 100.0),
                "processedAt", ApiTime.iso(java.time.Instant.now()).substring(0, 10)));
    }
}