package com.geezee.api.payments.domain;

public final class PaystackTypes {
    private PaystackTypes() {}

    /** {@code fee} is what Paystack kept, in kobo, or null when it did not say. */
    public record Verification(String status, Long amount, String transaction, Integer fee) {}

    /** {@code deductions} is whether Paystack reports any. Its documents never show the shape of a non-null value. */
    public record Settlement(String id, String processed, String fees, String effective, boolean deductions) {}

    /** {@code reference} is ours, or empty when Paystack leaves it out. */
    public record PaystackRefund(String id, String reference, String transaction, long amount, String status) {}
}
