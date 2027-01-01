package com.geezee.api.payments.service;

import static org.junit.jupiter.api.Assertions.*;

import com.geezee.api.config.GeezeeProperties;
import com.geezee.api.orders.domain.OrderRows.Order;
import com.geezee.api.orders.domain.OrderRows.PlanTerms;
import com.geezee.api.payments.domain.PaystackTypes.Verification;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * Asks the real Paystack, in test mode, whether it still answers the way {@link PaystackClient} and the stand-ins expect.
 * Run it with {@code npm run test:paystack}. Someone has to pay on Paystack's page with a test card.
 * It cannot cover webhooks, which need a public address, or payouts, which need real money.
 */
@EnabledIfEnvironmentVariable(named = "PAYSTACK_TEST_KEY", matches = "rk_test_.+")
class PaystackTestModeTest {
    private static final int AMOUNT = 1_000_000;
    private static final Duration TIME_TO_PAY = Duration.ofMinutes(5);

    private final PaystackClient paystack = new PaystackClient(new GeezeeProperties("test", null,
            new GeezeeProperties.Paystack(System.getenv("PAYSTACK_TEST_KEY"), "https://api.paystack.co", "", ""),
            "", "", null, null, null, ""));

    @Test void paysVerifiesAndRefunds() throws Exception {
        var reference = "geezee-check-" + UUID.randomUUID();
        var url = paystack.initialize(order(reference), reference, AMOUNT);
        assertThrows(PaystackClient.DuplicateReferenceException.class, () -> paystack.initialize(order(reference), reference, AMOUNT));

        System.out.printf("%n▶ Pay here with Paystack's successful test card, within %d minutes:%n  %s%n%n", TIME_TO_PAY.toMinutes(), url);
        var payment = waitForPayment(reference);
        assertEquals(AMOUNT, payment.amount());
        assertNotNull(payment.transaction(), "Paystack gave no transaction id");
        assertNotNull(payment.fee(), "Paystack did not say what it charged");
        assertEquals(payment, paystack.transaction(payment.transaction()));
        System.out.printf("✅ Paid. Paystack's fee was %d kobo%n", payment.fee());

        var refundReference = "geezee-refund-" + UUID.randomUUID();
        var refund = paystack.refund(refundReference, payment.transaction(), AMOUNT / 2, "Test", "Test");
        assertEquals(AMOUNT / 2, refund.amount());
        assertEquals(payment.transaction(), refund.transaction());
        assertThrows(PaystackClient.RefundUnconfirmedException.class,
                () -> paystack.refund(refundReference, payment.transaction(), AMOUNT / 2, "Test", "Test"), "The same refund was taken twice");
        assertEquals(refund.id(), waitForRefund(refundReference));
        System.out.printf("✅ Refunded half. Its status is %s%n", refund.status());

        paystack.settlements(10, 1);
        System.out.println("✅ Payouts can be listed");
    }

    private Verification waitForPayment(String reference) throws InterruptedException {
        for (var end = Instant.now().plus(TIME_TO_PAY); Instant.now().isBefore(end); Thread.sleep(3000)) {
            var payment = paystack.verify(reference);
            if (payment != null && "success".equals(payment.status())) return payment;
        }
        return fail("Nobody paid in time");
    }

    private String waitForRefund(String reference) throws InterruptedException {
        for (int i = 0; i < 10; i++, Thread.sleep(2000)) {
            var found = paystack.findRefund(reference);
            if (found.isPresent()) return found.get().id();
        }
        return fail("Paystack does not list the refund by our reference");
    }

    private static Order order(String reference) {
        var now = Instant.now();
        return new Order(reference, null, "pending", "Test Shopper", "", "shopper@example.com", true, null,
                AMOUNT, 0, AMOUNT, "", reference, null, now, null, now,
                new PlanTerms("full", "Pay in full", "full", 0, 0, null));
    }
}
