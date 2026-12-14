#!/usr/bin/env bash
# Run Flyway against RDS using credentials from Secrets Manager (Spring/Flyway — no Node).
set -euo pipefail

API_ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "${API_ROOT}"

REGION="${AWS_REGION:-us-east-1}"
STAGE="${STAGE:-prod}"
SECRET_ID="${DATABASE_SECRET_ARN:-geezee/${STAGE}/database}"

if ! command -v aws >/dev/null 2>&1; then
  echo "error: aws CLI required" >&2
  exit 1
fi
if ! command -v jq >/dev/null 2>&1; then
  echo "error: jq required" >&2
  exit 1
fi

RAW="$(aws secretsmanager get-secret-value --secret-id "${SECRET_ID}" --region "${REGION}" --query SecretString --output text)"
if [[ -z "${RAW}" || "${RAW}" == "None" ]]; then
  echo "error: empty secret ${SECRET_ID}" >&2
  exit 1
fi

if [[ "${RAW}" == postgresql://* || "${RAW}" == postgres://* ]]; then
  JDBC_URL="${RAW/postgresql:\/\//jdbc:postgresql:\/\/}"
  JDBC_URL="${JDBC_URL/postgres:\/\//jdbc:postgresql:\/\/}"
else
  USER="$(echo "${RAW}" | jq -r '.username // empty')"
  PASS="$(echo "${RAW}" | jq -r '.password // empty')"
  HOST="$(echo "${RAW}" | jq -r '.host // empty')"
  PORT="$(echo "${RAW}" | jq -r '.port // 5432')"
  DB="$(echo "${RAW}" | jq -r '.dbname // "geezee"')"
  if [[ -z "${USER}" || -z "${PASS}" || -z "${HOST}" ]]; then
    echo "error: secret must be a Postgres URL or JSON with username/password/host" >&2
    exit 1
  fi
  JDBC_URL="jdbc:postgresql://${HOST}:${PORT}/${DB}?sslmode=require"
  export FLYWAY_USER="${USER}"
  export FLYWAY_PASSWORD="${PASS}"
fi

MVN=(mvn -q)
if [[ -x ./mvnw ]]; then
  MVN=(./mvnw -q)
fi

echo "Flyway migrate (stage=${STAGE}, secret=${SECRET_ID})…"

if [[ "${FLYWAY_BASELINE:-}" == "true" ]]; then
  BASELINE_VER="${FLYWAY_BASELINE_VERSION:-9}"
  echo "Baselining existing DB at version ${BASELINE_VER} (one-time after Drizzle → Flyway)…"
  "${MVN[@]}" flyway:baseline \
    -Dflyway.url="${JDBC_URL}" \
    -Dflyway.baselineVersion="${BASELINE_VER}" \
    ${FLYWAY_USER:+-Dflyway.user="${FLYWAY_USER}"} \
    ${FLYWAY_PASSWORD:+-Dflyway.password="${FLYWAY_PASSWORD}"}
fi

"${MVN[@]}" flyway:migrate \
  -Dflyway.url="${JDBC_URL}" \
  ${FLYWAY_USER:+-Dflyway.user="${FLYWAY_USER}"} \
  ${FLYWAY_PASSWORD:+-Dflyway.password="${FLYWAY_PASSWORD}"}

echo "Flyway done."