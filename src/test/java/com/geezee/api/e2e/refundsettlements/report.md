# Refunds inside payouts — API e2e report

Paystack takes refunds out of what it owes the shop, so clearing returns to zero and the bank matches what was paid out.

_Written by [`RefundSettlementsE2eTest.java`](./RefundSettlementsE2eTest.java) on every run. Do not edit by hand: change the test and re-run._

## Last run status

| Field | Value |
| ----- | ----- |
| **Result** | ✅ **PASS** (8 of 8 steps) |
| **Date** | 2026-12-30 |
| **Duration** | 574 ms |
| **Command** | `npm run test:e2e -- RefundSettlementsE2eTest` |
| **Stack** | Spring Boot over HTTP, throwaway Postgres 16, fake Paystack and fake SES |

**Legend:** ✅ passed · ❌ failed · ⏳ not run

## Journey flow

```mermaid
flowchart TD
    classDef pass fill:#d1fae5,stroke:#059669,color:#064e3b
    classDef fail fill:#fee2e2,stroke:#dc2626,color:#7f1d1d
    classDef pending fill:#fef3c7,stroke:#d97706,color:#78350f

    S1["✅ 1 A processed Paystack refund comes off clearing and leaves the bank alone"]:::pass
    S2["✅ 2 An earlier refund booked to the bank is corrected once, and its entry is not touched"]:::pass
    S3["✅ 3 The payout that deducts the refund is booked once, clearing ends at zero and the bank matches Paystack"]:::pass
    S4["✅ 4 Refunds that were already booked are corrected only if they were on the bank"]:::pass
    S5["✅ 5 A gap that no refund explains, and deductions the amounts do not show, are skipped"]:::pass
    S6["✅ 6 A payout that deducts a refund before it is confirmed still ends at zero"]:::pass
    S7["✅ 7 When a deducted refund fails, the payout that gives the money back is booked too"]:::pass
    S8["✅ 8 A manual bank transfer still leaves the bank"]:::pass

    S1 --> S2 --> S3 --> S4 --> S5 --> S6 --> S7 --> S8
```

## Per-step checklist

| # | Step | Result | Time | Requests |
| --- | ---- | ------ | ---- | -------- |
| 1 | A processed Paystack refund comes off clearing and leaves the bank alone | ✅ | 195 ms | `POST /auth/sign-up → 201`<br/>`POST /auth/confirm-email → 200`<br/>`POST /me/second-factor/setup → 200`<br/>`POST /me/second-factor/enable → 200`<br/>`POST /admin/products → 201`<br/>`POST /checkout → 201`<br/>`POST /webhooks/paystack → 200`<br/>`GET /admin/finance/summary → 200`<br/>`POST /admin/finance/refunds → 201` |
| 2 | An earlier refund booked to the bank is corrected once, and its entry is not touched | ✅ | 21 ms | `GET /admin/finance/summary → 200`<br/>`GET /admin/finance/journal → 200` |
| 3 | The payout that deducts the refund is booked once, clearing ends at zero and the bank matches Paystack | ✅ | 20 ms | `POST /admin/finance/sync-settlements → 200`<br/>`GET /admin/finance/summary → 200` |
| 4 | Refunds that were already booked are corrected only if they were on the bank | ✅ | 61 ms | `POST /checkout → 201`<br/>`POST /webhooks/paystack → 200`<br/>`POST /admin/finance/refunds → 201`<br/>`POST /admin/finance/sync-settlements → 200`<br/>`GET /admin/finance/summary → 200` |
| 5 | A gap that no refund explains, and deductions the amounts do not show, are skipped | ✅ | 32 ms | `POST /checkout → 201`<br/>`POST /webhooks/paystack → 200`<br/>`POST /admin/finance/sync-settlements → 200`<br/>`GET /admin/finance/summary → 200` |
| 6 | A payout that deducts a refund before it is confirmed still ends at zero | ✅ | 70 ms | `POST /checkout → 201`<br/>`POST /webhooks/paystack → 200`<br/>`POST /admin/finance/refunds → 201`<br/>`POST /admin/finance/sync-settlements → 200`<br/>`GET /admin/finance/summary → 200` |
| 7 | When a deducted refund fails, the payout that gives the money back is booked too | ✅ | 75 ms | `POST /checkout → 201`<br/>`POST /webhooks/paystack → 200`<br/>`POST /admin/finance/refunds → 201`<br/>`POST /admin/finance/sync-settlements → 200`<br/>`GET /admin/finance/summary → 200` |
| 8 | A manual bank transfer still leaves the bank | ✅ | 42 ms | `POST /checkout → 201`<br/>`POST /webhooks/paystack → 200`<br/>`GET /admin/finance/summary → 200`<br/>`POST /admin/finance/refunds → 201` |
