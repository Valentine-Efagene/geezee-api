package com.geezee.api.payments.domain;

public record RefundSplit(int productRefundKobo, int shippingRefundKobo, int withheldProductKobo, int netRefundKobo,
        String deductionKind, Long deductionValue) {}