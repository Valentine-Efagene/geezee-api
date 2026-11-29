#!/usr/bin/env bash
# Stop RDS Postgres only (save compute). CDK, SSM, Secrets Manager, and Serverless stay up.
set -euo pipefail

REGION="us-east-1"
STAGE="${STAGE:-dev}"
FORCE="${FORCE:-false}"
DB_INSTANCE_ID="${DB_INSTANCE_ID:-geezee-${STAGE}}"

usage() {
  cat <<'EOF'
Usage: npm run aws:pause

Stops the RDS instance (geezee-{stage}) to pause database compute billing.
Does not remove Lambda, HTTP API, CDK stacks, or SSM parameters.

Environment:
  STAGE    dev (default) | prod
  FORCE    true — required for STAGE=prod

While stopped:
  - /health/db and DB-backed routes fail until npm run aws:resume
  - Paystack webhooks still return 200 but cannot persist until DB is back
  - AWS auto-starts a stopped instance after at most 7 days

Examples:
  npm run aws:pause
  STAGE=prod FORCE=true npm run aws:pause
EOF
}

if [[ "${1:-}" == "-h" || "${1:-}" == "--help" ]]; then
  usage
  exit 0
fi

if [[ "${STAGE}" == "prod" && "${FORCE}" != "true" ]]; then
  echo "error: stopping prod RDS requires FORCE=true" >&2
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
  stopped)
    echo "RDS ${DB_INSTANCE_ID} is already stopped (stage=${STAGE})."
    exit 0
    ;;
  stopping)
    echo "RDS ${DB_INSTANCE_ID} is already stopping (stage=${STAGE})."
    exit 0
    ;;
  available)
    echo "Stopping RDS ${DB_INSTANCE_ID} (stage=${STAGE})…"
    aws rds stop-db-instance \
      --region "${REGION}" \
      --db-instance-identifier "${DB_INSTANCE_ID}" \
      --output text >/dev/null
    echo ""
    echo "Paused: instance compute billing stops; storage and backups still accrue."
    echo "CDK stack, SSM, Secrets Manager, and Serverless API are unchanged."
    echo "Resume with: npm run aws:resume"
    ;;
  *)
    echo "error: RDS ${DB_INSTANCE_ID} is in state \"${status}\"; cannot stop safely" >&2
    exit 1
    ;;
esac