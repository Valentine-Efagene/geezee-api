package com.geezee.api.location.service;

import com.geezee.api.location.domain.DeliveryAddress;
import com.geezee.api.location.domain.DeliveryAddress.Coordinate;
import com.geezee.api.location.domain.DeliveryLocation;
import com.geezee.api.location.domain.DeliveryLocation.Country;
import com.geezee.api.location.domain.DeliveryLocation.State;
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
        var place = place(dto);
        String id = UUID.randomUUID().toString();
        locations.insert(new DeliveryLocation(id, place.country().code(), place.country().name(), city, place.state().name(), address,
                coordinate(dto.latitude(), "latitude"), coordinate(dto.longitude(), "longitude"),
                blankToNull(dto.recipientFirstName()), blankToNull(dto.recipientLastName()), blankToNull(dto.phone()),
                blankToNull(dto.whatsappNumber()), blankToNull(dto.landmark())));
        return id;
    }

    /** The state being delivered to, named as it is stored on the order. Its fee is null when it uses the default. */
    public State state(DeliveryAddress dto) { return place(dto).state(); }

    private Place place(DeliveryAddress dto) {
        // A checkout retry can reuse an existing order without creating a new location.
        String country = required(dto.country(), "country"), state = required(dto.state(), "state");
        if (country.isEmpty() || state.isEmpty())
            throw new BadRequestException("Delivery address, country, state, and city/area must all be provided");
        var countryRow = locations.findCountry(country);
        if (countryRow == null) throw new BadRequestException("Invalid country \"" + country + "\"");
        String code = countryRow.code();
        var found = locations.findState(code, state);
        if (found == null) throw new BadRequestException("Invalid state or region \"" + state + "\" for country " + code);
        if ("NG".equals(code) && "abuja".equalsIgnoreCase(found.name())) found = new State("FCT", found.deliveryFeeKobo());
        return new Place(countryRow, found);
    }

    private record Place(Country country, State state) {}

    public DeliveryLocation find(String id) { return locations.find(id); }

    public static String line(DeliveryLocation location) {
        if (location == null) return "";
        var parts = new ArrayList<String>();
        String address = clean(location.address());
        if (!address.isEmpty()) parts.add(address);
        String landmark = clean(location.landmark());
        if (!landmark.isEmpty()) parts.add(landmark);
        for (Object value : new Object[] {location.city(), location.state(),
                location.countryName() == null ? location.countryCode() : location.countryName()}) {
            String s = clean(value);
            if (!s.isEmpty() && !address.toLowerCase(Locale.ROOT).contains(s.toLowerCase(Locale.ROOT))) parts.add(s);
        }
        return String.join(", ",parts);
    }

    private static String clean(Object value) { return value == null ? "" : value.toString().trim(); }

    private static String blankToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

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
