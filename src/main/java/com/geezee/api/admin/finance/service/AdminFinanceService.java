package com.geezee.api.admin.finance.service;

import com.geezee.api.admin.finance.web.SettlementSyncResponse;
import com.geezee.api.ledger.service.LedgerService;
import com.geezee.api.ledger.web.LedgerResponses.AdminRefundResult;
import com.geezee.api.payments.service.PaymentFeeService;
import com.geezee.api.payments.service.PaystackClient;
import com.geezee.api.payments.service.RefundService;
import com.geezee.api.web.BadRequestException;
import java.util.Collections;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class AdminFinanceService {
    private static final Logger LOG = LoggerFactory.getLogger(AdminFinanceService.class);
    private final LedgerService ledger;
    private final PaystackClient paystack;
    private final RefundService refunds;
    private final PaymentFeeService fees;
    public AdminFinanceService(LedgerService ledger, PaystackClient paystack, RefundService refunds,
            PaymentFeeService fees) {
        this.ledger = ledger; this.paystack = paystack; this.refunds = refunds; this.fees = fees;
    }

    public SettlementSyncResponse sync() {
        // First, so fees are booked against their own payments, whether or not anything has been paid out.
        int feesRecorded = fees.recordMissing();
        var rows = paystack.settlements(50, 40);
        // Paystack lists the newest first, but a deduction has to be booked before the payout that gives it back.
        Collections.reverse(rows);
        int posted = 0, duplicate = 0, skipped = 0;
        for (var row : rows) {
            try {
                if (row.id().isEmpty()) throw new IllegalArgumentException();
                int fee = row.fees() == null ? 0 : amount(row.fees());
                int effective = amount(row.effective()), processed = amount(row.processed());
                // The figures disagree on what reached the bank, so guessing could overstate it.
                if (row.deductions() && (long) effective + fee == processed)
                    throw new IllegalArgumentException("Paystack reports deductions that its amounts do not show");
                if (ledger.postSettlement(row.id(), effective, fee, processed)) posted++;
                else duplicate++;
            } catch (RuntimeException ex) {
                LOG.warn("Skipped Paystack settlement {} (processed {}, fees {}, effective {}): {}", row.id(), row.processed(),
                        row.fees(), row.effective(), ex.getMessage());
                skipped++;
            }
        }
        return new SettlementSyncResponse(rows.size(), posted, duplicate, skipped, feesRecorded);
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
