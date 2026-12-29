package com.geezee.api.geo.service;

import com.geezee.api.geo.repository.GeoRepository;
import com.geezee.api.geo.web.GeoResponses.*;
import com.geezee.api.web.BadRequestException;
import org.springframework.stereotype.Service;

@Service
public class GeoService {
    private final GeoRepository geo;
    public GeoService(GeoRepository geo) { this.geo = geo; }

    public States listStates(String countryCode) {
        var code = countryCode.trim().toUpperCase();
        return new States(code, geo.states(code).stream()
                .map(state -> new State(state.code(), state.name(), state.latitude(), state.longitude(), state.deliveryFeeKobo())).toList());
    }

    public void setDeliveryFee(String countryCode, String stateCode, Integer kobo) {
        if (!geo.setDeliveryFee(countryCode, stateCode, kobo)) throw new BadRequestException("Unknown state \"" + stateCode + "\"");
    }

    public Cities listCities(String countryCode, String stateCode) {
        var subdivision = subdivision(countryCode, stateCode);
        var cities = geo.localities(subdivision.id()).stream()
                .map(city -> new City(city.name(), city.geonameId(), city.latitude(), city.longitude())).toList();
        return new Cities(countryCode.trim().toUpperCase(), subdivision.code(), cities);
    }

    /** Canonical state and LGA names from the geo tables. */
    public Area requireArea(String state, String city) {
        if (state == null || state.isBlank()) throw new BadRequestException("Select a state");
        if (city == null || city.isBlank()) throw new BadRequestException("Select a delivery city or area");
        var subdivision = geo.findByCode("NG", state.trim());
        if (subdivision == null) subdivision = geo.findByName("NG", state.trim());
        if (subdivision == null) throw new BadRequestException("Invalid state or region \"" + state + "\" for country NG");
        String locality = geo.findLocality(subdivision.id(), city.trim());
        if (locality == null) throw new BadRequestException("Select a delivery city or area");
        String stateName = "abuja".equalsIgnoreCase(subdivision.name()) ? "FCT" : subdivision.name();
        return new Area(stateName, locality);
    }

    public record Area(String state, String city) {}

    private com.geezee.api.geo.domain.Subdivision subdivision(String countryCode, String stateCode) {
        var code = countryCode.trim().toUpperCase();
        var state = stateCode.trim();
        var subdivision = geo.findByCode(code, state);
        if (subdivision == null) subdivision = geo.findByName(code, state);
        if (subdivision == null)
            throw new BadRequestException("Invalid state or region \"" + stateCode + "\" for country " + code.toUpperCase());
        return subdivision;
    }
}
