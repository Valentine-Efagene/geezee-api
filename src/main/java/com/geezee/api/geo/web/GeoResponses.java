package com.geezee.api.geo.web;

import java.util.List;

public final class GeoResponses {
    private GeoResponses() {}

    /** {@code deliveryFeeKobo} is null when the state uses the default fee. */
    public record State(String code, String name, Double latitude, Double longitude, Integer deliveryFeeKobo) {}

    public record States(String countryCode, List<State> items) {}

    public record City(String name, int geonameId, double latitude, double longitude) {}

    public record Cities(String countryCode, String stateCode, List<City> items) {}
}
