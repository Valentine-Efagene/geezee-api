package com.geezee.api.ledger.web;

import com.geezee.api.payments.domain.RefundSplit;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.util.List;

public final class LedgerResponses {
    private LedgerResponses() {}

    public record RefundContext(String orderId, int subtotalKobo, int deliveryFeeKobo, int totalKobo, int productRefundedKobo,
            int shippingRefundedKobo, int productRemainingKobo, int shippingRemainingKobo) {}

    public record RefundResult(String refundId) {}

    public record PostedRefund(String refundId, RefundSplit split, String journalEntryId) {}

    public record AdminRefundResult(String refundId, String method, String status, int productRefundKobo, int shippingRefundKobo,
            int withheldProductKobo, int netRefundKobo, String paystackRefundId) {
        public static AdminRefundResult from(PostedRefund posted, String method, String status) {
            var split = posted.split();
            return new AdminRefundResult(posted.refundId(), method, status, split.productRefundKobo(), split.shippingRefundKobo(),
                    split.withheldProductKobo(), split.netRefundKobo(), null);
        }
    }

    public record AccountBalance(String code, String name, String type, BigDecimal balanceKobo) {}

    /** {@code depositsHeldKobo} is what customers have paid towards orders that are not fully paid yet. It is not a sale. */
    public record Summary(long grossProductRevenueKobo, long grossShippingRevenueKobo, long productRefundsKobo, long shippingRefundsKobo,
            long netProductKobo, long netShippingKobo, long netTotalKobo, long withheldRestockingKobo, long cashOutRefundsKobo,
            long paystackClearingBalanceKobo, long bankAndCashBalanceKobo, long refundCount, long paidOrderCount,
            long paystackFeesKobo, long netAfterFeesKobo, long paymentsWithoutFeeCount, long restockingKeptKobo,
            long cancellationFeesKobo, long depositsHeldKobo) {}

    /** {@code day} is a Lagos calendar day, such as 2026-12-30. Net revenue is below 0 when more was refunded than collected. */
    public record DailyRevenue(String day, long collectedKobo, long refundsKobo, long netRevenueKobo) {}

    public record Journal(String id, String reference, String kind, String postedAt, String description, JsonNode metadata,
            List<JournalLine> lines) {}

    public record JournalLine(@JsonInclude(JsonInclude.Include.NON_NULL) String id,
            int debitKobo, int creditKobo, String accountCode, String accountName) {}

    public record RefundReport(String id, String orderId, int productRefundKobo, int shippingRefundKobo, int withheldProductKobo,
            int netRefundKobo, String method, String status, String paystackRefundId, String note, String createdAt,
            String customerName, String orderNumber, String processedAt, int restockingKeptKobo) {}
}
