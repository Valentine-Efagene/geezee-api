package com.geezee.api.admin.finance.service;

import com.geezee.api.admin.finance.domain.RefundCommand;
import com.geezee.api.admin.finance.web.SettlementSyncResponse;
import com.geezee.api.ledger.service.LedgerService;
import com.geezee.api.ledger.web.LedgerResponses.RefundResult;
import com.geezee.api.payments.service.PaystackClient;
import com.geezee.api.web.BadRequestException;
import org.springframework.stereotype.Service;

@Service
public class AdminFinanceService {
    private final LedgerService ledger;
    private final PaystackClient paystack;
    public AdminFinanceService(LedgerService ledger, PaystackClient paystack) { this.ledger = ledger; this.paystack = paystack; }

    public SettlementSyncResponse sync() {
        var rows = paystack.settlements(50, 40);
        int posted = 0, duplicate = 0, skipped = 0;
        for (var row : rows) {
            try {
                if (row.id().isEmpty()) throw new IllegalArgumentException();
                int fee = row.fees() == null ? 0 : amount(row.fees());
                if (ledger.postSettlement(row.id(), amount(row.effective()), fee, amount(row.processed()))) posted++;
                else duplicate++;
            } catch (RuntimeException ex) { skipped++; }
        }
        return new SettlementSyncResponse(rows.size(), posted, duplicate, skipped);
    }

    public RefundResult refund(RefundCommand body, String actor) {
        var product = body.product();
        var shipping = body.shipping();
        var fixed = body.fixed();
        var percent = body.percent();
        if (product != null && (percent != null || fixed != null))
            throw new BadRequestException("Use productRefundKobo or a deduction helper, not both");
        if (percent != null && fixed != null) throw new BadRequestException("Use only one product deduction mode");
        if (product == null && percent == null && fixed == null && (shipping == null || shipping == 0))
            throw new BadRequestException("Specify product refund, deduction, or shipping refund");
        // Not a conditional expression: Java would unbox both sides and fail on the null one.
        Number value = fixed;
        if (percent != null) value = percent;
        return ledger.refund(body.orderId(), actor, product, shipping == null ? 0 : shipping,
                percent != null ? "percent" : fixed != null ? "fixed" : "none", value, body.note());
    }

    private static int amount(String s) {
        double n = Double.parseDouble(s);
        if (!Double.isFinite(n) || n < 0 || n > Integer.MAX_VALUE) throw new IllegalArgumentException();
        return (int) Math.round(n);
    }
}
