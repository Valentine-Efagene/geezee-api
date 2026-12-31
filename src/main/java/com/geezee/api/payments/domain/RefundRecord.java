package com.geezee.api.payments.domain;

public record RefundRecord(String id, String orderId, int productRefundKobo, int shippingRefundKobo, int withheldProductKobo,
        String deductionKind, Long deductionValue, String journalEntryId, String actor, String note, String method,
        String status, int netRefundKobo, String paystackRefundId, String paystackError, String paymentId) {}