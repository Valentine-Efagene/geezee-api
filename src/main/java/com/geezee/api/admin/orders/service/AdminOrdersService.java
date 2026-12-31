package com.geezee.api.admin.orders.service;

import com.geezee.api.admin.orders.repository.AdminOrdersRepository;
import com.geezee.api.admin.orders.web.AdminOrderResponses.*;
import com.geezee.api.deliveries.service.DeliveriesService;
import com.geezee.api.ledger.service.LedgerReportingService;
import com.geezee.api.ledger.service.LedgerService;
import com.geezee.api.location.service.DeliveryLocationService;
import com.geezee.api.orders.repository.OrderRepository;
import com.geezee.api.orders.service.CancellationService;
import com.geezee.api.orders.service.OrderPlans;
import com.geezee.api.orders.service.OrdersService;
import com.geezee.api.web.ApiTime;
import com.geezee.api.web.NotFoundException;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

@Service
public class AdminOrdersService {
    private final OrderRepository orders;
    private final AdminOrdersRepository admin;
    private final LedgerService ledger;
    private final DeliveryLocationService locations;
    private final LedgerReportingService reporting;
    private final DeliveriesService deliveries;
    private final OrdersService customers;
    private final CancellationService cancellations;
    private final OrderPlans plans;

    public AdminOrdersService(OrderRepository orders, AdminOrdersRepository admin, LedgerService ledger,
                              DeliveryLocationService locations, LedgerReportingService reporting,
                              DeliveriesService deliveries, OrdersService customers, CancellationService cancellations,
                              OrderPlans plans) {
        this.orders = orders; this.admin = admin; this.ledger = ledger; this.locations = locations; this.reporting = reporting;
        this.deliveries = deliveries; this.customers = customers; this.cancellations = cancellations;
        this.plans = plans;
    }

    public List<Paid> paid() {
        return admin.paid().stream().map(o -> {
            var summary = summary(o.id());
            return new Paid(o.id(), o.customerName(), o.customerEmail(), o.customerPhone(), o.subtotalKobo(),
                    o.deliveryFeeKobo(), o.totalKobo(), ApiTime.iso(o.paidAt()), ApiTime.iso(o.createdAt()),
                    o.productRefundedKobo(), o.shippingRefundedKobo(), o.productRemainingKobo(), o.shippingRemainingKobo(),
                    OrdersService.orderNumber(o.id()), summary, o.productRemainingKobo() + o.shippingRemainingKobo(),
                    refundPaymentStatus(o.productRemainingKobo(), o.shippingRemainingKobo(), o.productRefundedKobo(), o.shippingRefundedKobo()),
                    o.deliveryStatus(), o.restockingKeptKobo());
        }).toList();
    }

    public List<PartPaid> partPaid() {
        return admin.partPaid().stream().map(id -> {
            var o = orders.find(id);
            var plan = plans.view(o);
            return new PartPaid(id, OrdersService.orderNumber(id), o.customerName(), o.customerEmail(), o.customerPhone(), summary(id),
                    plan.name(), plan.kind(), o.totalKobo(), plan.paidKobo(), plan.outstandingKobo(), plan.nextAmountKobo(), plan.nextDueOn(),
                    plan.late(), plan.lapsed(), ApiTime.iso(o.createdAt()), !plan.canPay());
        }).toList();
    }

    private String summary(String id) {
        return orders.items(id).stream().map(i -> i.productName() + " — " + i.variantLabel() + " × " + i.quantity()).collect(Collectors.joining("; "));
    }

    public Details details(String id) {
        var o = orders.find(id);
        if (o == null) throw new NotFoundException("Order not found");
        boolean paid = "paid".equals(o.status());
        var delivery = OrdersService.delivery(locations.find(o.deliveryLocationId()));
        var items = orders.items(id).stream().map(i -> new Line(i.productName(), i.variantLabel(), i.quantity(),
                i.unitPriceKobo(), (long) i.quantity() * i.unitPriceKobo(), i.colour(), i.imageUrl(), i.listPriceKobo())).toList();
        var refunds = admin.refunds(id).stream().map(r -> new Refund(r.id(), r.productRefundKobo(), r.shippingRefundKobo(),
                r.withheldProductKobo(), r.netRefundKobo(), r.method(), r.status(), r.paystackRefundId(), r.note(),
                ApiTime.iso(r.createdAt()), ApiTime.iso(r.processedAt()), r.restockingKeptKobo())).toList();
        Caps caps = null;
        String refundStatus = null;
        if (paid) {
            var context = ledger.context(id);
            caps = new Caps(context.productRefundedKobo(), context.shippingRefundedKobo(),
                    context.productRemainingKobo(), context.shippingRemainingKobo());
            refundStatus = refundPaymentStatus(context.productRemainingKobo(), context.shippingRemainingKobo(),
                    context.productRefundedKobo(), context.shippingRefundedKobo());
        }
        return new Details(id, o.customerName(), o.customerEmail(), o.customerPhone(), o.subtotalKobo(), o.deliveryFeeKobo(),
                o.totalKobo(), o.status(), ApiTime.iso(o.createdAt()), o.paystackReference() == null ? id : o.paystackReference(),
                o.paystackTransactionId(), OrdersService.orderNumber(id), ApiTime.iso(o.paidAt()),
                delivery, items, refunds, caps, reporting.orderJournal(id), o.pickup(), deliveries.details(id), refundStatus,
                customers.cancellation(id), deliveries.choices(o), cancellations.canCancelByShop(o),
                reporting.paymentFee(id), plans.view(o), cancellations.terms(o));
    }

    private static String refundPaymentStatus(long productRemaining, long shippingRemaining, long productRefunded, long shippingRefunded) {
        if (productRemaining <= 0 && shippingRemaining <= 0) return "refunded";
        if (productRefunded > 0 || shippingRefunded > 0) return "partial_refund";
        return "paid";
    }
}
