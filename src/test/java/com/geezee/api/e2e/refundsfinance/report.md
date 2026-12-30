# Refunds and finance — API e2e report

Paid orders, refunds and Paystack settlements reach the ledger to the kobo, and refunds can never exceed what was paid.

_Written by [`RefundsFinanceE2eTest.java`](./RefundsFinanceE2eTest.java) on every run. Do not edit by hand: change the test and re-run._

## Last run status

| Field | Value |
| ----- | ----- |
| **Result** | ✅ **PASS** (13 of 13 steps) |
| **Date** | 2026-12-30 |
| **Duration** | 858 ms |
| **Command** | `npm run test:e2e -- RefundsFinanceE2eTest` |
| **Stack** | Spring Boot over HTTP, throwaway Postgres 16, fake Paystack and fake SES |

**Legend:** ✅ passed · ❌ failed · ⏳ not run

## Journey flow

```mermaid
flowchart TD
    classDef pass fill:#d1fae5,stroke:#059669,color:#064e3b
    classDef fail fill:#fee2e2,stroke:#dc2626,color:#7f1d1d
    classDef pending fill:#fef3c7,stroke:#d97706,color:#78350f

    S1["✅ 1 A paid order shows in finance with nothing refunded, and how far its delivery has got"]:::pass
    S2["✅ 2 Refunds need an amount, a paid order and stay within what was paid"]:::pass
    S3["✅ 3 A 10% restocking fee refunds the other 90%"]:::pass
    S4["✅ 4 A second refund is limited to the remainder"]:::pass
    S5["✅ 5 Order page shows the time it was paid, not last touched"]:::pass
    S6["✅ 6 Settlement sync books each payout once and skips broken rows"]:::pass
    S7["✅ 7 Summary matches the orders, refunds and payouts"]:::pass
    S8["✅ 8 Every journal entry balances"]:::pass
    S9["✅ 9 Journal filters work and bad ones are refused"]:::pass
    S10["✅ 10 Dashboard counts paid and unpaid orders"]:::pass
    S11["✅ 11 Paystack refunds book the ledger when processed"]:::pass
    S12["✅ 12 A 10% Paystack restocking refund sends 90% of product to Paystack"]:::pass
    S13["✅ 13 Repeated Paystack webhook events are ignored"]:::pass

    S1 --> S2 --> S3 --> S4 --> S5 --> S6 --> S7 --> S8 --> S9 --> S10 --> S11 --> S12 --> S13
```

## Per-step checklist

| # | Step | Result | Time | Requests |
| --- | ---- | ------ | ---- | -------- |
| 1 | A paid order shows in finance with nothing refunded, and how far its delivery has got | ✅ | 304 ms | `POST /auth/sign-up → 201`<br/>`POST /auth/confirm-email → 200`<br/>`POST /me/second-factor/setup → 200`<br/>`POST /me/second-factor/enable → 200`<br/>`POST /admin/products → 201`<br/>`POST /checkout → 201`<br/>`POST /webhooks/paystack → 200`<br/>`GET /admin/orders → 200`<br/>`PUT /admin/orders/{id}/delivery → 200` |
| 2 | Refunds need an amount, a paid order and stay within what was paid | ✅ | 27 ms | `POST /admin/finance/refunds → 400` |
| 3 | A 10% restocking fee refunds the other 90% | ✅ | 56 ms | `POST /admin/finance/refunds → 201`<br/>`GET /admin/orders/{id} → 200` |
| 4 | A second refund is limited to the remainder | ✅ | 48 ms | `POST /admin/finance/refunds → 400`<br/>`POST /admin/finance/refunds → 201` |
| 5 | Order page shows the time it was paid, not last touched | ✅ | 29 ms | `GET /admin/orders/{id} → 200` |
| 6 | Settlement sync books each payout once and skips broken rows | ✅ | 17 ms | `POST /admin/finance/sync-settlements → 200` |
| 7 | Summary matches the orders, refunds and payouts | ✅ | 13 ms | `GET /admin/finance/summary → 200` |
| 8 | Every journal entry balances | ✅ | 5 ms | `GET /admin/finance/journal → 200` |
| 9 | Journal filters work and bad ones are refused | ✅ | 10 ms | `GET /admin/finance/journal → 200`<br/>`GET /admin/finance/journal → 400` |
| 10 | Dashboard counts paid and unpaid orders | ✅ | 6 ms | `GET /admin/dashboard → 200` |
| 11 | Paystack refunds book the ledger when processed | ✅ | 87 ms | `POST /admin/products → 201`<br/>`POST /checkout → 201`<br/>`POST /webhooks/paystack → 200`<br/>`POST /admin/finance/refunds → 201`<br/>`GET /admin/finance/journal → 200` |
| 12 | A 10% Paystack restocking refund sends 90% of product to Paystack | ✅ | 46 ms | `POST /admin/products → 201`<br/>`POST /checkout → 201`<br/>`POST /webhooks/paystack → 200`<br/>`POST /admin/finance/refunds → 201` |
| 13 | Repeated Paystack webhook events are ignored | ✅ | 88 ms | `POST /admin/products → 201`<br/>`POST /checkout → 201`<br/>`POST /webhooks/paystack → 200`<br/>`POST /admin/finance/refunds → 201`<br/>`GET /admin/finance/journal → 200` |
