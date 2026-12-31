package com.geezee.api.waitlist.service;

import com.geezee.api.config.GeezeeProperties;
import com.geezee.api.notifications.service.TransactionalEmailService;
import com.geezee.api.waitlist.repository.WaitlistRepository;
import com.geezee.api.waitlist.web.WaitlistResponses.*;
import com.geezee.api.web.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class WaitlistService {
    private final WaitlistRepository waitlist;
    private final TransactionalEmailService emails;
    private final GeezeeProperties config;
    private final TransactionTemplate transactions;
    private final StockAlerts alerts;

    public WaitlistService(WaitlistRepository waitlist, TransactionalEmailService emails, GeezeeProperties config,
                           TransactionTemplate transactions, StockAlerts alerts) {
        this.waitlist = waitlist; this.emails = emails; this.config = config; this.transactions = transactions; this.alerts = alerts;
    }

    public List<Entry> list(String id) {
        return waitlist.list(id).stream().map(r -> new Entry(r.id(), r.productId(), r.name(), r.email(), r.phone(),
                r.preferredLength(), ApiTime.iso(r.createdAt()), ApiTime.iso(r.notifiedAt()), r.notifyStatus(), r.notifyError(),
                r.variantId(), r.variantLabel())).toList();
    }

    public String csv(String id) {
        var lines = new ArrayList<String>();
        lines.add("name,email,phone,preferred_length,created_at,notified_at,back_in_stock_option");
        for (var e : list(id)) lines.add(String.join(",", csvValue(e.name()), csvValue(e.email()), csvValue(e.phone()),
                csvValue(e.preferredLength()), csvValue(e.createdAt()), csvValue(e.notifiedAt()), csvValue(e.variantLabel())));
        return String.join("\n", lines);
    }

    public NotifyResult notify(String id) {
        var product = waitlist.findPublishedProduct(id);
        if (product == null) throw new ApiStatusException(HttpStatus.CONFLICT, "Product must be published before notifying waitlist");
        if (!waitlist.hasStock(id)) throw new ApiStatusException(HttpStatus.CONFLICT, "Add prices and stock before notifying the waitlist");
        String url = config.storeUrl() + "/products/" + product.slug();
        int sent = 0, failed = 0;
        for (var candidate : waitlist.pending(id)) {
            Boolean result = transactions.execute(tx -> {
                var row = waitlist.lockPending(candidate);
                if (row == null) return null;
                boolean ok = emails.deliver("product_drop", row.email(), Map.of("customer_name", row.name(),
                        "product_name", product.name(), "product_url", url));
                if (ok) waitlist.markSent(row.id());
                else waitlist.markFailed(row.id());
                return ok;
            });
            if (Boolean.TRUE.equals(result)) sent++;
            else if (Boolean.FALSE.equals(result)) failed++;
        }
        var back = alerts.sendFor(id);
        return new NotifyResult(sent + failed + back.attempted(), sent + back.sent(), failed + back.failed());
    }

    private static String csvValue(Object value) {
        String s = value == null ? "" : value.toString();
        // Spreadsheets run cells starting with these as formulas; shoppers type these values. Phone numbers stay as they are.
        if (s.matches("(?s)[=+@\\-\t\r].*") && !s.matches("\\+[\\d ()-]+")) s = "'" + s;
        return s.matches("(?s).*[\",\\r\\n].*") ? "\"" + s.replace("\"","\"\"") + "\"" : s;
    }
}
