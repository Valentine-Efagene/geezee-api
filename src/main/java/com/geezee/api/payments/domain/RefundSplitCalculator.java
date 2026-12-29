package com.geezee.api.payments.domain;

import com.geezee.api.web.BadRequestException;

public final class RefundSplitCalculator {
    private RefundSplitCalculator() {}

    public static RefundSplit compute(int productRemainingKobo, int shippingRemainingKobo, Integer explicitProduct,
            int explicitShipping, String deductionKind, Number deductionValue) {
        int withheld = 0;
        int product;
        String kind = deductionKind;
        Long value = deductionValue == null ? null : Math.round(deductionValue.doubleValue());
        if (explicitProduct != null) {
            if (explicitProduct < 0 || explicitProduct > productRemainingKobo)
                throw new BadRequestException("Invalid product refund amount");
            product = explicitProduct;
            kind = "none";
            value = null;
        } else if ("none".equals(kind)) {
            product = 0;
        } else {
            if ("percent".equals(kind))
                withheld = (int) Math.floor((double) productRemainingKobo * deductionValue.doubleValue() / 100);
            if ("fixed".equals(kind)) withheld = Math.min(productRemainingKobo, deductionValue.intValue());
            product = productRemainingKobo - withheld;
        }
        if (explicitShipping < 0 || explicitShipping > shippingRemainingKobo)
            throw new BadRequestException("Shipping refund exceeds remaining shipping");
        int net = Math.addExact(product, explicitShipping);
        if (net <= 0) throw new BadRequestException("Refund must be greater than zero");
        return new RefundSplit(product, explicitShipping, withheld, net, kind, value);
    }
}