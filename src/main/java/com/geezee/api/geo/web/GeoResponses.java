package com.geezee.api.geo.web;

import java.util.List;

public final class GeoResponses {
    private GeoResponses() {}

    public record State(String code, String name, Double latitude, Double longitude) {}

    public record States(String countryCode, List<State> items) {}

    public record City(String name, int geonameId, double latitude, double longitude) {}

    public record Cities(String countryCode, String stateCode, List<City> items) {}
}
