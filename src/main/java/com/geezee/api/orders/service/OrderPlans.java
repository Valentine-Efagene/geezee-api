package com.geezee.api.orders.service;

import com.geezee.api.ledger.service.LedgerService;
import com.geezee.api.orders.domain.OrderRows.*;
import com.geezee.api.orders.repository.CancellationRepository;
import com.geezee.api.orders.repository.OrderPaymentRepository;
import com.geezee.api.orders.repository.OrderRepository;
import com.geezee.api.orders.web.OrderResponses.InstallmentView;
import com.geezee.api.orders.web.OrderResponses.PlanView;
import com.geezee.api.payments.repository.RefundRepository;
import com.geezee.api.plans.domain.Schedule;
import com.geezee.api.preorders.service.PreOrders;
import com.geezee.api.web.ApiStatusException;
import com.geezee.api.web.ApiTime;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Orders paid in parts. What has been paid ticks off the earliest installments first, so paying early or paying
 * everything left needs no special case. An order is only a sale, and only delivered, once all of it is paid.
 */
@Service
public class OrderPlans {
    private static final Logger LOG = LoggerFactory.getLogger(OrderPlans.class);
    private final OrderRepository orders;
    private final OrderPaymentRepository payments;
    private final RefundRepository refunds;
    private final CancellationRepository cancellations;
    private final LedgerService ledger;
    private final PreOrders preOrders;

    public OrderPlans(OrderRepository orders, OrderPaymentRepository payments, RefundRepository refunds,
            CancellationRepository cancellations, LedgerService ledger, PreOrders preOrders) {
        this.orders = orders; this.payments = payments; this.refunds = refunds;
        this.cancellations = cancellations; this.ledger = ledger; this.preOrders = preOrders;
    }

    /** Null for an order paid in full. */
    public PlanView view(Order order) {
        if (order.plan().full()) return null;
        var installments = payments.installments(order.id());
        int paid = payments.paidTotal(order.id());
        var next = next(installments);
        boolean open = List.of("placed", "part_paid").contains(order.status()) && next != null && !leaving(order.id());
        var today = payments.today();
        return new PlanView(order.plan().name(), order.plan().kind(), paid, order.totalKobo() - paid,
                open ? due(installments, next, paid) : null, open && next.dueOn() != null ? next.dueOn().toString() : null,
                open && next.dueOn() != null && next.dueOn().isBefore(today), "part_paid".equals(order.status()) && payments.pastGrace(order.id()),
                open, order.plan().feeBps(), order.plan().graceDays(), order.plan().cancellationFeeKobo(),
                !"cancelled".equals(order.status()) && preOrders.waiting(order), installments.stream().map(i -> new InstallmentView(i.position(), i.amountKobo(), i.daysAfter(),
                        i.dueOn() == null ? null : i.dueOn().toString(), ApiTime.iso(i.paidAt()))).toList());
    }

    /** The link for the next payment, or for everything left. A link that nobody has paid on is used again. */
    @Transactional
    public OrderPayment link(String orderId, boolean payAll) {
        var order = orders.lock(orderId);
        if (!List.of("placed", "part_paid").contains(order.status())) throw conflict("Order is " + order.status());
        if (leaving(orderId)) throw conflict("This order is being cancelled, so no more payments can be made");
        var installments = payments.installments(orderId);
        int paid = payments.paidTotal(orderId);
        int amount = payAll ? order.totalKobo() - paid : due(installments, next(installments), paid);
        var current = payments.byReference(order.paystackReference());
        if (current != null && current.paidAt() == null && current.amountKobo() == amount) return current;
        return open(order, amount, current == null ? order.paystackReference() : OrdersService.nextReference(order.paystackReference()));
    }

    /** Paystack takes each reference once, so a link that was opened before needs a new one. */
    @Transactional
    public void retire(OrderPayment used) {
        var order = orders.lock(used.orderId());
        if (used.reference().equals(order.paystackReference()))
            open(order, used.amountKobo(), OrdersService.nextReference(used.reference()));
    }

    private OrderPayment open(Order order, int amount, String reference) {
        if (!reference.equals(order.paystackReference())) orders.replaceReference(order.id(), order.paystackReference(), reference);
        payments.open(UUID.randomUUID().toString(), order.id(), reference, amount);
        return payments.byReference(reference);
    }

    /** False when the reference is not waiting for a payment, so there is nothing to ask Paystack. */
    boolean awaiting(String reference) {
        var link = payments.byReference(reference);
        return link != null && link.paidAt() == null;
    }

    /** {@code returned} is a payment for an order that was already cancelled, which the shop has to send back. */
    public record Booked(String orderId, OrderPayment payment, boolean first, boolean complete, boolean returned) {}

    /** Called with the order locked. Null when there is nothing to book. */
    Booked book(Order order, String reference, long amount, String transaction, Integer fee) {
        var link = payments.byReference(reference);
        if (link != null && transaction.equals(link.transaction())) return null;
        int before = payments.paidTotal(order.id());
        if (link == null || link.paidAt() != null || "paid".equals(order.status()) || before + amount > order.totalKobo()) {
            LOG.error("Paystack transaction {} paid {} kobo more than order {} needed, on {}. Refund it in Paystack.",
                    transaction, amount, order.id(), reference);
            return null;
        }
        if (link.amountKobo() != amount) {
            LOG.error("Paystack transaction {} paid {} kobo on {}, which asked for {}", transaction, amount, reference, link.amountKobo());
            return null;
        }
        // Checked before booking: once part of the price has gone back, or is about to, the order cannot carry on.
        boolean returned = "cancelled".equals(order.status()) && before > 0 || refunds.committed(order.id()) > 0;
        payments.markPaid(link.id(), transaction);
        ledger.postDeposit(order, link.id(), link.amountKobo(), transaction, fee);
        link = payments.byReference(reference);
        if (returned) {
            cancellations.reopen(order.id());
            return new Booked(order.id(), link, false, false, true);
        }
        int paid = before + link.amountKobo();
        if (before == 0) payments.startSchedule(order.id());
        payments.cover(order.id(), paid);
        boolean complete = paid == order.totalKobo();
        if (complete) {
            orders.markPaid(order.id(), null);
            ledger.releaseDeposits(order);
        } else orders.markPartPaid(order.id());
        return new Booked(order.id(), link, before == 0, complete, false);
    }

    /** Kept when the customer cancels, or has been late for longer than the plan allows. Nothing when the shop decides to cancel. */
    int fee(Order order, boolean byCustomer) {
        var decided = order.plan().cancellationFeeKobo();
        if (decided != null) return decided;
        return byCustomer || payments.pastGrace(order.id()) ? Schedule.share(payments.paidTotal(order.id()), order.plan().feeBps()) : 0;
    }

    /** Someone has asked to cancel, or money is already going back. */
    private boolean leaving(String orderId) {
        var cancellation = cancellations.find(orderId);
        return cancellation != null && cancellation.open() || refunds.committed(orderId) > 0;
    }

    private static Installment next(List<Installment> all) {
        return all.stream().filter(i -> i.paidAt() == null).findFirst().orElse(null);
    }

    /** What brings the order up to date with {@code next}. Less than its amount if part of it was already paid. */
    private static int due(List<Installment> all, Installment next, int paid) {
        return all.stream().filter(i -> i.position() <= next.position()).mapToInt(i -> i.amountKobo()).sum() - paid;
    }

    private static ApiStatusException conflict(String message) { return new ApiStatusException(HttpStatus.CONFLICT, message); }
}
