#!/usr/bin/env bash
# API e2e journeys against a throwaway Postgres. Usage: scripts/test-e2e.sh [TestClass]
set -euo pipefail
cd "$(dirname "$0")/.."

PORT="${E2E_PG_PORT:-55435}"
NAME="geezee-api-e2e-$$"
trap 'docker rm -f "$NAME" >/dev/null 2>&1 || true' EXIT

docker run -d --name "$NAME" --tmpfs /var/lib/postgresql/data -p "127.0.0.1:$PORT:5432" \
  -e POSTGRES_USER=geezee -e POSTGRES_PASSWORD=geezee -e POSTGRES_DB=geezee_e2e postgres:16-alpine >/dev/null
for _ in $(seq 1 60); do
  # TCP, not the socket: the image's first-boot server only listens on the socket.
  docker exec "$NAME" pg_isready -q -h 127.0.0.1 -U geezee -d geezee_e2e && break
  sleep 0.5
done

# A DATABASE_URL in the shell would win over the test database.
env -u DATABASE_URL -u SPRING_DATASOURCE_URL RUN_E2E=1 \
  E2E_DATABASE_URL="jdbc:postgresql://127.0.0.1:$PORT/geezee_e2e" \
  mvn -q test -Dtest="${1:-*E2eTest}" -Dsurefire.failIfNoSpecifiedTests=false
