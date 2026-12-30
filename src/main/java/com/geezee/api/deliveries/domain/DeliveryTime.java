package com.geezee.api.deliveries.domain;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/** How long delivery takes. The policy page, footer, checkout, order pages and emails all read it from here. */
public enum DeliveryTime {
    LAGOS("Lagos", "Lagos", 2, 3),
    OTHER_STATES("Other states", null, 3, 7);

    private static final ZoneId SHOP = ZoneId.of("Africa/Lagos");
    public final String label;
    /** Null for everywhere else. */
    public final String state;
    /** Business days after payment. */
    public final int minDays, maxDays;

    DeliveryTime(String label, String state, int minDays, int maxDays) {
        this.label = label; this.state = state; this.minDays = minDays; this.maxDays = maxDays;
    }

    public static DeliveryTime to(String state) {
        return LAGOS.state.equalsIgnoreCase(state == null ? "" : state.trim()) ? LAGOS : OTHER_STATES;
    }

    public static LocalDate today() { return LocalDate.now(SHOP); }

    public LocalDate earliest(Instant paidAt) { return after(paidAt, minDays); }

    public LocalDate latest(Instant paidAt) { return after(paidAt, maxDays); }

    /** Skips weekends. Public holidays are not known here, which is why these are shown as estimates. */
    private static LocalDate after(Instant paidAt, int businessDays) {
        var day = paidAt.atZone(SHOP).toLocalDate();
        for (int left = businessDays; left > 0; ) {
            day = day.plusDays(1);
            if (day.getDayOfWeek() != DayOfWeek.SATURDAY && day.getDayOfWeek() != DayOfWeek.SUNDAY) left--;
        }
        return day;
    }
}
