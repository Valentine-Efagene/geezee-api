package com.geezee.api.deliveries.web;

import static com.geezee.api.deliveries.web.DeliveryUpdateRequest.clean;

import com.geezee.api.deliveries.domain.DeliveryRows.*;
import com.geezee.api.deliveries.domain.DeliveryStatus;
import com.geezee.api.web.RequestFields.Text;
import jakarta.validation.constraints.*;

/** Puts a wrong status right. Leaving out the rider and company keeps the ones on the order. */
public record DeliveryCorrectionRequest(@Text @NotNull String status, @Text @Size(max = 500) String reason, @NotNull Boolean emailCustomer,
        @Text @Size(max = 200) String riderName, @Text @Size(max = 32) String riderPhone, @Text @Size(max = 200) String company,
        @Text @Size(max = 100) String trackingNumber) {

    public Correction correction() {
        return new Correction(DeliveryStatus.of(status), new Courier(clean(riderName), clean(riderPhone), clean(company), clean(trackingNumber)),
                clean(reason), emailCustomer);
    }
}
