# Store settings and delivery areas — API e2e report

The owner's contact details and delivery fee reach the storefront, and checkout offers only served areas.

_Written by [`StoreSettingsE2eTest.java`](./StoreSettingsE2eTest.java) on every run. Do not edit by hand: change the test and re-run._

## Last run status

| Field | Value |
| ----- | ----- |
| **Result** | ✅ **PASS** (18 of 18 steps) |
| **Date** | 2026-12-30 |
| **Duration** | 2.1 s |
| **Command** | `npm run test:e2e -- StoreSettingsE2eTest` |
| **Stack** | Spring Boot over HTTP, throwaway Postgres 16, fake Paystack and fake SES |

**Legend:** ✅ passed · ❌ failed · ⏳ not run

## Journey flow

```mermaid
flowchart TD
    classDef pass fill:#d1fae5,stroke:#059669,color:#064e3b
    classDef fail fill:#fee2e2,stroke:#dc2626,color:#7f1d1d
    classDef pending fill:#fef3c7,stroke:#d97706,color:#78350f

    S1["✅ 1 Service reports healthy with its database"]:::pass
    S2["✅ 2 Saved contact details appear on the storefront"]:::pass
    S3["✅ 3 Private settings stay out of the public response"]:::pass
    S4["✅ 4 Clearing a field removes it"]:::pass
    S5["✅ 5 Bad values are refused, including script links"]:::pass
    S6["✅ 6 A new delivery fee applies to the next checkout"]:::pass
    S7["✅ 7 States and their areas load for the checkout form"]:::pass
    S8["✅ 8 Each state can have its own delivery fee, and the rest use the default"]:::pass
    S9["✅ 9 Changing state before paying charges the new state's fee and holds one piece, not two"]:::pass
    S10["✅ 10 A state can deliver free or go back to the default, and a bad fee saves nothing"]:::pass
    S11["✅ 11 The number of wrong delivery codes allowed starts at 5 and stays from 3 to 20"]:::pass
    S12["✅ 12 The size guide is empty until the owner writes it, then shoppers see their words"]:::pass
    S13["✅ 13 Pages and texture tiles start with the words the shop already had"]:::pass
    S14["✅ 14 A changed policy is dated today, unless the owner gives a date. Saving the same words keeps the date"]:::pass
    S15["✅ 15 Scripts, event handlers and unsafe links are removed, even from text that got into the database another way"]:::pass
    S16["✅ 16 A texture tile takes an uploaded picture, a description and words, and nothing from another site"]:::pass
    S17["✅ 17 Only an admin can change shop content"]:::pass
    S18["✅ 18 Return rules start with the policy's own conditions and no restocking fee, and only an admin can change them"]:::pass

    S1 --> S2 --> S3 --> S4 --> S5 --> S6 --> S7 --> S8 --> S9 --> S10 --> S11 --> S12 --> S13 --> S14 --> S15 --> S16 --> S17 --> S18
```

## Per-step checklist

| # | Step | Result | Time | Requests |
| --- | ---- | ------ | ---- | -------- |
| 1 | Service reports healthy with its database | ✅ | 19 ms | `GET /health/live → 200`<br/>`GET /health/ready → 200` |
| 2 | Saved contact details appear on the storefront | ✅ | 298 ms | `POST /auth/sign-up → 201`<br/>`POST /auth/confirm-email → 200`<br/>`POST /me/second-factor/setup → 200`<br/>`POST /me/second-factor/enable → 200`<br/>`GET /settings/store → 200`<br/>`PATCH /admin/settings → 200` |
| 3 | Private settings stay out of the public response | ✅ | 34 ms | `PATCH /admin/settings → 200`<br/>`GET /settings/store → 200` |
| 4 | Clearing a field removes it | ✅ | 53 ms | `PATCH /admin/settings → 200`<br/>`GET /settings/store → 200` |
| 5 | Bad values are refused, including script links | ✅ | 45 ms | `PATCH /admin/settings → 400` |
| 6 | A new delivery fee applies to the next checkout | ✅ | 71 ms | `PATCH /admin/settings → 200`<br/>`GET /settings/checkout → 200`<br/>`POST /admin/products → 201`<br/>`POST /checkout → 201` |
| 7 | States and their areas load for the checkout form | ✅ | 19 ms | `GET /geo/NG/states → 200`<br/>`GET /geo/NG/LA/cities → 200`<br/>`GET /geo/NG/XX/cities → 400` |
| 8 | Each state can have its own delivery fee, and the rest use the default | ✅ | 107 ms | `PATCH /admin/settings → 200`<br/>`GET /geo/NG/states → 200`<br/>`POST /admin/products → 201`<br/>`POST /checkout → 201` |
| 9 | Changing state before paying charges the new state's fee and holds one piece, not two | ✅ | 130 ms | `POST /checkout → 201`<br/>`PATCH /admin/settings → 200` |
| 10 | A state can deliver free or go back to the default, and a bad fee saves nothing | ✅ | 168 ms | `PATCH /admin/settings → 200`<br/>`POST /checkout → 201`<br/>`PATCH /admin/settings → 400`<br/>`GET /settings/checkout → 200`<br/>`GET /geo/NG/states → 200` |
| 11 | The number of wrong delivery codes allowed starts at 5 and stays from 3 to 20 | ✅ | 111 ms | `GET /admin/settings → 200`<br/>`PATCH /admin/settings → 400`<br/>`PATCH /admin/settings → 200`<br/>`GET /settings/checkout → 200` |
| 12 | The size guide is empty until the owner writes it, then shoppers see their words | ✅ | 144 ms | `GET /settings/store → 200`<br/>`PATCH /admin/settings → 200`<br/>`GET /admin/settings → 200`<br/>`PATCH /admin/settings → 400` |
| 13 | Pages and texture tiles start with the words the shop already had | ✅ | 154 ms | `GET /settings/store → 200` |
| 14 | A changed policy is dated today, unless the owner gives a date. Saving the same words keeps the date | ✅ | 344 ms | `GET /settings/store → 200`<br/>`PATCH /admin/settings → 200`<br/>`PATCH /admin/settings → 400` |
| 15 | Scripts, event handlers and unsafe links are removed, even from text that got into the database another way | ✅ | 40 ms | `PATCH /admin/settings → 200`<br/>`GET /settings/store → 200` |
| 16 | A texture tile takes an uploaded picture, a description and words, and nothing from another site | ✅ | 61 ms | `PATCH /admin/settings → 200`<br/>`GET /settings/store → 200`<br/>`PATCH /admin/settings → 400` |
| 17 | Only an admin can change shop content | ✅ | 62 ms | `POST /auth/sign-up → 201`<br/>`PATCH /admin/settings → 403`<br/>`PATCH /admin/settings → 401`<br/>`GET /settings/store → 200` |
| 18 | Return rules start with the policy's own conditions and no restocking fee, and only an admin can change them | ✅ | 92 ms | `GET /settings/store → 200`<br/>`PATCH /admin/settings → 200`<br/>`GET /admin/settings → 200`<br/>`PATCH /admin/settings → 400`<br/>`PATCH /admin/settings → 401` |
