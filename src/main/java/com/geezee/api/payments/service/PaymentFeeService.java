package com.geezee.api.payments.service;

import com.geezee.api.ledger.service.LedgerService;
import com.geezee.api.orders.domain.OrderRows.Order;
import com.geezee.api.orders.repository.OrderRepository;
import com.geezee.api.payments.domain.PaystackTypes.Verification;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** Asks Paystack for the fee on payments that were booked without one. Safe to repeat: each fee is recorded once. */
@Service
public class PaymentFeeService {
    private static final Logger LOG = LoggerFactory.getLogger(PaymentFeeService.class);
    private static final int BATCH = 50;
    /** The API has 29 seconds to answer, and the settlements still have to be read. */
    private static final Duration LOOKUP_TIME = Duration.ofSeconds(8);
    private final OrderRepository orders;
    private final PaystackClient paystack;
    private final LedgerService ledger;

    public PaymentFeeService(OrderRepository orders, PaystackClient paystack, LedgerService ledger) {
        this.orders = orders; this.paystack = paystack; this.ledger = ledger;
    }

    /** Returns how many fees were recorded. Any that Paystack could not give are left for the next run. */
    public int recordMissing() {
        long start = System.nanoTime();
        int recorded = 0;
        for (var order : orders.paidWithoutFee(BATCH)) {
            if (System.nanoTime() - start > LOOKUP_TIME.toNanos()) break;
            try {
                if (record(order)) recorded++;
            } catch (RuntimeException ex) {
                LOG.warn("Could not record the Paystack fee for order {}", order.id(), ex);
            }
        }
        return recorded;
    }

    public boolean record(Order order) {
        String transaction = order.paystackTransactionId(), reference = order.paystackReference();
        var found = paystack.verify(reference == null || reference.isBlank() ? order.id() : reference.trim());
        // The order may have been paid on an earlier link, whose reference has since been replaced.
        if (!matches(found, transaction)) found = paystack.transaction(transaction);
        // Its status is not checked: the order is already paid, and Paystack changes it once a payment is refunded.
        if (!matches(found, transaction) || found.fee() == null) {
            LOG.warn("Paystack gave no fee for order {}, transaction {}", order.id(), transaction);
            return false;
        }
        return ledger.recordMissingFee(order.id(), transaction, found.fee());
    }

    private static boolean matches(Verification found, String transaction) {
        return found != null && transaction.equals(found.transaction());
    }
}
