package com.geezee.api.addresses.domain;

import java.time.Instant;

public record CustomerAddress(String id, String userId, String recipientFirstName, String recipientLastName,
        String phone, String whatsappNumber, String state, String city, String address, String landmark,
        boolean isDefault, Instant createdAt, Instant updatedAt) {}
