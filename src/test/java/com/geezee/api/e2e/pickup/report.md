# Pickup — API e2e report

A customer can collect an order instead of having it delivered, and pays no delivery fee.

_Written by [`PickupE2eTest.java`](./PickupE2eTest.java) on every run. Do not edit by hand: change the test and re-run._

## Last run status

| Field | Value |
| ----- | ----- |
| **Result** | ✅ **PASS** (7 of 7 steps) |
| **Date** | 2026-12-30 |
| **Duration** | 368 ms |
| **Command** | `npm run test:e2e -- PickupE2eTest` |
| **Stack** | Spring Boot over HTTP, throwaway Postgres 16, fake Paystack and fake SES |

**Legend:** ✅ passed · ❌ failed · ⏳ not run

## Journey flow

```mermaid
flowchart TD
    classDef pass fill:#d1fae5,stroke:#059669,color:#064e3b
    classDef fail fill:#fee2e2,stroke:#dc2626,color:#7f1d1d
    classDef pending fill:#fef3c7,stroke:#d97706,color:#78350f

    S1["✅ 1 Pickup is off until the shop gives an address"]:::pass
    S2["✅ 2 Delivery still needs an address"]:::pass
    S3["✅ 3 Switching to pickup drops the fee and works for the last one in stock"]:::pass
    S4["✅ 4 Paid order cannot be swapped by sending the same checkout again"]:::pass
    S5["✅ 5 The shop sees it is a pickup, and cannot send it out"]:::pass
    S6["✅ 6 The customer is told where to collect it, and it is closed once picked up"]:::pass
    S7["✅ 7 Someone who paid for delivery can still collect it"]:::pass

    S1 --> S2 --> S3 --> S4 --> S5 --> S6 --> S7
```

## Per-step checklist

| # | Step | Result | Time | Requests |
| --- | ---- | ------ | ---- | -------- |
| 1 | Pickup is off until the shop gives an address | ✅ | 124 ms | `POST /auth/sign-up → 201`<br/>`POST /auth/confirm-email → 200`<br/>`POST /me/second-factor/setup → 200`<br/>`POST /me/second-factor/enable → 200`<br/>`POST /admin/products → 201`<br/>`GET /settings/checkout → 200`<br/>`POST /checkout → 400`<br/>`PATCH /admin/settings → 200` |
| 2 | Delivery still needs an address | ✅ | 4 ms | `POST /checkout → 400` |
| 3 | Switching to pickup drops the fee and works for the last one in stock | ✅ | 43 ms | `POST /checkout → 201`<br/>`POST /webhooks/paystack → 200` |
| 4 | Paid order cannot be swapped by sending the same checkout again | ✅ | 5 ms | `POST /checkout → 201` |
| 5 | The shop sees it is a pickup, and cannot send it out | ✅ | 20 ms | `GET /admin/deliveries → 200`<br/>`GET /admin/dashboard → 200`<br/>`GET /admin/orders/{id} → 200`<br/>`PUT /admin/orders/{id}/delivery → 400` |
| 6 | The customer is told where to collect it, and it is closed once picked up | ✅ | 35 ms | `POST /orders/track → 200`<br/>`PUT /admin/orders/{id}/delivery → 409`<br/>`PUT /admin/orders/{id}/delivery → 200`<br/>`GET /admin/deliveries → 200` |
| 7 | Someone who paid for delivery can still collect it | ✅ | 51 ms | `POST /checkout → 201`<br/>`POST /webhooks/paystack → 200`<br/>`POST /orders/track → 200`<br/>`PUT /admin/orders/{id}/delivery → 409`<br/>`POST /admin/orders/{id}/delivery/correction → 200` |
