package com.geezee.api.admin.finance.domain;

public record RefundCommand(String orderId, Integer product, Integer shipping, Integer fixed, Double percent, String note,
        String method) {}
