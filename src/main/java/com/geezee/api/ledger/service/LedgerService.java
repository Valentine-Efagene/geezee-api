package com.geezee.api.ledger.service;

import com.geezee.api.ledger.domain.LedgerRows.*;
import com.geezee.api.ledger.repository.LedgerRepository;
import com.geezee.api.ledger.web.LedgerResponses.RefundContext;
import com.geezee.api.ledger.web.LedgerResponses.RefundResult;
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

    private RefundContext context(String id, boolean lock) {
        var order = ledger.paidAmounts(id, lock);
        if (order == null) throw new BadRequestException("Order not found or not paid");
        var totals = ledger.refundTotals(id);
        return new RefundContext(id, order.subtotalKobo(), order.deliveryFeeKobo(), order.totalKobo(), totals.product(),
                totals.shipping(), order.subtotalKobo() - totals.product(), order.deliveryFeeKobo() - totals.shipping());
    }

    @Transactional
    public RefundResult refund(String id, String actor, Integer explicit, int shipping, String kind, Number value, String note) {
        var context = context(id,true);
        int remaining = context.productRemainingKobo();
        int withheld = 0, product;
        if (explicit != null) {
            if (explicit < 0 || explicit > remaining) throw new BadRequestException("Invalid product refund amount");
            product = explicit; kind = "none"; value = null;
        } else if ("none".equals(kind)) {
            product = 0; // Shipping only.
        } else {
            if ("percent".equals(kind)) withheld = (int) Math.floor((double) remaining * value.doubleValue() / 100);
            if ("fixed".equals(kind)) withheld = Math.min(remaining,value.intValue());
            product = remaining - withheld;
        }
        if (shipping > context.shippingRemainingKobo()) throw new BadRequestException("Shipping refund exceeds remaining shipping");
        if ((long) product + shipping <= 0) throw new BadRequestException("Refund must be greater than zero");
        String refund = UUID.randomUUID().toString();
        var lines = new ArrayList<JournalLine>();
        if (product > 0) lines.add(new JournalLine("4900",product,0));
        if (shipping > 0) lines.add(new JournalLine("4910",shipping,0));
        lines.add(new JournalLine("1200",0,Math.addExact(product,shipping)));
        String entry = post("order-refund:" + refund,"order_refund","Order refund " + shortId(id),
                new RefundMetadata(id, refund),lines);
        ledger.insertRefund(new Refund(refund, id, product, shipping, withheld, kind,
                value == null ? null : Math.round(value.doubleValue()), entry, actor, note == null || note.isBlank() ? null : note.trim()));
        return new RefundResult(refund);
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
