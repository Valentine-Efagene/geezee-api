# Paystack refunds — API e2e report

Each Paystack refund is sent once, ends in the state Paystack reports, and reaches the ledger only when the money has left.

_Written by [`RefundWebhooksE2eTest.java`](./RefundWebhooksE2eTest.java) on every run. Do not edit by hand: change the test and re-run._

## Last run status

| Field | Value |
| ----- | ----- |
| **Result** | ✅ **PASS** (12 of 12 steps) |
| **Date** | 2026-12-30 |
| **Duration** | 6.0 s |
| **Command** | `npm run test:e2e -- RefundWebhooksE2eTest` |
| **Stack** | Spring Boot over HTTP, throwaway Postgres 16, fake Paystack and fake SES |

**Legend:** ✅ passed · ❌ failed · ⏳ not run

## Journey flow

```mermaid
flowchart TD
    classDef pass fill:#d1fae5,stroke:#059669,color:#064e3b
    classDef fail fill:#fee2e2,stroke:#dc2626,color:#7f1d1d
    classDef pending fill:#fef3c7,stroke:#d97706,color:#78350f

    S1["✅ 1 Paystack's documented refund.processed event books the refund once, however often it is sent"]:::pass
    S2["✅ 2 A failed refund books nothing and allows another"]:::pass
    S3["✅ 3 A refund Paystack refuses is kept as failed, with the reason"]:::pass
    S4["✅ 4 When Paystack accepts a refund but its answer is lost, the refund is found and not sent twice"]:::pass
    S5["✅ 5 A refund Paystack never received blocks another only until that is certain"]:::pass
    S6["✅ 6 A refund that needs attention blocks a second one, and can still complete"]:::pass
    S7["✅ 7 A dashboard refund for the same amount is not mistaken for ours"]:::pass
    S8["✅ 8 Dashboard refunds are recorded, but never beyond what is left on the order"]:::pass
    S9["✅ 9 An event we cannot settle yet is refused, so Paystack sends it again"]:::pass
    S10["✅ 10 Returning an accidental second payment does not count as refunding the order"]:::pass
    S11["✅ 11 A payment event that fails part-way works when Paystack sends it again"]:::pass
    S12["✅ 12 An order leaves the delivery queue only when its full refund has gone through"]:::pass

    S1 --> S2 --> S3 --> S4 --> S5 --> S6 --> S7 --> S8 --> S9 --> S10 --> S11 --> S12
```

## Per-step checklist

| # | Step | Result | Time | Requests |
| --- | ---- | ------ | ---- | -------- |
| 1 | Paystack's documented refund.processed event books the refund once, however often it is sent | ✅ | 746 ms | `POST /checkout → 201`<br/>`POST /webhooks/paystack → 200`<br/>`POST /admin/finance/refunds → 201`<br/>`GET /admin/orders/{id} → 200` |
| 2 | A failed refund books nothing and allows another | ✅ | 304 ms | `POST /checkout → 201`<br/>`POST /webhooks/paystack → 200`<br/>`POST /admin/finance/refunds → 201` |
| 3 | A refund Paystack refuses is kept as failed, with the reason | ✅ | 156 ms | `POST /checkout → 201`<br/>`POST /webhooks/paystack → 200`<br/>`POST /admin/finance/refunds → 400` |
| 4 | When Paystack accepts a refund but its answer is lost, the refund is found and not sent twice | ✅ | 555 ms | `POST /checkout → 201`<br/>`POST /webhooks/paystack → 200`<br/>`POST /admin/finance/refunds → 201`<br/>`POST /admin/finance/refunds → 400` |
| 5 | A refund Paystack never received blocks another only until that is certain | ✅ | 244 ms | `POST /checkout → 201`<br/>`POST /webhooks/paystack → 200`<br/>`POST /admin/finance/refunds → 201`<br/>`POST /admin/finance/refunds → 400`<br/>`POST /admin/finance/refunds → 502` |
| 6 | A refund that needs attention blocks a second one, and can still complete | ✅ | 130 ms | `POST /checkout → 201`<br/>`POST /webhooks/paystack → 200`<br/>`POST /admin/finance/refunds → 201`<br/>`POST /admin/finance/refunds → 400` |
| 7 | A dashboard refund for the same amount is not mistaken for ours | ✅ | 117 ms | `POST /checkout → 201`<br/>`POST /webhooks/paystack → 200`<br/>`POST /admin/finance/refunds → 201` |
| 8 | Dashboard refunds are recorded, but never beyond what is left on the order | ✅ | 130 ms | `POST /checkout → 201`<br/>`POST /webhooks/paystack → 200`<br/>`POST /admin/finance/refunds → 201`<br/>`GET /admin/orders/{id} → 200` |
| 9 | An event we cannot settle yet is refused, so Paystack sends it again | ✅ | 149 ms | `POST /checkout → 201`<br/>`POST /webhooks/paystack → 200`<br/>`POST /admin/finance/refunds → 201`<br/>`POST /webhooks/paystack → 502`<br/>`POST /webhooks/paystack → 503` |
| 10 | Returning an accidental second payment does not count as refunding the order | ✅ | 95 ms | `POST /checkout → 201`<br/>`POST /webhooks/paystack → 200`<br/>`GET /admin/orders/{id} → 200` |
| 11 | A payment event that fails part-way works when Paystack sends it again | ✅ | 125 ms | `POST /checkout → 201`<br/>`POST /webhooks/paystack → 400`<br/>`POST /webhooks/paystack → 200` |
| 12 | An order leaves the delivery queue only when its full refund has gone through | ✅ | 228 ms | `POST /checkout → 201`<br/>`POST /webhooks/paystack → 200`<br/>`POST /admin/finance/refunds → 201`<br/>`GET /admin/deliveries → 200`<br/>`GET /admin/orders/{id} → 200` |
