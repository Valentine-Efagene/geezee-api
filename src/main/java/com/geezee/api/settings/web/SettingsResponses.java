package com.geezee.api.settings.web;

public final class SettingsResponses {
    private SettingsResponses() {}

    public record Checkout(int defaultDeliveryFeeKobo) {}

    public record StoreContact(String contactEmail, String contactPhone, String whatsappNumber, String whatsappUrl, String instagramUrl, String tiktokUrl, String facebookUrl, String twitterUrl, String businessAddress, String updatedAt) {}

    public record AdminSettings(String contactEmail, String contactPhone, String whatsappNumber, String whatsappUrl, String instagramUrl, String tiktokUrl, String facebookUrl, String twitterUrl, String businessAddress, String updatedAt, int defaultDeliveryFeeKobo, String geonamesUsername) {}
}
