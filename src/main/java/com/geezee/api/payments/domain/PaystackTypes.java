package com.geezee.api.payments.domain;

public final class PaystackTypes {
    private PaystackTypes() {}

    public record Verification(String status, Long amount, String transaction) {}

    public record Settlement(String id, String processed, String fees, String effective) {}

    public record RefundResponse(String id, String status, String message) {}
}
