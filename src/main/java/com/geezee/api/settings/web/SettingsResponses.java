package com.geezee.api.settings.web;

import java.util.List;

public final class SettingsResponses {
    private SettingsResponses() {}

    /** {@code pickupAddress} is null when the shop does not offer pickup. */
    public record Checkout(int defaultDeliveryFeeKobo, String pickupAddress, List<DeliveryTimes> deliveryTimes) {}

    /** In business days after payment. {@code state} is null for every state not listed by name. */
    public record DeliveryTimes(String label, String state, int minDays, int maxDays) {}

    public record StoreContact(String contactEmail, String contactPhone, String whatsappNumber, String whatsappUrl, String instagramUrl, String tiktokUrl, String facebookUrl, String twitterUrl, String businessAddress, String updatedAt, List<DeliveryTimes> deliveryTimes, SizeGuide sizeGuide, Content content, ReturnRules returnRules) {}

    /** {@code restockingPercent} is null until the owner sets one. {@code exclusions} are what cannot be returned. */
    public record ReturnRules(Double restockingPercent, List<String> exclusions) {}

    public record Content(List<PageView> pages, List<TextureTileView> textureTiles) {}

    /** {@code body} is safe HTML. Words such as {@code {{deliveryTimes}}} in it stand for live details. */
    public record PageView(String slug, String summary, String body, String updatedOn) {}

    /** {@code imageUrl} is null while the site's own picture is used. */
    public record TextureTileView(String texture, String imageUrl, String alt, String description) {}

    /** In the owner's words. Each part is null until it is written. */
    public record SizeGuide(String length, String density, String capSize) {}

    public record AdminSettings(String contactEmail, String contactPhone, String whatsappNumber, String whatsappUrl, String instagramUrl, String tiktokUrl, String facebookUrl, String twitterUrl, String businessAddress, String updatedAt, int defaultDeliveryFeeKobo, int deliveryCodeMaxAttempts, String geonamesUsername, String pickupAddress, List<StateFee> stateDeliveryFees, SizeGuide sizeGuide, Content content, ReturnRules returnRules) {}

    /** {@code feeKobo} is null when the state uses the default fee. */
    public record StateFee(String code, String name, Integer feeKobo) {}
}
