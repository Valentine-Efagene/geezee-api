# Checkout and payment — API e2e report

A guest reserves stock, pays through Paystack and gets a confirmation. Money received is always recorded, whatever order events arrive in.

_Written by [`CheckoutPaymentE2eTest.java`](./CheckoutPaymentE2eTest.java) on every run. Do not edit by hand: change the test and re-run._

## Last run status

| Field | Value |
| ----- | ----- |
| **Result** | ✅ **PASS** (22 of 22 steps) |
| **Date** | 2026-12-25 |
| **Duration** | 2.0 s |
| **Command** | `npm run test:e2e -- CheckoutPaymentE2eTest` |
| **Stack** | Spring Boot over HTTP, throwaway Postgres 16, fake Paystack and fake SES |

**Legend:** ✅ passed · ❌ failed · ⏳ not run

## Journey flow

```mermaid
flowchart TD
    classDef pass fill:#d1fae5,stroke:#059669,color:#064e3b
    classDef fail fill:#fee2e2,stroke:#dc2626,color:#7f1d1d
    classDef pending fill:#fef3c7,stroke:#d97706,color:#78350f

    S1["✅ 1 Checkout totals the bag with delivery and reserves stock"]:::pass
    S2["✅ 2 Submitting twice returns the same order and reserves once"]:::pass
    S3["✅ 3 Going back and correcting details updates the unpaid order"]:::pass
    S4["✅ 4 Payment link needs the order's own token"]:::pass
    S5["✅ 5 Leaving Paystack and paying again gives a working link"]:::pass
    S6["✅ 6 Webhooks with a bad signature are refused"]:::pass
    S7["✅ 7 Paying the first link after a retry still marks the order paid"]:::pass
    S8["✅ 8 A repeated webhook posts the payment once"]:::pass
    S9["✅ 9 Confirmation email lists the items, total and address"]:::pass
    S10["✅ 10 A paid order cannot be paid again"]:::pass
    S11["✅ 11 Order lookup needs the matching phone, in any format"]:::pass
    S12["✅ 12 Order page confirms with Paystack when the webhook is late"]:::pass
    S13["✅ 13 A failed charge cancels the order and returns the stock"]:::pass
    S14["✅ 14 Card declined, then accepted: the payment is recorded and stock taken again"]:::pass
    S15["✅ 15 A payment for the wrong amount does not mark the order paid"]:::pass
    S16["✅ 16 Bad bags are refused: too many, unknown, empty, repeated, unpublished"]:::pass
    S17["✅ 17 Signed-in shoppers see only their own orders"]:::pass
    S18["✅ 18 Card declined, then accepted: the order page confirms when the webhook is late"]:::pass
    S19["✅ 19 Card declined, then accepted: a new payment is refused when the webhook is late"]:::pass
    S20["✅ 20 Order lookup needs the whole reference, even with the right phone"]:::pass
    S21["✅ 21 The owner is emailed each paid order, with everything needed to send it"]:::pass
    S22["✅ 22 Stock held by an abandoned checkout goes back on sale after two hours"]:::pass

    S1 --> S2 --> S3 --> S4 --> S5 --> S6 --> S7 --> S8 --> S9 --> S10 --> S11 --> S12 --> S13 --> S14 --> S15 --> S16 --> S17 --> S18 --> S19 --> S20 --> S21 --> S22
```

## Per-step checklist

| # | Step | Result | Time | Requests |
| --- | ---- | ------ | ---- | -------- |
| 1 | Checkout totals the bag with delivery and reserves stock | ✅ | 113 ms | `POST /checkout → 201` |
| 2 | Submitting twice returns the same order and reserves once | ✅ | 25 ms | `POST /checkout → 201` |
| 3 | Going back and correcting details updates the unpaid order | ✅ | 74 ms | `POST /checkout → 201`<br/>`GET /orders/by-reference/{reference} → 200` |
| 4 | Payment link needs the order's own token | ✅ | 20 ms | `POST /orders/{id}/payment → 404`<br/>`POST /orders/{id}/payment → 201` |
| 5 | Leaving Paystack and paying again gives a working link | ✅ | 27 ms | `POST /orders/{id}/payment → 201`<br/>`GET /orders/by-reference/{reference}-2 → 200` |
| 6 | Webhooks with a bad signature are refused | ✅ | 7 ms | `POST /webhooks/paystack → 401` |
| 7 | Paying the first link after a retry still marks the order paid | ✅ | 82 ms | `POST /webhooks/paystack → 200` |
| 8 | A repeated webhook posts the payment once | ✅ | 23 ms | `POST /webhooks/paystack → 200` |
| 9 | Confirmation email lists the items, total and address | ✅ | 0 ms | — |
| 10 | A paid order cannot be paid again | ✅ | 9 ms | `POST /orders/{id}/payment → 409` |
| 11 | Order lookup needs the matching phone, in any format | ✅ | 23 ms | `GET /orders/by-reference/{id} → 404`<br/>`GET /orders/by-reference/{id} → 200` |
| 12 | Order page confirms with Paystack when the webhook is late | ✅ | 90 ms | `POST /checkout → 201`<br/>`GET /orders/by-reference/{reference} → 200` |
| 13 | A failed charge cancels the order and returns the stock | ✅ | 63 ms | `POST /checkout → 201`<br/>`POST /checkout → 409`<br/>`POST /webhooks/paystack → 200` |
| 14 | Card declined, then accepted: the payment is recorded and stock taken again | ✅ | 59 ms | `POST /webhooks/paystack → 200` |
| 15 | A payment for the wrong amount does not mark the order paid | ✅ | 35 ms | `POST /checkout → 201`<br/>`POST /webhooks/paystack → 200` |
| 16 | Bad bags are refused: too many, unknown, empty, repeated, unpublished | ✅ | 95 ms | `POST /checkout → 409`<br/>`POST /checkout → 400`<br/>`POST /admin/products → 201` |
| 17 | Signed-in shoppers see only their own orders | ✅ | 170 ms | `POST /auth/sign-up → 201`<br/>`POST /checkout → 201`<br/>`GET /orders/mine → 200`<br/>`GET /orders/mine → 401` |
| 18 | Card declined, then accepted: the order page confirms when the webhook is late | ✅ | 121 ms | `POST /checkout → 201`<br/>`POST /webhooks/paystack → 200`<br/>`GET /orders/by-reference/{reference} → 200` |
| 19 | Card declined, then accepted: a new payment is refused when the webhook is late | ✅ | 135 ms | `POST /checkout → 201`<br/>`POST /webhooks/paystack → 200`<br/>`POST /orders/{id}/payment → 409` |
| 20 | Order lookup needs the whole reference, even with the right phone | ✅ | 102 ms | `POST /checkout → 201`<br/>`GET /orders/by-reference/GZ → 404`<br/>`GET /orders/by-reference/GZ- → 404`<br/>`GET /orders/by-reference/G → 404`<br/>`GET /orders/by-reference/{reference} → 404`<br/>`GET /orders/by-reference/{reference} → 200` |
| 21 | The owner is emailed each paid order, with everything needed to send it | ✅ | 176 ms | `POST /checkout → 201`<br/>`POST /webhooks/paystack → 200`<br/>`PATCH /admin/settings → 200` |
| 22 | Stock held by an abandoned checkout goes back on sale after two hours | ✅ | 92 ms | `POST /admin/products → 201`<br/>`POST /checkout → 201`<br/>`POST /checkout → 409` |
