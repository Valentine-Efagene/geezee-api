package com.geezee.api.deliveries.web;

import java.util.List;

public final class DeliveryResponses {
    private DeliveryResponses() {}

    public record Event(String status, String note, String createdAt) {}

    public record Courier(String riderName, String riderPhone, String company, String trackingNumber) {}

    /** What the shop sees. */
    public record Details(String status, Courier courier, List<Event> events) {}

    /** What the customer sees: {@code courier} is only there while the parcel is on its way. */
    public record Tracking(String status, String statusHeadline, String deliveryCode, Courier courier, List<Event> events) {}

    /** {@code emailed} is null when the change was not one the customer is told about. */
    public record Saved(Details delivery, Boolean emailed, String riderHandoffUrl) {}

    public record RiderHandoff(String orderNumber, String areaLabel, String status) {}

    public record RiderConfirm(boolean delivered, String message) {}

    public record Listed(String orderId, String orderNumber, String customerName, String customerPhone, boolean pickup, String addressLine,
            String itemsSummary, String paidAt, String status, String riderName, String riderPhone, String company, boolean cancellationRequested) {}
}
