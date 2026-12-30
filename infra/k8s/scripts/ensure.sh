#!/usr/bin/env bash
# npm run test:ensure: repairs the test stack, or installs it. Does not rebuild the API: see test:refresh-api.
source "$(dirname "${BASH_SOURCE[0]}")/lib.sh"
need docker helm curl
require_cluster
images() { docker image inspect geezee-api:test geezee-stand-ins:test >/dev/null 2>&1; }
if ! installed || ! images; then exec bash "$K8S/scripts/setup.sh"; fi

have="$(slots)"; want="${TEST_SLOTS:-$have}"
install "$(( want > have ? want : have ))"
k rollout status statefulset/postgres --timeout=3m >/dev/null
# A Postgres pod that was replaced comes back empty. The APIs create and fill their databases when they start.
for db in $(databases); do
  if [[ -z "$(psql_in postgres -c "select 1 from pg_database where datname='$db'")" ]]; then restart_apis; break; fi
done
wait_rollout
seed
bash "$K8S/scripts/ready.sh"
