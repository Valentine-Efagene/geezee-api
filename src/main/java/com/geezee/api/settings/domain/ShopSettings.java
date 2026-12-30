package com.geezee.api.settings.domain;

public record ShopSettings(int defaultDeliveryFeeKobo, int deliveryCodeMaxAttempts,
        String contactEmail, String contactPhone, String whatsappNumber, String instagramUrl, String tiktokUrl, String facebookUrl, String twitterUrl, String businessAddress, String geonamesUsername, String pickupAddress, String updatedAt,
        String lengthGuide, String densityGuide, String capSizeGuide,
        Double restockingPercent, String returnExclusions) {}
