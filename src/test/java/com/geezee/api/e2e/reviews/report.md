# Reviews — API e2e report

Only people whose order was delivered can review what they bought, and shoppers see a review once the owner publishes it.

_Written by [`ReviewsE2eTest.java`](./ReviewsE2eTest.java) on every run. Do not edit by hand: change the test and re-run._

## Last run status

| Field | Value |
| ----- | ----- |
| **Result** | ✅ **PASS** (8 of 8 steps) |
| **Date** | 2026-12-30 |
| **Duration** | 1.7 s |
| **Command** | `npm run test:e2e -- ReviewsE2eTest` |
| **Stack** | Spring Boot over HTTP, throwaway Postgres 16, fake Paystack and fake SES |

**Legend:** ✅ passed · ❌ failed · ⏳ not run

## Journey flow

```mermaid
flowchart TD
    classDef pass fill:#d1fae5,stroke:#059669,color:#064e3b
    classDef fail fill:#fee2e2,stroke:#dc2626,color:#7f1d1d
    classDef pending fill:#fef3c7,stroke:#d97706,color:#78350f

    S1["✅ 1 Nothing can be reviewed before the order is delivered"]:::pass
    S2["✅ 2 Strangers cannot review it, and the buyer cannot review what was not on the order"]:::pass
    S3["✅ 3 Photos are images of a sensible size, kept with the order"]:::pass
    S4["✅ 4 Odd ratings, empty words and photos from elsewhere are refused"]:::pass
    S5["✅ 5 A review waits for the owner before shoppers see it"]:::pass
    S6["✅ 6 Once published, shoppers see it with a short name and no contact details"]:::pass
    S7["✅ 7 Changing a review replaces it and has it checked again"]:::pass
    S8["✅ 8 Someone who collected their order can review it too"]:::pass

    S1 --> S2 --> S3 --> S4 --> S5 --> S6 --> S7 --> S8
```

## Per-step checklist

| # | Step | Result | Time | Requests |
| --- | ---- | ------ | ---- | -------- |
| 1 | Nothing can be reviewed before the order is delivered | ✅ | 101 ms | `POST /orders/{id}/reviews/mine → 200`<br/>`POST /orders/{id}/reviews → 409`<br/>`POST /orders/{id}/reviews/photo-url → 409`<br/>`PUT /admin/orders/{id}/delivery → 200` |
| 2 | Strangers cannot review it, and the buyer cannot review what was not on the order | ✅ | 64 ms | `POST /orders/{id}/reviews → 404`<br/>`POST /auth/sign-up → 201` |
| 3 | Photos are images of a sensible size, kept with the order | ✅ | 69 ms | `POST /orders/{id}/reviews/photo-url → 400`<br/>`POST /orders/{id}/reviews/photo-url → 201` |
| 4 | Odd ratings, empty words and photos from elsewhere are refused | ✅ | 33 ms | `POST /orders/{id}/reviews → 400` |
| 5 | A review waits for the owner before shoppers see it | ✅ | 57 ms | `POST /orders/{id}/reviews → 200`<br/>`GET /products/loved/reviews → 200`<br/>`GET /admin/reviews → 403`<br/>`GET /admin/reviews → 200`<br/>`PATCH /admin/reviews/{id} → 403`<br/>`PATCH /admin/reviews/{id} → 400`<br/>`PATCH /admin/reviews/none → 404` |
| 6 | Once published, shoppers see it with a short name and no contact details | ✅ | 15 ms | `GET /admin/reviews → 200`<br/>`PATCH /admin/reviews/{id} → 204`<br/>`GET /products/loved/reviews → 200` |
| 7 | Changing a review replaces it and has it checked again | ✅ | 34 ms | `POST /orders/{id}/reviews → 200`<br/>`GET /products/loved/reviews → 200`<br/>`GET /admin/reviews → 200`<br/>`PATCH /admin/reviews/{id} → 204`<br/>`POST /orders/{id}/reviews/mine → 200`<br/>`GET /admin/reviews → 400` |
| 8 | Someone who collected their order can review it too | ✅ | 105 ms | `PATCH /admin/settings → 200`<br/>`POST /checkout → 201`<br/>`POST /webhooks/paystack → 200`<br/>`PUT /admin/orders/{id}/delivery → 200`<br/>`POST /orders/{id}/reviews → 200` |
