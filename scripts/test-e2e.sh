#!/usr/bin/env bash
# API e2e journeys against the test stack's Postgres. Usage: scripts/test-e2e.sh [TestClass]
# The app itself runs here, from the current code; only the database is in the cluster.
set -euo pipefail
cd "$(dirname "$0")/.."

# About what Maven and the test app take, and the cluster if it is not up yet.
bash infra/test-runner/where-to-run.sh 2500 "The API e2e tests" api-e2e || { code=$?; [[ $code == 4 ]] && exit 0; exit $code; }

source infra/k8s/scripts/lib.sh
require_cluster
installed || TEST_SLOTS=1 bash infra/k8s/scripts/setup.sh
k rollout status statefulset/postgres --timeout=3m >/dev/null
[[ "$(psql_in postgres -c "select count(*) from pg_stat_activity where datname like 'geezee_e2e%'")" == 0 ]] || die "Another e2e run is using the database"
for db in geezee_e2e_upgrade geezee_e2e; do psql_in postgres -c "drop database if exists $db"; done
psql_in postgres -c "create database geezee_e2e"

# A DATABASE_URL in the shell would win over the test database.
env -u DATABASE_URL -u SPRING_DATASOURCE_URL RUN_E2E=1 \
  E2E_DATABASE_URL="jdbc:postgresql://127.0.0.1:$(port postgres)/geezee_e2e" E2E_DATABASE_PASSWORD="$(secret database-password)" \
  mvn -q test -Dtest="${1:-*E2eTest}" -Dsurefire.failIfNoSpecifiedTests=false
