# Waitlist — API e2e report

Shoppers join the waitlist for a coming-soon piece; the owner exports it and emails everyone once when it drops.

_Written by [`WaitlistE2eTest.java`](./WaitlistE2eTest.java) on every run. Do not edit by hand: change the test and re-run._

## Last run status

| Field | Value |
| ----- | ----- |
| **Result** | ✅ **PASS** (10 of 10 steps) |
| **Date** | 2026-12-30 |
| **Duration** | 4.4 s |
| **Command** | `npm run test:e2e -- WaitlistE2eTest` |
| **Stack** | Spring Boot over HTTP, throwaway Postgres 16, fake Paystack and fake SES |

**Legend:** ✅ passed · ❌ failed · ⏳ not run

## Journey flow

```mermaid
flowchart TD
    classDef pass fill:#d1fae5,stroke:#059669,color:#064e3b
    classDef fail fill:#fee2e2,stroke:#dc2626,color:#7f1d1d
    classDef pending fill:#fef3c7,stroke:#d97706,color:#78350f

    S1["✅ 1 A guest joins the waitlist"]:::pass
    S2["✅ 2 Joining again is recognised, not duplicated"]:::pass
    S3["✅ 3 Bad details and products on sale are refused"]:::pass
    S4["✅ 4 CSV export cannot run formulas in a spreadsheet"]:::pass
    S5["✅ 5 Notify waits until the product is published with stock"]:::pass
    S6["✅ 6 If email is down nobody is marked as told"]:::pass
    S7["✅ 7 Everyone gets one email with the product link"]:::pass
    S8["✅ 8 Someone can ask to be told when a sold-out option is back, with only an email"]:::pass
    S9["✅ 9 If email is down when stock returns, the save still works and the next one tries again"]:::pass
    S10["✅ 10 Everyone is told once, and can ask again after it sells out again"]:::pass

    S1 --> S2 --> S3 --> S4 --> S5 --> S6 --> S7 --> S8 --> S9 --> S10
```

## Per-step checklist

| # | Step | Result | Time | Requests |
| --- | ---- | ------ | ---- | -------- |
| 1 | A guest joins the waitlist | ✅ | 1.7 s | `POST /auth/sign-up → 201`<br/>`POST /auth/confirm-email → 200`<br/>`POST /me/second-factor/setup → 200`<br/>`POST /me/second-factor/enable → 200`<br/>`POST /admin/products → 201`<br/>`POST /products/drop/waitlist → 201` |
| 2 | Joining again is recognised, not duplicated | ✅ | 40 ms | `POST /products/drop/waitlist → 200`<br/>`GET /admin/products/{id}/waitlist → 200` |
| 3 | Bad details and products on sale are refused | ✅ | 66 ms | `POST /products/drop/waitlist → 400`<br/>`POST /products/missing/waitlist → 404` |
| 4 | CSV export cannot run formulas in a spreadsheet | ✅ | 33 ms | `POST /products/drop/waitlist → 201`<br/>`GET /admin/products/{id}/waitlist/export.csv → 401`<br/>`GET /admin/products/{id}/waitlist/export.csv → 200` |
| 5 | Notify waits until the product is published with stock | ✅ | 60 ms | `POST /admin/products/{id}/waitlist/notify → 409`<br/>`PATCH /admin/products/{id} → 200` |
| 6 | If email is down nobody is marked as told | ✅ | 188 ms | `PATCH /admin/products/{id} → 200`<br/>`POST /admin/products/{id}/waitlist/notify → 201`<br/>`GET /admin/products/{id}/waitlist → 200` |
| 7 | Everyone gets one email with the product link | ✅ | 131 ms | `POST /admin/products/{id}/waitlist/notify → 201` |
| 8 | Someone can ask to be told when a sold-out option is back, with only an email | ✅ | 205 ms | `PATCH /admin/products/{id} → 200`<br/>`POST /products/drop/waitlist → 201`<br/>`POST /products/drop/waitlist → 200`<br/>`POST /products/drop/waitlist → 409`<br/>`POST /products/drop/waitlist → 404`<br/>`POST /products/drop/waitlist → 400`<br/>`POST /admin/products/{id}/waitlist/notify → 201` |
| 9 | If email is down when stock returns, the save still works and the next one tries again | ✅ | 193 ms | `PATCH /admin/products/{id} → 200`<br/>`POST /admin/products/{id}/waitlist/notify → 201`<br/>`GET /admin/products/{id}/waitlist → 200` |
| 10 | Everyone is told once, and can ask again after it sells out again | ✅ | 198 ms | `PATCH /admin/products/{id}/variants/{id} → 200`<br/>`POST /products/drop/waitlist → 201` |
