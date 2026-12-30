package com.geezee.api.deliveries.web;

import java.util.List;

public final class DeliveryResponses {
    private DeliveryResponses() {}

    /** {@code reason} is null for the customer. {@code retryOn} is a date, after a failed attempt. */
    public record Event(String status, String note, String createdAt, String reason, boolean correction, String retryOn) {}

    /** What the shop may choose next, and what a correction may change it to. */
    public record Choices(List<String> next, List<String> corrections) {}

    public record Courier(String riderName, String riderPhone, String company, String trackingNumber) {}

    /** What the shop sees. */
    public record Details(String status, Courier courier, List<Event> events, RiderLink riderLink) {}

    /** The current link, or null when there is none. {@code locked} after too many wrong codes. The address itself is only shown once. */
    public record RiderLink(String issuedAt, String openedAt, String confirmedAt, boolean locked) {}

    /** {@code riderHandoffUrl} is null when the link was revoked. */
    public record RiderLinkChanged(Details delivery, String riderHandoffUrl) {}

    /** What the customer sees: {@code courier} is only there while the parcel is on its way. */
    public record Tracking(String status, String statusHeadline, String deliveryCode, Courier courier, List<Event> events) {}

    /** {@code emailed} is null when the change was not one the customer is told about. */
    public record Saved(Details delivery, Boolean emailed, String riderHandoffUrl, Choices choices) {}

    /** {@code confirmedAt} is set once this link was used, and then nothing more can be done with it. */
    public record RiderHandoff(String orderNumber, String areaLabel, String status, String confirmedAt) {}

    public record RiderConfirm(boolean delivered, String message, String orderNumber, String confirmedAt) {}

    public record Listed(String orderId, String orderNumber, String customerName, String customerPhone, boolean pickup, String addressLine,
            String itemsSummary, String paidAt, String status, String riderName, String riderPhone, String company, boolean cancellationRequested) {}
}
