# Paid pre-orders — API e2e report

A first payment secures a slot for a wig the shop does not have. When stock comes in, whoever has waited longest gets it first, and it is sent once it is fully paid.

_Written by [`PreOrdersE2eTest.java`](./PreOrdersE2eTest.java) on every run. Do not edit by hand: change the test and re-run._

## Last run status

| Field | Value |
| ----- | ----- |
| **Result** | ✅ **PASS** (11 of 11 steps) |
| **Date** | 2027-01-02 |
| **Duration** | 540 ms |
| **Command** | `npm run test:e2e -- PreOrdersE2eTest` |
| **Stack** | Spring Boot over HTTP, throwaway Postgres 16, fake Paystack and fake SES |

**Legend:** ✅ passed · ❌ failed · ⏳ not run

## Journey flow

```mermaid
flowchart TD
    classDef pass fill:#d1fae5,stroke:#059669,color:#064e3b
    classDef fail fill:#fee2e2,stroke:#dc2626,color:#7f1d1d
    classDef pending fill:#fef3c7,stroke:#d97706,color:#78350f

    S1["✅ 1 A sold-out wig can only be pre-ordered once there is a plan for it, and never while it is in stock"]:::pass
    S2["✅ 2 Placing a pre-order secures nothing until the first payment is in"]:::pass
    S3["✅ 3 A fully paid pre-order still waits for its wig before it can be sent"]:::pass
    S4["✅ 4 One wig arrives: it goes to whoever paid first, and nobody else can buy it"]:::pass
    S5["✅ 5 Cancelling hands the wig to the next in line instead of putting it on sale"]:::pass
    S6["✅ 6 Cancelling a slot that is still waiting puts nothing back in stock"]:::pass
    S7["✅ 7 Someone who asked to cancel is passed over, and takes what is left when the shop says no"]:::pass
    S8["✅ 8 Adding stock on the product page serves pre-orders first, and the rest goes on sale"]:::pass
    S9["✅ 9 A late first payment takes a wig that has come in since, and an unpaid pre-order that is dropped adds none"]:::pass
    S10["✅ 10 A pre-order can be paid all at once, and a coming-soon wig shows its price and takes pre-orders"]:::pass
    S11["✅ 11 Every journal entry balances, and stock is never below zero"]:::pass

    S1 --> S2 --> S3 --> S4 --> S5 --> S6 --> S7 --> S8 --> S9 --> S10 --> S11
```

## Per-step checklist

| # | Step | Result | Time | Requests |
| --- | ---- | ------ | ---- | -------- |
| 1 | A sold-out wig can only be pre-ordered once there is a plan for it, and never while it is in stock | ✅ | 124 ms | `POST /auth/sign-up → 201`<br/>`POST /auth/confirm-email → 200`<br/>`POST /me/second-factor/setup → 200`<br/>`POST /me/second-factor/enable → 200`<br/>`POST /admin/products → 201`<br/>`POST /admin/payment-plans → 201`<br/>`GET /products/wig → 200`<br/>`POST /checkout/quote → 200`<br/>`POST /checkout → 409`<br/>`POST /checkout → 400` |
| 2 | Placing a pre-order secures nothing until the first payment is in | ✅ | 59 ms | `POST /checkout → 201`<br/>`GET /admin/to-stock → 200`<br/>`POST /orders/{id}/payment → 201`<br/>`POST /webhooks/paystack → 200`<br/>`GET /admin/dashboard → 200`<br/>`POST /orders/view → 200` |
| 3 | A fully paid pre-order still waits for its wig before it can be sent | ✅ | 30 ms | `POST /orders/{id}/payment → 201`<br/>`POST /webhooks/paystack → 200`<br/>`POST /orders/view → 200`<br/>`PUT /admin/orders/{id}/delivery → 409`<br/>`GET /admin/dashboard → 200`<br/>`GET /admin/deliveries → 200`<br/>`GET /admin/to-stock → 200` |
| 4 | One wig arrives: it goes to whoever paid first, and nobody else can buy it | ✅ | 21 ms | `POST /admin/to-stock/{id}/arrived → 200`<br/>`POST /orders/view → 200`<br/>`POST /checkout → 409`<br/>`PUT /admin/orders/{id}/delivery → 409` |
| 5 | Cancelling hands the wig to the next in line instead of putting it on sale | ✅ | 43 ms | `POST /orders/{id}/cancel → 200`<br/>`POST /admin/orders/{id}/cancellation → 200`<br/>`POST /orders/view → 200`<br/>`GET /admin/to-stock → 200`<br/>`GET /admin/deliveries → 200`<br/>`PUT /admin/orders/{id}/delivery → 200` |
| 6 | Cancelling a slot that is still waiting puts nothing back in stock | ✅ | 38 ms | `POST /checkout → 201`<br/>`POST /orders/{id}/payment → 201`<br/>`POST /webhooks/paystack → 200`<br/>`POST /admin/orders/{id}/cancel → 200`<br/>`GET /admin/to-stock → 200` |
| 7 | Someone who asked to cancel is passed over, and takes what is left when the shop says no | ✅ | 42 ms | `POST /checkout → 201`<br/>`POST /orders/{id}/payment → 201`<br/>`POST /webhooks/paystack → 200`<br/>`POST /orders/{id}/cancel → 200`<br/>`PATCH /admin/products/{id}/variants/{id} → 200`<br/>`POST /admin/orders/{id}/cancellation → 200`<br/>`POST /orders/view → 200` |
| 8 | Adding stock on the product page serves pre-orders first, and the rest goes on sale | ✅ | 27 ms | `POST /checkout → 201`<br/>`POST /orders/{id}/payment → 201`<br/>`POST /webhooks/paystack → 200`<br/>`PATCH /admin/products/{id}/variants/{id} → 200`<br/>`POST /orders/view → 200` |
| 9 | A late first payment takes a wig that has come in since, and an unpaid pre-order that is dropped adds none | ✅ | 45 ms | `PATCH /admin/products/{id}/variants/{id} → 200`<br/>`POST /checkout → 201`<br/>`POST /orders/{id}/cancel → 200`<br/>`POST /orders/{id}/payment → 201`<br/>`POST /webhooks/paystack → 200`<br/>`POST /orders/view → 200` |
| 10 | A pre-order can be paid all at once, and a coming-soon wig shows its price and takes pre-orders | ✅ | 32 ms | `POST /admin/payment-plans → 201`<br/>`POST /admin/products → 201`<br/>`GET /products/soon → 200`<br/>`GET /products → 200`<br/>`POST /checkout/quote → 200`<br/>`DELETE /admin/payment-plans/{id} → 204`<br/>`POST /checkout → 201`<br/>`POST /orders/{id}/payment → 201`<br/>`POST /webhooks/paystack → 200`<br/>`POST /orders/view → 200`<br/>`GET /admin/to-stock → 200` |
| 11 | Every journal entry balances, and stock is never below zero | ✅ | 1 ms | `GET /admin/to-stock → 401` |
