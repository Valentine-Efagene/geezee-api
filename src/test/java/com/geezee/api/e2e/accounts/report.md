# Accounts and sessions — API e2e report

A shopper signs up, stays signed in, recovers and changes a password, and can never reach the admin API.

_Written by [`AccountsE2eTest.java`](./AccountsE2eTest.java) on every run. Do not edit by hand: change the test and re-run._

## Last run status

| Field | Value |
| ----- | ----- |
| **Result** | ✅ **PASS** (11 of 11 steps) |
| **Date** | 2026-12-16 |
| **Duration** | 1.2 s |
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
    S11["✅ 11 Repeated sign-in attempts on one account are throttled"]:::pass

    S1 --> S2 --> S3 --> S4 --> S5 --> S6 --> S7 --> S8 --> S9 --> S10 --> S11
```

## Per-step checklist

| # | Step | Result | Time | Requests |
| --- | ---- | ------ | ---- | -------- |
| 1 | Sign-up creates a session and a customer role | ✅ | 105 ms | `POST /auth/sign-up → 201`<br/>`GET /me → 200` |
| 2 | Same email again is refused, whatever its case | ✅ | 47 ms | `POST /auth/sign-up → 409` |
| 3 | Short password and malformed email are refused | ✅ | 14 ms | `POST /auth/sign-up → 400` |
| 4 | Wrong password and unknown email give the same 401 | ✅ | 97 ms | `POST /auth/token → 401` |
| 5 | Refresh rotates the token; reusing the old one ends the session | ✅ | 41 ms | `POST /auth/token/refresh → 200`<br/>`POST /auth/token/refresh → 401` |
| 6 | Forgot password emails a code that works once | ✅ | 181 ms | `POST /auth/forgot-password → 200`<br/>`POST /auth/reset-password → 401`<br/>`POST /auth/reset-password → 200`<br/>`POST /auth/token → 401`<br/>`POST /auth/token → 200` |
| 7 | Forgot password does not reveal unknown emails | ✅ | 6 ms | `POST /auth/forgot-password → 200` |
| 8 | Changing the password needs the old one and ends other sessions | ✅ | 209 ms | `POST /auth/change-password → 401`<br/>`POST /auth/change-password → 200`<br/>`POST /auth/token/refresh → 401`<br/>`POST /auth/token → 200` |
| 9 | Signing out revokes the refresh token | ✅ | 110 ms | `POST /auth/token → 200`<br/>`POST /auth/token/revoke → 204`<br/>`POST /auth/token/refresh → 401` |
| 10 | Admin API refuses guests, forged tokens and customers | ✅ | 45 ms | `GET /admin/products → 401`<br/>`GET /admin/products → 403`<br/>`GET /admin/dashboard → 401`<br/>`GET /admin/dashboard → 403`<br/>`GET /admin/finance/summary → 401`<br/>`GET /admin/finance/summary → 403`<br/>`GET /admin/settings → 401`<br/>`GET /admin/settings → 403` |
| 11 | Repeated sign-in attempts on one account are throttled | ✅ | 228 ms | `POST /auth/token → 401`<br/>`POST /auth/token → 429` |
