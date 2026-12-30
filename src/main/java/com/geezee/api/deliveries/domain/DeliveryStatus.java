package com.geezee.api.deliveries.domain;

import com.geezee.api.web.BadRequestException;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public enum DeliveryStatus {
    PREPARING("We are preparing your order"),
    SHIPPED("Your order is on its way"),
    OUT_FOR_DELIVERY("Your order is out for delivery"),
    FAILED("We could not deliver your order"),
    RETURNED_TO_STORE("Your order is back at our store"),
    DELIVERED("Your order has been delivered"),
    READY_FOR_PICKUP("Your order is ready for pickup"),
    PICKED_UP("Your order has been picked up");

    /** Opens the customer's email. */
    public final String headline;

    DeliveryStatus(String headline) { this.headline = headline; }

    /** The parcel has left the shop, so the customer may need to reach whoever has it. */
    public boolean inTransit() { return this == SHIPPED || this == OUT_FOR_DELIVERY || this == FAILED; }

    public boolean pickup() { return this == READY_FOR_PICKUP || this == PICKED_UP; }

    /**
     * What may follow {@code from} (null before the first update) in an ordinary update. Nothing follows an order the
     * customer has. A delivery order the customer collects instead gets its pickup statuses through a correction.
     */
    public static List<DeliveryStatus> after(DeliveryStatus from, boolean pickupOrder) {
        if (pickupOrder) {
            if (from == null) return List.of(PREPARING, READY_FOR_PICKUP);
            return switch (from) {
                case PREPARING -> List.of(READY_FOR_PICKUP);
                case READY_FOR_PICKUP -> List.of(PICKED_UP);
                default -> List.of();
            };
        }
        if (from == null) return List.of(PREPARING, SHIPPED, OUT_FOR_DELIVERY);
        return switch (from) {
            case PREPARING -> List.of(SHIPPED, OUT_FOR_DELIVERY);
            case SHIPPED -> List.of(OUT_FOR_DELIVERY, DELIVERED, FAILED, RETURNED_TO_STORE);
            case OUT_FOR_DELIVERY -> List.of(DELIVERED, FAILED, RETURNED_TO_STORE);
            case FAILED -> List.of(SHIPPED, OUT_FOR_DELIVERY, DELIVERED, RETURNED_TO_STORE);
            case RETURNED_TO_STORE -> List.of(PREPARING, SHIPPED, OUT_FOR_DELIVERY);
            default -> List.of();
        };
    }

    /**
     * What a correction may change it to. A pickup order has no address to send it to. Before the first update there is
     * no mistake to put right, but someone who paid for delivery may already have asked to collect.
     */
    public static List<DeliveryStatus> correctionsFor(DeliveryStatus from, boolean pickupOrder) {
        if (from == null) return pickupOrder ? List.of() : List.of(READY_FOR_PICKUP, PICKED_UP);
        return Arrays.stream(values()).filter(s -> s != from && (!pickupOrder || s == PREPARING || s.pickup())).toList();
    }

    public String code() { return name().toLowerCase(Locale.ROOT); }

    public static DeliveryStatus of(String code) {
        return Arrays.stream(values()).filter(s -> s.code().equals(code)).findFirst()
                .orElseThrow(() -> new BadRequestException("Invalid status"));
    }
}
