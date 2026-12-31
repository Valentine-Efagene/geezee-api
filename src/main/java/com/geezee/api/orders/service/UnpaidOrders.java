package com.geezee.api.orders.service;

import com.geezee.api.orders.repository.OrderRepository;
import com.geezee.api.preorders.service.PreOrders;
import com.geezee.api.waitlist.service.StockAlerts;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Puts the stock of abandoned checkouts back on sale. The API runs on Lambda, with nothing to run a timer, so this
 * happens as people browse and check out. Paying later still works: a payment revives a cancelled order.
 */
@Service
public class UnpaidOrders {
    private static final Logger LOG = LoggerFactory.getLogger(UnpaidOrders.class);
    static final int HOLD_MINUTES = 120;
    private static final long BROWSING_INTERVAL_MS = 60_000;
    private final OrderRepository orders;
    private final TransactionTemplate tx;
    private final StockAlerts alerts;
    private final PaymentReminders reminders;
    private final PreOrders preOrders;
    private final ArrivalEmails arrivals;
    private final AtomicLong lastRun = new AtomicLong();

    public UnpaidOrders(OrderRepository orders, TransactionTemplate tx, StockAlerts alerts, PaymentReminders reminders,
            PreOrders preOrders, ArrivalEmails arrivals) {
        this.orders = orders; this.tx = tx; this.alerts = alerts; this.reminders = reminders;
        this.preOrders = preOrders; this.arrivals = arrivals;
    }

    /** At most once a minute, and never a reason for a page to fail. */
    public void releaseWhileBrowsing() {
        long now = System.currentTimeMillis(), previous = lastRun.get();
        if (now - previous < BROWSING_INTERVAL_MS || !lastRun.compareAndSet(previous, now)) return;
        try {
            release();
            // Also covers stock that came back from a cancelled order.
            alerts.sendSome();
            reminders.sendSome();
            arrivals.sendSome();
        } catch (RuntimeException ex) { LOG.warn("Could not release unpaid orders", ex); }
    }

    public void release() {
        // One transaction each, so stock rows are always locked in the same order as at checkout.
        for (var id : orders.unpaidFor(HOLD_MINUTES)) tx.executeWithoutResult(status -> {
            if (!orders.cancelUnpaidFor(id, HOLD_MINUTES)) return;
            preOrders.release(id);
        });
    }
}
