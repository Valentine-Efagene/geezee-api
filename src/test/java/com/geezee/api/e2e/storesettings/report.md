# Store settings and delivery areas — API e2e report

The owner's contact details and delivery fee reach the storefront, and checkout offers only served areas.

_Written by [`StoreSettingsE2eTest.java`](./StoreSettingsE2eTest.java) on every run. Do not edit by hand: change the test and re-run._

## Last run status

| Field | Value |
| ----- | ----- |
| **Result** | ✅ **PASS** (7 of 7 steps) |
| **Date** | 2026-12-23 |
| **Duration** | 296 ms |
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

    S1 --> S2 --> S3 --> S4 --> S5 --> S6 --> S7
```

## Per-step checklist

| # | Step | Result | Time | Requests |
| --- | ---- | ------ | ---- | -------- |
| 1 | Service reports healthy with its database | ✅ | 9 ms | `GET /health/live → 200`<br/>`GET /health/ready → 200` |
| 2 | Saved contact details appear on the storefront | ✅ | 169 ms | `POST /auth/sign-up → 201`<br/>`PATCH /admin/settings → 200`<br/>`GET /settings/store → 200` |
| 3 | Private settings stay out of the public response | ✅ | 5 ms | `PATCH /admin/settings → 200`<br/>`GET /settings/store → 200` |
| 4 | Clearing a field removes it | ✅ | 4 ms | `PATCH /admin/settings → 200`<br/>`GET /settings/store → 200` |
| 5 | Bad values are refused, including script links | ✅ | 10 ms | `PATCH /admin/settings → 400` |
| 6 | A new delivery fee applies to the next checkout | ✅ | 32 ms | `PATCH /admin/settings → 200`<br/>`GET /settings/checkout → 200`<br/>`POST /admin/products → 201`<br/>`POST /checkout → 201` |
| 7 | States and their areas load for the checkout form | ✅ | 22 ms | `GET /geo/NG/states → 200`<br/>`GET /geo/NG/LA/cities → 200`<br/>`GET /geo/NG/XX/cities → 400` |
