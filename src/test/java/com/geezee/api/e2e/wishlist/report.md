# Wishlist — API e2e report

Shoppers keep pieces for later. Guests' lists join the account when they sign in, and nobody sees anyone else's.

_Written by [`WishlistE2eTest.java`](./WishlistE2eTest.java) on every run. Do not edit by hand: change the test and re-run._

## Last run status

| Field | Value |
| ----- | ----- |
| **Result** | ✅ **PASS** (6 of 6 steps) |
| **Date** | 2026-12-30 |
| **Duration** | 340 ms |
| **Command** | `npm run test:e2e -- WishlistE2eTest` |
| **Stack** | Spring Boot over HTTP, throwaway Postgres 16, fake Paystack and fake SES |

**Legend:** ✅ passed · ❌ failed · ⏳ not run

## Journey flow

```mermaid
flowchart TD
    classDef pass fill:#d1fae5,stroke:#059669,color:#064e3b
    classDef fail fill:#fee2e2,stroke:#dc2626,color:#7f1d1d
    classDef pending fill:#fef3c7,stroke:#d97706,color:#78350f

    S1["✅ 1 Needs an account"]:::pass
    S2["✅ 2 Adding a guest's list keeps what was there, ignoring repeats and pieces that no longer exist"]:::pass
    S3["✅ 3 Another shopper's list is separate"]:::pass
    S4["✅ 4 A piece taken off sale is hidden, and comes back when it returns"]:::pass
    S5["✅ 5 Removing takes off one piece"]:::pass
    S6["✅ 6 Guests can load the cards for the pieces in their browser, never drafts"]:::pass

    S1 --> S2 --> S3 --> S4 --> S5 --> S6
```

## Per-step checklist

| # | Step | Result | Time | Requests |
| --- | ---- | ------ | ---- | -------- |
| 1 | Needs an account | ✅ | 12 ms | `GET /wishlist → 401`<br/>`POST /wishlist → 401`<br/>`DELETE /wishlist/{id} → 401` |
| 2 | Adding a guest's list keeps what was there, ignoring repeats and pieces that no longer exist | ✅ | 45 ms | `POST /wishlist → 200`<br/>`GET /wishlist → 200` |
| 3 | Another shopper's list is separate | ✅ | 47 ms | `POST /auth/sign-up → 201`<br/>`GET /wishlist → 200` |
| 4 | A piece taken off sale is hidden, and comes back when it returns | ✅ | 35 ms | `PATCH /admin/products/{id} → 200`<br/>`GET /wishlist → 200` |
| 5 | Removing takes off one piece | ✅ | 6 ms | `DELETE /wishlist/{id} → 200` |
| 6 | Guests can load the cards for the pieces in their browser, never drafts | ✅ | 17 ms | `PATCH /admin/products/{id} → 200`<br/>`GET /products → 200` |
