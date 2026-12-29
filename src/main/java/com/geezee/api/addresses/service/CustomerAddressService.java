package com.geezee.api.addresses.service;

import com.geezee.api.addresses.domain.CustomerAddress;
import com.geezee.api.addresses.repository.CustomerAddressRepository;
import com.geezee.api.addresses.web.AddressRequests.Create;
import com.geezee.api.addresses.web.AddressRequests.Patch;
import com.geezee.api.addresses.web.AddressResponses.Address;
import com.geezee.api.addresses.web.AddressResponses.ListPage;
import com.geezee.api.geo.service.GeoService;
import com.geezee.api.web.ApiTime;
import com.geezee.api.web.BadRequestException;
import com.geezee.api.web.NigerianPhone;
import com.geezee.api.web.NotFoundException;
import com.geezee.api.web.PatchField;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static com.geezee.api.web.RequestFields.required;
import static com.geezee.api.web.RequestFields.trim;

@Service
public class CustomerAddressService {
    private final CustomerAddressRepository addresses;
    private final GeoService geo;

    public CustomerAddressService(CustomerAddressRepository addresses, GeoService geo) {
        this.addresses = addresses; this.geo = geo;
    }

    public ListPage list(String userId) {
        return new ListPage(addresses.list(userId).stream().map(CustomerAddressService::toResponse).toList());
    }

    public CustomerAddress require(String userId, String id) {
        var address = addresses.find(userId, id);
        if (address == null) throw new NotFoundException("Address not found");
        return address;
    }

    @Transactional
    public Address create(String userId, Create input) {
        var area = geo.requireArea(input.state(), input.city());
        boolean first = addresses.count(userId) == 0;
        boolean makeDefault = first || input.isDefault() != null && Boolean.TRUE.equals(input.isDefault().value());
        if (makeDefault) addresses.clearDefault(userId);
        var saved = addresses.insert(new CustomerAddress(UUID.randomUUID().toString(), userId,
                required(trim(input.recipientFirstName()), "recipientFirstName", 1, 80),
                required(trim(input.recipientLastName()), "recipientLastName", 1, 80),
                NigerianPhone.require(input.phone()), optionalPhone(input.whatsappNumber()),
                area.state(), area.city(), required(trim(input.address()), "address", 1, 300),
                optionalText(input.landmark(), "landmark", 200), makeDefault, null, null));
        return toResponse(saved);
    }

    /** Used when checkout asks to keep a new address. */
    @Transactional
    public CustomerAddress saveFromCheckout(String userId, String firstName, String lastName, String phone,
                                            String whatsapp, String state, String city, String street, String landmark) {
        var area = geo.requireArea(state, city);
        boolean first = addresses.count(userId) == 0;
        if (first) addresses.clearDefault(userId);
        return addresses.insert(new CustomerAddress(UUID.randomUUID().toString(), userId,
                required(trim(firstName), "recipientFirstName", 1, 80),
                required(trim(lastName), "recipientLastName", 1, 80),
                NigerianPhone.require(phone), NigerianPhone.optional(whatsapp),
                area.state(), area.city(), required(trim(street), "address", 1, 300),
                blankToNull(landmark), first, null, null));
    }

    @Transactional
    public Address update(String userId, String id, Patch input) {
        var current = require(userId, id);
        String state = input.state() == null ? current.state() : required(trim(input.state().value()), "state", 1, 80);
        String city = input.city() == null ? current.city() : required(trim(input.city().value()), "city", 1, 80);
        var area = geo.requireArea(state, city);
        boolean makeDefault = input.isDefault() != null && Boolean.TRUE.equals(input.isDefault().value());
        if (makeDefault) addresses.clearDefault(userId);
        var saved = addresses.update(new CustomerAddress(current.id(), userId,
                patchName(input.recipientFirstName(), current.recipientFirstName(), "recipientFirstName"),
                patchName(input.recipientLastName(), current.recipientLastName(), "recipientLastName"),
                input.phone() == null ? current.phone() : NigerianPhone.require(input.phone().value()),
                input.whatsappNumber() == null ? current.whatsappNumber() : optionalPhone(input.whatsappNumber()),
                area.state(), area.city(),
                input.address() == null ? current.address() : required(trim(input.address().value()), "address", 1, 300),
                input.landmark() == null ? current.landmark() : optionalText(input.landmark(), "landmark", 200),
                current.isDefault() || makeDefault,
                current.createdAt(), current.updatedAt()));
        if (saved == null) throw new NotFoundException("Address not found");
        return toResponse(saved);
    }

    @Transactional
    public Address setDefault(String userId, String id) {
        var current = require(userId, id);
        addresses.clearDefault(userId);
        var saved = addresses.update(new CustomerAddress(current.id(), userId, current.recipientFirstName(),
                current.recipientLastName(), current.phone(), current.whatsappNumber(), current.state(), current.city(),
                current.address(), current.landmark(), true, current.createdAt(), current.updatedAt()));
        return toResponse(saved);
    }

    @Transactional
    public void delete(String userId, String id) {
        var current = require(userId, id);
        addresses.delete(userId, id);
        if (current.isDefault()) {
            var next = addresses.newest(userId);
            if (next != null) setDefault(userId, next.id());
        }
    }

    public static Address toResponse(CustomerAddress address) {
        return new Address(address.id(), address.recipientFirstName(), address.recipientLastName(), address.phone(),
                address.whatsappNumber(), address.state(), address.city(), address.address(), address.landmark(),
                address.isDefault(), ApiTime.iso(address.createdAt()), ApiTime.iso(address.updatedAt()));
    }

    private static String patchName(PatchField<String> field, String current, String key) {
        return field == null ? current : required(trim(field.value()), key, 1, 80);
    }

    private static String optionalPhone(PatchField<String> field) {
        if (field == null || field.value() == null || field.value().isBlank()) return null;
        return NigerianPhone.require(field.value());
    }

    private static String optionalText(PatchField<String> field, String key, int max) {
        if (field == null || field.value() == null) return null;
        String value = trim(field.value());
        if (value.isEmpty()) return null;
        return required(value, key, 1, max);
    }

    private static String blankToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
