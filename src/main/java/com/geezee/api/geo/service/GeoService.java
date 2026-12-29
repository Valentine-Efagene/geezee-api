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
        var code = countryCode.trim().toUpperCase();
        var state = stateCode.trim();
        var subdivision = geo.findByCode(code, state);
        if (subdivision == null) subdivision = geo.findByName(code, state);
        if (subdivision == null)
            throw new BadRequestException("Invalid state or region \"" + stateCode + "\" for country " + code.toUpperCase());
        var cities = geo.localities(subdivision.id()).stream()
                .map(city -> new City(city.name(), city.geonameId(), city.latitude(), city.longitude())).toList();
        return new Cities(code, subdivision.code(), cities);
    }
}
