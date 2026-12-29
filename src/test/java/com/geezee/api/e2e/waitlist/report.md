# Waitlist — API e2e report

Shoppers join the waitlist for a coming-soon piece; the owner exports it and emails everyone once when it drops.

_Written by [`WaitlistE2eTest.java`](./WaitlistE2eTest.java) on every run. Do not edit by hand: change the test and re-run._

## Last run status

| Field | Value |
| ----- | ----- |
| **Result** | ✅ **PASS** (7 of 7 steps) |
| **Date** | 2026-12-25 |
| **Duration** | 2.9 s |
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

    S1 --> S2 --> S3 --> S4 --> S5 --> S6 --> S7
```

## Per-step checklist

| # | Step | Result | Time | Requests |
| --- | ---- | ------ | ---- | -------- |
| 1 | A guest joins the waitlist | ✅ | 1.2 s | `POST /auth/sign-up → 201`<br/>`POST /auth/confirm-email → 200`<br/>`POST /admin/products → 201`<br/>`POST /products/drop/waitlist → 201` |
| 2 | Joining again is recognised, not duplicated | ✅ | 50 ms | `POST /products/drop/waitlist → 200`<br/>`GET /admin/products/{id}/waitlist → 200` |
| 3 | Bad details and products on sale are refused | ✅ | 38 ms | `POST /products/drop/waitlist → 400`<br/>`POST /products/missing/waitlist → 404` |
| 4 | CSV export cannot run formulas in a spreadsheet | ✅ | 49 ms | `POST /products/drop/waitlist → 201`<br/>`GET /admin/products/{id}/waitlist/export.csv → 401`<br/>`GET /admin/products/{id}/waitlist/export.csv → 200` |
| 5 | Notify waits until the product is published with stock | ✅ | 166 ms | `POST /admin/products/{id}/waitlist/notify → 409`<br/>`PATCH /admin/products/{id} → 200` |
| 6 | If email is down nobody is marked as told | ✅ | 138 ms | `PATCH /admin/products/{id} → 200`<br/>`POST /admin/products/{id}/waitlist/notify → 201`<br/>`GET /admin/products/{id}/waitlist → 200` |
| 7 | Everyone gets one email with the product link | ✅ | 64 ms | `POST /admin/products/{id}/waitlist/notify → 201` |
