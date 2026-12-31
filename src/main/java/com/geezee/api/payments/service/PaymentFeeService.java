package com.geezee.api.payments.service;

import com.geezee.api.ledger.service.LedgerService;
import com.geezee.api.orders.domain.OrderRows.OrderPayment;
import com.geezee.api.orders.repository.OrderPaymentRepository;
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
    private final OrderPaymentRepository payments;
    private final PaystackClient paystack;
    private final LedgerService ledger;

    public PaymentFeeService(OrderPaymentRepository payments, PaystackClient paystack, LedgerService ledger) {
        this.payments = payments; this.paystack = paystack; this.ledger = ledger;
    }

    /** Returns how many fees were recorded. Any that Paystack could not give are left for the next run. */
    public int recordMissing() {
        long start = System.nanoTime();
        int recorded = 0;
        for (var payment : payments.withoutFee(BATCH)) {
            if (System.nanoTime() - start > LOOKUP_TIME.toNanos()) break;
            try {
                if (record(payment)) recorded++;
            } catch (RuntimeException ex) {
                LOG.warn("Could not record the Paystack fee for order {}", payment.orderId(), ex);
            }
        }
        return recorded;
    }

    public boolean record(OrderPayment payment) {
        String transaction = payment.transaction();
        var found = paystack.verify(payment.reference());
        // An older order may have been paid on an earlier link, whose reference has since been replaced.
        if (!matches(found, transaction)) found = paystack.transaction(transaction);
        // Its status is not checked: the payment is already booked, and Paystack changes it once a payment is refunded.
        if (!matches(found, transaction) || found.fee() == null) {
            LOG.warn("Paystack gave no fee for order {}, transaction {}", payment.orderId(), transaction);
            return false;
        }
        return ledger.recordMissingFee(payment.orderId(), payment.id(), transaction, found.fee());
    }

    private static boolean matches(Verification found, String transaction) {
        return found != null && transaction.equals(found.transaction());
    }
}
