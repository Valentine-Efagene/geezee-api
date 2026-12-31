package com.geezee.api.orders.service;

import com.geezee.api.location.domain.DeliveryAddress;
import com.geezee.api.location.service.DeliveryLocationService;
import com.geezee.api.orders.domain.CheckoutCommand.Line;
import com.geezee.api.orders.repository.OrderPaymentRepository;
import com.geezee.api.orders.repository.OrderRepository;
import com.geezee.api.orders.web.OrderResponses.*;
import com.geezee.api.plans.domain.PaymentPlan;
import com.geezee.api.plans.domain.Schedule;
import com.geezee.api.plans.service.PlanService;
import com.geezee.api.preorders.service.PreOrders;
import com.geezee.api.settings.service.ShopSettingsService;
import com.geezee.api.web.BadRequestException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import org.springframework.stereotype.Service;

/** What a bag costs now and the ways to pay for it, worked out exactly as checkout does. */
@Service
public class QuoteService {
    private final OrderRepository orders;
    private final OrderPaymentRepository payments;
    private final PlanService plans;
    private final ShopSettingsService settings;
    private final DeliveryLocationService locations;

    public QuoteService(OrderRepository orders, OrderPaymentRepository payments, PlanService plans, ShopSettingsService settings,
            DeliveryLocationService locations) {
        this.orders = orders; this.payments = payments; this.plans = plans; this.settings = settings; this.locations = locations;
    }

    /** {@code preOrder} asks for the ways to pre-order one piece. There are none while it is in stock. */
    public Quote quote(List<Line> lines, boolean pickup, String state, boolean preOrder) {
        var products = new HashSet<String>();
        boolean waiting = lines.size() == 1 && lines.get(0).quantity() == 1;
        for (var line : lines) {
            var variant = orders.findVariant(line.variantId(), PaymentPlan.FULL);
            if (variant == null) throw new BadRequestException("One or more variants are invalid");
            products.add(variant.productId());
            waiting &= PreOrders.outOfReach(variant);
        }
        int fee = pickup ? 0 : deliveryFee(state);
        var today = payments.today();
        var full = priced(lines, PaymentPlan.FULL, fee);
        boolean canPreOrder = waiting;
        var offered = plans.all().stream().filter(plan -> plan.active() && plan.covers(products)
                        && (PaymentPlan.PREORDER.equals(plan.kind()) ? preOrder && canPreOrder : !preOrder))
                .map(plan -> {
                    var priced = plan.full() ? full : priced(lines, plan.id(), fee);
                    return new QuotePlan(plan.id(), plan.name(), plan.kind(), priced.subtotalKobo(), priced.lines(), priced.subtotalKobo() + fee,
                            plan.cancellationFeeBps(), plan.graceDays(), Schedule.of(priced.subtotalKobo(), fee, plan.steps()).stream()
                                    .map(p -> new QuotePayment(p.amountKobo(), today.plusDays(p.daysAfter()).toString())).toList());
                })
                // A price too low to split has no payments.
                .filter(plan -> !plan.payments().isEmpty()).toList();
        return new Quote(full.subtotalKobo(), fee, full.lines(), offered);
    }

    private record Priced(int subtotalKobo, List<QuoteLine> lines) {}

    /** A sale can take more off for one way of paying than for another. */
    private Priced priced(List<Line> lines, String plan, int fee) {
        var quoted = new ArrayList<QuoteLine>();
        long subtotal = 0;
        for (var line : lines) {
            var variant = orders.findVariant(line.variantId(), plan);
            quoted.add(new QuoteLine(variant.id(), line.quantity(), variant.priceKobo(),
                    variant.priceKobo() < variant.listPriceKobo() ? variant.listPriceKobo() : null));
            subtotal += (long) variant.priceKobo() * line.quantity();
        }
        if (subtotal + fee > Integer.MAX_VALUE) throw new BadRequestException("Order total is too large");
        return new Priced((int) subtotal, quoted);
    }

    private int deliveryFee(String state) {
        int usual = settings.getCheckoutSettings().defaultDeliveryFeeKobo();
        if (state == null || state.isBlank()) return usual;
        var fee = locations.state(new DeliveryAddress("Nigeria", state, null, null, null, null)).deliveryFeeKobo();
        return fee == null ? usual : fee;
    }
}
