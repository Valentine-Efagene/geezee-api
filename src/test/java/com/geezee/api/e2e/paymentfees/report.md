# Paystack fees — API e2e report

Each fee Paystack reports is booked once: with the payment, by the catch-up for earlier payments, or with the payout.

_Written by [`PaymentFeesE2eTest.java`](./PaymentFeesE2eTest.java) on every run. Do not edit by hand: change the test and re-run._

## Last run status

| Field | Value |
| ----- | ----- |
| **Result** | ✅ **PASS** (6 of 6 steps) |
| **Date** | 2026-12-30 |
| **Duration** | 756 ms |
| **Command** | `npm run test:e2e -- PaymentFeesE2eTest` |
| **Stack** | Spring Boot over HTTP, throwaway Postgres 16, fake Paystack and fake SES |

**Legend:** ✅ passed · ❌ failed · ⏳ not run

## Journey flow

```mermaid
flowchart TD
    classDef pass fill:#d1fae5,stroke:#059669,color:#064e3b
    classDef fail fill:#fee2e2,stroke:#dc2626,color:#7f1d1d
    classDef pending fill:#fef3c7,stroke:#d97706,color:#78350f

    S1["✅ 1 Payments booked without a fee are caught up once, each with its own fee, on the day it was paid"]:::pass
    S2["✅ 2 Their payout moves what is left to the bank and does not book the fees again"]:::pass
    S3["✅ 3 A ₦1.50 fee on a ₦100 payment is booked with it, once, even when the webhook is sent again"]:::pass
    S4["✅ 4 When the webhook leaves the fee out, or never comes, Paystack is asked for it"]:::pass
    S5["✅ 5 An order paid on an earlier link gets the fee of the payment that was made, not of another"]:::pass
    S6["✅ 6 A payout synced by the previous version keeps its fee, and the catch-up does not add it again"]:::pass

    S1 --> S2 --> S3 --> S4 --> S5 --> S6
```

## Per-step checklist

| # | Step | Result | Time | Requests |
| --- | ---- | ------ | ---- | -------- |
| 1 | Payments booked without a fee are caught up once, each with its own fee, on the day it was paid | ✅ | 265 ms | `POST /auth/sign-up → 201`<br/>`POST /auth/confirm-email → 200`<br/>`POST /me/second-factor/setup → 200`<br/>`POST /me/second-factor/enable → 200`<br/>`POST /admin/products → 201`<br/>`POST /checkout → 201`<br/>`POST /webhooks/paystack → 200`<br/>`POST /admin/finance/refunds → 201`<br/>`GET /admin/finance/summary → 200`<br/>`POST /admin/finance/sync-settlements → 200` |
| 2 | Their payout moves what is left to the bank and does not book the fees again | ✅ | 25 ms | `POST /admin/finance/sync-settlements → 200`<br/>`GET /admin/finance/summary → 200` |
| 3 | A ₦1.50 fee on a ₦100 payment is booked with it, once, even when the webhook is sent again | ✅ | 66 ms | `POST /checkout → 201`<br/>`POST /webhooks/paystack → 200`<br/>`GET /admin/finance/summary → 200`<br/>`GET /admin/finance/journal → 200`<br/>`GET /admin/orders/{id} → 200`<br/>`POST /admin/finance/sync-settlements → 200` |
| 4 | When the webhook leaves the fee out, or never comes, Paystack is asked for it | ✅ | 186 ms | `POST /checkout → 201`<br/>`POST /webhooks/paystack → 200`<br/>`POST /orders/view → 200`<br/>`POST /admin/finance/sync-settlements → 200`<br/>`GET /admin/finance/summary → 200` |
| 5 | An order paid on an earlier link gets the fee of the payment that was made, not of another | ✅ | 58 ms | `POST /checkout → 201`<br/>`POST /webhooks/paystack → 200`<br/>`POST /admin/finance/sync-settlements → 200` |
| 6 | A payout synced by the previous version keeps its fee, and the catch-up does not add it again | ✅ | 118 ms | `GET /admin/finance/summary → 200`<br/>`POST /checkout → 201`<br/>`POST /webhooks/paystack → 200`<br/>`POST /admin/finance/sync-settlements → 200` |
