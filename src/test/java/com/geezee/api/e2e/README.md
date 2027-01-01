# API e2e journeys

Each folder is one journey: the test, and the `report.md` it rewrites on every run.

| Journey | Report |
| ------- | ------ |
| [Accounts and sessions](accounts/AccountsE2eTest.java) | [report](accounts/report.md) |
| [Account security](accountsecurity/AccountSecurityE2eTest.java) | [report](accountsecurity/report.md) |
| [Browsing the catalogue](catalogbrowse/CatalogBrowseE2eTest.java) | [report](catalogbrowse/report.md) |
| [Managing products](productadmin/ProductAdminE2eTest.java) | [report](productadmin/report.md) |
| [Colour options](colourvariants/ColourVariantsE2eTest.java) | [report](colourvariants/report.md) |
| [Checkout and payment](checkoutpayment/CheckoutPaymentE2eTest.java) | [report](checkoutpayment/report.md) |
| [Who can see an order](orderprivacy/OrderPrivacyE2eTest.java) | [report](orderprivacy/report.md) |
| [Resuming, cancelling and receipts](orderselfservice/OrderSelfServiceE2eTest.java) | [report](orderselfservice/report.md) |
| [Delivery and tracking](delivery/DeliveryE2eTest.java) | [report](delivery/report.md) |
| [Pickup](pickup/PickupE2eTest.java) | [report](pickup/report.md) |
| [Refunds and finance](refundsfinance/RefundsFinanceE2eTest.java) | [report](refundsfinance/report.md) |
| [Paystack refunds](refundwebhooks/RefundWebhooksE2eTest.java) | [report](refundwebhooks/report.md) |
| [Refunds inside payouts](refundsettlements/RefundSettlementsE2eTest.java) | [report](refundsettlements/report.md) |
| [Paystack fees](paymentfees/PaymentFeesE2eTest.java) | [report](paymentfees/report.md) |
| [Paying in installments](installments/InstallmentsE2eTest.java) | [report](installments/report.md) |
| [Cancelling an installment order](installmentcancellation/InstallmentCancellationE2eTest.java) | [report](installmentcancellation/report.md) |
| [One money story](moneystory/MoneyStoryE2eTest.java) | [report](moneystory/report.md) |
| [Reviews](reviews/ReviewsE2eTest.java) | [report](reviews/report.md) |
| [Wishlist](wishlist/WishlistE2eTest.java) | [report](wishlist/report.md) |
| [Paid pre-orders](preorders/PreOrdersE2eTest.java) | [report](preorders/report.md) |
| [Sales](sales/SalesE2eTest.java) | [report](sales/report.md) |
| [People still on the old waitlist](waitlist/WaitlistE2eTest.java) | [report](waitlist/report.md) |
| [Store settings and delivery areas](storesettings/StoreSettingsE2eTest.java) | [report](storesettings/report.md) |
| [Saved delivery addresses](addresses/AddressesE2eTest.java) | [report](addresses/report.md) |
| [Nigeria LGA names](geolocalities/GeoLocalitiesE2eTest.java) | [report](geolocalities/report.md) |
| [Looking things up from Claude](claudeconnector/ClaudeConnectorE2eTest.java) | [report](claudeconnector/report.md) |
| [Upgrading a live shop](upgrade/UpgradeE2eTest.java) | [report](upgrade/report.md) |

## Run

Needs Docker, Java 17+ and Maven.

```bash
npm run test:e2e
```

One journey:

```bash
npm run test:e2e -- CheckoutPaymentE2eTest
```

The app runs here, from the current code, on a new `geezee_e2e` database in the [test stack](../../../../../../../infra/k8s/README.md)'s
Postgres. The script installs that stack if it is missing. Your dev database is never touched. Plain `mvn test` skips these.

## How it works

- Requests go over real HTTP to the real app and database. Only Paystack and Amazon SES are faked
  ([`FakeProviders`](support/FakeProviders.java)). The fake Paystack refuses a reused reference, as Paystack documents.
- Steps run in order and share state. A failure does not stop later steps, so one early failure can cause several.
- The database is wiped before each journey, and only if it is called `geezee_e2e`.

## Add a journey

Create a folder with a class that extends `ApiE2eTest` and has `@ApiJourney(title, purpose)`. Give every `@Test` an `@Order`
and a `@DisplayName`: the display name is the step in the report. Then add it to the table above.
