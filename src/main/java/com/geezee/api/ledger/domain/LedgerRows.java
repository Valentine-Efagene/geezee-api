package com.geezee.api.ledger.domain;

import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.time.Instant;

public final class LedgerRows {
    private LedgerRows() {}

    public record PaidAmounts(int subtotalKobo, int deliveryFeeKobo, int totalKobo) {}

    public record RefundTotals(int product, int shipping) {}

    public record Refund(String id, String orderId, int product, int shipping, int withheld, String kind, Long value, String journalId,
            String actor, String note, String method, String status, int netRefundKobo, String paystackRefundId, String paystackError) {}

    public record JournalLine(String account, int debit, int credit) {}

    public sealed interface JournalMetadata permits PaymentMetadata, FeeMetadata, SettlementMetadata, RefundMetadata {}

    public record PaymentMetadata(String orderId, String paystackTransactionId) implements JournalMetadata {}

    public record FeeMetadata(String orderId, String paystackTransactionId, int feeKobo) implements JournalMetadata {}

    /**
     * {@code deductionKobo} is what Paystack kept back for refunds, or below 0 when it gave some back.
     * {@code feesKobo} is all the fees Paystack reports for the payout, including those booked with their payments.
     */
    public record SettlementMetadata(String paystackSettlementId, int deductionKobo, int feesKobo) implements JournalMetadata {}

    public record RefundMetadata(String orderId, String refundId) implements JournalMetadata {}

    public record Account(String code, String name, String type, BigDecimal balanceKobo) {}

    public record RefundStats(long count, long withheld, long kept) {}

    public record DayRevenue(String day, long collectedKobo, long refundsKobo) {}

    public record JournalEntry(String id, String reference, String kind, Instant postedAt, String description, JsonNode metadata) {}

    public record JournalLineView(String id, int debitKobo, int creditKobo, String accountCode, String accountName) {}

    public record RefundRow(String id, String orderId, int productRefundKobo, int shippingRefundKobo, int withheldProductKobo,
            int netRefundKobo, String method, String status, String paystackRefundId, String note, Instant createdAt, String customerName,
            Instant processedAt, int restockingKeptKobo) {}

    public record ReportQuery(Instant from, Instant to, int limit, String kind, String account) {}
}
