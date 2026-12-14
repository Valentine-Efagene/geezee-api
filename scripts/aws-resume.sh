#!/usr/bin/env bash
# Start a stopped RDS Postgres instance. Does not redeploy CDK or Serverless.
set -euo pipefail

API_ROOT="$(cd "$(dirname "$0")/.." && pwd)"
REGION="us-east-1"
STAGE="${STAGE:-dev}"
FORCE="${FORCE:-false}"
DB_INSTANCE_ID="${DB_INSTANCE_ID:-geezee-${STAGE}}"
RUN_MIGRATE="${RUN_MIGRATE:-false}"

usage() {
  cat <<'EOF'
Usage: npm run aws:resume

Starts the RDS instance (geezee-{stage}) and waits until it is available.

Environment:
  STAGE          dev (default) | prod
  FORCE          true — required for STAGE=prod
  RUN_MIGRATE    true — run scripts/flyway-migrate-aws.sh after RDS is available

Examples:
  npm run aws:resume
  RUN_MIGRATE=true npm run aws:resume
EOF
}

if [[ "${1:-}" == "-h" || "${1:-}" == "--help" ]]; then
  usage
  exit 0
fi

if [[ "${STAGE}" == "prod" && "${FORCE}" != "true" ]]; then
  echo "error: starting prod RDS via this script requires FORCE=true" >&2
  exit 1
fi

if ! command -v aws >/dev/null 2>&1; then
  echo "error: aws CLI not found" >&2
  exit 1
fi

status="$(aws rds describe-db-instances \
  --region "${REGION}" \
  --db-instance-identifier "${DB_INSTANCE_ID}" \
  --query 'DBInstances[0].DBInstanceStatus' \
  --output text 2>/dev/null || echo "missing")"

case "${status}" in
  missing)
    echo "error: RDS instance ${DB_INSTANCE_ID} not found in ${REGION}" >&2
    exit 1
    ;;
  available)
    echo "RDS ${DB_INSTANCE_ID} is already available (stage=${STAGE})."
    ;;
  starting)
    echo "RDS ${DB_INSTANCE_ID} is already starting (stage=${STAGE})…"
    ;;
  stopped)
    echo "Starting RDS ${DB_INSTANCE_ID} (stage=${STAGE})…"
    aws rds start-db-instance \
      --region "${REGION}" \
      --db-instance-identifier "${DB_INSTANCE_ID}" \
      --output text >/dev/null
    ;;
  *)
    echo "error: RDS ${DB_INSTANCE_ID} is in state \"${status}\"; wait and retry" >&2
    exit 1
    ;;
esac

if [[ "${status}" != "available" ]]; then
  echo "Waiting for RDS to become available (this can take several minutes)…"
  aws rds wait db-instance-available \
    --region "${REGION}" \
    --db-instance-identifier "${DB_INSTANCE_ID}"
  echo "RDS ${DB_INSTANCE_ID} is available."
fi

if [[ "${RUN_MIGRATE}" == "true" ]]; then
  echo "Running AWS migrations (RUN_MIGRATE=true)…"
  export STAGE
  bash "${API_ROOT}/scripts/flyway-migrate-aws.sh"
fi

echo ""
echo "Resume complete. Verify with GET /health/db on your existing API URL."
echo "No Serverless or CDK redeploy is required unless you destroyed infra."