package com.geezee.api.addresses.web;

import java.util.List;

public final class AddressResponses {
    private AddressResponses() {}

    public record Address(String id, String recipientFirstName, String recipientLastName, String phone,
            String whatsappNumber, String state, String city, String address, String landmark, boolean isDefault,
            String createdAt, String updatedAt) {}

    public record ListPage(List<Address> items) {}
}
