package com.geezee.api.claude.tools;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PresenterTest {
    private final Presenter presenter = new Presenter(new ObjectMapper());

    @Test void nairaPercentAndNigerianTime() {
        assertEquals("{\"items\":[{\"paidNaira\":1234.5}]}", presenter.show(Map.of("items", List.of(Map.of("paidKobo", 123_450L)))).toString());
        assertEquals("{\"percent\":12.5}", presenter.show(Map.of("percentBps", 1250)).toString());
        assertEquals("{\"cancellationFeePercent\":10}", presenter.show(Map.of("cancellationFeeBps", 1000)).toString());
        assertEquals("{\"at\":\"2027-01-01T00:30:00+01:00\"}", presenter.show(Map.of("at", Instant.parse("2026-12-31T23:30:00Z"))).toString());
        assertEquals("{\"at\":\"2027-01-01T00:30:00+01:00\"}", presenter.show(Map.of("at", "2026-12-31T23:30:00Z")).toString());
    }
}
