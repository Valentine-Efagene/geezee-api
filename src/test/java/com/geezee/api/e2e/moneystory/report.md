# One money story — API e2e report

The overview, the summary, the daily chart, the refunds and the order all give the same figures.

_Written by [`MoneyStoryE2eTest.java`](./MoneyStoryE2eTest.java) on every run. Do not edit by hand: change the test and re-run._

## Last run status

| Field | Value |
| ----- | ----- |
| **Result** | ✅ **PASS** (8 of 8 steps) |
| **Date** | 2027-01-02 |
| **Duration** | 521 ms |
| **Command** | `npm run test:e2e -- MoneyStoryE2eTest` |
| **Stack** | Spring Boot over HTTP, throwaway Postgres 16, fake Paystack and fake SES |

**Legend:** ✅ passed · ❌ failed · ⏳ not run

## Journey flow

```mermaid
flowchart TD
    classDef pass fill:#d1fae5,stroke:#059669,color:#064e3b
    classDef fail fill:#fee2e2,stroke:#dc2626,color:#7f1d1d
    classDef pending fill:#fef3c7,stroke:#d97706,color:#78350f

    S1["✅ 1 ₦200 collected and ₦90 refunded today is ₦110 on the overview, the summary and the chart"]:::pass
    S2["✅ 2 What is left after fees is what Paystack holds plus what is in the bank"]:::pass
    S3["✅ 3 The order's journal includes the correction of its refund, and no other order's does"]:::pass
    S4["✅ 4 The ₦10 kept shows everywhere, and shrinks to nothing as it is refunded too"]:::pass
    S5["✅ 5 A refund sent but not finished keeps nothing yet, and changes no revenue"]:::pass
    S6["✅ 6 A refund counts on the Lagos day it was processed, even when that day ends below zero"]:::pass
    S7["✅ 7 Half of a ₦1,000 wig is money held for the customer, and becomes revenue once the other half is paid"]:::pass
    S8["✅ 8 Only an admin can read the daily figures"]:::pass

    S1 --> S2 --> S3 --> S4 --> S5 --> S6 --> S7 --> S8
```

## Per-step checklist

| # | Step | Result | Time | Requests |
| --- | ---- | ------ | ---- | -------- |
| 1 | ₦200 collected and ₦90 refunded today is ₦110 on the overview, the summary and the chart | ✅ | 196 ms | `POST /auth/sign-up → 201`<br/>`POST /auth/confirm-email → 200`<br/>`POST /me/second-factor/setup → 200`<br/>`POST /me/second-factor/enable → 200`<br/>`POST /admin/products → 201`<br/>`POST /checkout → 201`<br/>`POST /webhooks/paystack → 200`<br/>`GET /admin/orders/{id} → 200`<br/>`POST /admin/finance/refunds → 201`<br/>`GET /admin/finance/summary → 200`<br/>`GET /admin/finance/daily-revenue → 200`<br/>`GET /admin/dashboard → 200` |
| 2 | What is left after fees is what Paystack holds plus what is in the bank | ✅ | 3 ms | `GET /admin/finance/summary → 200` |
| 3 | The order's journal includes the correction of its refund, and no other order's does | ✅ | 12 ms | `GET /admin/orders/{id} → 200`<br/>`GET /admin/finance/daily-revenue → 200` |
| 4 | The ₦10 kept shows everywhere, and shrinks to nothing as it is refunded too | ✅ | 89 ms | `GET /admin/finance/summary → 200`<br/>`GET /admin/finance/refunds → 200`<br/>`GET /admin/orders/{id} → 200`<br/>`GET /admin/orders → 200`<br/>`POST /admin/finance/refunds → 201`<br/>`POST /webhooks/paystack → 200` |
| 5 | A refund sent but not finished keeps nothing yet, and changes no revenue | ✅ | 41 ms | `POST /checkout → 201`<br/>`POST /webhooks/paystack → 200`<br/>`POST /admin/finance/refunds → 201`<br/>`GET /admin/finance/summary → 200`<br/>`GET /admin/finance/refunds → 200`<br/>`GET /admin/orders/{id} → 200`<br/>`GET /admin/orders → 200`<br/>`GET /admin/finance/daily-revenue → 200` |
| 6 | A refund counts on the Lagos day it was processed, even when that day ends below zero | ✅ | 15 ms | `GET /admin/finance/daily-revenue → 200`<br/>`GET /admin/dashboard → 200`<br/>`GET /admin/finance/summary → 200`<br/>`GET /admin/finance/refunds → 200` |
| 7 | Half of a ₦1,000 wig is money held for the customer, and becomes revenue once the other half is paid | ✅ | 89 ms | `GET /admin/finance/summary → 200`<br/>`POST /admin/products → 201`<br/>`POST /admin/payment-plans → 201`<br/>`POST /checkout → 201`<br/>`POST /orders/{id}/payment → 201`<br/>`POST /webhooks/paystack → 200`<br/>`GET /admin/finance/daily-revenue → 200`<br/>`GET /admin/dashboard → 200` |
| 8 | Only an admin can read the daily figures | ✅ | 1 ms | `GET /admin/finance/daily-revenue → 401` |
