package com.geezee.api.plans.domain;

import static org.junit.jupiter.api.Assertions.*;

import com.geezee.api.plans.domain.PaymentPlan.Step;
import java.util.List;
import org.junit.jupiter.api.Test;

class ScheduleTest {
    private static final List<Step> THIRDS = List.of(new Step(3333, 0), new Step(3333, 30), new Step(3334, 60));

    private static List<Integer> amounts(int subtotal, int delivery, List<Step> steps) {
        return Schedule.of(subtotal, delivery, steps).stream().map(Schedule.Payment::amountKobo).toList();
    }

    @Test void roundsDownToNairaAndLeavesTheRestForLast() {
        assertEquals(List.of(3_333_000, 3_333_000, 3_334_050), amounts(10_000_050, 0, THIRDS));
    }

    @Test void deliveryIsPaidLast() { assertEquals(List.of(4_000_000, 6_350_000), amounts(10_000_000, 350_000, List.of(new Step(4000, 0), new Step(6000, 30)))); }

    @Test void alwaysAddsUpToTheTotal() {
        for (int price = 40_000; price < 40_000_000; price += 77_777)
            assertEquals(price + 123_45, amounts(price, 123_45, THIRDS).stream().mapToInt(i -> i).sum());
    }

    @Test void aSmallPriceIsNotSplit() {
        assertEquals(List.of(), amounts(20_000, 0, THIRDS));
        assertEquals(List.of(500), amounts(500, 0, List.of(new Step(10_000, 0))));
    }

    @Test void doesNotOverflow() { assertEquals(2_147_483_600, amounts(2_147_483_600, 0, THIRDS).stream().mapToLong(i -> i).sum()); }
}
