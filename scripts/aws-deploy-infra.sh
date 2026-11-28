#!/usr/bin/env bash
# CDK only: RDS Postgres, media, SSM. Does not deploy or change Lambda / Serverless.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
INFRA="${ROOT}/infra/aws"
REGION="us-east-1"

STAGE="${STAGE:-dev}"
export STAGE
CDK_APPROVAL="${CDK_APPROVAL:-broadening}"
RUN_MIGRATE="${RUN_MIGRATE:-false}"
RUN_SEED="${RUN_SEED:-false}"

usage() {
  cat <<'EOF'
Usage: npm run aws:deploy:infra

Environment:
  STAGE          dev (default) | prod
  RUN_MIGRATE    true — run db:migrate:aws after CDK (needs RDS reachable)
  RUN_SEED       true — seed catalog after migrate
  CDK_APPROVAL   broadening | never (default: broadening)

Lambda / HTTP API: deploy separately with npm run aws:deploy:api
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
echo "AWS account ${ACCOUNT}, region ${REGION}, stage ${STAGE} (CDK infra only)"

cd "${INFRA}"
if [[ -f package-lock.json ]]; then
  npm ci
else
  npm install
fi

npx cdk bootstrap "aws://${ACCOUNT}/${REGION}"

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
  -c "stage=${STAGE}" \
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

DB_SECRET_ARN="$(get_output "${CDK_STACK}" "DatabaseSecretArn")"
if [[ -z "${DB_SECRET_ARN}" || "${DB_SECRET_ARN}" == "None" ]]; then
  DB_SECRET_ARN="geezee/${STAGE}/database"
fi

if [[ "${RUN_MIGRATE}" == "true" ]]; then
  echo "Running Drizzle migrations…"
  cd "${ROOT}"
  STAGE="${STAGE}" DATABASE_SECRET_ARN="${DB_SECRET_ARN}" AWS_REGION="${REGION}" npm run db:migrate:aws
fi

if [[ "${RUN_SEED}" == "true" ]]; then
  echo "Seeding catalog…"
  cd "${ROOT}"
  DATABASE_URL="$(STAGE="${STAGE}" DATABASE_SECRET_ARN="${DB_SECRET_ARN}" AWS_REGION="${REGION}" npx tsx scripts/aws-print-database-url.ts)"
  export DATABASE_URL
  npm run db:seed
fi

echo ""
echo "CDK done (stage=${STAGE})."
echo "  Stack:      ${CDK_STACK}"
echo "  DB secret:  ${DB_SECRET_ARN}"
echo "  Lambda:     unchanged — run npm run aws:deploy:api when API config/code changes"