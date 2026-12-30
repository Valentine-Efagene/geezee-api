#!/usr/bin/env bash
# npm run test:fresh: the current code on brand-new databases. Every full UAT run starts with it, so what an earlier
# run left behind, including its sign-in limits, cannot affect the next. TEST_SLOTS sets how many shops are needed.
source "$(dirname "${BASH_SOURCE[0]}")/lib.sh"
need docker helm curl
require_cluster
installed || exec bash "$K8S/scripts/setup.sh"
bash "$K8S/scripts/build-images.sh"
have="$(slots)"; want="${TEST_SLOTS:-$have}"
install "$(( want > have ? want : have ))"
k rollout status statefulset/postgres --timeout=3m >/dev/null
echo "▶ Recreating the databases"
k scale deployments -l app.kubernetes.io/part-of=geezee-test --replicas=0 >/dev/null
k wait --for=delete pod -l app.kubernetes.io/component=api --timeout=90s >/dev/null 2>&1 || true
for db in $(databases); do psql_in postgres -c "drop database if exists $db with (force)"; done
k scale deployments -l app.kubernetes.io/part-of=geezee-test --replicas=1 >/dev/null
wait_rollout
seed
bash "$K8S/scripts/ready.sh"
