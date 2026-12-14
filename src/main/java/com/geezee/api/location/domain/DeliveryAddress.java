package com.geezee.api.location.domain;

public record DeliveryAddress(String country, String state, String city, String address, Coordinate latitude, Coordinate longitude) {
    /** A null coordinate is omitted; a coordinate with a null value was supplied explicitly. */
    public record Coordinate(Double value) {}
}
