package com.geezee.api.admin.dashboard.service;

import com.geezee.api.admin.dashboard.repository.DashboardRepository;
import com.geezee.api.admin.dashboard.web.DashboardResponses.*;
import com.geezee.api.deliveries.repository.DeliveryRepository;
import com.geezee.api.ledger.service.LedgerReportingService;
import com.geezee.api.orders.repository.CancellationRepository;
import com.geezee.api.orders.service.OrdersService;
import com.geezee.api.preorders.service.PreOrders;
import com.geezee.api.web.ApiTime;
import java.time.Instant;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;

@Service
public class DashboardService {
    private final DashboardRepository dashboard;
    private final DeliveryRepository deliveries;
    private final CancellationRepository cancellations;
    private final LedgerReportingService reporting;
    private final PreOrders preOrders;
    public DashboardService(DashboardRepository dashboard, DeliveryRepository deliveries, CancellationRepository cancellations,
            LedgerReportingService reporting, PreOrders preOrders) {
        this.preOrders = preOrders;
        this.reporting = reporting;
        this.dashboard = dashboard; this.deliveries = deliveries; this.cancellations = cancellations;
    }

    public Snapshot snapshot() {
        var stats = dashboard.stats();
        var today = reporting.dailyRevenue(1).get(0);
        var low = dashboard.lowStock().stream()
                .map(p -> new LowStock(p.variantId(), p.productId(), p.sku(), p.label(), p.stock(), p.productName())).toList();
        var recent = dashboard.recentOrders().stream().map(o -> {
            var items = dashboard.items(o.id()).stream().map(i -> i.productName() + " (" + i.variantLabel()
                    + ") ×" + i.quantity()).collect(Collectors.joining(", "));
            var line = o.pickup() ? "Pickup" : Stream.of(o.city(), o.state()).filter(Objects::nonNull).filter(s -> !s.isEmpty()).collect(Collectors.joining(", "));
            return new Recent(o.id(), o.status(), o.customerName(), o.totalKobo(), ApiTime.iso(o.createdAt()), items,
                    line, OrdersService.orderNumber(o.id()), o.deliveryStatus());
        }).toList();
        var top = dashboard.topProducts().stream()
                .map(p -> new TopProduct(p.productName(), p.unitsSold(), p.revenueKobo())).toList();
        return new Snapshot(ApiTime.iso(Instant.now()), new Today(today.netRevenueKobo(), stats.paidOrderCount(),
                today.collectedKobo(), today.refundsKobo()),
                new AwaitingPayment(stats.count(), stats.totalKobo()), deliveries.countToFulfil(), low, recent, top,
                cancellations.open().stream().map(c -> new CancellationRequest(c.orderId(), OrdersService.orderNumber(c.orderId()),
                        c.customerName(), c.totalKobo(), c.reason(), ApiTime.iso(c.requestedAt()))).toList(), stats.lapsed(), preOrders.slots());
    }
}
