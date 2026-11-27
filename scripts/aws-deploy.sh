#!/usr/bin/env bash
# Deploy Geezee: CDK infra (Aurora + secrets) + Serverless API.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
INFRA="${ROOT}/infra/aws"
REGION="us-east-1"

STAGE="${STAGE:-dev}"
export STAGE
CORS_ORIGINS="${CORS_ORIGINS:-${CORS_ORIGIN:-http://localhost:3000}}"
export CORS_ORIGINS
MIGRATE_ALLOW_CIDR="${MIGRATE_ALLOW_CIDR:-}"
export MIGRATE_ALLOW_CIDR
CDK_SKIP_OPERATOR_IP="${CDK_SKIP_OPERATOR_IP:-}"
export CDK_SKIP_OPERATOR_IP
RUN_MIGRATE="${RUN_MIGRATE:-false}"
RUN_SEED="${RUN_SEED:-false}"
CDK_APPROVAL="${CDK_APPROVAL:-broadening}"
DEPLOY_API="${DEPLOY_API:-true}"

usage() {
  cat <<'EOF'
Usage: npm run aws:deploy -- [options]   (or: bash scripts/aws-deploy.sh)

Environment:
  STAGE                 dev (default) | prod
  CORS_ORIGINS          Comma-separated origins (Serverless HTTP API CORS)
  MIGRATE_ALLOW_CIDR    Optional override — dev CDK auto-detects your IP via checkip.amazonaws.com
  CDK_SKIP_OPERATOR_IP  true — dev deploy without opening Postgres to your IP
  RUN_MIGRATE           true — after deploy, run db:migrate:aws
  RUN_SEED              true — after migrate, npm run db:seed
  DEPLOY_API            true (default) — run Serverless deploy after CDK
  CDK_APPROVAL          broadening | never (default: broadening)

Split deploys:
  npm run aws:deploy:infra   # CDK Geezee-{stage} only
  npm run aws:deploy:api     # Serverless Lambda + HTTP API

Examples:
  RUN_MIGRATE=true npm run aws:deploy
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

ACCOUNT="$(aws sts get-caller-identity --query Account --output text)"
echo "AWS account ${ACCOUNT}, region ${REGION}, stage ${STAGE}"

echo "Installing CDK app dependencies…"
cd "${INFRA}"
if [[ -f package-lock.json ]]; then
  npm ci
else
  npm install
fi

echo "Bootstrapping CDK (idempotent)…"
npx cdk bootstrap "aws://${ACCOUNT}/${REGION}"

CDK_CONTEXT=(-c "stage=${STAGE}")

CDK_STACK="${CDK_INFRA_STACK:-Geezee-${STAGE}}"
if [[ "${CDK_STACK}" == "GeezeeDb-${STAGE}" ]]; then
  echo "warn: CDK_INFRA_STACK=GeezeeDb-${STAGE} is legacy; using Geezee-${STAGE}" >&2
  CDK_STACK="Geezee-${STAGE}"
fi
CDK_DEPLOY_TARGETS=("${CDK_STACK}")
if [[ "${STAGE}" == "dev" ]]; then
  CDK_DEPLOY_TARGETS+=("GeezeeEmail-dev")
fi
echo "Deploying CDK (${CDK_DEPLOY_TARGETS[*]})…"
npx cdk deploy "${CDK_DEPLOY_TARGETS[@]}" \
  "${CDK_CONTEXT[@]}" \
  --require-approval "${CDK_APPROVAL}"

if [[ "${DEPLOY_API}" == "true" ]]; then
  export CDK_INFRA_STACK="${CDK_STACK}"
  bash "${ROOT}/scripts/aws-deploy-api.sh"
fi

get_output() {
  local stack=$1
  local key=$2
  aws cloudformation describe-stacks \
    --stack-name "${stack}" \
    --region "${REGION}" \
    --query "Stacks[0].Outputs[?OutputKey=='${key}'].OutputValue | [0]" \
    --output text 2>/dev/null || true
}

SECRET_ARN="$(get_output "${CDK_STACK}" "SecretArn")"
API_URL=""
if [[ "${DEPLOY_API}" == "true" ]]; then
  API_URL="$(cd "${ROOT}" && npx serverless info --stage "${STAGE}" 2>/dev/null | grep -Eo 'https://[a-zA-Z0-9./?=_-]+' | /usr/bin/head -n 1 || true)"
fi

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
  echo "Seeding catalog…"
  cd "${ROOT}"
  DATABASE_URL="$(DB_SECRET_ARN="${SECRET_ARN}" AWS_REGION="${REGION}" npx tsx scripts/aws-print-database-url.ts)"
  export DATABASE_URL DB_DRIVER=postgres
  npm run db:seed
fi

echo ""
echo "Done (stage=${STAGE})."
echo "  Infra:      ${CDK_STACK}"
echo "  API:        Serverless geezee-api-${STAGE}"
echo "  ApiUrl:     ${API_URL:-run: npx serverless info --stage ${STAGE}}"
echo "  SecretArn:  ${SECRET_ARN:-—}"
echo "  Health:     ${API_URL:-}/health/live"
echo "  Swagger:    ${API_URL:-}/docs"