package com.geezee.api.orders.service;

import com.geezee.api.notifications.service.TransactionalEmailService;
import com.geezee.api.orders.repository.OrderPaymentRepository;
import com.geezee.api.orders.repository.OrderRepository;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Service;

/** Emails people about their next payment: 3 days before, on the day, and once it is late. Runs as people browse, like {@link UnpaidOrders}. */
@Service
public class PaymentReminders {
    private static final int WHILE_BROWSING = 3;
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.UK);
    private final OrderPaymentRepository payments;
    private final OrderRepository orders;
    private final OrderPlans plans;
    private final OrderLinks links;
    private final TransactionalEmailService email;

    public PaymentReminders(OrderPaymentRepository payments, OrderRepository orders, OrderPlans plans, OrderLinks links, TransactionalEmailService email) {
        this.payments = payments; this.orders = orders; this.plans = plans; this.links = links; this.email = email;
    }

    public void sendSome() {
        for (var due : payments.takeReminders(WHILE_BROWSING)) {
            var order = orders.find(due.orderId());
            var plan = plans.view(order);
            if (plan == null || plan.nextAmountKobo() == null) continue;
            String day = day(plan.nextDueOn()), amount = OrdersService.naira(plan.nextAmountKobo());
            String headline = switch (due.stage()) {
                case 1 -> amount + " is due on " + day;
                case 2 -> amount + " is due today";
                default -> "Your payment of " + amount + " is late";
            };
            email.sendTemplateSafe("payment_reminder", order.customerEmail(), Map.of("greeting", OrdersService.greeting(order),
                    "orderNumber", OrdersService.orderNumber(order.id()), "statusHeadline", headline, "dueDate", day,
                    "amountFormatted", amount, "paidFormatted", OrdersService.naira(plan.paidKobo()),
                    "outstandingFormatted", OrdersService.naira(plan.outstandingKobo()), "trackingUrl", links.trackingUrl(order)));
        }
    }

    static String day(String date) { return DAY.format(LocalDate.parse(date)); }
}
