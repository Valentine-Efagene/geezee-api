#!/usr/bin/env bash
# CDK only: RDS Postgres, media, SSM. Does not deploy or change Lambda / Serverless.
set -euo pipefail

API_ROOT="$(cd "$(dirname "$0")/.." && pwd)"
INFRA="${API_ROOT}/infra/aws"
REGION="us-east-1"

STAGE="${STAGE:-prod}"
export STAGE
CDK_APPROVAL="${CDK_APPROVAL:-broadening}"
RUN_MIGRATE="${RUN_MIGRATE:-false}"

usage() {
  cat <<'EOF'
Usage: npm run aws:deploy:infra

Environment:
  STAGE          prod (default) | dev (creates paid dev RDS — avoid unless intended)
  RUN_MIGRATE    true — run scripts/flyway-migrate-aws.sh after CDK (needs RDS reachable)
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
if [[ "${STAGE}" == "prod" ]]; then
  CDK_DEPLOY_TARGETS+=("GeezeeEmail-dev")
fi

echo "Deploying CDK (${CDK_DEPLOY_TARGETS[@]})…"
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
  STAGE="${STAGE}" DATABASE_SECRET_ARN="${DB_SECRET_ARN}" AWS_REGION="${REGION}" \
    bash "${API_ROOT}/scripts/flyway-migrate-aws.sh"
fi

echo ""
echo "CDK done (stage=${STAGE})."
echo "  Stack:      ${CDK_STACK}"
echo "  DB secret:  ${DB_SECRET_ARN}"
echo "  Lambda:     unchanged — run npm run aws:deploy:api when API config/code changes"