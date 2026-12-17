package com.geezee.api.orders.service;

import com.geezee.api.admin.templates.service.TemplateService;
import com.geezee.api.auth.domain.SessionUser;
import com.geezee.api.ledger.service.LedgerService;
import com.geezee.api.location.domain.DeliveryLocation;
import com.geezee.api.location.service.DeliveryLocationService;
import com.geezee.api.notifications.service.TransactionalEmailService;
import com.geezee.api.orders.domain.CheckoutCommand;
import com.geezee.api.orders.domain.OrderRows.*;
import com.geezee.api.orders.repository.OrderRepository;
import com.geezee.api.orders.web.OrderResponses.*;
import com.geezee.api.payments.repository.PaymentInboxRepository;
import com.geezee.api.payments.service.PaystackClient;
import com.geezee.api.settings.service.ShopSettingsService;
import com.geezee.api.web.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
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
    private final OrderRepository orders;
    private final PaymentInboxRepository inbox;
    private final DeliveryLocationService locations;
    private final ShopSettingsService settings;
    private final PaystackClient paystack;
    private final LedgerService ledger;
    private final TransactionalEmailService email;
    private final TransactionTemplate tx;

    public OrdersService(OrderRepository orders, PaymentInboxRepository inbox, DeliveryLocationService locations,
                         ShopSettingsService settings, PaystackClient paystack, LedgerService ledger,
                         TransactionalEmailService email, TransactionTemplate tx) {
        this.orders = orders; this.inbox = inbox; this.locations = locations; this.settings = settings;
        this.paystack = paystack; this.ledger = ledger; this.email = email; this.tx = tx;
    }

    private record SelectedVariant(Variant variant, int quantity) {}

    @Transactional
    public Checkout checkout(CheckoutCommand input, SessionUser user) {
        String phone = normalizePhone(input.customerPhone());
        String address = input.customerEmail();
        String userId = user == null ? null : user.id();
        String key = input.idempotencyKey();
        if (input.delivery().city().isBlank()) throw new BadRequestException("Select a delivery city or area");
        if (input.delivery().address().isBlank()) throw new BadRequestException("Enter a street address");
        if (!key.isEmpty()) {
            orders.lockCheckoutKey(key);
            var existing = orders.findByCheckoutKey(key);
            if (existing != null) {
                // Signing in part-way through checkout claims the guest order; any other change of owner is refused.
                boolean sameOwner = existing.userId() == null || existing.userId().equals(userId);
                if (sameOwner && "placed".equals(existing.status())) {
                    var corrected = orders.updateContact(existing.id(), userId, input.customerName(), phone, address,
                            locations.create(input.delivery()));
                    if (corrected != null) return checkoutResponse(corrected);
                }
                if (!sameOwner || !address.equals(existing.customerEmail()) || !phone.equals(normalizePhone(existing.customerPhone())))
                    throw new ApiStatusException(HttpStatus.CONFLICT, "Checkout idempotency key already used");
                return checkoutResponse(existing);
            }
        }

        var variants = new ArrayList<SelectedVariant>();
        var ids = new HashSet<String>();
        long subtotal = 0;
        for (var line : input.lines()) {
            if (!ids.add(line.variantId())) throw new BadRequestException("One or more variants are invalid");
            var variant = orders.findVariant(line.variantId());
            if (variant == null) throw new BadRequestException("One or more variants are invalid");
            if (!"published".equals(variant.productStatus()))
                throw new BadRequestException(variant.productName() + " is not available for purchase");
            if (variant.stock() < line.quantity()) throw stock(variant);
            subtotal += (long) variant.priceKobo() * line.quantity();
            if (subtotal > Integer.MAX_VALUE) throw new BadRequestException("Order total is too large");
            variants.add(new SelectedVariant(variant, line.quantity()));
        }
        int fee = settings.getCheckoutSettings().defaultDeliveryFeeKobo();
        if (subtotal + fee > Integer.MAX_VALUE) throw new BadRequestException("Order total is too large");
        String location = locations.create(input.delivery()), id = UUID.randomUUID().toString();
        String reference = newReference();
        var order = orders.insert(new NewOrder(id, userId, reference, input.customerName(), phone, address, location,
                (int) subtotal, fee, (int) (subtotal + fee), randomHex(32), key.isEmpty() ? null : key));
        // Lock stock rows in consistent order across checkouts, regardless of cart order.
        for (var item : variants.stream().sorted(Comparator.comparing(i -> i.variant().id())).toList())
            if (!orders.reserveStock(item.variant().id(), item.quantity())) throw stock(item.variant());
        for (var item : variants) orders.insertItem(UUID.randomUUID().toString(), id, item.variant(), item.quantity());
        return checkoutResponse(order);
    }

    public Payment startPayment(String id, String token) {
        var order = orders.find(id);
        if (order == null || !MessageDigest.isEqual(token.getBytes(StandardCharsets.UTF_8),
                order.paymentAccessToken().getBytes(StandardCharsets.UTF_8))) throw notFound();
        if ("cancelled".equals(order.status())) order = reconcile(order, reference(order));
        for (int attempt = 0; attempt < MAX_REFERENCE_ATTEMPTS; attempt++) {
            if (!"placed".equals(order.status())) throw new ApiStatusException(HttpStatus.CONFLICT, "Order is " + order.status());
            try { return new Payment(paystack.initialize(order, reference(order))); }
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

    /** GZ-AB12 → GZ-AB12-2 → GZ-AB12-3, so a late payment on an earlier link still finds its order. */
    static String nextReference(String reference) {
        if (reference == null || !reference.matches("GZ-[0-9A-F]+(-\\d{1,6})?")) return newReference();
        var parts = reference.split("-");
        return "GZ-" + parts[1] + "-" + (parts.length < 3 ? 2 : Integer.parseInt(parts[2]) + 1);
    }

    public PublicOrder byReference(String reference, String phone) {
        var order = orders.resolve(reference, false);
        if (order == null || phone == null || !normalizePhone(order.customerPhone()).equals(normalizePhone(phone))) throw notFound();
        // Check the link the shopper came back from, which a retry may since have replaced.
        return publicOrder(reconcile(order, reference.equals(order.id()) ? reference(order) : reference));
    }

    public List<PublicOrder> mine(String user) {
        // Cancelled orders are left to the order page and webhooks, so a long history does not mean a Paystack call for each.
        return orders.findByUser(user).stream()
                .map(order -> "placed".equals(order.status()) ? reconcile(order, reference(order)) : order)
                .map(this::publicOrder).toList();
    }

    /** Asks Paystack about an unpaid order. That includes a cancelled one: after a declined card, another may have worked. */
    private Order reconcile(Order order, String reference) {
        if ("paid".equals(order.status())) return order;
        var verified = paystack.verify(reference);
        if (verified != null && "success".equals(verified.status()) && verified.amount() != null && verified.transaction() != null) {
            paid("verify:" + verified.transaction(), reference, verified.amount(), verified.transaction());
        }
        return orders.find(order.id());
    }

    public void paid(String event, String reference, long amount, String transaction) {
        String committedOrder = tx.execute(status -> {
            var order = orders.resolve(reference, true);
            if (order == null) {
                LOG.error("Paystack transaction {} has unknown reference {}", transaction, reference);
                return null;
            }
            if ("paid".equals(order.status())) {
                if (transaction.equals(order.paystackTransactionId())) inbox.record(event);
                else LOG.error("Order {} was paid twice: {} and {}. Refund one in Paystack.",
                        order.id(), order.paystackTransactionId(), transaction);
                return null;
            }
            if (order.totalKobo() != amount) {
                LOG.error("Paystack transaction {} paid {} kobo for order {}, which costs {}",
                        transaction, amount, order.id(), order.totalKobo());
                return null;
            }
            if (!inbox.record(event)) return null;
            // A declined card cancels the order and frees its stock, but the shopper can still pay on the same page.
            if ("cancelled".equals(order.status()))
                for (var item : orders.quantitiesToRestock(order.id()))
                    if (!orders.reserveStock(item.variantId(), item.quantity()))
                        LOG.error("Order {} was paid after its stock was sold: variant {} × {}",
                                order.id(), item.variantId(), item.quantity());
            orders.markPaid(order.id(), transaction);
            ledger.postPayment(order, transaction);
            return order.id();
        });
        if (committedOrder != null) {
            try { confirmation(committedOrder); }
            catch (RuntimeException ex) { LOG.warn("Order confirmation failed", ex); }
        }
    }

    @Transactional
    public void cancel(String event, String reference) {
        var order = orders.resolve(reference, true);
        if (order == null) return;
        if ("cancelled".equals(order.status())) { inbox.record(event); return; }
        // A decline on a link the shopper has since replaced must not cancel the attempt in progress.
        if (!"placed".equals(order.status()) || !reference.equals(reference(order)) && !reference.equals(order.id())) return;
        if (!inbox.record(event)) return;
        orders.cancel(order.id());
        for (var item : orders.quantitiesToRestock(order.id())) orders.restock(item);
    }

    private PublicOrder publicOrder(Order order) {
        return new PublicOrder(order.id(), order.status(), order.customerName(), order.customerEmail(), order.subtotalKobo(),
                order.deliveryFeeKobo(), order.totalKobo(), ApiTime.iso(order.createdAt()), orderNumber(order.id()),
                delivery(locations.find(order.deliveryLocationId())), orders.items(order.id()).stream()
                        .map(i -> new OrderItem(i.productName(), i.variantLabel(), i.quantity(), i.unitPriceKobo())).toList());
    }

    public static Delivery delivery(DeliveryLocation loc) {
        return loc == null ? null : new Delivery(loc.state(), loc.city(), loc.address(), DeliveryLocationService.line(loc));
    }

    private void confirmation(String id) {
        var order = orders.find(id);
        if (order == null) return;
        var firstName = order.customerName().split(" ", -1)[0];
        var formatter = new java.text.DecimalFormat("#,##0.##", java.text.DecimalFormatSymbols.getInstance(Locale.US));
        email.sendTemplateSafe("order_confirmation", order.customerEmail(), Map.of(
                "greeting", "Hi " + (firstName.isEmpty() ? "there" : firstName) + ",",
                "orderNumber", orderNumber(id), "orderDate", ApiTime.iso(order.createdAt()).substring(0, 10),
                "totalFormatted", "₦" + formatter.format(order.totalKobo() / 100.0),
                "deliveryAddress", DeliveryLocationService.line(locations.find(order.deliveryLocationId())), "orderItemsHtml", itemsHtml(orders.items(id), formatter)));
    }

    private static String itemsHtml(List<Item> items, java.text.DecimalFormat formatter) {
        var rows = new StringBuilder("<table style=\"width:100%;margin-top:16px;font-size:14px;\">");
        for (var item : items)
            rows.append("<tr><td>").append(TemplateService.escape(item.productName() + " — " + item.variantLabel()))
                    .append(" × ").append(item.quantity()).append("</td><td align=\"right\">₦")
                    .append(formatter.format((long) item.unitPriceKobo() * item.quantity() / 100.0)).append("</td></tr>");
        return rows.append("</table>").toString();
    }

    public static String normalizePhone(String phone) {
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
