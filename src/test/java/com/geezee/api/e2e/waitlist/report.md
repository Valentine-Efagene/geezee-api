# People still on the old waitlist — API e2e report

Pre-orders replaced the free lists. Nobody new can join, but everyone already on one still gets the email they were promised, once.

_Written by [`WaitlistE2eTest.java`](./WaitlistE2eTest.java) on every run. Do not edit by hand: change the test and re-run._

## Last run status

| Field | Value |
| ----- | ----- |
| **Result** | ✅ **PASS** (7 of 7 steps) |
| **Date** | 2027-01-02 |
| **Duration** | 2.0 s |
| **Command** | `npm run test:e2e -- WaitlistE2eTest` |
| **Stack** | Spring Boot over HTTP, throwaway Postgres 16, fake Paystack and fake SES |

**Legend:** ✅ passed · ❌ failed · ⏳ not run

## Journey flow

```mermaid
flowchart TD
    classDef pass fill:#d1fae5,stroke:#059669,color:#064e3b
    classDef fail fill:#fee2e2,stroke:#dc2626,color:#7f1d1d
    classDef pending fill:#fef3c7,stroke:#d97706,color:#78350f

    S1["✅ 1 Nobody new can join, and the list from before is still there"]:::pass
    S2["✅ 2 CSV export cannot run formulas in a spreadsheet"]:::pass
    S3["✅ 3 Notify waits until the product is published with stock"]:::pass
    S4["✅ 4 If email is down nobody is marked as told"]:::pass
    S5["✅ 5 Everyone gets one email with the product link"]:::pass
    S6["✅ 6 If email is down when a sold-out option returns, the save still works and the next one tries again"]:::pass
    S7["✅ 7 Everyone is told once"]:::pass

    S1 --> S2 --> S3 --> S4 --> S5 --> S6 --> S7
```

## Per-step checklist

| # | Step | Result | Time | Requests |
| --- | ---- | ------ | ---- | -------- |
| 1 | Nobody new can join, and the list from before is still there | ✅ | 962 ms | `POST /auth/sign-up → 201`<br/>`POST /auth/confirm-email → 200`<br/>`POST /me/second-factor/setup → 200`<br/>`POST /me/second-factor/enable → 200`<br/>`POST /admin/products → 201`<br/>`POST /products/drop/waitlist → 401`<br/>`GET /admin/products/{id}/waitlist → 200` |
| 2 | CSV export cannot run formulas in a spreadsheet | ✅ | 17 ms | `GET /admin/products/{id}/waitlist/export.csv → 401`<br/>`GET /admin/products/{id}/waitlist/export.csv → 200` |
| 3 | Notify waits until the product is published with stock | ✅ | 54 ms | `POST /admin/products/{id}/waitlist/notify → 409`<br/>`PATCH /admin/products/{id} → 200` |
| 4 | If email is down nobody is marked as told | ✅ | 204 ms | `PATCH /admin/products/{id} → 200`<br/>`POST /admin/products/{id}/waitlist/notify → 201`<br/>`GET /admin/products/{id}/waitlist → 200` |
| 5 | Everyone gets one email with the product link | ✅ | 81 ms | `POST /admin/products/{id}/waitlist/notify → 201` |
| 6 | If email is down when a sold-out option returns, the save still works and the next one tries again | ✅ | 191 ms | `PATCH /admin/products/{id} → 200`<br/>`POST /admin/products/{id}/waitlist/notify → 201`<br/>`GET /admin/products/{id}/waitlist → 200` |
| 7 | Everyone is told once | ✅ | 35 ms | `PATCH /admin/products/{id}/variants/{id} → 200` |
