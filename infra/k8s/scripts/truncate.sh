#!/usr/bin/env bash
# npm run db:truncate:test: clears test data and the stand-ins' memory. Keeps reference data: see truncate.sql.
source "$(dirname "${BASH_SOURCE[0]}")/lib.sh"
require_stack
for ((i = 0; i < $(slots); i++)); do
  psql_in "$(database "$i")" -f - < "$K8S/truncate.sql"
  curl -sf -m 10 -o /dev/null "http://127.0.0.1:$(( $(port standIns) + i ))/reset"
done
seed
echo "✅ Test data cleared: $(databases | paste -sd' ' -)"
