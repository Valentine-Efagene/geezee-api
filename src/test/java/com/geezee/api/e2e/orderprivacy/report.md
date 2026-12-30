# Who can see an order — API e2e report

The buyer sees everything about their order without typing their phone again. Anyone else needs the phone, and even then sees no personal details.

_Written by [`OrderPrivacyE2eTest.java`](./OrderPrivacyE2eTest.java) on every run. Do not edit by hand: change the test and re-run._

## Last run status

| Field | Value |
| ----- | ----- |
| **Result** | ✅ **PASS** (8 of 8 steps) |
| **Date** | 2026-12-30 |
| **Duration** | 765 ms |
| **Command** | `npm run test:e2e -- OrderPrivacyE2eTest` |
| **Stack** | Spring Boot over HTTP, throwaway Postgres 16, fake Paystack and fake SES |

**Legend:** ✅ passed · ❌ failed · ⏳ not run

## Journey flow

```mermaid
flowchart TD
    classDef pass fill:#d1fae5,stroke:#059669,color:#064e3b
    classDef fail fill:#fee2e2,stroke:#dc2626,color:#7f1d1d
    classDef pending fill:#fef3c7,stroke:#d97706,color:#78350f

    S1["✅ 1 Checkout settings and shop details give the same delivery times"]:::pass
    S2["✅ 2 The browser that placed the order sees all of it, with no phone"]:::pass
    S3["✅ 3 The phone alone shows the order but no name, email, phone or street"]:::pass
    S4["✅ 4 A wrong token, a wrong phone or nothing at all finds no order"]:::pass
    S5["✅ 5 Tracking opens with the token, and shows when it was paid and when to expect it"]:::pass
    S6["✅ 6 The confirmation email has the items, amounts, dates and a tracking link, in both versions"]:::pass
    S7["✅ 7 A signed-in customer opens their own order with neither phone nor token"]:::pass
    S8["✅ 8 There is no estimate once the order has arrived"]:::pass

    S1 --> S2 --> S3 --> S4 --> S5 --> S6 --> S7 --> S8
```

## Per-step checklist

| # | Step | Result | Time | Requests |
| --- | ---- | ------ | ---- | -------- |
| 1 | Checkout settings and shop details give the same delivery times | ✅ | 238 ms | `POST /auth/sign-up → 201`<br/>`POST /auth/confirm-email → 200`<br/>`POST /me/second-factor/setup → 200`<br/>`POST /me/second-factor/enable → 200`<br/>`GET /settings/checkout → 200`<br/>`GET /settings/store → 200` |
| 2 | The browser that placed the order sees all of it, with no phone | ✅ | 55 ms | `POST /admin/products → 201`<br/>`POST /checkout → 201`<br/>`POST /orders/view → 200` |
| 3 | The phone alone shows the order but no name, email, phone or street | ✅ | 20 ms | `POST /orders/view → 200`<br/>`GET /orders/by-reference/{reference} → 200` |
| 4 | A wrong token, a wrong phone or nothing at all finds no order | ✅ | 88 ms | `POST /orders/view → 404`<br/>`POST /orders/track → 404`<br/>`POST /orders/track → 400`<br/>`POST /auth/sign-up → 201` |
| 5 | Tracking opens with the token, and shows when it was paid and when to expect it | ✅ | 79 ms | `POST /webhooks/paystack → 200`<br/>`POST /orders/track → 200` |
| 6 | The confirmation email has the items, amounts, dates and a tracking link, in both versions | ✅ | 0 ms | — |
| 7 | A signed-in customer opens their own order with neither phone nor token | ✅ | 123 ms | `POST /auth/sign-up → 201`<br/>`POST /checkout → 201`<br/>`POST /orders/view → 200`<br/>`POST /orders/track → 200` |
| 8 | There is no estimate once the order has arrived | ✅ | 78 ms | `PUT /admin/orders/{id}/delivery → 200`<br/>`POST /orders/track → 200` |
