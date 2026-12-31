package com.geezee.api.ledger.service;

import com.geezee.api.ledger.domain.LedgerRows.*;
import com.geezee.api.ledger.repository.LedgerRepository;
import com.geezee.api.ledger.web.LedgerResponses.RefundContext;
import com.geezee.api.ledger.web.LedgerResponses.PostedRefund;
import com.geezee.api.payments.domain.RefundRecord;
import com.geezee.api.payments.domain.RefundSplit;
import com.geezee.api.orders.domain.OrderRows.Order;
import com.geezee.api.web.BadRequestException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LedgerService {
    private final LedgerRepository ledger;
    public LedgerService(LedgerRepository ledger) { this.ledger = ledger; }

    @Transactional
    public void postPayment(Order order, String transaction, Integer fee) {
        String id = order.id();
        var lines = new ArrayList<>(List.of(new JournalLine("1100",order.totalKobo(),0),
                new JournalLine("4000",0,order.subtotalKobo())));
        int delivery = order.deliveryFeeKobo();
        if (delivery > 0) lines.add(new JournalLine("4100",0,delivery));
        post("order-payment:" + id,"order_payment","Order payment " + shortId(id),
                new PaymentMetadata(id, transaction),lines);
        if (fee != null && ledger.savePaymentFee(id, fee)) postFee(id, id, transaction, fee, fee);
    }

    /** Part of the price. It is owed to the customer, as goods or money back, until the order is paid for. */
    @Transactional
    public void postDeposit(Order order, String paymentId, int amount, String transaction, Integer fee) {
        post("order-payment:" + paymentId, "order_payment", "Part payment " + shortId(order.id()), new PaymentMetadata(order.id(), transaction),
                List.of(new JournalLine("1100", amount, 0), new JournalLine("2100", 0, amount)));
        if (fee != null && ledger.savePaymentFee(paymentId, fee)) postFee(order.id(), paymentId, transaction, fee, fee);
    }

    /** The last payment makes it a sale. */
    @Transactional
    public void releaseDeposits(Order order) {
        var lines = new ArrayList<>(List.of(new JournalLine("2100", order.totalKobo(), 0), new JournalLine("4000", 0, order.subtotalKobo())));
        if (order.deliveryFeeKobo() > 0) lines.add(new JournalLine("4100", 0, order.deliveryFeeKobo()));
        post("deposit-release:" + order.id(), "deposit_release", "Paid in full " + shortId(order.id()), new PaymentMetadata(order.id(), null), lines);
    }

    /** What the shop keeps from a part-paid order that was cancelled. */
    @Transactional
    public void postCancellationFee(String orderId, int fee) {
        if (fee > 0) post("cancellation-fee:" + orderId, "cancellation_fee", "Cancellation fee " + shortId(orderId), new PaymentMetadata(orderId, null),
                List.of(new JournalLine("2100", fee, 0), new JournalLine("4200", 0, fee)));
    }

    public boolean holdsDeposit(String orderId) { return ledger.holdsDeposit(orderId); }

    /**
     * For a payment booked before its fee was known. Its payout may have been synced since, and have booked the fee,
     * so only what the books are still short of is added. Returns false when the fee was already recorded.
     */
    @Transactional
    public boolean recordMissingFee(String orderId, String paymentId, String transaction, int fee) {
        ledger.lockFees();
        int unbooked = unbooked(ledger.paymentFees(), fee);
        if (!ledger.savePaymentFee(paymentId, fee)) return false;
        postFee(orderId, paymentId, transaction, fee, unbooked);
        ledger.dateFeeAsPaid(paymentId);
        return true;
    }

    private void postFee(String orderId, String paymentId, String transaction, int fee, int unbooked) {
        if (unbooked == 0) return;
        post("payment-fee:" + paymentId, "paystack_fee", "Paystack fee " + shortId(orderId), new FeeMetadata(orderId, transaction, fee),
                List.of(new JournalLine("5100", unbooked, 0), new JournalLine("1100", 0, unbooked)));
    }

    /**
     * Each fee is reported twice: with its payment and in its payout. The books need to cover all the fees reported with
     * payments, and all those reported in payouts, but not both added together. This is how much of {@code fee} is missing.
     */
    private int unbooked(long reported, int fee) {
        return (int) Math.max(0, Math.min(fee, reported + fee - ledger.feesBooked()));
    }

    /**
     * Paystack pays out what it processed, less its fees and any refunds, and the refunds have already left clearing.
     * So clearing is credited with the payout and the fees only: a refund is never counted twice.
     * Fees booked with their payments have left clearing too, so only fees that are not in the books yet are added here.
     */
    @Transactional
    public boolean postSettlement(String id, int effective, int fees, int processed) {
        if (effective < 0 || fees < 0 || processed <= 0) throw new BadRequestException("Invalid settlement amounts");
        String reference = "paystack-settlement:" + id;
        if (ledger.journalExists(reference)) return false;
        ledger.lockFees();
        int deduction = processed - Math.addExact(effective, fees), unbooked = unbooked(ledger.settlementFees(), fees);
        int settled = effective + unbooked;
        if (deduction != 0) checkDeduction(deduction);
        var lines = new ArrayList<JournalLine>();
        if (effective > 0) lines.add(new JournalLine("1200",effective,0));
        if (unbooked > 0) lines.add(new JournalLine("5100",unbooked,0));
        if (settled > 0) lines.add(new JournalLine("1100",0,settled));
        return post(reference,"paystack_settlement","Paystack settlement " + id,
                new SettlementMetadata(id, deduction, fees),lines) != null;
    }

    /**
     * Only refunds we know of may explain a gap, so a chargeback or a broken row is not booked as if it were one.
     * A negative gap is Paystack giving back an earlier deduction, because that refund failed.
     */
    private void checkDeduction(int deduction) {
        long total = ledger.settlementDeductions() + deduction;
        if (total < 0 || total > ledger.paystackRefundsSent())
            throw new BadRequestException("Settlement amounts do not balance: " + deduction + " kobo is not explained by refunds");
    }

    public RefundContext context(String id) { return context(id, false); }

    public RefundContext context(String id, boolean lock) {
        var order = ledger.paidAmounts(id, lock);
        if (order == null) throw new BadRequestException("Order not found or not paid");
        var totals = ledger.refundTotals(id);
        return new RefundContext(id, order.subtotalKobo(), order.deliveryFeeKobo(), order.totalKobo(), totals.product(),
                totals.shipping(), order.subtotalKobo() - totals.product(), order.deliveryFeeKobo() - totals.shipping());
    }

    @Transactional
    public PostedRefund postRefund(RefundSplit split, String orderId, String actor, String note) {
        String refundId = UUID.randomUUID().toString();
        String entry = postLedgerRefund(refundId, orderId, split.productRefundKobo(), split.shippingRefundKobo(), "1200");
        ledger.insertRefund(new Refund(refundId, orderId, split.productRefundKobo(), split.shippingRefundKobo(),
                split.withheldProductKobo(), split.deductionKind(), split.deductionValue(), entry, actor,
                note == null || note.isBlank() ? null : note.trim(), "manual_transfer", "processed", split.netRefundKobo(), null, null));
        return new PostedRefund(refundId, split, entry);
    }

    @Transactional
    public String postStoredRefund(RefundRecord record) {
        if (record.journalEntryId() != null) return record.journalEntryId();
        if (record.productRefundKobo() + record.shippingRefundKobo() == 0) return null;
        // Paystack takes refunds from the money it still holds for us. Only a bank transfer leaves our own account.
        String entry = postLedgerRefund(record.id(), record.orderId(), record.productRefundKobo(), record.shippingRefundKobo(),
                "paystack".equals(record.method()) ? "1100" : "1200");
        ledger.linkRefundJournal(record.id(), entry);
        return entry;
    }

    private String postLedgerRefund(String refundId, String orderId, int product, int shipping, String paidFrom) {
        var lines = new ArrayList<JournalLine>();
        if (ledger.holdsDeposit(orderId)) {
            lines.add(new JournalLine("2100", Math.addExact(product, shipping), 0));
            product = Math.addExact(product, shipping);
            shipping = 0;
        } else if (product > 0) lines.add(new JournalLine("4900", product, 0));
        if (shipping > 0) lines.add(new JournalLine("4910", shipping, 0));
        lines.add(new JournalLine(paidFrom, 0, Math.addExact(product, shipping)));
        return post("order-refund:" + refundId, "order_refund", "Order refund " + shortId(orderId),
                new RefundMetadata(orderId, refundId), lines);
    }


    private String post(String reference, String kind, String description, JournalMetadata metadata, List<JournalLine> lines) {
        if (ledger.journalExists(reference)) return null;
        long debit = 0, credit = 0;
        for (var line : lines) {
            if (line.debit() < 0 || line.credit() < 0 || line.debit() > 0 && line.credit() > 0)
                throw new BadRequestException("Invalid journal line");
            if (line.debit() == 0 && line.credit() == 0) throw new BadRequestException("Journal line must have debit or credit");
            debit += line.debit(); credit += line.credit();
        }
        if (debit != credit) throw new BadRequestException("Unbalanced journal: debit " + debit + " !== credit " + credit);
        String id = UUID.randomUUID().toString();

        if (!ledger.insertJournal(id, reference, kind, description, metadata)) return null;
        for (var line : lines) {
            var account = ledger.activeAccountId(line.account());
            if (account == null) throw new BadRequestException("Unknown ledger account code " + line.account());
            ledger.insertLine(UUID.randomUUID().toString(), id, account, line);
        }
        return id;
    }

    private static String shortId(String id) { return id.substring(0, Math.min(id.length(), 8)); }
}
