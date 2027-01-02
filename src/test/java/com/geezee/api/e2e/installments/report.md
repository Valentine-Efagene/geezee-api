# Paying in installments — API e2e report

The shop sets how a price is split. The wig is held from the first payment, delivered only after the last, and every naira is booked once.

_Written by [`InstallmentsE2eTest.java`](./InstallmentsE2eTest.java) on every run. Do not edit by hand: change the test and re-run._

## Last run status

| Field | Value |
| ----- | ----- |
| **Result** | ✅ **PASS** (14 of 14 steps) |
| **Date** | 2027-01-02 |
| **Duration** | 430 ms |
| **Command** | `npm run test:e2e -- InstallmentsE2eTest` |
| **Stack** | Spring Boot over HTTP, throwaway Postgres 16, fake Paystack and fake SES |

**Legend:** ✅ passed · ❌ failed · ⏳ not run

## Journey flow

```mermaid
flowchart TD
    classDef pass fill:#d1fae5,stroke:#059669,color:#064e3b
    classDef fail fill:#fee2e2,stroke:#dc2626,color:#7f1d1d
    classDef pending fill:#fef3c7,stroke:#d97706,color:#78350f

    S1["✅ 1 A plan is refused unless its payments add up to 100% and come one after another"]:::pass
    S2["✅ 2 The bag is quoted with every plan, its dates, and delivery on the last payment"]:::pass
    S3["✅ 3 Checkout refuses a total the shopper was not shown, and a plan that is not offered"]:::pass
    S4["✅ 4 Switching plan at checkout replaces the order instead of keeping the old amounts"]:::pass
    S5["✅ 5 The first payment holds the wig and starts the dates, and is not a sale yet"]:::pass
    S6["✅ 6 A part-paid order cannot be delivered, has no receipt, and is listed as still being paid"]:::pass
    S7["✅ 7 The same webhook twice books once"]:::pass
    S8["✅ 8 A declined second payment keeps the order and the wig"]:::pass
    S9["✅ 9 Changing the plan leaves orders already placed alone"]:::pass
    S10["✅ 10 Reminders go out once before, on and after the due date"]:::pass
    S11["✅ 11 The last payment makes it a sale that can be delivered"]:::pass
    S12["✅ 12 Everything left can be paid at once, even when Paystack only tells us as the shopper returns"]:::pass
    S13["✅ 13 A plan for chosen products is only offered for them, and a plan that is off is not offered"]:::pass
    S14["✅ 14 Every journal entry balances"]:::pass

    S1 --> S2 --> S3 --> S4 --> S5 --> S6 --> S7 --> S8 --> S9 --> S10 --> S11 --> S12 --> S13 --> S14
```

## Per-step checklist

| # | Step | Result | Time | Requests |
| --- | ---- | ------ | ---- | -------- |
| 1 | A plan is refused unless its payments add up to 100% and come one after another | ✅ | 100 ms | `POST /auth/sign-up → 201`<br/>`POST /auth/confirm-email → 200`<br/>`POST /me/second-factor/setup → 200`<br/>`POST /me/second-factor/enable → 200`<br/>`POST /admin/payment-plans → 400`<br/>`POST /admin/payment-plans → 401`<br/>`POST /admin/payment-plans → 201`<br/>`POST /admin/payment-plans → 409`<br/>`PUT /admin/payment-plans/full → 400`<br/>`DELETE /admin/payment-plans/full → 400` |
| 2 | The bag is quoted with every plan, its dates, and delivery on the last payment | ✅ | 16 ms | `POST /admin/products → 201`<br/>`POST /checkout/quote → 200` |
| 3 | Checkout refuses a total the shopper was not shown, and a plan that is not offered | ✅ | 6 ms | `POST /checkout → 409` |
| 4 | Switching plan at checkout replaces the order instead of keeping the old amounts | ✅ | 14 ms | `POST /checkout → 201` |
| 5 | The first payment holds the wig and starts the dates, and is not a sale yet | ✅ | 35 ms | `POST /orders/{id}/payment → 201`<br/>`POST /webhooks/paystack → 200`<br/>`POST /orders/view → 200`<br/>`GET /admin/finance/accounts → 200` |
| 6 | A part-paid order cannot be delivered, has no receipt, and is listed as still being paid | ✅ | 16 ms | `PUT /admin/orders/{id}/delivery → 409`<br/>`POST /orders/{id}/receipt → 409`<br/>`GET /admin/orders → 200`<br/>`GET /admin/orders/part-paid → 200`<br/>`GET /admin/dashboard → 200` |
| 7 | The same webhook twice books once | ✅ | 3 ms | `POST /webhooks/paystack → 200`<br/>`GET /admin/finance/accounts → 200` |
| 8 | A declined second payment keeps the order and the wig | ✅ | 10 ms | `POST /orders/{id}/payment → 201`<br/>`POST /webhooks/paystack → 200`<br/>`POST /checkout → 201` |
| 9 | Changing the plan leaves orders already placed alone | ✅ | 8 ms | `PUT /admin/payment-plans/{id} → 200`<br/>`POST /orders/view → 200` |
| 10 | Reminders go out once before, on and after the due date | ✅ | 21 ms | `GET /admin/orders/part-paid → 200`<br/>`GET /admin/dashboard → 200` |
| 11 | The last payment makes it a sale that can be delivered | ✅ | 48 ms | `POST /orders/{id}/payment → 201`<br/>`POST /webhooks/paystack → 200`<br/>`POST /orders/view → 200`<br/>`GET /admin/finance/accounts → 200`<br/>`POST /orders/{id}/payment → 409`<br/>`PUT /admin/orders/{id}/delivery → 200`<br/>`POST /orders/{id}/receipt → 200` |
| 12 | Everything left can be paid at once, even when Paystack only tells us as the shopper returns | ✅ | 39 ms | `POST /checkout → 201`<br/>`POST /orders/{id}/payment → 201`<br/>`POST /orders/view → 200`<br/>`POST /webhooks/paystack → 200` |
| 13 | A plan for chosen products is only offered for them, and a plan that is off is not offered | ✅ | 21 ms | `POST /admin/products → 201`<br/>`PUT /admin/payment-plans/{id} → 200`<br/>`POST /checkout/quote → 200`<br/>`DELETE /admin/payment-plans/{id} → 204`<br/>`POST /orders/view → 200` |
| 14 | Every journal entry balances | ✅ | 0 ms | — |
