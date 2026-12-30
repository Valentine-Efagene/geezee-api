package com.geezee.api.deliveries.service;

import com.geezee.api.config.GeezeeProperties;
import com.geezee.api.deliveries.domain.DeliveryRows;
import com.geezee.api.deliveries.domain.DeliveryRows.Update;
import com.geezee.api.deliveries.domain.DeliveryStatus;
import com.geezee.api.deliveries.repository.DeliveryRepository;
import com.geezee.api.deliveries.web.DeliveryResponses.*;
import com.geezee.api.deliveries.domain.DeliveryRows.Handoff;
import com.geezee.api.notifications.service.TransactionalEmailService;
import com.geezee.api.orders.domain.OrderRows.Order;
import com.geezee.api.orders.repository.CancellationRepository;
import com.geezee.api.orders.repository.OrderRepository;
import com.geezee.api.orders.service.OrderLinks;
import com.geezee.api.orders.service.OrdersService;
import com.geezee.api.settings.service.ShopSettingsService;
import com.geezee.api.web.*;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class DeliveriesService {
    private final DeliveryRepository deliveries;
    private final OrderRepository orders;
    private final TransactionalEmailService email;
    private final ShopSettingsService settings;
    private final GeezeeProperties config;
    private final TransactionTemplate tx;
    private final CancellationRepository cancellations;
    private final OrderLinks links;

    public DeliveriesService(DeliveryRepository deliveries, OrderRepository orders, TransactionalEmailService email,
                             ShopSettingsService settings, GeezeeProperties config, TransactionTemplate tx,
                             CancellationRepository cancellations, OrderLinks links) {
        this.deliveries = deliveries; this.orders = orders; this.email = email;
        this.settings = settings; this.config = config; this.tx = tx;
        this.cancellations = cancellations; this.links = links;
    }

    private record UpdateOutcome(boolean tellCustomer, String riderTokenPlain) {}

    /** Any status may follow any other, so a mistake can be put right. */
    public Saved update(String orderId, Update input, String userId) {
        var update = checked(input);
        UpdateOutcome outcome = tx.execute(status -> {
            var order = orders.lock(orderId);
            if (order == null) throw new NotFoundException("Order not found");
            if (!"paid".equals(order.status()))
                throw new ApiStatusException(HttpStatus.CONFLICT, "Only paid orders can be updated");
            var cancellation = cancellations.find(orderId);
            if (cancellation != null && cancellation.open())
                throw new ApiStatusException(HttpStatus.CONFLICT, "The customer asked to cancel this order. Approve or decline that first");
            if (cancellation != null && cancellation.approved())
                throw new ApiStatusException(HttpStatus.CONFLICT, "This order was cancelled");
            if (order.pickup() && update.status() != DeliveryStatus.PREPARING && !update.status().pickup())
                throw new BadRequestException("This order is for pickup, so there is no address to deliver to");
            var before = deliveries.find(orderId);
            deliveries.save(orderId, update.status(), update.courier());
            String riderTokenPlain = null;
            if (update.status() == DeliveryStatus.OUT_FOR_DELIVERY
                    && (before == null || before.status() != DeliveryStatus.OUT_FOR_DELIVERY)) {
                riderTokenPlain = DeliveryHandoffSupport.newRiderToken();
                deliveries.saveHandoff(orderId, DeliveryHandoffSupport.newDeliveryCode(),
                        DeliveryHandoffSupport.hashRiderToken(riderTokenPlain));
            }
            if (update.status() == DeliveryStatus.DELIVERED || update.status() == DeliveryStatus.PICKED_UP) {
                deliveries.clearHandoff(orderId);
            }
            boolean tellCustomer = before == null || before.status() != update.status() || update.note() != null;
            if (tellCustomer) deliveries.addEvent(orderId, update.status(), update.note(), userId);
            return new UpdateOutcome(tellCustomer, riderTokenPlain);
        });
        Boolean emailed = outcome.tellCustomer() ? notifyCustomer(orders.find(orderId), update) : null;
        String riderHandoffUrl = outcome.riderTokenPlain() == null ? null
                : config.storeUrl() + "/r/" + outcome.riderTokenPlain();
        return new Saved(details(orderId), emailed, riderHandoffUrl);
    }

    public Details details(String orderId) {
        var delivery = deliveries.find(orderId);
        return delivery == null ? null
                : new Details(delivery.status().code(), courier(delivery.courier()), events(orderId));
    }

    /** {@code showCode} only for the signed-in owner or a signed link: a rider can know the customer's phone. */
    public Tracking tracking(String orderId, boolean showCode) {
        var delivery = deliveries.find(orderId);
        if (delivery == null) return null;
        Handoff handoff = showCode ? deliveries.handoff(orderId) : null;
        String code = delivery.status() == DeliveryStatus.OUT_FOR_DELIVERY && handoff != null
                ? handoff.deliveryCode() : null;
        return new Tracking(delivery.status().code(), delivery.status().headline, code,
                delivery.status().inTransit() ? courier(delivery.courier()) : null, events(orderId));
    }

    public List<Listed> list(boolean done) {
        return (done ? deliveries.fulfilled() : deliveries.toFulfil()).stream().map(d -> new Listed(d.orderId(),
                OrdersService.orderNumber(d.orderId()), d.customerName(), d.customerPhone(),
                d.pickup(), joined(", ", d.address(), d.city(), d.state()),
                orders.items(d.orderId()).stream().map(i -> i.productName() + " — " + i.variantLabel() + " × " + i.quantity())
                        .collect(Collectors.joining("; ")),
                ApiTime.iso(d.paidAt()), d.status() == null ? null : d.status().code(), d.riderName(), d.riderPhone(),
                d.company(), d.cancellationRequested())).toList();
    }

    private static Update checked(Update input) {
        var c = input.courier();
        String phone = c.riderPhone() == null ? null : OrdersService.normalizePhone(c.riderPhone());
        if (phone != null && !phone.matches("\\+?\\d{7,15}")) throw new BadRequestException("Enter a valid rider phone number");
        boolean rider = c.riderName() != null && phone != null;
        if (input.status() == DeliveryStatus.OUT_FOR_DELIVERY && !rider)
            throw new BadRequestException("Add the rider's name and phone number first");
        if (input.status() == DeliveryStatus.SHIPPED && !rider && c.company() == null)
            throw new BadRequestException("Add the rider's name and phone number, or the delivery company");
        return new Update(input.status(), new DeliveryRows.Courier(c.riderName(), phone, c.company(), c.trackingNumber()), input.note());
    }

    private boolean notifyCustomer(Order order, Update update) {
        var c = update.courier();
        boolean show = update.status().inTransit();
        String number = OrdersService.orderNumber(order.id());
        String rider = joined(", ", c.riderName(), c.riderPhone());
        String company = joined(" · ", c.company(), c.trackingNumber() == null ? null : "Tracking no. " + c.trackingNumber());
        var handoff = update.status() == DeliveryStatus.OUT_FOR_DELIVERY ? deliveries.handoff(order.id()) : null;
        String pickupAddress = update.status() == DeliveryStatus.READY_FOR_PICKUP
                ? settings.getCheckoutSettings().pickupAddress() : null;
        return email.deliver("delivery_update", order.customerEmail(), Map.of(
                "greeting", OrdersService.greeting(order),
                "orderNumber", number,
                "statusHeadline", update.status().headline,
                "riderLine", !show || rider.isEmpty() ? "" : "Rider: " + rider,
                "companyLine", !show || company.isEmpty() ? "" : "Delivery company: " + company,
                "pickupLine", pickupAddress == null ? "" : "Pick up from: " + pickupAddress,
                "deliveryCodeLine", handoff == null || handoff.deliveryCode() == null ? ""
                        : "Delivery code: " + handoff.deliveryCode() + ". Give it to the rider once you have your parcel.",
                "note", update.note() == null ? "" : update.note(),
                "trackingUrl", links.trackingUrl(order)),
                // An owner who reworded this email may have done it before the code existed, or left the link out.
                handoff == null || handoff.deliveryCode() == null ? List.of() : List.of("deliveryCodeLine", "trackingUrl"));
    }

    private List<Event> events(String orderId) {
        return deliveries.events(orderId).stream()
                .map(e -> new Event(e.status().code(), e.note(), ApiTime.iso(e.createdAt()))).toList();
    }

    private static Courier courier(DeliveryRows.Courier c) {
        return new Courier(c.riderName(), c.riderPhone(), c.company(), c.trackingNumber());
    }

    private static String joined(String separator, String... parts) {
        return Stream.of(parts).filter(Objects::nonNull).filter(s -> !s.isBlank()).collect(Collectors.joining(separator));
    }
}
