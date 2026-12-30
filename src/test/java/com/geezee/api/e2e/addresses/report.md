# Saved delivery addresses — API e2e report

A signed-in customer keeps an address book, picks a default, and checks out with a saved or new address.

_Written by [`AddressesE2eTest.java`](./AddressesE2eTest.java) on every run. Do not edit by hand: change the test and re-run._

## Last run status

| Field | Value |
| ----- | ----- |
| **Result** | ✅ **PASS** (8 of 8 steps) |
| **Date** | 2026-12-30 |
| **Duration** | 495 ms |
| **Command** | `npm run test:e2e -- AddressesE2eTest` |
| **Stack** | Spring Boot over HTTP, throwaway Postgres 16, fake Paystack and fake SES |

**Legend:** ✅ passed · ❌ failed · ⏳ not run

## Journey flow

```mermaid
flowchart TD
    classDef pass fill:#d1fae5,stroke:#059669,color:#064e3b
    classDef fail fill:#fee2e2,stroke:#dc2626,color:#7f1d1d
    classDef pending fill:#fef3c7,stroke:#d97706,color:#78350f

    S1["✅ 1 The address book starts empty and guests cannot open it"]:::pass
    S2["✅ 2 The first address becomes the default and phones are stored as +234"]:::pass
    S3["✅ 3 A second address can take over as default"]:::pass
    S4["✅ 4 Unknown areas and another customer's address are refused"]:::pass
    S5["✅ 5 Checkout can use a saved address and later edits do not change the order"]:::pass
    S6["✅ 6 A signed-in shopper with no phone is asked for one"]:::pass
    S7["✅ 7 A new checkout address can be saved to the book"]:::pass
    S8["✅ 8 Deleting the default promotes another address"]:::pass

    S1 --> S2 --> S3 --> S4 --> S5 --> S6 --> S7 --> S8
```

## Per-step checklist

| # | Step | Result | Time | Requests |
| --- | ---- | ------ | ---- | -------- |
| 1 | The address book starts empty and guests cannot open it | ✅ | 259 ms | `GET /addresses → 401`<br/>`POST /auth/sign-up → 201`<br/>`GET /addresses → 200`<br/>`POST /auth/confirm-email → 200`<br/>`POST /me/second-factor/setup → 200`<br/>`POST /me/second-factor/enable → 200`<br/>`POST /admin/products → 201` |
| 2 | The first address becomes the default and phones are stored as +234 | ✅ | 42 ms | `POST /addresses → 201` |
| 3 | A second address can take over as default | ✅ | 18 ms | `POST /addresses → 201`<br/>`POST /addresses/{id}/default → 200`<br/>`GET /addresses → 200` |
| 4 | Unknown areas and another customer's address are refused | ✅ | 34 ms | `POST /addresses → 400`<br/>`PATCH /addresses/{id} → 404`<br/>`GET /addresses → 200` |
| 5 | Checkout can use a saved address and later edits do not change the order | ✅ | 32 ms | `POST /checkout → 201`<br/>`PATCH /addresses/{id} → 200`<br/>`GET /orders/mine → 200` |
| 6 | A signed-in shopper with no phone is asked for one | ✅ | 8 ms | `POST /checkout → 400` |
| 7 | A new checkout address can be saved to the book | ✅ | 21 ms | `GET /addresses → 200`<br/>`POST /checkout → 201` |
| 8 | Deleting the default promotes another address | ✅ | 15 ms | `DELETE /addresses/{id} → 204`<br/>`GET /addresses → 200`<br/>`PATCH /addresses/{id} → 200` |
