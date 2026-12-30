# Resuming, cancelling and receipts — API e2e report

A customer can finish paying for the same order, cancel it before it is sent out, and keep a receipt. Money only goes back once the shop approves.

_Written by [`OrderSelfServiceE2eTest.java`](./OrderSelfServiceE2eTest.java) on every run. Do not edit by hand: change the test and re-run._

## Last run status

| Field | Value |
| ----- | ----- |
| **Result** | ✅ **PASS** (18 of 18 steps) |
| **Date** | 2026-12-30 |
| **Duration** | 2.3 s |
| **Command** | `npm run test:e2e -- OrderSelfServiceE2eTest` |
| **Stack** | Spring Boot over HTTP, throwaway Postgres 16, fake Paystack and fake SES |

**Legend:** ✅ passed · ❌ failed · ⏳ not run

## Journey flow

```mermaid
flowchart TD
    classDef pass fill:#d1fae5,stroke:#059669,color:#064e3b
    classDef fail fill:#fee2e2,stroke:#dc2626,color:#7f1d1d
    classDef pending fill:#fef3c7,stroke:#d97706,color:#78350f

    S1["✅ 1 The account shows when an unpaid order will be let go, and pays for that same order with no token"]:::pass
    S2["✅ 2 Going back to pay keeps the pieces held for longer"]:::pass
    S3["✅ 3 The same bag from another device continues the order instead of finding it out of stock"]:::pass
    S4["✅ 4 Changing the bag replaces the unpaid order, but only for whoever placed it"]:::pass
    S5["✅ 5 A bag with nothing in common leaves the unpaid order alone"]:::pass
    S6["✅ 6 Changing the bag just after paying is stopped, so nothing is bought twice"]:::pass
    S7["✅ 7 Cancelling an unpaid order frees its stock at once, and it can no longer be paid for or cancelled"]:::pass
    S8["✅ 8 Cancelling as the payment arrives does not cancel the paid order"]:::pass
    S9["✅ 9 Cancelling a paid order asks the shop, tells both sides, and moves no money or stock"]:::pass
    S10["✅ 10 Someone with only the phone sees that a request exists, but not why, and cannot act on the order"]:::pass
    S11["✅ 11 The shop sees the request, and cannot send the order out before answering it"]:::pass
    S12["✅ 12 When Paystack refuses the refund, the request stays open and nothing changes"]:::pass
    S13["✅ 13 Approving refunds the full amount once, returns the stock and takes it off the delivery list"]:::pass
    S14["✅ 14 The customer sees the amount once Paystack has processed it"]:::pass
    S15["✅ 15 A refund the shop already sent is not sent again on approval"]:::pass
    S16["✅ 16 Declining explains why, and the order goes ahead"]:::pass
    S17["✅ 17 The delivery email carries the code once a rider has the parcel, and it can no longer be cancelled"]:::pass
    S18["✅ 18 The receipt shows what was paid, escapes names, and is only for the buyer of a paid order"]:::pass

    S1 --> S2 --> S3 --> S4 --> S5 --> S6 --> S7 --> S8 --> S9 --> S10 --> S11 --> S12 --> S13 --> S14 --> S15 --> S16 --> S17 --> S18
```

## Per-step checklist

| # | Step | Result | Time | Requests |
| --- | ---- | ------ | ---- | -------- |
| 1 | The account shows when an unpaid order will be let go, and pays for that same order with no token | ✅ | 187 ms | `POST /checkout → 201`<br/>`GET /orders/mine → 200`<br/>`POST /orders/{id}/payment → 201`<br/>`POST /orders/{id}/payment → 404`<br/>`POST /auth/sign-up → 201` |
| 2 | Going back to pay keeps the pieces held for longer | ✅ | 41 ms | `POST /orders/{id}/payment → 201` |
| 3 | The same bag from another device continues the order instead of finding it out of stock | ✅ | 89 ms | `POST /checkout → 201`<br/>`GET /orders/mine → 200`<br/>`POST /checkout → 409` |
| 4 | Changing the bag replaces the unpaid order, but only for whoever placed it | ✅ | 204 ms | `POST /checkout → 201`<br/>`POST /orders/{id}/cancel → 200` |
| 5 | A bag with nothing in common leaves the unpaid order alone | ✅ | 91 ms | `POST /checkout → 201`<br/>`POST /orders/{id}/cancel → 200` |
| 6 | Changing the bag just after paying is stopped, so nothing is bought twice | ✅ | 115 ms | `POST /checkout → 201`<br/>`POST /checkout → 409` |
| 7 | Cancelling an unpaid order frees its stock at once, and it can no longer be paid for or cancelled | ✅ | 48 ms | `POST /orders/{id}/cancel → 404`<br/>`POST /orders/{id}/cancel → 200`<br/>`POST /orders/{id}/payment → 409`<br/>`POST /orders/{id}/cancel → 409` |
| 8 | Cancelling as the payment arrives does not cancel the paid order | ✅ | 117 ms | `POST /checkout → 201`<br/>`POST /orders/{id}/cancel → 409`<br/>`POST /orders/view → 200` |
| 9 | Cancelling a paid order asks the shop, tells both sides, and moves no money or stock | ✅ | 134 ms | `POST /checkout → 201`<br/>`POST /webhooks/paystack → 200`<br/>`POST /orders/view → 200`<br/>`POST /orders/{id}/cancel → 200`<br/>`POST /orders/{id}/cancel → 409` |
| 10 | Someone with only the phone sees that a request exists, but not why, and cannot act on the order | ✅ | 35 ms | `POST /orders/view → 200`<br/>`POST /orders/track → 200`<br/>`POST /orders/{id}/receipt → 404` |
| 11 | The shop sees the request, and cannot send the order out before answering it | ✅ | 89 ms | `GET /admin/dashboard → 200`<br/>`GET /admin/deliveries → 200`<br/>`PUT /admin/orders/{id}/delivery → 409`<br/>`POST /admin/orders/{id}/cancellation → 403` |
| 12 | When Paystack refuses the refund, the request stays open and nothing changes | ✅ | 54 ms | `POST /admin/orders/{id}/cancellation → 400`<br/>`POST /orders/view → 200` |
| 13 | Approving refunds the full amount once, returns the stock and takes it off the delivery list | ✅ | 123 ms | `POST /admin/orders/{id}/cancellation → 200`<br/>`POST /admin/orders/{id}/cancellation → 409`<br/>`GET /admin/deliveries → 200`<br/>`PUT /admin/orders/{id}/delivery → 409`<br/>`POST /orders/view → 200` |
| 14 | The customer sees the amount once Paystack has processed it | ✅ | 40 ms | `POST /webhooks/paystack → 200`<br/>`POST /orders/view → 200` |
| 15 | A refund the shop already sent is not sent again on approval | ✅ | 132 ms | `POST /checkout → 201`<br/>`POST /webhooks/paystack → 200`<br/>`POST /orders/{id}/cancel → 200`<br/>`POST /admin/finance/refunds → 201`<br/>`POST /admin/orders/{id}/cancellation → 200` |
| 16 | Declining explains why, and the order goes ahead | ✅ | 159 ms | `POST /checkout → 201`<br/>`POST /webhooks/paystack → 200`<br/>`POST /orders/{id}/cancel → 200`<br/>`POST /admin/orders/{id}/cancellation → 200`<br/>`POST /orders/view → 200`<br/>`PUT /admin/orders/{id}/delivery → 200` |
| 17 | The delivery email carries the code once a rider has the parcel, and it can no longer be cancelled | ✅ | 149 ms | `POST /checkout → 201`<br/>`POST /webhooks/paystack → 200`<br/>`PUT /admin/orders/{id}/delivery → 200`<br/>`POST /orders/view → 200`<br/>`POST /orders/{id}/cancel → 409` |
| 18 | The receipt shows what was paid, escapes names, and is only for the buyer of a paid order | ✅ | 48 ms | `POST /checkout → 201`<br/>`POST /orders/{id}/receipt → 409`<br/>`POST /webhooks/paystack → 200`<br/>`POST /orders/{id}/receipt → 200`<br/>`POST /orders/{id}/receipt → 404` |
