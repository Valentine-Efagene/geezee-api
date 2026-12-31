package com.geezee.api.ledger.service;

import com.geezee.api.ledger.domain.LedgerRows.JournalEntry;
import com.geezee.api.ledger.domain.LedgerRows.ReportQuery;
import com.geezee.api.ledger.repository.LedgerReportingRepository;
import com.geezee.api.ledger.web.LedgerResponses.*;
import com.geezee.api.orders.service.OrdersService;
import com.geezee.api.web.ApiTime;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class LedgerReportingService {
    private final LedgerReportingRepository ledger;
    public LedgerReportingService(LedgerReportingRepository ledger) { this.ledger = ledger; }

    public Summary summary(ReportQuery query) {
        long product = ledger.balance("4000", query), shipping = ledger.balance("4100", query);
        long productRefund = ledger.balance("4900", query), shippingRefund = ledger.balance("4910", query);
        var refunds = ledger.refundStats(query);
        long kept = ledger.balance("4200", query);
        long net = product - productRefund + shipping - shippingRefund + kept, fees = ledger.balance("5100", query);
        return new Summary(product, shipping, productRefund, shippingRefund, product - productRefund, shipping - shippingRefund,
                net, refunds.withheld(), productRefund + shippingRefund,
                ledger.balance("1100", null), ledger.balance("1200", null), refunds.count(), ledger.paidOrderCount(query),
                fees, net - fees, ledger.paymentsWithoutFee(), refunds.kept(),
                kept, ledger.balance("2100", null));
    }

    /** Oldest first, ending today. */
    public List<DailyRevenue> dailyRevenue(int days) {
        return ledger.dailyRevenue(days).stream()
                .map(d -> new DailyRevenue(d.day(), d.collectedKobo(), d.refundsKobo(), d.collectedKobo() - d.refundsKobo())).toList();
    }

    public Integer paymentFee(String orderId) { return ledger.paymentFee(orderId); }

    public List<AccountBalance> accounts() {
        return ledger.accounts().stream().map(a -> new AccountBalance(a.code(), a.name(), a.type(), a.balanceKobo())).toList();
    }

    public List<Journal> journal(ReportQuery query) { return attachLines(ledger.journal(query), true); }

    public List<Journal> orderJournal(String id) { return attachLines(ledger.orderJournal(id), false); }

    public List<RefundReport> refunds(ReportQuery query) {
        return ledger.refunds(query).stream().map(r -> new RefundReport(r.id(), r.orderId(), r.productRefundKobo(),
                r.shippingRefundKobo(), r.withheldProductKobo(), r.netRefundKobo(), r.method(), r.status(), r.paystackRefundId(),
                r.note(), ApiTime.iso(r.createdAt()), r.customerName(), OrdersService.orderNumber(r.orderId()),
                ApiTime.iso(r.processedAt()), r.restockingKeptKobo())).toList();
    }

    private List<Journal> attachLines(List<JournalEntry> entries, boolean lineId) {
        return entries.stream().map(entry -> new Journal(entry.id(), entry.reference(), entry.kind(), ApiTime.iso(entry.postedAt()),
                entry.description(), entry.metadata(), ledger.lines(entry.id(), lineId).stream()
                        .map(line -> new JournalLine(line.id(), line.debitKobo(), line.creditKobo(), line.accountCode(), line.accountName()))
                        .toList())).toList();
    }
}
