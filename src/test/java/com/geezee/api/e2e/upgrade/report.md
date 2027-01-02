# Upgrading a live shop — API e2e report

The database changes of this round run on a shop that already has data, and keep it.

_Written by [`UpgradeE2eTest.java`](./UpgradeE2eTest.java) on every run. Do not edit by hand: change the test and re-run._

## Last run status

| Field | Value |
| ----- | ----- |
| **Result** | ✅ **PASS** (5 of 5 steps) |
| **Date** | 2027-01-02 |
| **Duration** | 499 ms |
| **Command** | `npm run test:e2e -- UpgradeE2eTest` |
| **Stack** | Spring Boot over HTTP, throwaway Postgres 16, fake Paystack and fake SES |

**Legend:** ✅ passed · ❌ failed · ⏳ not run

## Journey flow

```mermaid
flowchart TD
    classDef pass fill:#d1fae5,stroke:#059669,color:#064e3b
    classDef fail fill:#fee2e2,stroke:#dc2626,color:#7f1d1d
    classDef pending fill:#fef3c7,stroke:#d97706,color:#78350f

    S1["✅ 1 The old limit of 12 wrong codes becomes 5, for this shop and for new ones"]:::pass
    S2["✅ 2 Products keep their colour and photos, now on each option, and old orders read as before"]:::pass
    S3["✅ 3 Orders already placed count as paid in full, each payment is kept, and refunds point at theirs"]:::pass
    S4["✅ 4 Pieces already sold are not waiting for stock"]:::pass
    S5["✅ 5 Prices stay as they were until there is a sale"]:::pass

    S1 --> S2 --> S3 --> S4 --> S5
```

## Per-step checklist

| # | Step | Result | Time | Requests |
| --- | ---- | ------ | ---- | -------- |
| 1 | The old limit of 12 wrong codes becomes 5, for this shop and for new ones | ✅ | 8 ms | — |
| 2 | Products keep their colour and photos, now on each option, and old orders read as before | ✅ | 18 ms | — |
| 3 | Orders already placed count as paid in full, each payment is kept, and refunds point at theirs | ✅ | 17 ms | — |
| 4 | Pieces already sold are not waiting for stock | ✅ | 4 ms | — |
| 5 | Prices stay as they were until there is a sale | ✅ | 9 ms | — |
