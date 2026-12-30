package com.geezee.api.admin.finance.web;

import com.geezee.api.ledger.domain.LedgerRows.ReportQuery;
import com.geezee.api.web.BadRequestException;
import java.time.Instant;
import java.util.Set;

public record FinanceQuery(String all, String from, String to, String kind, String accountCode, String limit) {
    public ReportQuery toQuery() {
        if (all != null && !Set.of("","true","1").contains(all)) throw new BadRequestException("Invalid all");
        var start = timestamp(from);
        var end = timestamp(to);
        if (kind != null && !Set.of("order_payment","order_refund","paystack_settlement","ledger_adjustment","paystack_fee").contains(kind))
            throw new BadRequestException("Invalid kind");
        var account = accountCode;
        if (account != null && account.length() > 16) throw new BadRequestException("Invalid accountCode");
        int size = 50;
        if (limit != null) {
            try {
                double n = Double.parseDouble(limit);
                size = (int) n;
                if (n != size || size < 1 || size > 200) throw new IllegalArgumentException();
            } catch (IllegalArgumentException ex) { throw new BadRequestException("Invalid limit"); }
        }
        if ("1".equals(all) || "true".equals(all)) { start = null; end = null; }
        return new ReportQuery(start, end, size, kind, account);
    }
    private static Instant timestamp(String s) {
        if (s == null) return null;
        try {
            if (!s.endsWith("Z")) throw new IllegalArgumentException();
            return Instant.parse(s);
        } catch (RuntimeException ex) { throw new BadRequestException("Invalid date range"); }
    }
}
