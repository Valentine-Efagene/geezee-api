package com.geezee.api.deliveries;

import static org.junit.jupiter.api.Assertions.*;

import com.geezee.api.deliveries.domain.DeliveryTime;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class DeliveryTimeTest {
    @Test void onlyLagosGetsTheShorterTime() {
        assertEquals(DeliveryTime.LAGOS, DeliveryTime.to(" lagos "));
        assertEquals(DeliveryTime.OTHER_STATES, DeliveryTime.to("Oyo"));
        assertEquals(DeliveryTime.OTHER_STATES, DeliveryTime.to(null));
    }

    @Test void weekendsDoNotCount() {
        var friday = Instant.parse("2026-11-27T10:00:00Z");
        assertEquals(LocalDate.of(2026, 12, 1), DeliveryTime.LAGOS.earliest(friday));
        assertEquals(LocalDate.of(2026, 12, 2), DeliveryTime.LAGOS.latest(friday));
        assertEquals(LocalDate.of(2026, 12, 8), DeliveryTime.OTHER_STATES.latest(friday));
    }

    @Test void theDayIsTheOneInLagos() {
        // 23:30 UTC on Monday is already Tuesday in Lagos.
        assertEquals(LocalDate.of(2026, 12, 3), DeliveryTime.LAGOS.earliest(Instant.parse("2026-11-30T23:30:00Z")));
    }
}
