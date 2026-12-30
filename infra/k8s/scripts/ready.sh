#!/usr/bin/env bash
# npm run test:stack:ready: checks that this machine can reach the whole stack. Changes nothing.
source "$(dirname "${BASH_SOURCE[0]}")/lib.sh"
need curl
require_stack
answers() { # name, url
  for _ in $(seq 60); do curl -sf -m 5 -o /dev/null "$2" && { echo "✅ $1  $2"; return; }; sleep 1; done
  k get pods; die "$1 does not answer at $2"
}
for ((i = 0; i < $(slots); i++)); do
  answers "API $i      " "http://127.0.0.1:$(( $(port api) + i ))/health/ready"
  answers "Stand-ins $i" "http://127.0.0.1:$(( $(port standIns) + i ))/health"
  [[ "$(psql_in "$(database "$i")" -c "select count(*) > 0 from collections, geo_localities")" == t ]] || die "$(database "$i") has no reference data. Run: npm run test:db:prepare"
done
(echo > "/dev/tcp/127.0.0.1/$(port postgres)") 2>/dev/null || die "Postgres does not answer on $(port postgres)"
echo "✅ Postgres      127.0.0.1:$(port postgres) ($(databases | paste -sd' ' -))"
