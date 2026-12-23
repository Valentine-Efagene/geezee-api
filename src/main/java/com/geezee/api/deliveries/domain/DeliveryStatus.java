package com.geezee.api.deliveries.domain;

import com.geezee.api.web.BadRequestException;
import java.util.Arrays;
import java.util.Locale;

public enum DeliveryStatus {
    PREPARING("We are preparing your order"),
    SHIPPED("Your order is on its way"),
    OUT_FOR_DELIVERY("Your order is out for delivery"),
    FAILED("We could not deliver your order"),
    DELIVERED("Your order has been delivered"),
    READY_FOR_PICKUP("Your order is ready for pickup"),
    PICKED_UP("Your order has been picked up");

    /** Opens the customer's email. */
    public final String headline;

    DeliveryStatus(String headline) { this.headline = headline; }

    /** The parcel has left the shop, so the customer may need to reach whoever has it. */
    public boolean inTransit() { return this == SHIPPED || this == OUT_FOR_DELIVERY || this == FAILED; }

    public boolean pickup() { return this == READY_FOR_PICKUP || this == PICKED_UP; }

    public String code() { return name().toLowerCase(Locale.ROOT); }

    public static DeliveryStatus of(String code) {
        return Arrays.stream(values()).filter(s -> s.code().equals(code)).findFirst()
                .orElseThrow(() -> new BadRequestException("Invalid status"));
    }
}
