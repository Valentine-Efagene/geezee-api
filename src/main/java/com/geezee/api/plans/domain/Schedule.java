package com.geezee.api.plans.domain;

import com.geezee.api.plans.domain.PaymentPlan.Step;
import java.util.ArrayList;
import java.util.List;

/** Splits a price into a plan's payments. */
public final class Schedule {
    /** A smaller payment is not worth asking for. */
    static final int SMALLEST_PAYMENT_KOBO = 100_00;
    private static final int NAIRA = 100;

    private Schedule() {}

    public record Payment(int position, int amountKobo, int daysAfter) {}

    /**
     * Each payment is rounded down to a whole naira. The last one takes the difference and the delivery fee, so they
     * always add up to the total. Empty when the price is too low to split this way.
     */
    public static List<Payment> of(int subtotalKobo, int deliveryFeeKobo, List<Step> steps) {
        var payments = new ArrayList<Payment>();
        int left = Math.addExact(subtotalKobo, deliveryFeeKobo);
        for (int i = 0; i < steps.size(); i++) {
            var step = steps.get(i);
            int amount = i == steps.size() - 1 ? left : share(subtotalKobo, step.percentBps());
            if (steps.size() > 1 && amount < SMALLEST_PAYMENT_KOBO) return List.of();
            payments.add(new Payment(i + 1, amount, step.daysAfter()));
            left -= amount;
        }
        return payments;
    }

    /** Rounded down to a whole naira. */
    public static int share(int amountKobo, int bps) { return (int) ((long) amountKobo * bps / 10_000 / NAIRA * NAIRA); }
}
