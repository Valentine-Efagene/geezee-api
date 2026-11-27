#!/usr/bin/env bash
# Deploy Geezee API stacks (Aurora + Lambda) in us-east-1.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
INFRA="${ROOT}/infra/aws"
REGION="us-east-1"

STAGE="${STAGE:-dev}"
CORS_ORIGINS="${CORS_ORIGINS:-${CORS_ORIGIN:-http://localhost:3000}}"
MIGRATE_ALLOW_CIDR="${MIGRATE_ALLOW_CIDR:-}"
RUN_MIGRATE="${RUN_MIGRATE:-false}"
RUN_SEED="${RUN_SEED:-false}"
CDK_APPROVAL="${CDK_APPROVAL:-broadening}"

usage() {
  cat <<'EOF'
Usage: npm run aws:deploy -- [options]   (or: bash scripts/aws-deploy.sh)

Environment:
  STAGE                 dev (default) | prod
  CORS_ORIGINS          Comma-separated origins for API CORS (storefront URL in prod)
  MIGRATE_ALLOW_CIDR    e.g. 203.0.113.10/32 — dev only; opens Postgres for drizzle-kit
  RUN_MIGRATE           true — after deploy, run db:migrate:aws (needs MIGRATE_ALLOW_CIDR on first deploy)
  RUN_SEED              true — after migrate, npm run db:seed (uses DATABASE_URL from secret)
  CDK_APPROVAL          broadening | never (default: broadening)

Examples:
  # First dev deploy + schema migrate (set your IP)
  MIGRATE_ALLOW_CIDR=$(curl -s https://checkip.amazonaws.com)/32 RUN_MIGRATE=true npm run aws:deploy

  # Prod (migrations from CI with known egress / migrateAllowCidr on prod disabled by design)
  STAGE=prod CORS_ORIGINS=https://shop.example npm run aws:deploy
EOF
}

if [[ "${1:-}" == "-h" || "${1:-}" == "--help" ]]; then
  usage
  exit 0
fi

if ! command -v aws >/dev/null 2>&1; then
  echo "error: aws CLI not found" >&2
  exit 1
fi
if ! command -v npx >/dev/null 2>&1; then
  echo "error: npx not found" >&2
  exit 1
fi

ACCOUNT="$(aws sts get-caller-identity --query Account --output text)"
echo "AWS account ${ACCOUNT}, region ${REGION}, stage ${STAGE}"

echo "Building Nest API…"
cd "${ROOT}"
npm run build

echo "Installing CDK app dependencies…"
cd "${INFRA}"
if [[ -f package-lock.json ]]; then
  npm ci
else
  npm install
fi

echo "Bootstrapping CDK (idempotent)…"
npx cdk bootstrap "aws://${ACCOUNT}/${REGION}"

CDK_CONTEXT=(-c "stage=${STAGE}" -c "corsOrigin=${CORS_ORIGINS}")
if [[ -n "${MIGRATE_ALLOW_CIDR}" ]]; then
  CDK_CONTEXT+=(-c "migrateAllowCidr=${MIGRATE_ALLOW_CIDR}")
fi

echo "Deploying GeezeeDb-${STAGE} and GeezeeApi-${STAGE}…"
npx cdk deploy --all \
  "${CDK_CONTEXT[@]}" \
  --require-approval "${CDK_APPROVAL}"

get_output() {
  local stack=$1
  local key=$2
  aws cloudformation describe-stacks \
    --stack-name "${stack}" \
    --region "${REGION}" \
    --query "Stacks[0].Outputs[?OutputKey=='${key}'].OutputValue | [0]" \
    --output text 2>/dev/null || true
}

SECRET_ARN="$(get_output "GeezeeDb-${STAGE}" "SecretArn")"
API_URL="$(get_output "GeezeeApi-${STAGE}" "ApiUrl")"

if [[ "${RUN_MIGRATE}" == "true" ]]; then
  if [[ -z "${SECRET_ARN}" || "${SECRET_ARN}" == "None" ]]; then
    echo "error: SecretArn output missing; cannot migrate" >&2
    exit 1
  fi
  echo "Running Drizzle migrations…"
  cd "${ROOT}"
  STAGE="${STAGE}" DB_SECRET_ARN="${SECRET_ARN}" AWS_REGION="${REGION}" npm run db:migrate:aws
fi

if [[ "${RUN_SEED}" == "true" ]]; then
  if [[ -z "${SECRET_ARN}" || "${SECRET_ARN}" == "None" ]]; then
    echo "error: SecretArn output missing; cannot seed" >&2
    exit 1
  fi
  echo "Seeding catalog (requires TCP to DB; set MIGRATE_ALLOW_CIDR on dev)…"
  cd "${ROOT}"
  DATABASE_URL="$(DB_SECRET_ARN="${SECRET_ARN}" AWS_REGION="${REGION}" npx tsx scripts/aws-print-database-url.ts)"
  export DATABASE_URL DB_DRIVER=postgres
  npm run db:seed
fi

echo ""
echo "Done."
echo "  ApiUrl:     ${API_URL:-<check GeezeeApi-${STAGE} outputs>}"
echo "  SecretArn:  ${SECRET_ARN:-—}"
echo "  Health:     ${API_URL:-}/health"
echo "  Health DB:  ${API_URL:-}/health/db"