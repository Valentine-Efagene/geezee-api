package com.geezee.api.deliveries.service;

import com.geezee.api.deliveries.domain.DeliveryRows.Courier;
import com.geezee.api.deliveries.domain.DeliveryRows.Handoff;
import com.geezee.api.deliveries.domain.DeliveryStatus;
import com.geezee.api.deliveries.repository.DeliveryRepository;
import com.geezee.api.deliveries.web.DeliveryResponses.RiderConfirm;
import com.geezee.api.deliveries.web.DeliveryResponses.RiderHandoff;
import com.geezee.api.location.service.DeliveryLocationService;
import com.geezee.api.orders.repository.OrderRepository;
import com.geezee.api.orders.service.OrdersService;
import com.geezee.api.settings.service.ShopSettingsService;
import com.geezee.api.web.ApiStatusException;
import com.geezee.api.web.ApiTime;
import com.geezee.api.web.NotFoundException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class RiderHandoffService {
    private final DeliveryRepository deliveries;
    private final OrderRepository orders;
    private final DeliveryLocationService locations;
    private final DeliveriesService deliveryUpdates;
    private final ShopSettingsService settings;
    private final TransactionTemplate tx;

    public RiderHandoffService(DeliveryRepository deliveries, OrderRepository orders, DeliveryLocationService locations,
                               DeliveriesService deliveryUpdates, ShopSettingsService settings, TransactionTemplate tx) {
        this.deliveries = deliveries;
        this.orders = orders;
        this.locations = locations;
        this.deliveryUpdates = deliveryUpdates;
        this.settings = settings;
        this.tx = tx;
    }

    public RiderHandoff view(String token) {
        var orderId = orderForToken(token);
        var order = orders.find(orderId);
        if (order == null) throw new NotFoundException("Link not found");
        var delivery = deliveries.find(orderId);
        var confirmedAt = deliveries.handoff(orderId).confirmedAt();
        if (delivery == null || delivery.status() != DeliveryStatus.OUT_FOR_DELIVERY && confirmedAt == null)
            throw new ApiStatusException(HttpStatus.GONE, "This delivery link is no longer active");
        deliveries.riderLinkOpened(DeliveryHandoffSupport.hashRiderToken(token.trim()));
        var location = locations.find(order.deliveryLocationId());
        String area = location == null ? ""
                : joined(", ", location.state(), location.city());
        return new RiderHandoff(OrdersService.orderNumber(orderId), area,
                delivery.status().code(), ApiTime.iso(confirmedAt));
    }

    public RiderConfirm confirm(String token, String code) {
        var orderId = orderForToken(token);
        int maxAttempts = settings.deliveryCodeMaxAttempts();
        boolean matched = Boolean.TRUE.equals(tx.execute(status -> {
            // One code at a time, so guesses sent together cannot slip past the limit.
            orders.lock(orderId);
            var delivery = deliveries.find(orderId);
            var handoff = deliveries.handoff(orderId);
            if (delivery == null || delivery.status() != DeliveryStatus.OUT_FOR_DELIVERY || handoff == null
                    // The shop may have replaced the link while this waited for its turn.
                    || !DeliveryHandoffSupport.hashRiderToken(token.trim()).equals(handoff.riderHandoffTokenHash()))
                throw new ApiStatusException(HttpStatus.GONE, "This delivery link is no longer active");
            if (handoff.confirmAttempts() >= maxAttempts)
                throw new ApiStatusException(HttpStatus.TOO_MANY_REQUESTS,
                        "Too many wrong codes. Ask the shop to send a new link.");
            if (!DeliveryHandoffSupport.deliveryCodeMatches(handoff.deliveryCode(), code)) {
                deliveries.incrementHandoffAttempts(orderId);
                return false;
            }
            var courier = delivery.courier();
            deliveryUpdates.confirmedByCode(orderId, courier == null ? new Courier(null, null, null, null) : courier);
            return true;
        }));
        // Thrown out here because an error inside would undo the count.
        if (!matched) throw new ApiStatusException(HttpStatus.UNAUTHORIZED, "That code does not match. Check with the customer.");
        return new RiderConfirm(true, "Delivery recorded. You can close this page.",
                OrdersService.orderNumber(orderId), ApiTime.iso(deliveries.handoff(orderId).confirmedAt()));
    }

    private String orderForToken(String token) {
        if (token == null || token.isBlank()) throw new NotFoundException("Link not found");
        String orderId = deliveries.orderIdForTokenHash(DeliveryHandoffSupport.hashRiderToken(token.trim()));
        if (orderId == null) throw new NotFoundException("Link not found");
        return orderId;
    }

    private static String joined(String separator, String... parts) {
        return java.util.stream.Stream.of(parts).filter(s -> s != null && !s.isBlank())
                .collect(java.util.stream.Collectors.joining(separator));
    }
}