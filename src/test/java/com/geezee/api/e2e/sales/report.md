# Sales — API e2e report

The shop takes a percentage or an amount off chosen pieces, for every way of paying or only one. The shop window, the quote and the order always agree on the price.

_Written by [`SalesE2eTest.java`](./SalesE2eTest.java) on every run. Do not edit by hand: change the test and re-run._

## Last run status

| Field | Value |
| ----- | ----- |
| **Result** | ✅ **PASS** (9 of 9 steps) |
| **Date** | 2027-01-02 |
| **Duration** | 392 ms |
| **Command** | `npm run test:e2e -- SalesE2eTest` |
| **Stack** | Spring Boot over HTTP, throwaway Postgres 16, fake Paystack and fake SES |

**Legend:** ✅ passed · ❌ failed · ⏳ not run

## Journey flow

```mermaid
flowchart TD
    classDef pass fill:#d1fae5,stroke:#059669,color:#064e3b
    classDef fail fill:#fee2e2,stroke:#dc2626,color:#7f1d1d
    classDef pending fill:#fef3c7,stroke:#d97706,color:#78350f

    S1["✅ 1 Discounts that make no sense are refused"]:::pass
    S2["✅ 2 A draft changes nothing. Once on, paying in full is cheaper and installments are not"]:::pass
    S3["✅ 3 The shop's price filter and order go by the sale price"]:::pass
    S4["✅ 4 An option beats its product, then a plan beats every plan"]:::pass
    S5["✅ 5 An order is placed at the sale price for its plan, and a total from before is refused"]:::pass
    S6["✅ 6 Two sales cannot run at once, and one planned for later waits for its day"]:::pass
    S7["✅ 7 Lowering a price below its discount never makes a piece free"]:::pass
    S8["✅ 8 When the sale ends the price goes back, and an order already placed keeps its own"]:::pass
    S9["✅ 9 A sold-out piece shows what it costs to pre-order, not the discount for paying in full"]:::pass

    S1 --> S2 --> S3 --> S4 --> S5 --> S6 --> S7 --> S8 --> S9
```

## Per-step checklist

| # | Step | Result | Time | Requests |
| --- | ---- | ------ | ---- | -------- |
| 1 | Discounts that make no sense are refused | ✅ | 173 ms | `POST /auth/sign-up → 201`<br/>`POST /auth/confirm-email → 200`<br/>`POST /me/second-factor/setup → 200`<br/>`POST /me/second-factor/enable → 200`<br/>`POST /admin/products → 201`<br/>`POST /admin/payment-plans → 201`<br/>`POST /admin/sales → 400`<br/>`POST /admin/sales → 401`<br/>`GET /admin/sales/products → 200` |
| 2 | A draft changes nothing. Once on, paying in full is cheaper and installments are not | ✅ | 29 ms | `POST /admin/sales → 201`<br/>`POST /checkout/quote → 200`<br/>`POST /admin/sales/{id}/activate → 200`<br/>`GET /products/amber → 200`<br/>`GET /products/blue → 200` |
| 3 | The shop's price filter and order go by the sale price | ✅ | 16 ms | `GET /products → 200`<br/>`GET /catalog/filters → 200` |
| 4 | An option beats its product, then a plan beats every plan | ✅ | 15 ms | `PUT /admin/sales/{id} → 200`<br/>`POST /checkout/quote → 200` |
| 5 | An order is placed at the sale price for its plan, and a total from before is refused | ✅ | 18 ms | `POST /checkout → 409`<br/>`POST /checkout → 201`<br/>`GET /admin/orders/{id} → 200` |
| 6 | Two sales cannot run at once, and one planned for later waits for its day | ✅ | 27 ms | `POST /admin/sales → 201`<br/>`POST /admin/sales/{id}/activate → 409`<br/>`PUT /admin/sales/{id} → 200`<br/>`POST /admin/sales/{id}/activate → 200`<br/>`POST /checkout/quote → 200`<br/>`PUT /admin/sales/{id} → 409`<br/>`DELETE /admin/sales/{id} → 400`<br/>`POST /admin/sales/{id}/activate → 400`<br/>`DELETE /admin/sales/{id} → 204` |
| 7 | Lowering a price below its discount never makes a piece free | ✅ | 6 ms | `PATCH /admin/products/{id}/variants/{id} → 200`<br/>`POST /checkout/quote → 200` |
| 8 | When the sale ends the price goes back, and an order already placed keeps its own | ✅ | 14 ms | `POST /admin/sales/{id}/end → 200`<br/>`POST /checkout/quote → 200`<br/>`GET /products/amber → 200`<br/>`POST /orders/{id}/payment → 201`<br/>`PUT /admin/sales/{id} → 400`<br/>`POST /admin/sales/{id}/activate → 400` |
| 9 | A sold-out piece shows what it costs to pre-order, not the discount for paying in full | ✅ | 17 ms | `POST /admin/payment-plans → 201`<br/>`PATCH /admin/products/{id}/variants/{id} → 200`<br/>`POST /admin/sales → 201`<br/>`POST /admin/sales/{id}/activate → 200`<br/>`GET /products/blue → 200`<br/>`PUT /admin/sales/{id} → 200` |
