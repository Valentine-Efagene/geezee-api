package com.geezee.api.location.web;

import com.geezee.api.location.domain.DeliveryAddress;
import com.geezee.api.location.domain.DeliveryAddress.Coordinate;
import com.geezee.api.web.PatchField;
import com.geezee.api.web.RequestFields.Text;
import jakarta.validation.constraints.*;

public record DeliveryRequest(@Text String country,
        @Text String state,
        @Text @NotNull @Size(min = 1) String city,
        @Text @NotNull @Size(min = 1) String address,
        PatchField<Double> latitude, PatchField<Double> longitude,
        @Text String recipientFirstName, @Text String recipientLastName,
        @Text String phone, @Text String whatsappNumber, @Text String landmark) {

    public DeliveryAddress toAddress() {
        return new DeliveryAddress(country, state, city, address, coordinate(latitude), coordinate(longitude),
                recipientFirstName, recipientLastName, phone, whatsappNumber, landmark);
    }

    private static Coordinate coordinate(PatchField<Double> field) {
        return field == null ? null : new Coordinate(field.value());
    }
}
