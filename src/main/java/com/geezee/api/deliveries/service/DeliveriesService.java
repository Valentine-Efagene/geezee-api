package com.geezee.api.deliveries.service;

import com.geezee.api.config.GeezeeProperties;
import com.geezee.api.deliveries.domain.DeliveryRows;
import com.geezee.api.deliveries.domain.DeliveryRows.Correction;
import com.geezee.api.deliveries.domain.DeliveryRows.Update;
import com.geezee.api.deliveries.domain.DeliveryStatus;
import com.geezee.api.deliveries.domain.DeliveryTime;
import com.geezee.api.deliveries.repository.DeliveryRepository;
import com.geezee.api.deliveries.web.DeliveryResponses.*;
import com.geezee.api.deliveries.domain.DeliveryRows.Handoff;
import com.geezee.api.notifications.service.TransactionalEmailService;
import com.geezee.api.orders.domain.OrderRows.Order;
import com.geezee.api.orders.repository.CancellationRepository;
import com.geezee.api.orders.repository.OrderRepository;
import com.geezee.api.orders.service.OrderLinks;
import com.geezee.api.orders.service.OrdersService;
import com.geezee.api.preorders.service.PreOrders;
import com.geezee.api.settings.service.ShopSettingsService;
import com.geezee.api.web.*;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class DeliveriesService {
    private static final DateTimeFormatter RETRY_DAY = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.UK);
    private final DeliveryRepository deliveries;
    private final OrderRepository orders;
    private final TransactionalEmailService email;
    private final ShopSettingsService settings;
    private final GeezeeProperties config;
    private final TransactionTemplate tx;
    private final CancellationRepository cancellations;
    private final OrderLinks links;
    private final PreOrders preOrders;

    public DeliveriesService(DeliveryRepository deliveries, OrderRepository orders, TransactionalEmailService email,
                             ShopSettingsService settings, GeezeeProperties config, TransactionTemplate tx,
                             CancellationRepository cancellations, OrderLinks links, PreOrders preOrders) {
        this.deliveries = deliveries; this.orders = orders; this.email = email;
        this.settings = settings; this.config = config; this.tx = tx;
        this.cancellations = cancellations; this.links = links; this.preOrders = preOrders;
    }

    private record UpdateOutcome(boolean tellCustomer, String riderTokenPlain) {}

    /** A correction skips the usual order of statuses and always has a reason. */
    private enum Kind { UPDATE, CONFIRMED_BY_CODE, CORRECTION }

    public Saved update(String orderId, Update input, String userId) { return save(orderId, input, userId, Kind.UPDATE, true); }

    /** The rider gave the customer's code, so no reason is needed. */
    void confirmedByCode(String orderId, DeliveryRows.Courier courier) {
        save(orderId, delivered(courier), null, Kind.CONFIRMED_BY_CODE, true);
    }

    private static Update delivered(DeliveryRows.Courier courier) {
        return new Update(DeliveryStatus.DELIVERED, courier, "Confirmed with the customer’s delivery code", null, null, null);
    }

    public Saved correct(String orderId, Correction input, String userId) {
        if (input.reason() == null) throw new BadRequestException("Add a reason for the correction");
        var delivery = deliveries.find(orderId);
        var courier = input.courier().empty() && delivery != null ? delivery.courier() : input.courier();
        return save(orderId, new Update(input.status(), courier, null, input.reason(), null, null), userId, Kind.CORRECTION, input.emailCustomer());
    }

    private Saved save(String orderId, Update input, String userId, Kind kind, boolean mayEmail) {
        var update = checked(input);
        UpdateOutcome outcome = tx.execute(status -> {
            var order = orders.lock(orderId);
            if (order == null) throw new NotFoundException("Order not found");
            if (!"paid".equals(order.status())) throw conflict("Only paid orders can be updated");
            var cancellation = cancellations.find(orderId);
            if (cancellation != null && cancellation.open())
                throw conflict(cancellation.byShop() ? "This order is being cancelled. Finish or stop that first"
                        : "The customer asked to cancel this order. Approve or decline that first");
            if (cancellation != null && cancellation.approved()) throw conflict("This order was cancelled");
            if (preOrders.waiting(order)) throw conflict("This pre-order is still waiting for stock");
            if (order.pickup() && update.status() != DeliveryStatus.PREPARING && !update.status().pickup())
                throw new BadRequestException("This order is for pickup, so there is no address to deliver to");
            var row = deliveries.find(orderId);
            var before = row == null ? null : row.status();
            boolean changed = before != update.status();
            var recorded = update;
            if (kind == Kind.CORRECTION) {
                if (!DeliveryStatus.correctionsFor(before, order.pickup()).contains(update.status()))
                    throw conflict(before == null ? "Nothing has been recorded yet, so there is nothing to correct" : "The order already has that status");
            } else if (changed) {
                if (!DeliveryStatus.after(before, order.pickup()).contains(update.status())) throw conflict(notNext(order, before, update.status()));
                if (kind == Kind.UPDATE) recorded = explained(orderId, before, update);
            }
            deliveries.save(orderId, update.status(), update.courier());
            String riderTokenPlain = null;
            if (update.status() == DeliveryStatus.OUT_FOR_DELIVERY && changed) {
                riderTokenPlain = DeliveryHandoffSupport.newRiderToken();
                deliveries.saveHandoff(orderId, DeliveryHandoffSupport.newDeliveryCode(),
                        DeliveryHandoffSupport.hashRiderToken(riderTokenPlain));
            }
            if (kind == Kind.CONFIRMED_BY_CODE) deliveries.riderConfirmed(orderId);
            else if (changed && update.status() != DeliveryStatus.OUT_FOR_DELIVERY) deliveries.clearHandoff(orderId);
            boolean record = changed || update.note() != null;
            if (record) deliveries.addEvent(orderId, recorded, kind == Kind.CORRECTION, userId);
            return new UpdateOutcome(record && mayEmail, riderTokenPlain);
        });
        var order = orders.find(orderId);
        Boolean emailed = outcome.tellCustomer() ? notifyCustomer(order, update) : null;
        String riderHandoffUrl = outcome.riderTokenPlain() == null ? null : riderUrl(outcome.riderTokenPlain());
        return new Saved(details(orderId), emailed, riderHandoffUrl, choices(order));
    }

    /** Checks what this status needs before it is recorded: the customer's code, or a reason. */
    private Update explained(String orderId, DeliveryStatus before, Update update) {
        if (update.status() == DeliveryStatus.DELIVERED && update.deliveryCode() != null) {
            var handoff = before == DeliveryStatus.OUT_FOR_DELIVERY ? deliveries.handoff(orderId) : null;
            if (handoff == null || !DeliveryHandoffSupport.deliveryCodeMatches(handoff.deliveryCode(), update.deliveryCode()))
                throw new BadRequestException("That code does not match. Check with the customer, or give a reason instead");
            return update.note() != null ? update : delivered(update.courier());
        }
        if (update.reason() != null) return update;
        if (update.status() == DeliveryStatus.DELIVERED)
            throw new BadRequestException("Add a reason for marking this delivered without the customer's code");
        if (update.status() == DeliveryStatus.FAILED) throw new BadRequestException("Add the reason the delivery failed");
        if (update.status() == DeliveryStatus.RETURNED_TO_STORE && before != DeliveryStatus.FAILED)
            throw new BadRequestException("Add the reason the order was returned");
        return update;
    }

    private static String notNext(Order order, DeliveryStatus before, DeliveryStatus to) {
        if (!order.pickup() && to.pickup()) return "This order is for delivery. If the customer will collect it, correct the status instead";
        return before == null ? "Record an earlier step first"
                : "This cannot follow the order's current status. If that status is wrong, correct it instead";
    }

    public Choices choices(Order order) {
        var delivery = deliveries.find(order.id());
        var now = delivery == null ? null : delivery.status();
        return new Choices(codes(DeliveryStatus.after(now, order.pickup())), codes(DeliveryStatus.correctionsFor(now, order.pickup())));
    }

    private static List<String> codes(List<DeliveryStatus> statuses) { return statuses.stream().map(DeliveryStatus::code).toList(); }

    private static ApiStatusException conflict(String message) { return new ApiStatusException(HttpStatus.CONFLICT, message); }

    private String riderUrl(String token) { return config.storeUrl() + "/r/" + token; }

    public RiderLinkChanged newRiderLink(String orderId) {
        String token = DeliveryHandoffSupport.newRiderToken();
        tx.executeWithoutResult(status -> {
            var handoff = lockOutForDelivery(orderId);
            String code = handoff.deliveryCode() != null ? handoff.deliveryCode() : DeliveryHandoffSupport.newDeliveryCode();
            deliveries.saveHandoff(orderId, code, DeliveryHandoffSupport.hashRiderToken(token));
        });
        return new RiderLinkChanged(details(orderId), riderUrl(token));
    }

    public RiderLinkChanged revokeRiderLink(String orderId) {
        tx.executeWithoutResult(status -> {
            lockOutForDelivery(orderId);
            deliveries.revokeRiderLink(orderId);
        });
        return new RiderLinkChanged(details(orderId), null);
    }

    private Handoff lockOutForDelivery(String orderId) {
        var order = orders.lock(orderId);
        if (order == null) throw new NotFoundException("Order not found");
        var delivery = deliveries.find(orderId);
        if (!"paid".equals(order.status()) || delivery == null || delivery.status() != DeliveryStatus.OUT_FOR_DELIVERY)
            throw conflict("A rider link only works while the order is out for delivery");
        return deliveries.handoff(orderId);
    }

    private RiderLink riderLink(String orderId) {
        var handoff = deliveries.handoff(orderId);
        if (handoff == null || handoff.riderHandoffTokenHash() == null) return null;
        return new RiderLink(ApiTime.iso(handoff.issuedAt()), ApiTime.iso(handoff.openedAt()), ApiTime.iso(handoff.confirmedAt()),
                handoff.confirmedAt() == null && handoff.confirmAttempts() >= settings.deliveryCodeMaxAttempts());
    }

    public Details details(String orderId) {
        var delivery = deliveries.find(orderId);
        return delivery == null ? null
                : new Details(delivery.status().code(), courier(delivery.courier()), events(orderId, true), riderLink(orderId));
    }

    /** {@code showCode} only for the signed-in owner or a signed link: a rider can know the customer's phone. */
    public Tracking tracking(String orderId, boolean showCode) {
        var delivery = deliveries.find(orderId);
        if (delivery == null) return null;
        Handoff handoff = showCode ? deliveries.handoff(orderId) : null;
        String code = delivery.status() == DeliveryStatus.OUT_FOR_DELIVERY && handoff != null
                ? handoff.deliveryCode() : null;
        return new Tracking(delivery.status().code(), delivery.status().headline, code,
                delivery.status().inTransit() ? courier(delivery.courier()) : null, events(orderId, false));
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
        var retryOn = input.status() == DeliveryStatus.FAILED ? input.retryOn() : null;
        if (retryOn != null && retryOn.isBefore(DeliveryTime.today())) throw new BadRequestException("The next try cannot be in the past");
        return new Update(input.status(), new DeliveryRows.Courier(c.riderName(), phone, c.company(), c.trackingNumber()), input.note(),
                input.reason(), input.deliveryCode(), retryOn);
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
                "note", joined("\n", update.note(), update.retryOn() == null ? null : "We will try again on " + RETRY_DAY.format(update.retryOn()) + "."),
                "trackingUrl", links.trackingUrl(order)),
                // An owner who reworded this email may have done it before the code existed, or left the link out.
                handoff == null || handoff.deliveryCode() == null ? List.of() : List.of("deliveryCodeLine", "trackingUrl"));
    }

    private List<Event> events(String orderId, boolean shop) {
        return deliveries.events(orderId).stream().map(e -> new Event(e.status().code(), e.note(), ApiTime.iso(e.createdAt()),
                shop ? e.reason() : null, shop && e.correction(), e.retryOn() == null ? null : e.retryOn().toString())).toList();
    }

    private static Courier courier(DeliveryRows.Courier c) {
        return new Courier(c.riderName(), c.riderPhone(), c.company(), c.trackingNumber());
    }

    private static String joined(String separator, String... parts) {
        return Stream.of(parts).filter(Objects::nonNull).filter(s -> !s.isBlank()).collect(Collectors.joining(separator));
    }
}
