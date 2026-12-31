#!/usr/bin/env bash
# npm run dev:pass-days -- <order number> <days>: moves an order's unpaid due dates back, as if that many days had passed.
source "$(dirname "${BASH_SOURCE[0]}")/dev-lib.sh"
require_cluster
order="$(tr 'A-Z' 'a-z' <<< "${1:-}")" days="${2:-}"
[[ "$order" =~ ^[0-9a-f]{8}$ && "$days" =~ ^[0-9]{1,3}$ ]] || die "Say which order and how many days: npm run dev:pass-days -- 1A2B3C4D 31"
psql_in geezee_uat <<< "update order_installments set due_on=due_on-$days where paid_at is null and starts_with(order_id,'$order') returning position,amount_kobo/100 as naira,due_on;"
