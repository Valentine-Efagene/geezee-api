package com.geezee.api.deliveries.web;

import com.geezee.api.deliveries.domain.DeliveryRows.*;
import com.geezee.api.deliveries.domain.DeliveryStatus;
import com.geezee.api.web.BadRequestException;
import com.geezee.api.web.RequestFields.Text;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;

public record DeliveryUpdateRequest(@Text @NotNull String status, @Text @Size(max = 200) String riderName,
        @Text @Size(max = 32) String riderPhone, @Text @Size(max = 200) String company,
        @Text @Size(max = 100) String trackingNumber, @Text @Size(max = 500) String note,
        @Text @Size(max = 500) String reason, @Text @Size(max = 4) String deliveryCode, @Text @Size(max = 10) String retryOn) {

    public Update update() {
        return new Update(DeliveryStatus.of(status), new Courier(clean(riderName), clean(riderPhone), clean(company),
                clean(trackingNumber)), clean(note), clean(reason), clean(deliveryCode), date(clean(retryOn)));
    }

    private static LocalDate date(String value) {
        try { return value == null ? null : LocalDate.parse(value); }
        catch (DateTimeParseException ex) { throw new BadRequestException("Invalid retryOn"); }
    }

    static String clean(String value) { return value == null || value.isBlank() ? null : value.trim(); }
}
