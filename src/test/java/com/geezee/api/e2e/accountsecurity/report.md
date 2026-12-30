# Account security — API e2e report

A second step guards sign-in, new browsers are reported, and people can move, copy or erase their own account.

_Written by [`AccountSecurityE2eTest.java`](./AccountSecurityE2eTest.java) on every run. Do not edit by hand: change the test and re-run._

## Last run status

| Field | Value |
| ----- | ----- |
| **Result** | ✅ **PASS** (17 of 17 steps) |
| **Date** | 2026-12-30 |
| **Duration** | 4.3 s |
| **Command** | `npm run test:e2e -- AccountSecurityE2eTest` |
| **Stack** | Spring Boot over HTTP, throwaway Postgres 16, fake Paystack and fake SES |

**Legend:** ✅ passed · ❌ failed · ⏳ not run

## Journey flow

```mermaid
flowchart TD
    classDef pass fill:#d1fae5,stroke:#059669,color:#064e3b
    classDef fail fill:#fee2e2,stroke:#dc2626,color:#7f1d1d
    classDef pending fill:#fef3c7,stroke:#d97706,color:#78350f

    S1["✅ 1 The browser used to sign up is known; a new one is reported by email, once"]:::pass
    S2["✅ 2 Signing out everywhere ends every session at once"]:::pass
    S3["✅ 3 Turning on the second step needs the password and a working code, and ends other sessions"]:::pass
    S4["✅ 4 The password alone no longer opens the account, and a code works once"]:::pass
    S5["✅ 5 Five wrong codes end the sign-in, and twenty in an hour pause it"]:::pass
    S6["✅ 6 A recovery code signs in once, however it is typed"]:::pass
    S7["✅ 7 Changing the password keeps the second step and gives this browser a new session"]:::pass
    S8["✅ 8 A new email needs the code sent to it, and the old address is told"]:::pass
    S9["✅ 9 Five wrong codes stop an email change, even with the right one after"]:::pass
    S10["✅ 10 The second step can be turned off again with the password and a code"]:::pass
    S11["✅ 11 The owner cannot open the dashboard without the second step, nor turn it off, move or delete the account"]:::pass
    S12["✅ 12 The export holds everything about them and nothing about anyone else"]:::pass
    S13["✅ 13 Deleting the account erases it but keeps the order, without the link"]:::pass
    S14["✅ 14 Google opens a new account without a phone or password, and the same one next time"]:::pass
    S15["✅ 15 Forged, expired, foreign and unconfirmed Google tokens are refused"]:::pass
    S16["✅ 16 Google joins an existing account only when it is safe"]:::pass
    S17["✅ 17 Looking up orders by payment reference and guessing the docs password are both limited"]:::pass

    S1 --> S2 --> S3 --> S4 --> S5 --> S6 --> S7 --> S8 --> S9 --> S10 --> S11 --> S12 --> S13 --> S14 --> S15 --> S16 --> S17
```

## Per-step checklist

| # | Step | Result | Time | Requests |
| --- | ---- | ------ | ---- | -------- |
| 1 | The browser used to sign up is known; a new one is reported by email, once | ✅ | 210 ms | `POST /auth/sign-up → 201`<br/>`POST /auth/token → 200` |
| 2 | Signing out everywhere ends every session at once | ✅ | 181 ms | `POST /auth/token → 200`<br/>`POST /me/sign-out-everywhere → 204`<br/>`GET /me → 401`<br/>`POST /auth/token/refresh → 401` |
| 3 | Turning on the second step needs the password and a working code, and ends other sessions | ✅ | 202 ms | `POST /me/second-factor/setup → 401`<br/>`POST /me/second-factor/setup → 200`<br/>`POST /me/second-factor/enable → 401`<br/>`POST /auth/token → 200`<br/>`POST /me/second-factor/enable → 200`<br/>`GET /me → 401`<br/>`GET /me/security → 200` |
| 4 | The password alone no longer opens the account, and a code works once | ✅ | 167 ms | `POST /auth/token → 200`<br/>`POST /auth/token/second-factor → 401`<br/>`POST /auth/token/second-factor → 200` |
| 5 | Five wrong codes end the sign-in, and twenty in an hour pause it | ✅ | 198 ms | `POST /auth/token → 200`<br/>`POST /auth/token/second-factor → 401`<br/>`POST /auth/token/second-factor → 429` |
| 6 | A recovery code signs in once, however it is typed | ✅ | 306 ms | `POST /auth/token → 200`<br/>`POST /auth/token/second-factor → 200`<br/>`POST /auth/token/second-factor → 401`<br/>`GET /me/security → 200`<br/>`POST /me/second-factor/recovery-codes → 200` |
| 7 | Changing the password keeps the second step and gives this browser a new session | ✅ | 155 ms | `POST /auth/change-password → 200`<br/>`GET /me → 401`<br/>`GET /me → 200`<br/>`POST /auth/token → 200` |
| 8 | A new email needs the code sent to it, and the old address is told | ✅ | 322 ms | `POST /auth/sign-up → 201`<br/>`POST /me/email → 401`<br/>`POST /me/email → 409`<br/>`POST /me/email → 200`<br/>`GET /me → 200`<br/>`POST /me/email/confirm → 401`<br/>`POST /me/email/confirm → 200`<br/>`POST /auth/token → 401`<br/>`POST /auth/token → 200` |
| 9 | Five wrong codes stop an email change, even with the right one after | ✅ | 91 ms | `POST /me/email → 200`<br/>`POST /me/email/confirm → 401` |
| 10 | The second step can be turned off again with the password and a code | ✅ | 187 ms | `POST /me/second-factor/disable → 401`<br/>`POST /me/second-factor/disable → 204`<br/>`POST /auth/token → 200` |
| 11 | The owner cannot open the dashboard without the second step, nor turn it off, move or delete the account | ✅ | 348 ms | `POST /auth/sign-up → 201`<br/>`POST /auth/confirm-email → 200`<br/>`GET /admin/dashboard → 403`<br/>`POST /me/second-factor/setup → 200`<br/>`POST /me/second-factor/enable → 200`<br/>`GET /admin/dashboard → 200`<br/>`GET /admin/dashboard → 401`<br/>`POST /me/second-factor/disable → 403`<br/>`POST /me/delete → 403`<br/>`POST /me/email → 403`<br/>`POST /auth/token → 200` |
| 12 | The export holds everything about them and nothing about anyone else | ✅ | 73 ms | `POST /auth/sign-up → 201`<br/>`POST /addresses → 201`<br/>`GET /me/export → 200`<br/>`GET /me/export → 401` |
| 13 | Deleting the account erases it but keeps the order, without the link | ✅ | 142 ms | `POST /me/delete → 401`<br/>`POST /me/delete → 204`<br/>`GET /me → 401`<br/>`POST /auth/token → 401` |
| 14 | Google opens a new account without a phone or password, and the same one next time | ✅ | 103 ms | `POST /auth/google → 200`<br/>`GET /me/security → 200`<br/>`POST /me/delete → 400`<br/>`POST /auth/token → 401` |
| 15 | Forged, expired, foreign and unconfirmed Google tokens are refused | ✅ | 32 ms | `POST /auth/google → 401` |
| 16 | Google joins an existing account only when it is safe | ✅ | 219 ms | `POST /auth/sign-up → 201`<br/>`POST /auth/google → 200`<br/>`GET /me → 401`<br/>`POST /auth/token → 401`<br/>`GET /me/security → 200`<br/>`POST /auth/token → 200`<br/>`POST /auth/google → 409` |
| 17 | Looking up orders by payment reference and guessing the docs password are both limited | ✅ | 1.2 s | `GET /orders/by-reference/GZ-NONE0 → 404`<br/>`GET /orders/by-reference/GZ-NONE1 → 404`<br/>`GET /orders/by-reference/GZ-NONE2 → 404`<br/>`GET /orders/by-reference/GZ-NONE3 → 404`<br/>`GET /orders/by-reference/GZ-NONE4 → 404`<br/>`GET /orders/by-reference/GZ-NONE5 → 404`<br/>`GET /orders/by-reference/GZ-NONE6 → 404`<br/>`GET /orders/by-reference/GZ-NONE7 → 404`<br/>`GET /orders/by-reference/GZ-NONE8 → 404`<br/>`GET /orders/by-reference/GZ-NONE9 → 404`<br/>`GET /orders/by-reference/GZ-NONE10 → 404`<br/>`GET /orders/by-reference/GZ-NONE11 → 404`<br/>`GET /orders/by-reference/GZ-NONE12 → 404`<br/>`GET /orders/by-reference/GZ-NONE13 → 404`<br/>`GET /orders/by-reference/GZ-NONE14 → 404`<br/>`GET /orders/by-reference/GZ-NONE15 → 404`<br/>`GET /orders/by-reference/GZ-NONE16 → 404`<br/>`GET /orders/by-reference/GZ-NONE17 → 404`<br/>`GET /orders/by-reference/GZ-NONE18 → 404`<br/>`GET /orders/by-reference/GZ-NONE19 → 404`<br/>`GET /orders/by-reference/GZ-NONE20 → 404`<br/>`GET /orders/by-reference/GZ-NONE21 → 404`<br/>`GET /orders/by-reference/GZ-NONE22 → 404`<br/>`GET /orders/by-reference/GZ-NONE23 → 404`<br/>`GET /orders/by-reference/GZ-NONE24 → 404`<br/>`GET /orders/by-reference/GZ-NONE25 → 404`<br/>`GET /orders/by-reference/GZ-NONE26 → 404`<br/>`GET /orders/by-reference/GZ-NONE27 → 404`<br/>`GET /orders/by-reference/GZ-NONE28 → 404`<br/>`GET /orders/by-reference/GZ-NONE29 → 404`<br/>`GET /orders/by-reference/GZ-NONE → 429`<br/>`GET /docs/openapi.json → 401`<br/>`GET /docs/openapi.json → 429` |
