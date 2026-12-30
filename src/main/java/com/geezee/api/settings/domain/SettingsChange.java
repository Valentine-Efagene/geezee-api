package com.geezee.api.settings.domain;

public sealed interface SettingsChange permits SettingsChange.DeliveryFee, SettingsChange.StateDeliveryFee,
        SettingsChange.DeliveryCodeMaxAttempts, SettingsChange.Text {
    record DeliveryFee(int kobo) implements SettingsChange {}
    /** A null fee puts the state back on the default. */
    record StateDeliveryFee(String stateCode, Integer kobo) implements SettingsChange {}
    /** Wrong delivery codes before a rider's link locks. */
    record DeliveryCodeMaxAttempts(int value) implements SettingsChange {
        public static final int MIN = 3, MAX = 20, DEFAULT = 12;
    }
    record Text(Field field, String value) implements SettingsChange {}

    enum Field {
        GEONAMES_USERNAME, CONTACT_EMAIL, CONTACT_PHONE, WHATSAPP_NUMBER,
        INSTAGRAM_URL, TIKTOK_URL, FACEBOOK_URL, TWITTER_URL, BUSINESS_ADDRESS, PICKUP_ADDRESS,
        LENGTH_GUIDE, DENSITY_GUIDE, CAP_SIZE_GUIDE
    }
}
