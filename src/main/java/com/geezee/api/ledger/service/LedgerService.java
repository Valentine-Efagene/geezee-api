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
    public void postPayment(Order order, String transaction) {
        String id = order.id();
        var lines = new ArrayList<>(List.of(new JournalLine("1100",order.totalKobo(),0),
                new JournalLine("4000",0,order.subtotalKobo())));
        int delivery = order.deliveryFeeKobo();
        if (delivery > 0) lines.add(new JournalLine("4100",0,delivery));
        post("order-payment:" + id,"order_payment","Order payment " + shortId(id),
                new PaymentMetadata(id, transaction),lines);
    }

    @Transactional
    public boolean postSettlement(String id, int effective, int fees, int processed) {
        if (effective < 0 || fees < 0 || processed <= 0) throw new BadRequestException("Invalid settlement amounts");
        if ((long) effective + fees != processed) throw new BadRequestException("Settlement amounts do not balance");
        var lines = new ArrayList<>(List.of(new JournalLine("1200",effective,0)));
        if (fees > 0) lines.add(new JournalLine("5100",fees,0));
        lines.add(new JournalLine("1100",0,processed));
        return post("paystack-settlement:" + id,"paystack_settlement","Paystack settlement " + id,
                new SettlementMetadata(id),lines) != null;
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
    public PostedRefund postRefund(RefundSplit split, String orderId, String actor, String note, String deductionKind,
            Number deductionValue) {
        String refundId = UUID.randomUUID().toString();
        String entry = postLedgerRefund(refundId, orderId, split.productRefundKobo(), split.shippingRefundKobo());
        ledger.insertRefund(new Refund(refundId, orderId, split.productRefundKobo(), split.shippingRefundKobo(),
                split.withheldProductKobo(), deductionKind,
                deductionValue == null ? split.deductionValue() : Math.round(deductionValue.doubleValue()), entry, actor,
                note == null || note.isBlank() ? null : note.trim(), "manual_transfer", "processed", split.netRefundKobo(), null, null));
        return new PostedRefund(refundId, split, entry);
    }

    @Transactional
    public String postStoredRefund(RefundRecord record) {
        if (record.journalEntryId() != null) return record.journalEntryId();
        String entry = postLedgerRefund(record.id(), record.orderId(), record.productRefundKobo(), record.shippingRefundKobo());
        ledger.linkRefundJournal(record.id(), entry);
        return entry;
    }

    @Transactional
    public void insertExternalPaystackRefund(String refundId, String orderId, RefundSplit split, String paystackRefundId) {
        String entry = postLedgerRefund(refundId, orderId, split.productRefundKobo(), split.shippingRefundKobo());
        ledger.insertRefund(new Refund(refundId, orderId, split.productRefundKobo(), split.shippingRefundKobo(), split.withheldProductKobo(),
                "none", null, entry, null, null, "paystack", "processed", split.netRefundKobo(), paystackRefundId, null));
    }

    private String postLedgerRefund(String refundId, String orderId, int product, int shipping) {
        var lines = new ArrayList<JournalLine>();
        if (product > 0) lines.add(new JournalLine("4900", product, 0));
        if (shipping > 0) lines.add(new JournalLine("4910", shipping, 0));
        lines.add(new JournalLine("1200", 0, Math.addExact(product, shipping)));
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
