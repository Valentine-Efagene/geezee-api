# PRD: Geezee Hairs website (update after client feedback)

## Background

Geezee Hairs is Ofure's (Genevieve Ogbemudia's) hair and wig business in Nigeria. She's about to launch, with a campaign shoot running now. Her main worry is that she doesn't want orders coming in through WhatsApp after launch. Chatting with each customer gives her social anxiety, and she's slow to reply, so sales get lost. The website has to take orders without her: a customer should be able to browse, choose, pay and get a confirmation without ever messaging her.

## Goal

A self-serve online wig store where customers buy on their own and Ofure only has to fulfil orders.

## Success criteria

- A customer can go from the homepage to a paid order with no human contact.
- Ofure gets every order (email plus an admin dashboard) with everything she needs to fulfil it.
- No order has to happen through WhatsApp. WhatsApp is at most an optional "questions?" link, never the checkout.

## Inspiration sites

1. **Luchy's Wigs:** https://luchyswigs.com/collections/all
   - A clean Shopify-style product grid: product image (with a hover or slide carousel), name and ₦ price, plus Add/Choose buttons right on the card.
   - Products are named collections with variants or "edits" (e.g. "Glam Wave - Lob", "Glam Wave - Mid Chest", "Riviera - Hollywood Edit"). Prices are in naira, roughly ₦145k to ₦2m.
   - Take from it: the product grid layout, quick add-to-cart, and the variant naming pattern (style name, then edit, length or colour).

2. **Slayed by fauzahxo:** https://fauzahxo.com
   - A boutique hair brand site with a large hero image, a short tagline ("Made for the slay") and a "New this season" section.
   - Products are named by texture, colour and lace (e.g. "Raw SEA wavy", "Blonde x brown highlights", "13x6 HD lace raw Indian wavy").
   - Take from it: the editorial, glam hero feel, the "New this season" homepage section, and filtering by texture, colour and lace type.

Don't copy their branding, images or text. Use Geezee's own branding and Ofure's campaign photos.

## Users

- **Shoppers:** mostly on mobile in Nigeria, coming from Instagram, TikTok and WhatsApp status.
- **Ofure (admin):** not technical. She manages products, prices, pictures and orders herself after a first month of help.

## Features

### Shopper

1. **Homepage:** full-width campaign hero, "New this season", featured collections and trust points (delivery, quality, returns).
2. **Shop/collection page:** product grid with image carousel, name, price and quick add. Filter by texture (straight, wavy, curly), length, colour, lace type and price. Sort by newest or price.
3. **Product page:** gallery (photos plus short video), price, variant pickers (length, density, colour, lace type), stock status, description, care guide and delivery info. Sticky "Add to cart" on mobile.
4. **Cart:** edit quantities, show subtotal and delivery fee.
5. **Checkout:** guest checkout (no account needed), name, phone, email, delivery address (Nigerian states and LGAs), delivery option and online payment with Paystack (cards, bank transfer, USSD). Show the order total in ₦ before paying.
6. **Order confirmation:** a confirmation page plus an email (and SMS if affordable) with the order number, items, total and what happens next.
7. **Order tracking:** a customer enters an order number and phone to see the status (Paid, Processing, Shipped, Delivered).
8. **Optional account:** order history and saved address.
9. **FAQ and policies:** delivery times and fees, returns, care. These answer the usual questions so customers don't need to message.
10. **Optional floating "Questions? Chat on WhatsApp" link,** only for pre-sale questions and never needed to buy.

### Admin (Ofure)

1. **Products:** add or edit products with variants, prices, stock, photos and video, collections and tags (texture, colour, lace). Mark products "New this season". Simple forms, no technical wording.
2. **Orders:** list and detail with paid status, delivery address and items. Change status, which emails the customer automatically.
3. **Notifications:** email Ofure (and optionally WhatsApp her, not the customer) on every new paid order.
4. **Delivery settings:** fee by state or zone, plus a pickup option.
5. **Basic sales summary:** orders and revenue this week and month.
6. **Homepage content:** change hero images, tagline and featured collections.

## UX directions

- Mobile first, with fast-loading images.
- Premium, glam look: lots of white space, large photos, elegant type and Geezee brand colours.
- No more than three steps from product to payment.
- Prices always in ₦ with thousands separators.
- Clear stock and delivery information on every product page.
- Friendly, plain wording throughout, including errors.
- The admin must be usable by a non-technical person on her phone.

## Out of scope (for now)

- WhatsApp ordering or chat-based checkout
- Multi-currency and international shipping
- Loyalty points and coupons (nice to have later)

## Technical notes (keep as already planned)

NestJS on AWS Lambda behind API Gateway HTTP API, RDS PostgreSQL (`db.t4g.micro`) via `DATABASE_URL` from Secrets Manager—Lambda outside VPC, TLS to public RDS endpoint, JWT auth with users stored in Postgres (optional shopper accounts; guest checkout by default), S3 and CloudFront for images, SES for email, SQS with Lambda (and a dead-letter queue) for background jobs such as order emails, and CloudWatch for logs. No Redis, ECS, Cognito, or NAT gateway. Infrastructure in CDK (us-east-1) on Valentine's AWS account. Add Paystack for payments, with webhook confirmation before an order is marked paid. Google sign-in can be added later if needed.

## Open questions for Ofure

- Brand colours and logo.
- Product list with variants, prices and stock.
- Delivery fees and areas, plus a pickup address.
- Returns policy.
- What's in yesterday's three voice notes (still to be listened to).