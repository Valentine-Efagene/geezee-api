package com.geezee.api.orders.service;

import com.geezee.api.addresses.domain.CustomerAddress;
import com.geezee.api.addresses.service.CustomerAddressService;
import com.geezee.api.admin.templates.service.TemplateService;
import com.geezee.api.auth.domain.SessionUser;
import com.geezee.api.config.GeezeeProperties;
import com.geezee.api.deliveries.domain.DeliveryStatus;
import com.geezee.api.deliveries.domain.DeliveryTime;
import com.geezee.api.deliveries.service.DeliveriesService;
import com.geezee.api.deliveries.web.DeliveryResponses.Tracking;
import com.geezee.api.ledger.service.LedgerService;
import com.geezee.api.location.domain.DeliveryAddress;
import com.geezee.api.location.domain.DeliveryLocation;
import com.geezee.api.location.service.DeliveryLocationService;
import com.geezee.api.notifications.service.TransactionalEmailService;
import com.geezee.api.orders.domain.CheckoutCommand;
import com.geezee.api.orders.domain.OrderRows.*;
import com.geezee.api.orders.domain.PreviousOrder;
import com.geezee.api.orders.repository.CancellationRepository;
import com.geezee.api.payments.repository.RefundRepository;
import com.geezee.api.orders.repository.OrderPaymentRepository;
import com.geezee.api.orders.repository.OrderRepository;
import com.geezee.api.orders.web.OrderResponses.*;
import com.geezee.api.payments.service.PaymentFeeService;
import com.geezee.api.payments.service.PaystackClient;
import com.geezee.api.plans.domain.PaymentPlan;
import com.geezee.api.plans.domain.Schedule;
import com.geezee.api.plans.service.PlanService;
import com.geezee.api.preorders.service.PreOrders;
import com.geezee.api.settings.service.ShopSettingsService;
import com.geezee.api.users.domain.User;
import com.geezee.api.users.service.UsersService;
import com.geezee.api.web.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import static java.util.Map.entry;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class OrdersService {
    private static final Logger LOG = LoggerFactory.getLogger(OrdersService.class);
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int MAX_REFERENCE_ATTEMPTS = 4;
    static final DateTimeFormatter LONG_DATE = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.UK).withZone(ZoneId.of("Africa/Lagos"));
    private static final DateTimeFormatter SHORT_DATE = DateTimeFormatter.ofPattern("EEE d MMM", Locale.UK);
    private final OrderRepository orders;
    private final DeliveryLocationService locations;
    private final ShopSettingsService settings;
    private final PaystackClient paystack;
    private final LedgerService ledger;
    private final TransactionalEmailService email;
    private final DeliveriesService deliveries;
    private final GeezeeProperties config;
    private final TransactionTemplate tx;
    private final UsersService users;
    private final CustomerAddressService addresses;
    private final CancellationRepository cancellations;
    private final RefundRepository refunds;
    private final OrderLinks links;
    private final PaymentFeeService fees;
    private final OrderPaymentRepository payments;
    private final OrderPlans orderPlans;
    private final PlanService plans;
    private final PreOrders preOrders;

    public OrdersService(OrderRepository orders, DeliveryLocationService locations,
                         ShopSettingsService settings, PaystackClient paystack, LedgerService ledger,
                         TransactionalEmailService email, DeliveriesService deliveries, GeezeeProperties config,
                         TransactionTemplate tx, UsersService users, CustomerAddressService addresses,
                         CancellationRepository cancellations, RefundRepository refunds, OrderLinks links,
                         PaymentFeeService fees, OrderPaymentRepository payments, OrderPlans orderPlans, PlanService plans,
                         PreOrders preOrders) {
        this.orders = orders; this.locations = locations; this.settings = settings;
        this.paystack = paystack; this.ledger = ledger; this.email = email;
        this.deliveries = deliveries; this.config = config; this.tx = tx;
        this.users = users; this.addresses = addresses;
        this.cancellations = cancellations; this.refunds = refunds; this.links = links; this.fees = fees;
        this.payments = payments; this.orderPlans = orderPlans; this.plans = plans; this.preOrders = preOrders;
    }

    private record SelectedVariant(Variant variant, int quantity) {}

    @Transactional
    public Checkout checkout(CheckoutCommand raw, SessionUser user, PreviousOrder previous) {
        var resolved = resolve(raw, user);
        var input = resolved.command();
        String phone = resolved.phone();
        String address = resolved.email();
        String userId = user == null ? null : user.id();
        String key = input.idempotencyKey();
        if (!input.pickup()) {
            if (input.delivery().city().isBlank()) throw new BadRequestException("Select a delivery city or area");
            if (input.delivery().address().isBlank()) throw new BadRequestException("Enter a street address");
        }
        var shop = settings.getCheckoutSettings();
        if (input.pickup() && shop.pickupAddress() == null) throw new BadRequestException("Pickup is not available right now");
        if (!key.isEmpty()) {
            orders.lockCheckoutKey(key);
            var existing = orders.findByCheckoutKey(key);
            if (existing != null && differs(existing, input, shop.defaultDeliveryFeeKobo()) && replaceable(existing.id(), userId)) {
                // The total or its payments change, and a payment link already open still charges the old amount.
                // So this becomes a new order. Paying the old link revives the old order, like any cancelled one.
                release(existing.id());
                existing = null;
            }
            if (existing != null) {
                // Signing in part-way through checkout claims the guest order; any other change of owner is refused.
                boolean sameOwner = existing.userId() == null || existing.userId().equals(userId);
                if (sameOwner && existing.pickup() == input.pickup() && "placed".equals(existing.status())) {
                    var corrected = orders.updateContact(existing.id(), userId, resolved.name(), phone, address,
                            input.pickup() ? null : locations.create(input.delivery()));
                    if (corrected != null) return checkoutResponse(corrected);
                }
                if (!sameOwner || !address.equals(existing.customerEmail()) || !phone.equals(normalizePhone(existing.customerPhone())))
                    throw new ApiStatusException(HttpStatus.CONFLICT, "Checkout idempotency key already used");
                return checkoutResponse(existing);
            }
        }

        if (userId != null) {
            // The same bag from another device or browser continues the order already holding those pieces.
            orders.lockCheckoutKey("user:" + userId);
            var same = orders.findByUser(userId).stream().filter(o -> "placed".equals(o.status()) && sameBag(o.id(), input)).findFirst().orElse(null);
            if (same != null) {
                if (!differs(same, input, shop.defaultDeliveryFeeKobo())) {
                    var continued = orders.updateContact(same.id(), userId, resolved.name(), phone, address,
                            input.pickup() ? null : locations.create(input.delivery()));
                    if (continued != null) {
                        saveAddress(resolved, userId);
                        return checkoutResponse(continued);
                    }
                } else if (replaceable(same.id(), userId)) release(same.id());
            }
        }
        // A changed bag replaces the order it was changed from, which may be holding the last of the same piece.
        if (previous != null) {
            var left = orders.lock(previous.id());
            if (left != null && "placed".equals(left.status()) && isBuyer(left, previous.paymentAccessToken(), user) && sharesPiece(left.id(), input))
                release(left.id());
        }

        String planId = blank(input.planId()) ? PaymentPlan.FULL : input.planId();
        var variants = new ArrayList<SelectedVariant>();
        var ids = new HashSet<String>();
        long subtotal = 0;
        for (var line : input.lines()) {
            if (!ids.add(line.variantId())) throw new BadRequestException("One or more variants are invalid");
            var variant = orders.findVariant(line.variantId(), planId);
            if (variant == null) throw new BadRequestException("One or more variants are invalid");
            subtotal += (long) variant.priceKobo() * line.quantity();
            if (subtotal > Integer.MAX_VALUE) throw new BadRequestException("Order total is too large");
            variants.add(new SelectedVariant(variant, line.quantity()));
        }
        var plan = plans.require(planId, variants.stream().map(v -> v.variant().productId()).toList());
        boolean preOrder = PaymentPlan.PREORDER.equals(plan.kind());
        if (preOrder) checkPreOrder(variants);
        else for (var item : variants) {
            if (!"published".equals(item.variant().productStatus()))
                throw new BadRequestException(item.variant().productName() + " is not available for purchase");
            if (item.variant().stock() < item.quantity()) throw stock(item.variant());
        }
        int fee = deliveryFee(input, shop.defaultDeliveryFeeKobo());
        if (subtotal + fee > Integer.MAX_VALUE) throw new BadRequestException("Order total is too large");
        var schedule = Schedule.of((int) subtotal, fee, plan.steps());
        if (schedule.isEmpty()) throw new ApiStatusException(HttpStatus.CONFLICT, "This order is too small to pay in parts", "PLAN_UNAVAILABLE");
        if (input.expectedTotalKobo() != null && input.expectedTotalKobo() != subtotal + fee)
            throw new ApiStatusException(HttpStatus.CONFLICT, "The price has changed. Check the new total before you pay", "PRICE_CHANGED");
        String location = input.pickup() ? null : locations.create(input.delivery()), id = UUID.randomUUID().toString();
        String reference = newReference();
        var order = orders.insert(new NewOrder(id, userId, reference, resolved.name(), phone, address, input.pickup(), location,
                (int) subtotal, fee, (int) (subtotal + fee), randomHex(32), key.isEmpty() ? null : key,
                new PlanTerms(plan.id(), plan.name(), plan.kind(), plan.graceDays(), plan.cancellationFeeBps(), null)));
        if (!plan.full()) payments.schedule(id, schedule);
        saveAddress(resolved, userId);
        // Lock stock rows in consistent order across checkouts, regardless of cart order.
        if (!preOrder) for (var item : variants.stream().sorted(Comparator.comparing(i -> i.variant().id())).toList())
            if (!orders.reserveStock(item.variant().id(), item.quantity())) throw stock(item.variant());
        for (var item : variants) orders.insertItem(UUID.randomUUID().toString(), id, item.variant(), item.quantity(), preOrder);
        return checkoutResponse(order);
    }

    private static void checkPreOrder(List<SelectedVariant> variants) {
        if (variants.size() != 1 || variants.get(0).quantity() != 1) throw new BadRequestException("Pre-order one piece at a time");
        if (!PreOrders.outOfReach(variants.get(0).variant()))
            throw new ApiStatusException(HttpStatus.CONFLICT, "This is in stock now, so there is no need to pre-order it", "PLAN_UNAVAILABLE");
    }

    private void saveAddress(Resolved resolved, String userId) {
        var input = resolved.command();
        if (!resolved.saveAddress() || userId == null || input.delivery() == null) return;
        addresses.saveFromCheckout(userId, input.delivery().recipientFirstName(), input.delivery().recipientLastName(),
                input.delivery().phone() == null ? resolved.phone() : input.delivery().phone(), input.delivery().whatsappNumber(),
                input.delivery().state(), input.delivery().city(), input.delivery().address(), input.delivery().landmark());
    }

    /** Puts an unpaid order's pieces back on sale and lets the same bag be ordered again. */
    private void release(String id) {
        orders.cancel(id);
        orders.releaseCheckoutKey(id);
        preOrders.release(id);
    }

    private boolean sameBag(String id, CheckoutCommand input) {
        var held = orders.quantities(id).stream().collect(Collectors.toMap(Restock::variantId, Restock::quantity));
        return held.size() == input.lines().size()
                && input.lines().stream().allMatch(line -> Objects.equals(held.get(line.variantId()), line.quantity()));
    }

    private boolean sharesPiece(String id, CheckoutCommand input) {
        var wanted = input.lines().stream().map(CheckoutCommand.Line::variantId).collect(Collectors.toSet());
        return orders.quantities(id).stream().anyMatch(held -> wanted.contains(held.variantId()));
    }

    /** Before a changed bag replaces an order, makes sure it was not paid a moment ago. */
    public void confirmUnpaid(PreviousOrder previous, SessionUser user) {
        var order = orders.find(previous.id());
        if (order == null || !"placed".equals(order.status()) || !isBuyer(order, previous.paymentAccessToken(), user)) return;
        if (List.of("paid", "part_paid").contains(reconcile(order, reference(order)).status()))
            throw new ApiStatusException(HttpStatus.CONFLICT, "Your payment for order " + orderNumber(order.id())
                    + " has arrived. Check your bag before ordering again", "PREVIOUS_ORDER_PAID");
    }

    private record Resolved(CheckoutCommand command, String name, String phone, String email, boolean saveAddress) {}

    private Resolved resolve(CheckoutCommand input, SessionUser session) {
        User account = session == null ? null : users.findById(session.id());
        CustomerAddress saved = null;
        DeliveryAddress delivery = input.delivery();
        if (!input.pickup() && input.addressId() != null) {
            if (account == null) throw new BadRequestException("Sign in to use a saved address");
            saved = addresses.require(account.id(), input.addressId());
            delivery = fromSaved(saved);
        }
        if (!input.pickup() && delivery == null) throw new BadRequestException("Invalid delivery");
        if (input.saveAddress() && account == null) throw new BadRequestException("Sign in to save this address");

        String email = first(input.customerEmail(), account == null ? null : account.email());
        String name = first(input.customerName(), account == null ? null : account.name(), recipientName(delivery, saved));
        if (!blank(input.customerPhone()) && nigerianOrNull(input.customerPhone()) == null)
            throw new BadRequestException("Enter a valid Nigerian phone number");
        if (delivery != null && !blank(delivery.phone()) && nigerianOrNull(delivery.phone()) == null)
            throw new BadRequestException("Enter a valid Nigerian phone number");
        String phone = nigerianOrNull(input.customerPhone());
        if (phone == null && delivery != null) phone = nigerianOrNull(delivery.phone());
        if (phone == null && saved != null) phone = nigerianOrNull(saved.phone());
        if (phone == null && account != null) phone = nigerianOrNull(account.phone());

        if (session == null) {
            if (blank(input.customerName()) || blank(input.customerPhone()) || blank(input.customerEmail()))
                throw new BadRequestException("Enter your name, email and phone number");
            phone = NigerianPhone.require(input.customerPhone());
            name = input.customerName().trim();
            email = input.customerEmail();
        } else {
            if (blank(name)) throw new BadRequestException("Enter your name");
            if (blank(email)) throw new BadRequestException("Enter your email");
            if (phone == null)
                throw new ApiStatusException(HttpStatus.BAD_REQUEST,
                        "Add a phone number to your profile or delivery address before checkout", "PHONE_REQUIRED");
        }

        if (delivery != null) delivery = snapshot(delivery, name, phone);
        if (input.saveAddress() && delivery != null) {
            if (blank(delivery.recipientFirstName()) || blank(delivery.recipientLastName()))
                throw new BadRequestException("Enter the recipient's first and last name to save this address");
            if (blank(delivery.state())) throw new BadRequestException("Invalid state");
        }
        var command = new CheckoutCommand(name, phone, email, input.idempotencyKey(), input.pickup(), input.addressId(),
                input.saveAddress(), delivery, input.lines(), input.planId(), input.expectedTotalKobo());
        return new Resolved(command, name, phone, email, input.saveAddress() && input.addressId() == null);
    }

    private static DeliveryAddress fromSaved(CustomerAddress saved) {
        return new DeliveryAddress("Nigeria", saved.state(), saved.city(), saved.address(), null, null,
                saved.recipientFirstName(), saved.recipientLastName(), saved.phone(), saved.whatsappNumber(), saved.landmark());
    }

    private static DeliveryAddress snapshot(DeliveryAddress delivery, String name, String phone) {
        String first = blank(delivery.recipientFirstName()) ? firstName(name) : delivery.recipientFirstName().trim();
        String last = blank(delivery.recipientLastName()) ? lastName(name) : delivery.recipientLastName().trim();
        String contact = nigerianOrNull(delivery.phone());
        if (contact == null) contact = phone;
        String whatsapp = nigerianOrNull(delivery.whatsappNumber());
        return new DeliveryAddress(delivery.country(), delivery.state(), delivery.city(), delivery.address(),
                delivery.latitude(), delivery.longitude(), first, last, contact, whatsapp, blank(delivery.landmark()) ? null : delivery.landmark().trim());
    }

    private static void requireContact(Order order) {
        if (blank(order.customerName()) || blank(order.customerEmail()) || nigerianOrNull(order.customerPhone()) == null
                && blank(order.customerPhone()))
            throw new ApiStatusException(HttpStatus.BAD_REQUEST,
                    "Add your name, email and phone number before paying", "CONTACT_REQUIRED");
        if (blank(order.customerPhone()))
            throw new ApiStatusException(HttpStatus.BAD_REQUEST,
                    "Add a phone number to your profile or delivery address before checkout", "PHONE_REQUIRED");
    }

    private static String nigerianOrNull(String phone) {
        if (phone == null || phone.isBlank()) return null;
        String normalized = NigerianPhone.normalize(phone);
        return normalized;
    }

    private static String recipientName(DeliveryAddress delivery, CustomerAddress saved) {
        if (saved != null) return (saved.recipientFirstName() + " " + saved.recipientLastName()).trim();
        if (delivery == null) return null;
        String joined = ((delivery.recipientFirstName() == null ? "" : delivery.recipientFirstName()) + " "
                + (delivery.recipientLastName() == null ? "" : delivery.recipientLastName())).trim();
        return joined.isEmpty() ? null : joined;
    }

    private static String first(String... values) {
        for (String value : values) if (!blank(value)) return value.trim();
        return null;
    }

    private static boolean blank(String value) { return value == null || value.isBlank(); }

    private static String firstName(String name) {
        if (blank(name)) return "Customer";
        return name.trim().split(" ", 2)[0];
    }

    private static String lastName(String name) {
        if (blank(name)) return "Customer";
        var parts = name.trim().split(" ", 2);
        return parts.length < 2 ? parts[0] : parts[1];
    }

    private int deliveryFee(CheckoutCommand input, int defaultFee) {
        if (input.pickup()) return 0;
        var stateFee = locations.state(input.delivery()).deliveryFeeKobo();
        return stateFee == null ? defaultFee : stateFee;
    }

    /** Whether an unpaid order is no longer what the shopper is looking at: another plan, delivery fee or total. */
    private boolean differs(Order existing, CheckoutCommand input, int defaultFee) {
        if ("placed".equals(existing.status())) {
            String wanted = input.planId() == null ? PaymentPlan.FULL : input.planId();
            if (!wanted.equals(existing.plan().id())) return true;
            if (input.expectedTotalKobo() != null && input.expectedTotalKobo() != existing.totalKobo()) return true;
        }
        return deliveryFeeDiffers(existing, input, defaultFee);
    }

    /** Only a new choice by the shopper counts: an order keeps the fee it was placed with if the shop changes its fees. */
    private boolean deliveryFeeDiffers(Order existing, CheckoutCommand input, int defaultFee) {
        if (existing.pickup() != input.pickup()) return true;
        if (input.pickup() || !"placed".equals(existing.status())) return false;
        var location = locations.find(existing.deliveryLocationId());
        return location != null && !locations.state(input.delivery()).name().equals(location.state())
                && deliveryFee(input, defaultFee) != existing.deliveryFeeKobo();
    }

    /** Locks the order, so a payment cannot land while it is being replaced. */
    private boolean replaceable(String id, String userId) {
        var order = orders.lock(id);
        return "placed".equals(order.status()) && (order.userId() == null || order.userId().equals(userId));
    }

    /** The order, for whoever placed it. Anyone else is told it does not exist. */
    public Order requireBuyer(String id, String token, SessionUser user) {
        var order = orders.find(id);
        if (order == null || !isBuyer(order, token, user)) throw notFound();
        return order;
    }

    /** False when it turns out to be paid. */
    boolean cancelUnpaid(Order order) { return cancelUnpaid(order, () -> {}); }

    boolean cancelUnpaid(Order order, Runnable record) {
        if (!"placed".equals(reconcile(order, reference(order)).status())) return false;
        return Boolean.TRUE.equals(tx.execute(status -> {
            if (!"placed".equals(orders.lock(order.id()).status())) return false;
            release(order.id());
            record.run();
            return true;
        }));
    }

    /** {@code payAll} only matters for an order paid in parts. */
    public Payment startPayment(String id, String token, boolean payAll, SessionUser user) {
        var order = requireBuyer(id, token, user);
        requireContact(order);
        if ("cancelled".equals(order.status())) order = reconcile(order, reference(order));
        orders.keepHolding(id);
        if (!order.plan().full()) return startPartPayment(id, payAll);
        for (int attempt = 0; attempt < MAX_REFERENCE_ATTEMPTS; attempt++) {
            if (!"placed".equals(order.status())) throw new ApiStatusException(HttpStatus.CONFLICT, "Order is " + order.status());
            try { return new Payment(paystack.initialize(order, reference(order), order.totalKobo())); }
            catch (PaystackClient.DuplicateReferenceException used) {
                // The earlier attempt may have gone through without its webhook reaching us yet.
                order = reconcile(order, reference(order));
                if ("placed".equals(order.status())) {
                    orders.replaceReference(order.id(), order.paystackReference(), nextReference(order.paystackReference()));
                    order = orders.find(order.id());
                }
            }
        }
        throw new ApiStatusException(HttpStatus.BAD_GATEWAY, "Paystack initialize failed");
    }

    private Payment startPartPayment(String id, boolean payAll) {
        for (int attempt = 0; attempt < MAX_REFERENCE_ATTEMPTS; attempt++) {
            var link = orderPlans.link(id, payAll);
            var order = orders.find(id);
            try { return new Payment(paystack.initialize(order, link.reference(), link.amountKobo())); }
            catch (PaystackClient.DuplicateReferenceException used) {
                reconcile(order, link.reference());
                // Its payment went through, so asking for the next one now could charge them twice.
                if (!orderPlans.awaiting(link.reference()))
                    throw new ApiStatusException(HttpStatus.CONFLICT, "Your last payment has just arrived. Reload the page to see what is left");
                orderPlans.retire(link);
            }
        }
        throw new ApiStatusException(HttpStatus.BAD_GATEWAY, "Paystack initialize failed");
    }

    /** GZ-AB12 → GZ-AB12-2 → GZ-AB12-3, so a late payment on an earlier link still finds its order. */
    static String nextReference(String reference) {
        if (reference == null || !reference.matches("GZ-[0-9A-F]+(-\\d{1,6})?")) return newReference();
        var parts = reference.split("-");
        return "GZ-" + parts[1] + "-" + (parts.length < 3 ? 2 : Integer.parseInt(parts[2]) + 1);
    }

    /** Whoever knows the phone sees how the order is doing. Only the buyer sees who and where it is for. */
    public PublicOrder view(String reference, String phone, String token, SessionUser user) {
        var order = orders.resolve(reference, false);
        if (order == null) throw notFound();
        boolean buyer = isBuyer(order, token, user);
        if (!buyer && !knowsPhone(order, phone)) throw notFound();
        // Check the link the shopper came back from, which a retry may since have replaced.
        var current = publicOrder(reconcile(order, reference.equals(order.id()) ? reference(order) : reference), seesCode(order, token, user));
        return buyer ? current : withoutPersonalDetails(current);
    }

    /** {@code token} is the one from checkout, or the key from a link we sent. */
    private boolean isBuyer(Order order, String token, SessionUser user) {
        return holdsToken(order, token) || seesCode(order, token, user);
    }

    /** The checkout token never expires and older emails carry it, so on its own it does not show the delivery code. */
    private boolean seesCode(Order order, String token, SessionUser user) {
        return user != null && user.id().equals(order.userId()) || links.opens(order.id(), token);
    }

    private static boolean holdsToken(Order order, String token) {
        return token != null && MessageDigest.isEqual(token.getBytes(StandardCharsets.UTF_8),
                order.paymentAccessToken().getBytes(StandardCharsets.UTF_8));
    }

    private static boolean knowsPhone(Order order, String phone) {
        return !blank(phone) && (NigerianPhone.same(order.customerPhone(), phone)
                || normalizePhone(order.customerPhone()).equals(normalizePhone(phone)));
    }

    private static PublicOrder withoutPersonalDetails(PublicOrder o) {
        var to = o.delivery();
        var area = to == null ? null : new Delivery(to.state(), to.city(), null,
                Stream.of(to.city(), to.state()).filter(s -> !blank(s)).collect(Collectors.joining(", ")), null, null, null, null, null);
        return new PublicOrder(o.id(), o.status(), null, null, null, o.subtotalKobo(), o.deliveryFeeKobo(), o.totalKobo(), o.createdAt(),
                o.orderNumber(), area, o.items(), o.pickup(), o.pickupAddress(), o.tracking(), o.paidAt(), o.deliveryEstimate(), null,
                withoutWords(o.cancellation()), o.refundedKobo(), null, o.plan());
    }

    private static CancellationView withoutWords(CancellationView c) {
        return c == null ? null : new CancellationView(c.status(), null, null, c.requestedAt(), c.decidedAt(), c.byShop(), null, null);
    }

    public CancellationView cancellation(String id) {
        var c = cancellations.find(id);
        return c == null ? null : new CancellationView(c.status(), c.reason(), c.note(), ApiTime.iso(c.requestedAt()), ApiTime.iso(c.decidedAt()),
                c.byShop(), c.shopReason(), c.decidedBy());
    }

    /** Without the shop's reason, and without one of the shop's own that it has not finished. */
    private static CancellationView forCustomer(CancellationView c) {
        return c == null || c.byShop() && "requested".equals(c.status()) ? null
                : new CancellationView(c.status(), c.reason(), c.note(), c.requestedAt(), c.decidedAt(), c.byShop(), null, null);
    }

    private static BuyerActions actions(Order order, Tracking tracking, CancellationView cancellation, long refunded) {
        boolean unpaid = "placed".equals(order.status()), paid = "paid".equals(order.status());
        boolean partPaid = "part_paid".equals(order.status());
        boolean canAsk = (paid || partPaid) && cancellation == null && refunded < order.totalKobo()
                && CancellationService.canStillCancel(tracking == null ? null : DeliveryStatus.of(tracking.status()));
        return new BuyerActions(order.id(), unpaid ? ApiTime.iso(order.updatedAt().plus(java.time.Duration.ofMinutes(UnpaidOrders.HOLD_MINUTES))) : null,
                unpaid ? "now" : canAsk ? "request" : null, paid);
    }

    /** For guests with the order number from their email. It is short, so this shows less than the order page does. */
    public TrackedOrder track(String orderNumber, String phone, String token, SessionUser user) {
        if (blank(phone) && blank(token) && user == null) throw new BadRequestException("Enter the phone number used at checkout");
        String number = orderNumber.trim().replaceFirst("^#", "");
        if (!number.matches("(?i)[0-9a-f]{8}")) throw notFound();
        var order = orders.findByNumber(number).stream()
                .filter(o -> isBuyer(o, token, user) || knowsPhone(o, phone))
                .findFirst().orElseThrow(OrdersService::notFound);
        if (List.of("placed", "part_paid").contains(order.status())) order = reconcile(order, reference(order));
        var tracking = deliveries.tracking(order.id(), seesCode(order, token, user));
        boolean pickup = pickup(order, tracking);
        var location = locations.find(order.deliveryLocationId());
        String summary = location == null ? null
                : Stream.of(location.state(), location.city()).filter(s -> s != null && !s.isBlank())
                        .collect(Collectors.joining(", "));
        String paidAt = order.paidAt() == null ? null : ApiTime.iso(order.paidAt());
        boolean buyer = isBuyer(order, token, user);
        var cancellation = cancellation(order.id());
        long refunded = refunds.processed(order.id());
        return new TrackedOrder(orderNumber(order.id()), order.status(), ApiTime.iso(order.createdAt()), paidAt, summary,
                items(order.id()), pickup, pickup ? pickupAddress() : null, tracking, estimate(order, preOrders.readyAt(order), pickup, tracking, location),
                buyer ? actions(order, tracking, cancellation, refunded) : null, buyer ? forCustomer(cancellation) : withoutWords(forCustomer(cancellation)), refunded,
                orderPlans.view(order));
    }

    /** Null when there is nothing left to wait for. */
    private static Estimate estimate(Order order, java.time.Instant ready, boolean pickup, Tracking tracking, DeliveryLocation location) {
        boolean arrived = tracking != null && DeliveryStatus.of(tracking.status()) == DeliveryStatus.DELIVERED;
        if (pickup || arrived || location == null || "cancelled".equals(order.status())) return null;
        // Nobody knows yet when a pre-order will arrive.
        if (ready == null && PaymentPlan.PREORDER.equals(order.plan().kind())) return null;
        var time = DeliveryTime.to(location.state());
        return new Estimate(time.minDays, time.maxDays, ready == null ? null : time.earliest(ready).toString(),
                ready == null ? null : time.latest(ready).toString());
    }

    public List<PublicOrder> mine(String user) {
        // Cancelled orders are left to the order page and webhooks, so a long history does not mean a Paystack call for each.
        return orders.findByUser(user).stream()
                .map(order -> List.of("placed", "part_paid").contains(order.status()) ? reconcile(order, reference(order)) : order)
                .map(order -> publicOrder(order, true)).toList();
    }

    /** Asks Paystack about an unpaid order. That includes a cancelled one: after a declined card, another may have worked. */
    private Order reconcile(Order order, String reference) {
        if ("paid".equals(order.status()) || !order.plan().full() && !orderPlans.awaiting(reference)) return order;
        var verified = paystack.verify(reference);
        if (verified != null && "success".equals(verified.status()) && verified.amount() != null && verified.transaction() != null) {
            paid(reference, verified.amount(), verified.transaction(), verified.fee());
        }
        return orders.find(order.id());
    }

    /** {@code fee} is null when Paystack did not say. It is then looked up once the payment is safely booked. */
    public void paid(String reference, long amount, String transaction, Integer fee) {
        var partPayment = new OrderPlans.Booked[1];
        String committedOrder = tx.execute(status -> {
            var order = orders.resolve(reference, true);
            if (order == null) {
                LOG.error("Paystack transaction {} has unknown reference {}", transaction, reference);
                return null;
            }
            if (!order.plan().full()) {
                boolean revived = "cancelled".equals(order.status());
                var booked = orderPlans.book(order, reference, amount, transaction, fee);
                boolean preOrder = PaymentPlan.PREORDER.equals(order.plan().kind());
                if (booked != null && booked.first() && preOrder) preOrders.allocateFor(order.id());
                else if (booked != null && booked.first() && revived) reserveAgain(order);
                partPayment[0] = booked;
                return null;
            }
            if ("paid".equals(order.status())) {
                if (!transaction.equals(order.paystackTransactionId()))
                    LOG.error("Order {} was paid twice: {} and {}. Refund one in Paystack.",
                            order.id(), order.paystackTransactionId(), transaction);
                return null;
            }
            if (order.totalKobo() != amount) {
                LOG.error("Paystack transaction {} paid {} kobo for order {}, which costs {}",
                        transaction, amount, order.id(), order.totalKobo());
                return null;
            }
            // A declined card cancels the order and frees its stock, but the shopper can still pay on the same page.
            if ("cancelled".equals(order.status())) reserveAgain(order);
            orders.markPaid(order.id(), transaction);
            payments.paidInFull(order.id(), reference, order.totalKobo(), transaction);
            ledger.postPayment(order, transaction, fee);
            return order.id();
        });
        if (committedOrder != null) {
            try { confirmation(committedOrder); }
            catch (RuntimeException ex) { LOG.warn("Order confirmation failed", ex); }
            try { tellOwner(committedOrder); }
            catch (RuntimeException ex) { LOG.warn("New order email to the owner failed", ex); }
            if (fee == null) recordFee(payments.paid(committedOrder).get(0));
        }
        if (partPayment[0] != null) {
            try { tellAboutPayment(partPayment[0]); }
            catch (RuntimeException ex) { LOG.warn("Part payment emails failed", ex); }
            if (fee == null) recordFee(partPayment[0].payment());
        }
    }

    private void recordFee(OrderPayment payment) {
        try { fees.record(payment); }
        catch (RuntimeException ex) { LOG.warn("Paystack fee lookup failed", ex); }
    }

    private void reserveAgain(Order order) {
        for (var item : orders.quantities(order.id()))
            if (!orders.reserveStock(item.variantId(), item.quantity()))
                LOG.error("Order {} was paid after its stock was sold: variant {} × {}", order.id(), item.variantId(), item.quantity());
    }

    private void tellAboutPayment(OrderPlans.Booked booked) {
        String id = booked.orderId();
        if (booked.complete()) {
            confirmation(id);
            tellOwner(id);
            return;
        }
        var order = orders.find(id);
        String amount = naira(booked.payment().amountKobo());
        if (booked.returned()) {
            var variables = Map.of("orderNumber", orderNumber(id), "customerName", order.customerName(), "totalFormatted", amount,
                    "reason", amount + " arrived after this order was cancelled. Approve it to send the money back.",
                    "orderUrl", config.storeUrl() + "/admin/orders/" + id);
            for (String to : ownerEmails()) email.sendTemplateSafe("cancellation_request", to, variables);
            return;
        }
        var plan = orderPlans.view(order);
        var items = orders.items(id);
        email.sendTemplateSafe("payment_received", order.customerEmail(), Map.ofEntries(entry("greeting", greeting(order)),
                entry("orderNumber", orderNumber(id)), entry("amountFormatted", amount), entry("paidFormatted", naira(plan.paidKobo())),
                entry("outstandingFormatted", naira(plan.outstandingKobo())), entry("totalFormatted", naira(order.totalKobo())),
                entry("nextAmountFormatted", naira(plan.nextAmountKobo())), entry("nextDueDate", PaymentReminders.day(plan.nextDueOn())),
                entry("orderItems", itemsText(items, nairaFormat())), entry("orderItemsHtml", itemsHtml(items, nairaFormat())),
                entry("trackingUrl", links.trackingUrl(order))));
        if (!booked.first()) return;
        var variables = Map.of("orderNumber", orderNumber(id), "customerName", order.customerName(), "customerPhone", order.customerPhone(),
                "customerEmail", order.customerEmail(), "planName", order.plan().name(), "amountFormatted", amount,
                "totalFormatted", naira(order.totalKobo()), "orderItemsHtml", itemsHtml(items, nairaFormat()),
                "orderItems", itemsText(items, nairaFormat()), "orderUrl", config.storeUrl() + "/admin/orders/" + id);
        for (String to : ownerEmails()) email.sendTemplateSafe("new_plan_order", to, variables);
    }

    @Transactional
    public void cancel(String reference) {
        var order = orders.resolve(reference, true);
        if (order == null) return;
        if ("cancelled".equals(order.status())) return;
        // A decline on a link the shopper has since replaced must not cancel the attempt in progress.
        if (!"placed".equals(order.status()) || !reference.equals(reference(order)) && !reference.equals(order.id())) return;
        orders.cancel(order.id());
        preOrders.release(order.id());
    }

    /** Someone who paid for delivery may still collect it themselves. */
    private static boolean pickup(Order order, Tracking tracking) {
        return order.pickup() || tracking != null && DeliveryStatus.of(tracking.status()).pickup();
    }

    private String pickupAddress() { return settings.getCheckoutSettings().pickupAddress(); }

    private PublicOrder publicOrder(Order order, boolean showCode) {
        var tracking = deliveries.tracking(order.id(), showCode);
        boolean pickup = pickup(order, tracking);
        var location = locations.find(order.deliveryLocationId());
        var cancellation = cancellation(order.id());
        long refunded = refunds.processed(order.id());
        return new PublicOrder(order.id(), order.status(), order.customerName(), order.customerEmail(), order.customerPhone(),
                order.subtotalKobo(), order.deliveryFeeKobo(), order.totalKobo(), ApiTime.iso(order.createdAt()), orderNumber(order.id()),
                delivery(location), items(order.id()), pickup, pickup ? pickupAddress() : null, tracking,
                order.paidAt() == null ? null : ApiTime.iso(order.paidAt()), estimate(order, preOrders.readyAt(order), pickup, tracking, location),
                actions(order, tracking, cancellation, refunded), forCustomer(cancellation), refunded, links.pageKey(order),
                orderPlans.view(order));
    }

    private List<OrderItem> items(String id) {
        return orders.items(id).stream()
                .map(i -> new OrderItem(i.productName(), i.variantLabel(), i.quantity(), i.unitPriceKobo(), i.colour(), i.imageUrl(), i.listPriceKobo())).toList();
    }

    public static Delivery delivery(DeliveryLocation loc) {
        return loc == null ? null : new Delivery(loc.state(), loc.city(), loc.address(), DeliveryLocationService.line(loc),
                loc.recipientFirstName(), loc.recipientLastName(), loc.phone(), loc.whatsappNumber(), loc.landmark());
    }

    private void confirmation(String id) {
        var order = orders.find(id);
        if (order == null) return;
        var formatter = nairaFormat();
        var items = orders.items(id);
        var location = locations.find(order.deliveryLocationId());
        email.sendTemplateSafe("order_confirmation", order.customerEmail(), Map.ofEntries(
                entry("greeting", greeting(order)),
                entry("orderNumber", orderNumber(id)), entry("orderDate", LONG_DATE.format(order.createdAt())),
                entry("subtotalFormatted", "₦" + formatter.format(order.subtotalKobo() / 100.0)),
                entry("deliveryFormatted", order.pickup() ? "Pickup" : order.deliveryFeeKobo() == 0 ? "Free"
                        : "₦" + formatter.format(order.deliveryFeeKobo() / 100.0)),
                entry("totalFormatted", "₦" + formatter.format(order.totalKobo() / 100.0)),
                entry("deliveryAddress", order.pickup() ? "Pickup from " + Objects.requireNonNullElse(pickupAddress(), "our shop")
                        + ". We will email you when it is ready."
                        : DeliveryLocationService.line(location)),
                entry("deliveryEstimate", preOrders.waiting(order) ? "We will email you when your piece arrives."
                        : estimateLine(order, preOrders.readyAt(order), location)),
                entry("orderItems", itemsText(items, formatter)),
                entry("orderItemsHtml", itemsHtml(items, formatter)),
                entry("trackingUrl", links.trackingUrl(order))));
    }

    private static String estimateLine(Order order, java.time.Instant ready, DeliveryLocation location) {
        if (order.pickup() || location == null || ready == null) return "";
        var time = DeliveryTime.to(location.state());
        return "Expected " + SHORT_DATE.format(time.earliest(ready)) + " to " + SHORT_DATE.format(time.latest(ready))
                + " (about " + time.minDays + "–" + time.maxDays + " business days after payment)";
    }

    static String itemNames(List<Item> items) {
        return items.stream().map(i -> i.productName() + " — " + i.variantLabel() + " × " + i.quantity()).collect(Collectors.joining("\n"));
    }

    private static String itemsText(List<Item> items, java.text.DecimalFormat formatter) {
        return items.stream().map(i -> i.productName() + " — " + i.variantLabel() + " × " + i.quantity() + ": ₦"
                + formatter.format((long) i.unitPriceKobo() * i.quantity() / 100.0)).collect(Collectors.joining("\n"));
    }

    /** Goes to the shop's contact email, or to the admins while there is none. */
    private void tellOwner(String id) {
        var order = orders.find(id);
        if (order == null) return;
        var formatter = nairaFormat();
        var items = orders.items(id);
        var variables = Map.of(
                "orderNumber", orderNumber(id),
                "totalFormatted", "₦" + formatter.format(order.totalKobo() / 100.0),
                "customerName", order.customerName(), "customerPhone", order.customerPhone(), "customerEmail", order.customerEmail(),
                "deliveryAddress", order.pickup() ? "Pickup" : DeliveryLocationService.line(locations.find(order.deliveryLocationId())),
                "orderItems", itemNames(items),
                "orderItemsHtml", itemsHtml(items, formatter),
                "orderUrl", config.storeUrl() + "/admin/orders/" + id);
        for (String to : ownerEmails()) email.sendTemplateSafe("new_order", to, variables);
    }

    List<String> ownerEmails() {
        String contact = settings.storedContactEmail();
        return Stream.of((contact != null ? contact : config.auth().adminEmails()).split(",")).map(String::trim)
                .filter(to -> !to.isEmpty()).toList();
    }


    static String naira(long kobo) { return "₦" + nairaFormat().format(kobo / 100.0); }

    private static java.text.DecimalFormat nairaFormat() {
        return new java.text.DecimalFormat("#,##0.##", java.text.DecimalFormatSymbols.getInstance(Locale.US));
    }

    public static String greeting(Order order) {
        var firstName = order.customerName().split(" ", -1)[0];
        return "Hi " + (firstName.isEmpty() ? "there" : firstName) + ",";
    }

    private static String itemsHtml(List<Item> items, java.text.DecimalFormat formatter) {
        var rows = new StringBuilder("<table style=\"width:100%;margin-top:16px;font-size:14px;\">");
        for (var item : items)
            rows.append("<tr>").append(item.imageUrl() == null ? "<td></td>" : "<td style=\"width:60px;padding:4px 12px 4px 0;\"><img src=\""
                            + TemplateService.escape(item.imageUrl()) + "\" alt=\"\" width=\"48\" style=\"display:block;width:48px;height:auto;\"></td>")
                    .append("<td>").append(TemplateService.escape(item.productName() + " — " + item.variantLabel()))
                    .append(" × ").append(item.quantity()).append("</td><td align=\"right\">₦")
                    .append(formatter.format((long) item.unitPriceKobo() * item.quantity() / 100.0)).append("</td></tr>");
        return rows.append("</table>").toString();
    }

    public static String normalizePhone(String phone) {
        String nigerian = NigerianPhone.normalize(phone);
        if (nigerian != null) return nigerian;
        var digits = phone.replaceAll("\\D","");
        if (digits.startsWith("234")) return "+" + digits;
        if (digits.startsWith("0") && digits.length() == 11) return "+234" + digits.substring(1);
        if (digits.length() == 10) return "+234" + digits;
        return phone.trim().startsWith("+") ? "+" + digits : phone.trim();
    }
    public static String orderNumber(String id) { return id.substring(0,Math.min(8,id.length())).toUpperCase(Locale.ROOT); }

    private static String reference(Order order) {
        String ref = order.paystackReference();
        return ref == null || ref.isBlank() ? order.id() : ref.trim();
    }

    private static Checkout checkoutResponse(Order order) {
        return new Checkout(order.paymentAccessToken(), order.paystackReference() == null ? "" : order.paystackReference(),
                order.subtotalKobo(), order.deliveryFeeKobo(), order.totalKobo(), order.id());
    }
    private static String newReference() { return "GZ-" + randomHex(6).toUpperCase(Locale.ROOT); }
    private static String randomHex(int length) {
        var bytes = new byte[length]; RANDOM.nextBytes(bytes); return HexFormat.of().formatHex(bytes);
    }
    private static NotFoundException notFound() { return new NotFoundException("Order not found"); }
    private static ApiStatusException stock(Variant variant) {
        return new ApiStatusException(HttpStatus.CONFLICT,"Insufficient stock for " + variant.label());
    }
}
