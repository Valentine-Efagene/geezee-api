# Accounts and sessions — API e2e report

A shopper signs up, stays signed in, recovers and changes a password, and can never reach the admin API.

_Written by [`AccountsE2eTest.java`](./AccountsE2eTest.java) on every run. Do not edit by hand: change the test and re-run._

## Last run status

| Field | Value |
| ----- | ----- |
| **Result** | ✅ **PASS** (17 of 17 steps) |
| **Date** | 2026-12-30 |
| **Duration** | 4.8 s |
| **Command** | `npm run test:e2e -- AccountsE2eTest` |
| **Stack** | Spring Boot over HTTP, throwaway Postgres 16, fake Paystack and fake SES |

**Legend:** ✅ passed · ❌ failed · ⏳ not run

## Journey flow

```mermaid
flowchart TD
    classDef pass fill:#d1fae5,stroke:#059669,color:#064e3b
    classDef fail fill:#fee2e2,stroke:#dc2626,color:#7f1d1d
    classDef pending fill:#fef3c7,stroke:#d97706,color:#78350f

    S1["✅ 1 Sign-up creates a session and a customer role"]:::pass
    S2["✅ 2 Same email again is refused, whatever its case"]:::pass
    S3["✅ 3 Short password and malformed email are refused"]:::pass
    S4["✅ 4 Wrong password and unknown email give the same 401"]:::pass
    S5["✅ 5 Refresh rotates the token; reusing the old one ends the session"]:::pass
    S6["✅ 6 Forgot password emails a code that works once"]:::pass
    S7["✅ 7 Forgot password does not reveal unknown emails"]:::pass
    S8["✅ 8 Changing the password needs the old one and ends other sessions"]:::pass
    S9["✅ 9 Signing out revokes the refresh token"]:::pass
    S10["✅ 10 Admin API refuses guests, forged tokens and customers"]:::pass
    S11["✅ 11 Knowing the owner's address is not enough to become admin"]:::pass
    S12["✅ 12 Repeated sign-in attempts on one account are throttled"]:::pass
    S13["✅ 13 Phone is stored in E.164 and can be changed later"]:::pass
    S14["✅ 14 An older account with no phone can still sign in"]:::pass
    S15["✅ 15 A password known from a leak is turned away at sign-up, reset and change, and nothing is saved"]:::pass
    S16["✅ 16 Signing in never checks the password, even one that has since leaked"]:::pass
    S17["✅ 17 When the leak check is down or slow, the password is accepted"]:::pass

    S1 --> S2 --> S3 --> S4 --> S5 --> S6 --> S7 --> S8 --> S9 --> S10 --> S11 --> S12 --> S13 --> S14 --> S15 --> S16 --> S17
```

## Per-step checklist

| # | Step | Result | Time | Requests |
| --- | ---- | ------ | ---- | -------- |
| 1 | Sign-up creates a session and a customer role | ✅ | 282 ms | `POST /auth/sign-up → 201`<br/>`GET /me → 200` |
| 2 | Same email again is refused, whatever its case | ✅ | 63 ms | `POST /auth/sign-up → 409` |
| 3 | Short password and malformed email are refused | ✅ | 21 ms | `POST /auth/sign-up → 400` |
| 4 | Wrong password and unknown email give the same 401 | ✅ | 85 ms | `POST /auth/token → 401` |
| 5 | Refresh rotates the token; reusing the old one ends the session | ✅ | 26 ms | `POST /auth/token/refresh → 200`<br/>`POST /auth/token/refresh → 401` |
| 6 | Forgot password emails a code that works once | ✅ | 557 ms | `POST /auth/forgot-password → 200`<br/>`POST /auth/reset-password → 401`<br/>`POST /auth/reset-password → 200`<br/>`POST /auth/token → 401`<br/>`POST /auth/token → 200` |
| 7 | Forgot password does not reveal unknown emails | ✅ | 17 ms | `POST /auth/forgot-password → 200` |
| 8 | Changing the password needs the old one and ends other sessions | ✅ | 199 ms | `POST /auth/change-password → 401`<br/>`POST /auth/change-password → 200`<br/>`POST /auth/token/refresh → 401`<br/>`POST /auth/token → 200` |
| 9 | Signing out revokes the refresh token | ✅ | 72 ms | `POST /auth/token → 200`<br/>`POST /auth/token/revoke → 204`<br/>`POST /auth/token/refresh → 401` |
| 10 | Admin API refuses guests, forged tokens and customers | ✅ | 31 ms | `GET /admin/products → 401`<br/>`GET /admin/products → 403`<br/>`GET /admin/dashboard → 401`<br/>`GET /admin/dashboard → 403`<br/>`GET /admin/finance/summary → 401`<br/>`GET /admin/finance/summary → 403`<br/>`GET /admin/settings → 401`<br/>`GET /admin/settings → 403` |
| 11 | Knowing the owner's address is not enough to become admin | ✅ | 240 ms | `POST /auth/sign-up → 201`<br/>`POST /auth/token → 401`<br/>`POST /auth/confirm-email → 401`<br/>`POST /auth/confirm-email → 200`<br/>`POST /me/second-factor/setup → 200`<br/>`POST /me/second-factor/enable → 200`<br/>`GET /admin/dashboard → 200` |
| 12 | Repeated sign-in attempts on one account are throttled | ✅ | 192 ms | `POST /auth/token → 401`<br/>`POST /auth/token → 429` |
| 13 | Phone is stored in E.164 and can be changed later | ✅ | 67 ms | `POST /auth/token → 200`<br/>`PATCH /me → 200`<br/>`PATCH /me → 400` |
| 14 | An older account with no phone can still sign in | ✅ | 50 ms | `POST /auth/token → 200`<br/>`GET /me → 200` |
| 15 | A password known from a leak is turned away at sign-up, reset and change, and nothing is saved | ✅ | 160 ms | `POST /auth/sign-up → 400`<br/>`POST /auth/sign-up → 201`<br/>`POST /auth/forgot-password → 200`<br/>`POST /auth/reset-password → 400`<br/>`POST /auth/reset-password → 200`<br/>`POST /auth/token → 200`<br/>`POST /auth/change-password → 400` |
| 16 | Signing in never checks the password, even one that has since leaked | ✅ | 46 ms | `POST /auth/token → 200` |
| 17 | When the leak check is down or slow, the password is accepted | ✅ | 2.1 s | `POST /auth/sign-up → 201` |
