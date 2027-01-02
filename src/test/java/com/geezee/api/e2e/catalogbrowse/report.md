# Browsing the catalogue — API e2e report

Guests list, filter, sort and open products. Drafts stay hidden and odd filter values never break the shop.

_Written by [`CatalogBrowseE2eTest.java`](./CatalogBrowseE2eTest.java) on every run. Do not edit by hand: change the test and re-run._

## Last run status

| Field | Value |
| ----- | ----- |
| **Result** | ✅ **PASS** (13 of 13 steps) |
| **Date** | 2027-01-02 |
| **Duration** | 696 ms |
| **Command** | `npm run test:e2e -- CatalogBrowseE2eTest` |
| **Stack** | Spring Boot over HTTP, throwaway Postgres 16, fake Paystack and fake SES |

**Legend:** ✅ passed · ❌ failed · ⏳ not run

## Journey flow

```mermaid
flowchart TD
    classDef pass fill:#d1fae5,stroke:#059669,color:#064e3b
    classDef fail fill:#fee2e2,stroke:#dc2626,color:#7f1d1d
    classDef pending fill:#fef3c7,stroke:#d97706,color:#78350f

    S1["✅ 1 Listing shows published and coming-soon products, never drafts"]:::pass
    S2["✅ 2 Texture filter returns matching products"]:::pass
    S3["✅ 3 Lace filter returns matching products"]:::pass
    S4["✅ 4 Availability filter separates what can be bought now from coming soon, without sold-out pieces"]:::pass
    S5["✅ 5 Colour and collection filters combine"]:::pass
    S6["✅ 6 Unknown filter values return an empty list"]:::pass
    S7["✅ 7 Price sort works both ways, with unpriced pieces last"]:::pass
    S8["✅ 8 Price sort with no matches returns an empty list"]:::pass
    S9["✅ 9 Cards carry price range and stock"]:::pass
    S10["✅ 10 Product page data has its variants and collections"]:::pass
    S11["✅ 11 Home and collections load for guests"]:::pass
    S12["✅ 12 Length and price filters look for one option that matches both"]:::pass
    S13["✅ 13 The filters offer the lengths and prices the shop has, however lengths were typed"]:::pass

    S1 --> S2 --> S3 --> S4 --> S5 --> S6 --> S7 --> S8 --> S9 --> S10 --> S11 --> S12 --> S13
```

## Per-step checklist

| # | Step | Result | Time | Requests |
| --- | ---- | ------ | ---- | -------- |
| 1 | Listing shows published and coming-soon products, never drafts | ✅ | 27 ms | `GET /products → 200`<br/>`GET /products/secret → 404` |
| 2 | Texture filter returns matching products | ✅ | 10 ms | `GET /products → 200` |
| 3 | Lace filter returns matching products | ✅ | 9 ms | `GET /products → 200` |
| 4 | Availability filter separates what can be bought now from coming soon, without sold-out pieces | ✅ | 16 ms | `GET /products → 200` |
| 5 | Colour and collection filters combine | ✅ | 14 ms | `GET /products → 200` |
| 6 | Unknown filter values return an empty list | ✅ | 11 ms | `GET /products → 200` |
| 7 | Price sort works both ways, with unpriced pieces last | ✅ | 12 ms | `GET /products → 200` |
| 8 | Price sort with no matches returns an empty list | ✅ | 5 ms | `GET /products → 200` |
| 9 | Cards carry price range and stock | ✅ | 6 ms | `GET /products → 200` |
| 10 | Product page data has its variants and collections | ✅ | 23 ms | `GET /products/dear-straight → 200`<br/>`GET /products/no-such-piece → 404` |
| 11 | Home and collections load for guests | ✅ | 31 ms | `GET /home → 200`<br/>`GET /collections → 200` |
| 12 | Length and price filters look for one option that matches both | ✅ | 53 ms | `GET /products → 200` |
| 13 | The filters offer the lengths and prices the shop has, however lengths were typed | ✅ | 23 ms | `GET /catalog/filters → 200`<br/>`GET /products → 200` |
