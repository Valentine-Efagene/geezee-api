package com.geezee.api.settings.web;

import java.util.List;

public final class SettingsResponses {
    private SettingsResponses() {}

    /** {@code pickupAddress} is null when the shop does not offer pickup. */
    public record Checkout(int defaultDeliveryFeeKobo, String pickupAddress) {}

    public record StoreContact(String contactEmail, String contactPhone, String whatsappNumber, String whatsappUrl, String instagramUrl, String tiktokUrl, String facebookUrl, String twitterUrl, String businessAddress, String updatedAt) {}

    public record AdminSettings(String contactEmail, String contactPhone, String whatsappNumber, String whatsappUrl, String instagramUrl, String tiktokUrl, String facebookUrl, String twitterUrl, String businessAddress, String updatedAt, int defaultDeliveryFeeKobo, int deliveryCodeMaxAttempts, String geonamesUsername, String pickupAddress, List<StateFee> stateDeliveryFees) {}

    /** {@code feeKobo} is null when the state uses the default fee. */
    public record StateFee(String code, String name, Integer feeKobo) {}
}
