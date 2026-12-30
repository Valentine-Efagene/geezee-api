# Delivery and tracking — API e2e report

The shop records who is delivering a paid order and how far it has got, and only its customer can follow it.

_Written by [`DeliveryE2eTest.java`](./DeliveryE2eTest.java) on every run. Do not edit by hand: change the test and re-run._

## Last run status

| Field | Value |
| ----- | ----- |
| **Result** | ✅ **PASS** (11 of 11 steps) |
| **Date** | 2026-12-30 |
| **Duration** | 1.1 s |
| **Command** | `npm run test:e2e -- DeliveryE2eTest` |
| **Stack** | Spring Boot over HTTP, throwaway Postgres 16, fake Paystack and fake SES |

**Legend:** ✅ passed · ❌ failed · ⏳ not run

## Journey flow

```mermaid
flowchart TD
    classDef pass fill:#d1fae5,stroke:#059669,color:#064e3b
    classDef fail fill:#fee2e2,stroke:#dc2626,color:#7f1d1d
    classDef pending fill:#fef3c7,stroke:#d97706,color:#78350f

    S1["✅ 1 A paid order waits to be delivered, an unpaid one does not"]:::pass
    S2["✅ 2 Only the owner can update a delivery, and only for a paid order"]:::pass
    S3["✅ 3 An order cannot go out without someone to deliver it"]:::pass
    S4["✅ 4 Each new status is emailed to the customer, with the rider once it is on its way"]:::pass
    S5["✅ 5 Changing only the rider's details does not email or add to the history"]:::pass
    S6["✅ 6 Tracking needs the order number and the phone used at checkout"]:::pass
    S7["✅ 7 The update is kept when the email cannot be sent"]:::pass
    S8["✅ 8 Delivered without the customer's code needs a reason. The order then leaves the waiting list and the rider's phone is hidden"]:::pass
    S9["✅ 9 A rider link locks after the wrong codes the shop allows, even sent at once, until it sends a new one"]:::pass
    S10["✅ 10 A mistake is put right with a reason, emailing the customer only if asked, and a full refund stops the delivery"]:::pass
    S11["✅ 11 Guessing order numbers is cut off, while a tracking page can keep asking for news"]:::pass

    S1 --> S2 --> S3 --> S4 --> S5 --> S6 --> S7 --> S8 --> S9 --> S10 --> S11
```

## Per-step checklist

| # | Step | Result | Time | Requests |
| --- | ---- | ------ | ---- | -------- |
| 1 | A paid order waits to be delivered, an unpaid one does not | ✅ | 170 ms | `POST /auth/sign-up → 201`<br/>`POST /auth/confirm-email → 200`<br/>`POST /me/second-factor/setup → 200`<br/>`POST /me/second-factor/enable → 200`<br/>`POST /admin/products → 201`<br/>`POST /checkout → 201`<br/>`POST /webhooks/paystack → 200`<br/>`GET /admin/deliveries → 200`<br/>`GET /admin/dashboard → 200`<br/>`POST /orders/track → 200` |
| 2 | Only the owner can update a delivery, and only for a paid order | ✅ | 48 ms | `POST /auth/sign-up → 201`<br/>`PUT /admin/orders/{id}/delivery → 401`<br/>`PUT /admin/orders/{id}/delivery → 403`<br/>`GET /admin/deliveries → 403`<br/>`PUT /admin/orders/{id}/delivery → 409`<br/>`PUT /admin/orders/nope/delivery → 404`<br/>`PUT /admin/orders/{id}/delivery → 400`<br/>`POST /admin/orders/{id}/delivery/correction → 401`<br/>`POST /admin/orders/{id}/delivery/correction → 403` |
| 3 | An order cannot go out without someone to deliver it | ✅ | 22 ms | `GET /admin/orders/{id} → 200`<br/>`PUT /admin/orders/{id}/delivery → 400`<br/>`POST /orders/track → 200` |
| 4 | Each new status is emailed to the customer, with the rider once it is on its way | ✅ | 42 ms | `PUT /admin/orders/{id}/delivery → 200`<br/>`POST /orders/track → 200` |
| 5 | Changing only the rider's details does not email or add to the history | ✅ | 22 ms | `PUT /admin/orders/{id}/delivery → 200`<br/>`POST /orders/track → 200` |
| 6 | Tracking needs the order number and the phone used at checkout | ✅ | 12 ms | `POST /orders/track → 200`<br/>`POST /orders/track → 404` |
| 7 | The update is kept when the email cannot be sent | ✅ | 63 ms | `PUT /admin/orders/{id}/delivery → 400`<br/>`POST /orders/track → 200`<br/>`PUT /admin/orders/{id}/delivery → 200`<br/>`GET /admin/orders/{id} → 200`<br/>`GET /admin/dashboard → 200` |
| 8 | Delivered without the customer's code needs a reason. The order then leaves the waiting list and the rider's phone is hidden | ✅ | 36 ms | `PUT /admin/orders/{id}/delivery → 400`<br/>`PUT /admin/orders/{id}/delivery → 200`<br/>`GET /admin/orders/{id} → 200`<br/>`GET /admin/dashboard → 200`<br/>`GET /admin/deliveries → 200`<br/>`POST /orders/track → 200` |
| 9 | A rider link locks after the wrong codes the shop allows, even sent at once, until it sends a new one | ✅ | 266 ms | `GET /admin/orders/{id} → 200`<br/>`PUT /admin/orders/{id}/delivery → 409`<br/>`POST /orders/track → 200`<br/>`POST /admin/orders/{id}/delivery/correction → 200`<br/>`PUT /admin/orders/{id}/delivery → 200`<br/>`POST /rider/handoff/PiM9xOIfwOjP8rkgENvUL3PfKBMHR1-B/confirm → 401`<br/>`POST /rider/handoff/PiM9xOIfwOjP8rkgENvUL3PfKBMHR1-B/confirm → 429`<br/>`PATCH /admin/settings → 200`<br/>`POST /rider/handoff/PiM9xOIfwOjP8rkgENvUL3PfKBMHR1-B/confirm → 404`<br/>`POST /rider/handoff/7pVVC3-GuZWTwup6K3JEuadw-7ihRfLv/confirm → 401`<br/>`POST /rider/handoff/7pVVC3-GuZWTwup6K3JEuadw-7ihRfLv/confirm → 429`<br/>`GET /rider/handoff/7pVVC3-GuZWTwup6K3JEuadw-7ihRfLv → 200`<br/>`POST /rider/handoff/7pVVC3-GuZWTwup6K3JEuadw-7ihRfLv/confirm → 200`<br/>`POST /rider/handoff/7pVVC3-GuZWTwup6K3JEuadw-7ihRfLv/confirm → 410`<br/>`POST /admin/orders/{id}/delivery/rider-link → 409` |
| 10 | A mistake is put right with a reason, emailing the customer only if asked, and a full refund stops the delivery | ✅ | 203 ms | `POST /admin/orders/{id}/delivery/correction → 400`<br/>`POST /admin/orders/{id}/delivery/correction → 409`<br/>`POST /orders/track → 200`<br/>`POST /admin/orders/{id}/delivery/correction → 200`<br/>`GET /admin/orders/{id} → 200`<br/>`GET /admin/dashboard → 200`<br/>`DELETE /admin/orders/{id}/delivery/rider-link → 409`<br/>`PUT /admin/orders/{id}/delivery → 200`<br/>`GET /rider/handoff/2mmHR5zk8uL5RgwFxxkRusrwvlKDGU2a → 200`<br/>`DELETE /admin/orders/{id}/delivery/rider-link → 401`<br/>`DELETE /admin/orders/{id}/delivery/rider-link → 200`<br/>`GET /rider/handoff/2mmHR5zk8uL5RgwFxxkRusrwvlKDGU2a → 404`<br/>`POST /rider/handoff/2mmHR5zk8uL5RgwFxxkRusrwvlKDGU2a/confirm → 404`<br/>`POST /admin/orders/{id}/delivery/rider-link → 200`<br/>`GET /rider/handoff/RauXhE_Db0HrnPE3E-nB5aJ_eJZx8Yo4 → 200`<br/>`POST /rider/handoff/RauXhE_Db0HrnPE3E-nB5aJ_eJZx8Yo4/confirm → 404`<br/>`POST /rider/handoff/J2NaV3_2KRyoAscwcWaYebtZ82vHja_7/confirm → 200`<br/>`GET /rider/handoff/J2NaV3_2KRyoAscwcWaYebtZ82vHja_7 → 404`<br/>`PUT /admin/orders/{id}/delivery → 400`<br/>`POST /admin/finance/refunds → 201` |
| 11 | Guessing order numbers is cut off, while a tracking page can keep asking for news | ✅ | 165 ms | `POST /orders/track → 200`<br/>`POST /orders/track → 404`<br/>`POST /orders/track → 429` |
