package com.geezee.api.waitlist.service;

import com.geezee.api.config.GeezeeProperties;
import com.geezee.api.notifications.service.TransactionalEmailService;
import com.geezee.api.waitlist.repository.WaitlistRepository;
import com.geezee.api.waitlist.web.WaitlistResponses.NotifyResult;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Emails people whose sold-out option is back. Each request sends a few, so nobody waits long for a page. */
@Service
public class StockAlerts {
    private static final Logger LOG = LoggerFactory.getLogger(StockAlerts.class);
    private static final int WHILE_BROWSING = 3, AFTER_SAVING = 40;
    private final WaitlistRepository waitlist;
    private final TransactionalEmailService emails;
    private final GeezeeProperties config;
    private final TransactionTemplate tx;

    public StockAlerts(WaitlistRepository waitlist, TransactionalEmailService emails, GeezeeProperties config, TransactionTemplate tx) {
        this.waitlist = waitlist; this.emails = emails; this.config = config; this.tx = tx;
    }

    public void sendSome() { send(waitlist.alertsDue(null, WHILE_BROWSING)); }

    /** Also tries again for anyone the last email did not reach. Never a reason for a save to fail. */
    public NotifyResult sendFor(String product) {
        try { return send(waitlist.alertsDue(product, AFTER_SAVING)); }
        catch (RuntimeException ex) {
            LOG.warn("Could not send back-in-stock emails", ex);
            return new NotifyResult(0, 0, 0);
        }
    }

    private NotifyResult send(List<String> due) {
        int sent = 0, failed = 0;
        for (var id : due) {
            Boolean ok = tx.execute(status -> {
                var alert = waitlist.lockAlert(id);
                if (alert == null) return null;
                boolean delivered = emails.deliver("back_in_stock", alert.email(), Map.of(
                        "greeting", alert.name() == null ? "Hello," : "Hello " + alert.name() + ",",
                        "product_name", alert.productName(), "option", alert.variantLabel(),
                        "product_url", config.storeUrl() + "/products/" + alert.slug() + "?option=" + alert.variantId()));
                if (delivered) waitlist.markSent(id);
                else waitlist.markFailed(id);
                return delivered;
            });
            if (Boolean.TRUE.equals(ok)) sent++;
            else if (Boolean.FALSE.equals(ok)) failed++;
        }
        return new NotifyResult(sent + failed, sent, failed);
    }
}
