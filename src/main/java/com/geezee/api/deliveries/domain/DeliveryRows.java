package com.geezee.api.deliveries.domain;

import java.time.Instant;

public final class DeliveryRows {
    private DeliveryRows() {}

    public record Courier(String riderName, String riderPhone, String company, String trackingNumber) {}

    public record Delivery(DeliveryStatus status, Courier courier) {}

    public record Handoff(String deliveryCode, String riderHandoffTokenHash, int confirmAttempts) {}

    public record Event(DeliveryStatus status, String note, Instant createdAt) {}

    public record Update(DeliveryStatus status, Courier courier, String note) {}

    /** {@code status} is null until the shop first updates the delivery. */
    public record Listed(String orderId, String customerName, String customerPhone, boolean pickup, String city, String state, String address,
            Instant paidAt, DeliveryStatus status, String riderName, String riderPhone, String company, boolean cancellationRequested) {}
}
