package com.geezee.api.admin.finance.service;

import com.geezee.api.admin.finance.web.SettlementSyncResponse;
import com.geezee.api.ledger.service.LedgerService;
import com.geezee.api.ledger.web.LedgerResponses.AdminRefundResult;
import com.geezee.api.payments.service.PaystackClient;
import com.geezee.api.payments.service.RefundService;
import com.geezee.api.web.BadRequestException;
import org.springframework.stereotype.Service;

@Service
public class AdminFinanceService {
    private final LedgerService ledger;
    private final PaystackClient paystack;
    private final RefundService refunds;
    public AdminFinanceService(LedgerService ledger, PaystackClient paystack, RefundService refunds) {
        this.ledger = ledger; this.paystack = paystack; this.refunds = refunds;
    }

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

    public AdminRefundResult refund(com.geezee.api.admin.finance.domain.RefundCommand body, String actor) {
        return refunds.create(body, actor);
    }

    private static int amount(String s) {
        double n = Double.parseDouble(s);
        if (!Double.isFinite(n) || n < 0 || n > Integer.MAX_VALUE) throw new IllegalArgumentException();
        return (int) Math.round(n);
    }
}
