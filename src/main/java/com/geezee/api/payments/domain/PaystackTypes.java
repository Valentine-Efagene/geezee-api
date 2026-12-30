package com.geezee.api.payments.domain;

public final class PaystackTypes {
    private PaystackTypes() {}

    public record Verification(String status, Long amount, String transaction) {}

    public record Settlement(String id, String processed, String fees, String effective) {}

    /** {@code reference} is ours, or empty when Paystack leaves it out. */
    public record PaystackRefund(String id, String reference, String transaction, long amount, String status) {}
}
