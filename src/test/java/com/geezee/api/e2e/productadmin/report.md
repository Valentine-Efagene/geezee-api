# Managing products — API e2e report

The owner creates, edits, publishes and unpublishes products, including ones that customers have already bought.

_Written by [`ProductAdminE2eTest.java`](./ProductAdminE2eTest.java) on every run. Do not edit by hand: change the test and re-run._

## Last run status

| Field | Value |
| ----- | ----- |
| **Result** | ✅ **PASS** (15 of 15 steps) |
| **Date** | 2027-01-02 |
| **Duration** | 628 ms |
| **Command** | `npm run test:e2e -- ProductAdminE2eTest` |
| **Stack** | Spring Boot over HTTP, throwaway Postgres 16, fake Paystack and fake SES |

**Legend:** ✅ passed · ❌ failed · ⏳ not run

## Journey flow

```mermaid
flowchart TD
    classDef pass fill:#d1fae5,stroke:#059669,color:#064e3b
    classDef fail fill:#fee2e2,stroke:#dc2626,color:#7f1d1d
    classDef pending fill:#fef3c7,stroke:#d97706,color:#78350f

    S1["✅ 1 Draft is saved and stays off the shop"]:::pass
    S2["✅ 2 Publishing needs a priced variant"]:::pass
    S3["✅ 3 Publishing with variants puts it on the shop"]:::pass
    S4["✅ 4 Saving again keeps variant ids, so shoppers' bags still work"]:::pass
    S5["✅ 5 A product with an order can still be edited"]:::pass
    S6["✅ 6 A variant can be renamed and cleared by id"]:::pass
    S7["✅ 7 A variant that was ordered cannot be removed"]:::pass
    S8["✅ 8 Single-variant edits keep published products sellable"]:::pass
    S9["✅ 9 Only one variant is the default"]:::pass
    S10["✅ 10 Duplicate slug and duplicate SKU are refused"]:::pass
    S11["✅ 11 Photos can be added, reordered, captioned and removed"]:::pass
    S12["✅ 12 Unpublishing keeps prices and hides it from the shop"]:::pass
    S13["✅ 13 Coming soon needs a description and a collection, and shoppers do not see its price"]:::pass
    S14["✅ 14 Saving a product does not put pieces sold in the meantime back on sale"]:::pass
    S15["✅ 15 An unsold product can be deleted"]:::pass

    S1 --> S2 --> S3 --> S4 --> S5 --> S6 --> S7 --> S8 --> S9 --> S10 --> S11 --> S12 --> S13 --> S14 --> S15
```

## Per-step checklist

| # | Step | Result | Time | Requests |
| --- | ---- | ------ | ---- | -------- |
| 1 | Draft is saved and stays off the shop | ✅ | 123 ms | `POST /auth/sign-up → 201`<br/>`POST /auth/confirm-email → 200`<br/>`POST /me/second-factor/setup → 200`<br/>`POST /me/second-factor/enable → 200`<br/>`POST /admin/products → 201`<br/>`GET /products/amber → 404` |
| 2 | Publishing needs a priced variant | ✅ | 13 ms | `PATCH /admin/products/{id} → 400` |
| 3 | Publishing with variants puts it on the shop | ✅ | 31 ms | `PATCH /admin/products/{id} → 200`<br/>`GET /admin/products/{id} → 200`<br/>`GET /products/amber → 200` |
| 4 | Saving again keeps variant ids, so shoppers' bags still work | ✅ | 17 ms | `PATCH /admin/products/{id} → 200`<br/>`GET /admin/products/{id} → 200` |
| 5 | A product with an order can still be edited | ✅ | 53 ms | `POST /checkout → 201`<br/>`PATCH /admin/products/{id} → 200` |
| 6 | A variant can be renamed and cleared by id | ✅ | 25 ms | `PATCH /admin/products/{id} → 200`<br/>`GET /admin/products/{id} → 200` |
| 7 | A variant that was ordered cannot be removed | ✅ | 32 ms | `PATCH /admin/products/{id} → 409`<br/>`DELETE /admin/products/{id} → 409`<br/>`GET /admin/products/{id} → 200` |
| 8 | Single-variant edits keep published products sellable | ✅ | 29 ms | `PATCH /admin/products/{id}/variants/{id} → 400`<br/>`POST /admin/products/{id}/variants → 400`<br/>`POST /admin/products → 201`<br/>`DELETE /admin/products/{id}/variants/{id} → 400` |
| 9 | Only one variant is the default | ✅ | 8 ms | `PATCH /admin/products/{id}/variants/{id} → 200` |
| 10 | Duplicate slug and duplicate SKU are refused | ✅ | 11 ms | `POST /admin/products → 409` |
| 11 | Photos can be added, reordered, captioned and removed | ✅ | 96 ms | `POST /admin/media/upload-url → 201`<br/>`POST /admin/media/upload-url → 400`<br/>`POST /admin/products/{id}/media → 201`<br/>`PUT /admin/products/{id}/media/order → 200`<br/>`PATCH /admin/products/{id}/media/{id} → 200`<br/>`DELETE /admin/products/{id}/media/{id} → 200`<br/>`POST /admin/products/{id}/media → 400` |
| 12 | Unpublishing keeps prices and hides it from the shop | ✅ | 22 ms | `PATCH /admin/products/{id} → 200`<br/>`GET /products/amber → 404`<br/>`GET /admin/products/{id} → 200` |
| 13 | Coming soon needs a description and a collection, and shoppers do not see its price | ✅ | 21 ms | `POST /admin/products → 400`<br/>`POST /admin/products → 201`<br/>`GET /products/soon-c → 200`<br/>`GET /products → 200` |
| 14 | Saving a product does not put pieces sold in the meantime back on sale | ✅ | 20 ms | `POST /admin/products → 201`<br/>`POST /checkout → 201`<br/>`PATCH /admin/products/{id} → 200`<br/>`PATCH /admin/products/{id} → 409` |
| 15 | An unsold product can be deleted | ✅ | 8 ms | `POST /admin/products → 201`<br/>`DELETE /admin/products/{id} → 200`<br/>`GET /admin/products/{id} → 404` |
