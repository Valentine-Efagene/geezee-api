package com.geezee.api.admin.finance.web;

import com.geezee.api.admin.finance.service.AdminFinanceService;
import com.geezee.api.auth.domain.SessionUser;
import com.geezee.api.ledger.domain.LedgerRows.ReportQuery;
import com.geezee.api.ledger.service.LedgerReportingService;
import com.geezee.api.ledger.web.LedgerResponses.*;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/admin/finance")
class AdminFinanceController {
    private final AdminFinanceService finance;
    private final LedgerReportingService reporting;
    AdminFinanceController(AdminFinanceService finance, LedgerReportingService reporting) {
        this.finance = finance; this.reporting = reporting;
    }

    @GetMapping("/summary") Summary summary(@ModelAttribute FinanceQuery p) { return reporting.summary(p.toQuery()); }
    @GetMapping("/daily-revenue") List<DailyRevenue> dailyRevenue() { return reporting.dailyRevenue(7); }
    @GetMapping("/journal") List<Journal> journal(@ModelAttribute FinanceQuery p) { return reporting.journal(p.toQuery()); }
    @GetMapping("/refunds") List<RefundReport> refunds(@ModelAttribute FinanceQuery p) { return reporting.refunds(p.toQuery()); }
    @GetMapping("/settlements") List<Journal> settlements() {
        return reporting.journal(new ReportQuery(null, null, 100, "paystack_settlement", null));
    }
    @GetMapping("/accounts") List<AccountBalance> accounts() { return reporting.accounts(); }
    @PostMapping("/sync-settlements") SettlementSyncResponse sync() { return finance.sync(); }

    @PostMapping("/refunds")
    @ResponseStatus(HttpStatus.CREATED)
    AdminRefundResult refund(@Valid @RequestBody RefundRequest body, @AuthenticationPrincipal SessionUser user) {
        return finance.refund(body.command(), user.id());
    }
}
