# Claude connector (owner, read-only)

Lets the owner look things up in Geezee from Claude. It cannot change anything.

**Code:** `src/main/java/com/geezee/api/claude/` · **Settings:** `/admin/claude` · **Approval page:** `/connect/claude` (web repo)

## Turning it on

1. In the dashboard, open **Claude** and switch on **Let Claude connect**. It is off by default, and while it is off every address below returns 404.
2. Copy the address shown there. Live, it is `https://api.geezeehairs.com/mcp`.
3. In Claude, add a custom connector with that address and choose Connect. In Claude Code: `claude mcp add --transport http geezee <address>`, then `/mcp` to sign in.
4. Sign in to Geezee as the owner and press **Connect**.

Claude's servers call the address, so a shop on `localhost` works only with Claude Code on the same computer.

`API_PUBLIC_URL` (`serverless.yml`) is this API's own public address. Sign-in fails if it is wrong.

## What it can read

| Area | Tools |
| --- | --- |
| The shop today | `get_overview` |
| Orders | `search_orders`, `get_order`, `list_installments`, `list_deliveries`, `list_cancellations` |
| Money | `get_finance_summary`, `get_sales_report`, `list_payments`, `list_refunds`, `list_settlements`, `list_ledger_entries`, `get_reconciliation` |
| Products | `search_products`, `get_product`, `list_stock`, `list_collections`, `list_to_stock`, `list_payment_plans`, `list_sales`, `list_reviews`, `list_waitlist` |
| Customers | `search_customers`, `get_customer`, `get_customer_report` |
| Settings and system | `get_shop_settings`, `get_shop_pages`, `get_templates`, `get_system_status` |

Amounts are in naira and times are Nigerian time. Lists return 20 rows, or up to 50, with the full count.

**Contact details.** Customers' names are always shown. Emails, phone numbers and street addresses are shown only when **Share contact details** is on.

**Never shown:** passwords, sign-in and payment tokens, delivery codes, rider links, two-step keys and the Paystack key.

## How it stays read-only

Every lookup runs in a Postgres read-only transaction (`ToolBox`), so the database refuses any write, whatever the code does. A lookup stops after 12 seconds. Claude's token is accepted at `/mcp` only, and the dashboard's token is not accepted there.

## Sign-in

OAuth with PKCE. Codes go only to Claude's own addresses or to this computer, last a few minutes and work once. Access tokens last an hour and are renewed by Claude; a connection ends after 30 days. Only hashes are stored. Using a code or an old renewal token twice ends the connection.

Access also ends at once when the owner disconnects it, changes their password or signs out everywhere.

Each lookup writes a `ClaudeConnectorAccess` log line with the tool, result and time taken, but not what was searched for.

## Adding a tool

Add it to one of the `*Tools` classes in `claude/tools`. Name every column, put contact details inside `shop.contacts(...)`, and use the `Shop` it is given: services that save while reading will fail. Columns ending `_kobo` and `_bps` become naira and percent by themselves. `ClaudeConnectorE2eTest` runs every tool that needs no arguments.
