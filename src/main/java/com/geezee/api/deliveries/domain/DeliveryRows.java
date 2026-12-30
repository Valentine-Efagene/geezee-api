package com.geezee.api.deliveries.domain;

import java.time.Instant;
import java.time.LocalDate;

public final class DeliveryRows {
    private DeliveryRows() {}

    public record Courier(String riderName, String riderPhone, String company, String trackingNumber) {
        public boolean empty() { return riderName == null && riderPhone == null && company == null && trackingNumber == null; }
    }

    public record Delivery(DeliveryStatus status, Courier courier) {}

    public record Handoff(String deliveryCode, String riderHandoffTokenHash, int confirmAttempts, Instant issuedAt,
            Instant openedAt, Instant confirmedAt) {}

    /** {@code note} is for the customer. {@code reason} stays with the shop. */
    public record Event(DeliveryStatus status, String note, Instant createdAt, String reason, boolean correction, LocalDate retryOn) {}

    /** {@code deliveryCode} is the customer's, when the shop has it. */
    public record Update(DeliveryStatus status, Courier courier, String note, String reason, String deliveryCode, LocalDate retryOn) {}

    public record Correction(DeliveryStatus status, Courier courier, String reason, boolean emailCustomer) {}

    /** {@code status} is null until the shop first updates the delivery. */
    public record Listed(String orderId, String customerName, String customerPhone, boolean pickup, String city, String state, String address,
            Instant paidAt, DeliveryStatus status, String riderName, String riderPhone, String company, boolean cancellationRequested) {}
}
