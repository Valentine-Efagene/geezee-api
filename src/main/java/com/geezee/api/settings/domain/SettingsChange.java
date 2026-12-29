package com.geezee.api.settings.domain;

public sealed interface SettingsChange permits SettingsChange.DeliveryFee, SettingsChange.StateDeliveryFee, SettingsChange.Text {
    record DeliveryFee(int kobo) implements SettingsChange {}
    /** A null fee puts the state back on the default. */
    record StateDeliveryFee(String stateCode, Integer kobo) implements SettingsChange {}
    record Text(Field field, String value) implements SettingsChange {}

    enum Field {
        GEONAMES_USERNAME, CONTACT_EMAIL, CONTACT_PHONE, WHATSAPP_NUMBER,
        INSTAGRAM_URL, TIKTOK_URL, FACEBOOK_URL, TWITTER_URL, BUSINESS_ADDRESS, PICKUP_ADDRESS
    }
}
