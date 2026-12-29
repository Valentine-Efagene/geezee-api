package com.geezee.api.payments;

import static org.junit.jupiter.api.Assertions.*;

import com.geezee.api.payments.domain.RefundSplitCalculator;
import com.geezee.api.web.BadRequestException;
import org.junit.jupiter.api.Test;

class RefundSplitCalculatorTest {
    @Test
    void restockingWithholdsProductShare() {
        var split = RefundSplitCalculator.compute(10_000_000, 350_000, null, 0, "percent", 10);
        assertEquals(9_000_000, split.productRefundKobo());
        assertEquals(1_000_000, split.withheldProductKobo());
        assertEquals(9_000_000, split.netRefundKobo());
    }

    @Test
    void shippingOnlyRefundUsesNetAmount() {
        var split = RefundSplitCalculator.compute(10_000_000, 350_000, null, 350_000, "none", null);
        assertEquals(0, split.productRefundKobo());
        assertEquals(350_000, split.netRefundKobo());
    }

    @Test
    void zeroNetIsRejected() {
        assertThrows(BadRequestException.class, () -> RefundSplitCalculator.compute(0, 0, null, 0, "none", null));
    }
}