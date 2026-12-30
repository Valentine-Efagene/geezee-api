#!/usr/bin/env bash
# npm run test:db:prepare: applies the migrations in the API image, then the reference data.
# After adding a migration, run test:refresh-api instead: it rebuilds the image first.
source "$(dirname "${BASH_SOURCE[0]}")/lib.sh"
require_stack
restart_apis   # Flyway runs as the API starts
wait_rollout
seed
for db in $(databases); do echo "✅ $db is at version $(psql_in "$db" -c "select version from flyway_schema_history where success order by installed_rank desc limit 1")"; done
