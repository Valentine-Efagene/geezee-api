package com.geezee.api.location.domain;

public record DeliveryLocation(String id, String countryCode, String countryName, String city,
        String state, String address, Double latitude, Double longitude) {
    public record Country(String code, String name) {}

    public record State(String name, Integer deliveryFeeKobo) {}
}
