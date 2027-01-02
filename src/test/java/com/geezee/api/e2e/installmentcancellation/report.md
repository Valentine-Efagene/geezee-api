# Cancelling an installment order — API e2e report

Each payment goes back to the card it came from, less the plan's fee when the customer is the one who stopped. A late payment never brings the order back.

_Written by [`InstallmentCancellationE2eTest.java`](./InstallmentCancellationE2eTest.java) on every run. Do not edit by hand: change the test and re-run._

## Last run status

| Field | Value |
| ----- | ----- |
| **Result** | ✅ **PASS** (8 of 8 steps) |
| **Date** | 2027-01-02 |
| **Duration** | 506 ms |
| **Command** | `npm run test:e2e -- InstallmentCancellationE2eTest` |
| **Stack** | Spring Boot over HTTP, throwaway Postgres 16, fake Paystack and fake SES |

**Legend:** ✅ passed · ❌ failed · ⏳ not run

## Journey flow

```mermaid
flowchart TD
    classDef pass fill:#d1fae5,stroke:#059669,color:#064e3b
    classDef fail fill:#fee2e2,stroke:#dc2626,color:#7f1d1d
    classDef pending fill:#fef3c7,stroke:#d97706,color:#78350f

    S1["✅ 1 Before deciding, the shop sees what it keeps and what goes back"]:::pass
    S2["✅ 2 When the shop cancels, everything goes back"]:::pass
    S3["✅ 3 Someone too late to pay is charged the fee when the shop cancels"]:::pass
    S4["✅ 4 If Paystack refuses, nothing changes and the customer can go on paying"]:::pass
    S5["✅ 5 If only one of two refunds goes through, the shop sends just the other one"]:::pass
    S6["✅ 6 A payment that arrives after cancelling is sent back, and does not bring the order back"]:::pass
    S7["✅ 7 A refund started on Paystack's site is booked against the payment it was for"]:::pass
    S8["✅ 8 Every journal entry balances"]:::pass

    S1 --> S2 --> S3 --> S4 --> S5 --> S6 --> S7 --> S8
```

## Per-step checklist

| # | Step | Result | Time | Requests |
| --- | ---- | ------ | ---- | -------- |
| 1 | Before deciding, the shop sees what it keeps and what goes back | ✅ | 173 ms | `POST /auth/sign-up → 201`<br/>`POST /auth/confirm-email → 200`<br/>`POST /me/second-factor/setup → 200`<br/>`POST /me/second-factor/enable → 200`<br/>`PUT /admin/settings/checkout → 404`<br/>`POST /admin/payment-plans → 201`<br/>`POST /admin/products → 201`<br/>`POST /checkout → 201`<br/>`POST /orders/{id}/payment → 201`<br/>`POST /webhooks/paystack → 200`<br/>`GET /admin/orders/{id} → 200`<br/>`POST /orders/{id}/cancel → 200`<br/>`POST /orders/{id}/payment → 409`<br/>`POST /admin/orders/{id}/cancellation → 200`<br/>`GET /admin/finance/summary → 200`<br/>`POST /orders/view → 200` |
| 2 | When the shop cancels, everything goes back | ✅ | 24 ms | `POST /checkout → 201`<br/>`POST /orders/{id}/payment → 201`<br/>`POST /webhooks/paystack → 200`<br/>`POST /admin/orders/{id}/cancel → 200` |
| 3 | Someone too late to pay is charged the fee when the shop cancels | ✅ | 28 ms | `POST /checkout → 201`<br/>`POST /orders/{id}/payment → 201`<br/>`POST /webhooks/paystack → 200`<br/>`GET /admin/orders/{id} → 200`<br/>`POST /admin/orders/{id}/cancel → 200` |
| 4 | If Paystack refuses, nothing changes and the customer can go on paying | ✅ | 73 ms | `POST /checkout → 201`<br/>`POST /orders/{id}/payment → 201`<br/>`POST /webhooks/paystack → 200`<br/>`POST /admin/orders/{id}/cancel → 400`<br/>`POST /admin/finance/refunds → 201`<br/>`GET /admin/orders/{id} → 200` |
| 5 | If only one of two refunds goes through, the shop sends just the other one | ✅ | 50 ms | `POST /checkout → 201`<br/>`POST /orders/{id}/payment → 201`<br/>`POST /webhooks/paystack → 200`<br/>`POST /admin/orders/{id}/cancel → 409`<br/>`POST /orders/{id}/payment → 409`<br/>`POST /admin/orders/{id}/cancellation → 409`<br/>`POST /admin/orders/{id}/cancellation → 200` |
| 6 | A payment that arrives after cancelling is sent back, and does not bring the order back | ✅ | 51 ms | `POST /checkout → 201`<br/>`POST /orders/{id}/payment → 201`<br/>`POST /webhooks/paystack → 200`<br/>`POST /admin/orders/{id}/cancel → 200`<br/>`GET /admin/dashboard → 200`<br/>`POST /admin/orders/{id}/cancellation → 409`<br/>`POST /admin/orders/{id}/cancellation → 200` |
| 7 | A refund started on Paystack's site is booked against the payment it was for | ✅ | 42 ms | `POST /checkout → 201`<br/>`POST /orders/{id}/payment → 201`<br/>`POST /webhooks/paystack → 200`<br/>`POST /orders/{id}/payment → 409`<br/>`POST /admin/orders/{id}/cancel → 200` |
| 8 | Every journal entry balances | ✅ | 0 ms | — |
