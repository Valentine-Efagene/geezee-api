# Implementation gap checklist

Tracks repo progress against [PRD](./PRD.md). Last reviewed: 2026-11-20.

## Platform foundation

| Item | Status |
|------|--------|
| NestJS API + health | Done |
| Aurora (CDK) + Drizzle + migrations | Done (users only); local Compose + AWS Data API |
| JWT auth (API + Postgres users) | Done |
| CDK (Aurora + secrets + media) | Defined (`infra/aws` → `Geezee-{stage}`) |
| Local API (Kubernetes) | Done (`npm run dev:k8s`, `infra/k8s`) |
| API tests (Docker Compose) | Done (`npm run test:api`) |
| Lambda + HTTP API (Serverless) | `serverless.ts`; deploy via `npm run aws:deploy:api` |
| S3 + CloudFront for media | Not started |
| SES + SQS order jobs | Not started |
| Paystack + webhook | Not started |

## Data model

| Item | Status |
|------|--------|
| Users (email + password) | Done (run migration `0001`) |
| Products, variants, stock | Done (schema + API + seed) |
| Collections, tags (texture, colour, lace, length) | Partial (texture/colour/lace on product; collections table) |
| Orders, line items, payment status | Not started |
| Delivery zones / state fees | Not started |
| Homepage CMS fields | Not started |

## Shopper (web)

| Item | Status |
|------|--------|
| Campaign hero + trust points | Done (placeholder hero) |
| "New this season" section | Done |
| Shop grid, filters, sort | Done |
| Product page (gallery, variants, sticky ATC) | Partial (single hero image; sticky mobile ATC) |
| Cart + delivery fee | Partial (cart only; no checkout/delivery fee) |
| Guest checkout (state/LGA) | Not started |
| Paystack checkout | Not started |
| Confirmation + email | Not started |
| Order tracking (order # + phone) | Not started |
| FAQ / policies | Not started |
| Optional account + history | Partial (auth only) |
| Optional WhatsApp float (pre-sale only) | Not started |

## Admin

| Item | Status |
|------|--------|
| Product CRUD (mobile-friendly) | Partial (API + web `/admin`; S3 upload needs CDK media deploy) |
| Order list + status + customer emails | Not started |
| New-order notify Ofure | Not started |
| Delivery settings | Not started |
| Sales summary (week/month) | Not started |
| Homepage content editor | Not started |

## Blocked on Ofure / content

- [ ] Brand colours and logo
- [ ] Product catalog (variants, prices, stock)
- [ ] Delivery fees, areas, pickup address
- [ ] Returns policy copy
- [ ] Campaign hero assets from shoot
- [ ] Voice notes (3) — TBD

## Suggested next build steps

1. Catalog schema + public product APIs
2. Storefront shell (hero, grid, filters) — can use placeholder media until shoot assets land
3. Cart + checkout + Paystack
4. Admin MVP for products and orders
5. Email/notifications + order tracking