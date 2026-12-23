package com.geezee.api.deliveries.web;

import com.geezee.api.deliveries.domain.DeliveryRows.*;
import com.geezee.api.deliveries.domain.DeliveryStatus;
import com.geezee.api.web.RequestFields.Text;
import jakarta.validation.constraints.*;

public record DeliveryUpdateRequest(@Text @NotNull String status, @Text @Size(max = 200) String riderName,
        @Text @Size(max = 32) String riderPhone, @Text @Size(max = 200) String company,
        @Text @Size(max = 100) String trackingNumber, @Text @Size(max = 500) String note) {

    public Update update() {
        return new Update(DeliveryStatus.of(status), new Courier(clean(riderName), clean(riderPhone), clean(company),
                clean(trackingNumber)), clean(note));
    }

    private static String clean(String value) { return value == null || value.isBlank() ? null : value.trim(); }
}
