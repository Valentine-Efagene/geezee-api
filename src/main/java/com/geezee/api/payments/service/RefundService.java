package com.geezee.api.payments.service;

import com.geezee.api.admin.finance.domain.RefundCommand;
import com.geezee.api.ledger.service.LedgerService;
import com.geezee.api.ledger.web.LedgerResponses.AdminRefundResult;
import com.geezee.api.orders.domain.OrderRows.Order;
import com.geezee.api.orders.repository.OrderRepository;
import com.geezee.api.orders.service.OrdersService;
import com.geezee.api.payments.domain.RefundRecord;
import com.geezee.api.payments.domain.RefundSplit;
import com.geezee.api.payments.domain.RefundSplitCalculator;
import com.geezee.api.payments.repository.RefundRepository;
import com.geezee.api.payments.service.PaystackClient.PaystackRefundException;
import com.geezee.api.web.ApiStatusException;
import com.geezee.api.web.BadRequestException;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RefundService {
    private final LedgerService ledger;
    private final PaystackClient paystack;
    private final RefundRepository refunds;
    private final OrderRepository orders;
    private final RefundNotificationService notifications;

    public RefundService(LedgerService ledger, PaystackClient paystack, RefundRepository refunds, OrderRepository orders,
            RefundNotificationService notifications) {
        this.ledger = ledger;
        this.paystack = paystack;
        this.refunds = refunds;
        this.orders = orders;
        this.notifications = notifications;
    }

    @Transactional
    public AdminRefundResult create(RefundCommand body, String actor) {
        validateDeductionShape(body);
        String method = resolveMethod(body.orderId(), body.method(), orders.find(body.orderId()));
        var context = ledger.context(body.orderId(), true);
        if (refunds.hasOpenRefund(body.orderId())) throw new BadRequestException("A refund is already pending for this order");
        String deductionKind = deductionKind(body);
        Number deductionValue = deductionValue(body);
        var split = RefundSplitCalculator.compute(context.productRemainingKobo(), context.shippingRemainingKobo(),
                body.product(), body.shipping() == null ? 0 : body.shipping(), deductionKind, deductionValue);
        if (split.netRefundKobo() > context.totalKobo() - context.productRefundedKobo() - context.shippingRefundedKobo())
            throw new BadRequestException("Refund exceeds remaining paid amount");
        if ("manual_transfer".equals(method)) return manual(body, actor, split, deductionKind, deductionValue);
        return paystack(body, actor, split, deductionKind, deductionValue);
    }

    private AdminRefundResult manual(RefundCommand body, String actor, RefundSplit split, String deductionKind, Number deductionValue) {
        var posted = ledger.postRefund(split, body.orderId(), actor, body.note(), deductionKind, deductionValue);
        return AdminRefundResult.from(posted, "manual_transfer", "processed");
    }

    private AdminRefundResult paystack(RefundCommand body, String actor, RefundSplit split, String deductionKind, Number deductionValue) {
        var order = orders.find(body.orderId());
        if (order == null) throw new BadRequestException("Order not found or not paid");
        String reference = order.paystackReference();
        if (reference == null || reference.isBlank()) reference = order.id();
        String refundId = UUID.randomUUID().toString();
        refunds.insert(new RefundRecord(refundId, body.orderId(), split.productRefundKobo(), split.shippingRefundKobo(),
                split.withheldProductKobo(), deductionKind, split.deductionValue(), null, actor, trimmed(body.note()),
                "paystack", "pending", split.netRefundKobo(), null, null));
        try {
            var rsp = paystack.refund(reference, split.netRefundKobo(), trimmed(body.note()),
                    "Order " + OrdersService.orderNumber(body.orderId()));
            refunds.updatePaystackId(refundId, rsp.id());
            return new AdminRefundResult(refundId, "paystack", mapPaystackStatus(rsp.status()), split.productRefundKobo(),
                    split.shippingRefundKobo(), split.withheldProductKobo(), split.netRefundKobo(), rsp.id());
        } catch (PaystackRefundException ex) {
            refunds.recordFailure(refundId, "failed", ex.getMessage());
            throw new ApiStatusException(HttpStatus.BAD_REQUEST, ex.getMessage());
        }
    }

    private static String mapPaystackStatus(String status) {
        return switch (status.toLowerCase(Locale.ROOT)) {
            case "processed" -> "processed";
            case "processing" -> "processing";
            case "failed" -> "failed";
            case "needs-attention", "needs_attention" -> "needs_attention";
            default -> "pending";
        };
    }

    private static void validateDeductionShape(RefundCommand body) {
        var product = body.product();
        var shipping = body.shipping();
        var fixed = body.fixed();
        var percent = body.percent();
        if (product != null && (percent != null || fixed != null))
            throw new BadRequestException("Use productRefundKobo or a deduction helper, not both");
        if (percent != null && fixed != null) throw new BadRequestException("Use only one product deduction mode");
        if (product == null && percent == null && fixed == null && (shipping == null || shipping == 0))
            throw new BadRequestException("Specify product refund, deduction, or shipping refund");
    }

    private static String deductionKind(RefundCommand body) {
        if (body.percent() != null) return "percent";
        if (body.fixed() != null) return "fixed";
        return "none";
    }

    private static Number deductionValue(RefundCommand body) {
        if (body.percent() != null) return body.percent();
        if (body.fixed() != null) return body.fixed();
        return null;
    }

    private static String resolveMethod(String orderId, String requested, Order order) {
        if (requested != null && !requested.isBlank()) {
            String normalized = requested.trim().toLowerCase(Locale.ROOT);
            if ("paystack".equals(normalized) || "manual_transfer".equals(normalized)) return normalized;
            throw new BadRequestException("Invalid refund method");
        }
        if (order == null || !"paid".equals(order.status())) throw new BadRequestException("Order not found or not paid");
        if (order.paystackTransactionId() != null && !order.paystackTransactionId().isBlank()) return "paystack";
        return "manual_transfer";
    }

    private static String trimmed(String note) { return note == null || note.isBlank() ? null : note.trim(); }
}