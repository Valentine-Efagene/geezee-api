package com.geezee.api.payments.service;

import com.geezee.api.ledger.service.LedgerService;
import com.geezee.api.orders.repository.OrderRepository;
import com.geezee.api.payments.repository.RefundRepository;
import java.util.Locale;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Moves a stored refund to the state Paystack reports. Safe to repeat and to call out of order. */
@Service
public class RefundUpdates {
    private final RefundRepository refunds;
    private final OrderRepository orders;
    private final LedgerService ledger;
    private final RefundNotificationService notifications;
    private final TransactionTemplate tx;

    public RefundUpdates(RefundRepository refunds, OrderRepository orders, LedgerService ledger,
            RefundNotificationService notifications, TransactionTemplate tx) {
        this.refunds = refunds;
        this.orders = orders;
        this.ledger = ledger;
        this.notifications = notifications;
        this.tx = tx;
    }

    /** Books the ledger and emails the customer once, when the refund first becomes processed. */
    public void apply(String refundId, String paystackRefundId, String status, String message) {
        var processed = tx.execute(t -> {
            var found = refunds.findById(refundId).orElseThrow();
            orders.lock(found.orderId());
            var record = refunds.findById(refundId).orElseThrow();
            if (paystackRefundId != null && record.paystackRefundId() == null) refunds.updatePaystackId(refundId, paystackRefundId);
            if (!moves(record.status(), status)) return null;
            if ("processed".equals(status)) {
                refunds.updateStatus(refundId, status, ledger.postStoredRefund(record));
                return record;
            }
            if ("failed".equals(status) || "needs_attention".equals(status)) refunds.recordFailure(refundId, status, message);
            else refunds.updateStatus(refundId, status, null);
            return null;
        });
        if (processed != null) notifications.refundProcessed(processed.orderId(), processed.netRefundKobo());
    }

    /** Events can arrive late, so an earlier state never replaces a later one. Money that has left always counts. */
    static boolean moves(String from, String to) {
        if ("processed".equals(from) || from.equals(to)) return false;
        if ("processed".equals(to)) return true;
        return !"failed".equals(from) && !"pending".equals(to);
    }

    static String status(String paystackStatus) {
        return switch (paystackStatus.toLowerCase(Locale.ROOT)) {
            case "processed" -> "processed";
            case "processing" -> "processing";
            case "failed" -> "failed";
            case "needs-attention", "needs_attention" -> "needs_attention";
            default -> "pending";
        };
    }
}
