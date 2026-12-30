# Upgrading a live shop — API e2e report

The database changes of this round run on a shop that already has data, and keep it.

_Written by [`UpgradeE2eTest.java`](./UpgradeE2eTest.java) on every run. Do not edit by hand: change the test and re-run._

## Last run status

| Field | Value |
| ----- | ----- |
| **Result** | ✅ **PASS** (2 of 2 steps) |
| **Date** | 2026-12-30 |
| **Duration** | 1.6 s |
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

    S1 --> S2
```

## Per-step checklist

| # | Step | Result | Time | Requests |
| --- | ---- | ------ | ---- | -------- |
| 1 | The old limit of 12 wrong codes becomes 5, for this shop and for new ones | ✅ | 47 ms | — |
| 2 | Products keep their colour and photos, now on each option, and old orders read as before | ✅ | 65 ms | — |
