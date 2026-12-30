package com.geezee.api.orders.service;

import com.geezee.api.admin.templates.service.TemplateService;
import com.geezee.api.auth.domain.SessionUser;
import com.geezee.api.location.service.DeliveryLocationService;
import com.geezee.api.orders.repository.OrderRepository;
import com.geezee.api.orders.web.OrderResponses.Receipt;
import com.geezee.api.web.ApiStatusException;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/** Fills the shop's {@code order_receipt} template for one paid order. */
@Service
public class ReceiptService {
    private final OrdersService orders;
    private final OrderRepository rows;
    private final DeliveryLocationService locations;
    private final TemplateService templates;

    public ReceiptService(OrdersService orders, OrderRepository rows, DeliveryLocationService locations, TemplateService templates) {
        this.orders = orders; this.rows = rows; this.locations = locations; this.templates = templates;
    }

    public Receipt receipt(String id, String token, SessionUser user) {
        var order = orders.requireBuyer(id, token, user);
        if (!"paid".equals(order.status())) throw new ApiStatusException(HttpStatus.CONFLICT, "There is no receipt until the order is paid");
        var items = new StringBuilder();
        for (var item : rows.items(id))
            row(items, item.productName() + " — " + item.variantLabel() + " × " + item.quantity(),
                    OrdersService.naira((long) item.unitPriceKobo() * item.quantity()));
        // Without it the lines would not add up to the total.
        row(items, order.pickup() ? "Pickup" : "Delivery", order.deliveryFeeKobo() == 0 ? "Free" : OrdersService.naira(order.deliveryFeeKobo()));
        String number = OrdersService.orderNumber(id);
        String html = templates.renderDocument("order_receipt", Map.of(
                "orderNumber", number,
                "orderDate", OrdersService.LONG_DATE.format(order.paidAt() == null ? order.createdAt() : order.paidAt()),
                "customerName", order.customerName(), "customerEmail", order.customerEmail(),
                "totalFormatted", OrdersService.naira(order.totalKobo()),
                "deliveryAddress", order.pickup() ? "Pickup" : DeliveryLocationService.line(locations.find(order.deliveryLocationId())),
                "orderItemsHtml", items.toString()));
        return new Receipt("geezee-receipt-" + number + ".html", html);
    }

    private static void row(StringBuilder to, String label, String amount) {
        to.append("<tr><td>").append(TemplateService.escape(label)).append("</td><td class=\"num\">").append(amount).append("</td></tr>");
    }
}
