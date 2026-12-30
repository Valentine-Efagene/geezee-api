# Colour options — API e2e report

One product comes in several colours, each with its own price, stock and photos, and the colour follows it into the order.

_Written by [`ColourVariantsE2eTest.java`](./ColourVariantsE2eTest.java) on every run. Do not edit by hand: change the test and re-run._

## Last run status

| Field | Value |
| ----- | ----- |
| **Result** | ✅ **PASS** (6 of 6 steps) |
| **Date** | 2026-12-30 |
| **Duration** | 3.3 s |
| **Command** | `npm run test:e2e -- ColourVariantsE2eTest` |
| **Stack** | Spring Boot over HTTP, throwaway Postgres 16, fake Paystack and fake SES |

**Legend:** ✅ passed · ❌ failed · ⏳ not run

## Journey flow

```mermaid
flowchart TD
    classDef pass fill:#d1fae5,stroke:#059669,color:#064e3b
    classDef fail fill:#fee2e2,stroke:#dc2626,color:#7f1d1d
    classDef pending fill:#fef3c7,stroke:#d97706,color:#78350f

    S1["✅ 1 Options in different colours keep their own price and stock. One without a colour gets the main one"]:::pass
    S2["✅ 2 Photos belong to a colour or to all of them, and can be moved"]:::pass
    S3["✅ 3 The colour filter finds a piece by any colour it comes in, shows that colour's photo, and one option must match everything"]:::pass
    S4["✅ 4 The colour and its photo are kept on the order and in the emails, even after the product changes"]:::pass
    S5["✅ 5 Renaming the main colour takes its options and photos along. A colour no longer sold gives its photos to all"]:::pass
    S6["✅ 6 An editor that knows nothing of colours can still save a product"]:::pass

    S1 --> S2 --> S3 --> S4 --> S5 --> S6
```

## Per-step checklist

| # | Step | Result | Time | Requests |
| --- | ---- | ------ | ---- | -------- |
| 1 | Options in different colours keep their own price and stock. One without a colour gets the main one | ✅ | 1.3 s | `POST /auth/sign-up → 201`<br/>`POST /auth/confirm-email → 200`<br/>`POST /me/second-factor/setup → 200`<br/>`POST /me/second-factor/enable → 200`<br/>`POST /admin/products → 201`<br/>`GET /admin/products/{id} → 200`<br/>`GET /products/plain → 200`<br/>`GET /products/amber → 200`<br/>`PATCH /admin/products/{id}/variants/{id} → 400` |
| 2 | Photos belong to a colour or to all of them, and can be moved | ✅ | 137 ms | `POST /admin/products/{id}/media → 201`<br/>`GET /admin/products/{id} → 200`<br/>`PATCH /admin/products/{id}/media/{id} → 200`<br/>`GET /products/amber → 200`<br/>`PATCH /admin/products/{id}/media/{id} → 400` |
| 3 | The colour filter finds a piece by any colour it comes in, shows that colour's photo, and one option must match everything | ✅ | 108 ms | `GET /products → 200` |
| 4 | The colour and its photo are kept on the order and in the emails, even after the product changes | ✅ | 363 ms | `GET /admin/products/{id} → 200`<br/>`POST /checkout → 201`<br/>`POST /webhooks/paystack → 200`<br/>`DELETE /admin/products/{id}/media/{id} → 200`<br/>`GET /admin/orders/{id} → 200`<br/>`POST /orders/view → 200` |
| 5 | Renaming the main colour takes its options and photos along. A colour no longer sold gives its photos to all | ✅ | 535 ms | `POST /admin/products/{id}/media → 201`<br/>`PATCH /admin/products/{id} → 200`<br/>`GET /admin/products/{id} → 200`<br/>`GET /products/amber → 200`<br/>`DELETE /admin/products/{id}/variants/{id} → 200`<br/>`GET /products → 200` |
| 6 | An editor that knows nothing of colours can still save a product | ✅ | 149 ms | `GET /admin/products/{id} → 200`<br/>`PATCH /admin/products/{id} → 200`<br/>`GET /products/plain → 200`<br/>`GET /products → 200` |
