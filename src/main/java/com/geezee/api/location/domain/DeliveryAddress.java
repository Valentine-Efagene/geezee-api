package com.geezee.api.location.domain;

public record DeliveryAddress(String country, String state, String city, String address, Coordinate latitude, Coordinate longitude,
        String recipientFirstName, String recipientLastName, String phone, String whatsappNumber, String landmark) {
    /** A null coordinate is omitted; a coordinate with a null value was supplied explicitly. */
    public record Coordinate(Double value) {}

    public DeliveryAddress(String country, String state, String city, String address, Coordinate latitude, Coordinate longitude) {
        this(country, state, city, address, latitude, longitude, null, null, null, null, null);
    }
}
