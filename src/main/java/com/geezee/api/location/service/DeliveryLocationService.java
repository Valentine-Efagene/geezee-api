package com.geezee.api.location.service;

import com.geezee.api.location.domain.DeliveryAddress;
import com.geezee.api.location.domain.DeliveryAddress.Coordinate;
import com.geezee.api.location.domain.DeliveryLocation;
import com.geezee.api.location.repository.DeliveryLocationRepository;
import com.geezee.api.web.BadRequestException;
import java.util.ArrayList;
import java.util.Locale;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class DeliveryLocationService {
    private final DeliveryLocationRepository locations;
    public DeliveryLocationService(DeliveryLocationRepository locations) { this.locations = locations; }

    public String create(DeliveryAddress dto) {
        String city = dto.city().trim(), address = dto.address().trim();
        if (city.isEmpty()) throw new BadRequestException("Select a delivery city or area");
        if (address.isEmpty()) throw new BadRequestException("Enter a street address");
        // A checkout retry can reuse an existing order without creating a new location.
        String country = required(dto.country(), "country"), state = required(dto.state(), "state");
        if (country.isEmpty() || state.isEmpty())
            throw new BadRequestException("Delivery address, country, state, and city/area must all be provided");
        var countryRow = locations.findCountry(country);
        if (countryRow == null) throw new BadRequestException("Invalid country \"" + country + "\"");
        String code = countryRow.code();
        String stateName = locations.findState(code, state);
        if (stateName == null) throw new BadRequestException("Invalid state or region \"" + state + "\" for country " + code);
        if ("NG".equals(code) && "abuja".equalsIgnoreCase(stateName)) stateName = "FCT";
        String id = UUID.randomUUID().toString();
        locations.insert(new DeliveryLocation(id, code, countryRow.name(), city, stateName, address,
                coordinate(dto.latitude(), "latitude"), coordinate(dto.longitude(), "longitude")));
        return id;
    }

    public DeliveryLocation find(String id) { return locations.find(id); }

    public static String line(DeliveryLocation location) {
        if (location == null) return "";
        var parts = new ArrayList<String>();
        String address = clean(location.address());
        if (!address.isEmpty()) parts.add(address);
        for (Object value : new Object[] {location.city(), location.state(),
                location.countryName() == null ? location.countryCode() : location.countryName()}) {
            String s = clean(value);
            if (!s.isEmpty() && !address.toLowerCase(Locale.ROOT).contains(s.toLowerCase(Locale.ROOT))) parts.add(s);
        }
        return String.join(", ",parts);
    }

    private static String clean(Object value) { return value == null ? "" : value.toString().trim(); }

    private static String required(String value, String field) {
        if (value == null || value.isEmpty()) throw new BadRequestException("Invalid " + field);
        return value.trim();
    }

    private static Double coordinate(Coordinate coordinate, String field) {
        if (coordinate == null) return null;
        if (coordinate.value() == null || !Double.isFinite(coordinate.value()))
            throw new BadRequestException("Invalid " + field);
        return coordinate.value();
    }
}
