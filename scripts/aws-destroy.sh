#!/usr/bin/env bash
# Tear down Geezee API (Serverless) then CDK infra stacks (Geezee-*, legacy GeezeeDb-*, GeezeeEmail-dev).
set -euo pipefail

API_ROOT="$(cd "$(dirname "$0")/.." && pwd)"
INFRA="${API_ROOT}/infra/aws"
REGION="us-east-1"

STAGE="${STAGE:-dev}"
export STAGE
FORCE="${FORCE:-false}"
CDK_APPROVAL="${CDK_APPROVAL:-never}"

usage() {
  cat <<'EOF'
Usage: npm run aws:destroy -- [options]

Environment:
  STAGE          dev (default) | prod
  FORCE          true — required for STAGE=prod
  CDK_APPROVAL   never (default)

Order:
  1. serverless remove (Lambda + HTTP API from Serverless)
  2. Legacy GeezeeApi-* CDK stack destroy if it still exists
  3. GeezeeEmail-dev (if present)
  4. Geezee-{stage} and legacy GeezeeDb-{stage} (shared infra)

Examples:
  npm run aws:destroy
  STAGE=prod FORCE=true npm run aws:destroy
EOF
}

if [[ "${1:-}" == "-h" || "${1:-}" == "--help" ]]; then
  usage
  exit 0
fi

if [[ "${STAGE}" == "prod" && "${FORCE}" != "true" ]]; then
  echo "error: prod teardown requires FORCE=true" >&2
  exit 1
fi

echo "Removing Serverless API (stage=${STAGE})…"
(cd "${API_ROOT}" && npx --yes serverless@4 remove --stage "${STAGE}") 2>/dev/null || true

cd "${INFRA}"
[[ -d node_modules ]] || npm ci

echo "Destroying legacy CDK API stack if present (Lambda must be Serverless-only)…"
aws cloudformation delete-stack \
  --region "${REGION}" \
  --stack-name "GeezeeApi-${STAGE}" 2>/dev/null || true
aws cloudformation wait stack-delete-complete \
  --region "${REGION}" \
  --stack-name "GeezeeApi-${STAGE}" 2>/dev/null || true
npx cdk destroy "GeezeeApi-${STAGE}" \
  -c "stage=${STAGE}" \
  --force \
  --require-approval "${CDK_APPROVAL}" 2>/dev/null || true

stack_exists() {
  aws cloudformation describe-stacks \
    --region "${REGION}" \
    --stack-name "$1" \
    --query 'Stacks[0].StackStatus' \
    --output text 2>/dev/null || echo ""
}

destroy_cdk_stack() {
  local name=$1
  local status
  status="$(stack_exists "${name}")"
  if [[ -z "${status}" || "${status}" == "DELETE_COMPLETE" ]]; then
    echo "Skip ${name} (not present)."
    return 0
  fi
  echo "Destroying CDK stack ${name} (status=${status})…"
  if npx cdk destroy "${name}" \
    -c "stage=${STAGE}" \
    --force \
    --require-approval "${CDK_APPROVAL}" 2>/dev/null; then
    return 0
  fi
  echo "cdk destroy failed for ${name}; using CloudFormation delete-stack…"
  aws cloudformation delete-stack --region "${REGION}" --stack-name "${name}"
  aws cloudformation wait stack-delete-complete --region "${REGION}" --stack-name "${name}"
}

if [[ "${STAGE}" == "dev" ]]; then
  destroy_cdk_stack "GeezeeEmail-dev" || true
fi

if [[ -n "${CDK_INFRA_STACK:-}" ]]; then
  destroy_cdk_stack "${CDK_INFRA_STACK}"
else
  destroy_cdk_stack "Geezee-${STAGE}" || true
  destroy_cdk_stack "GeezeeDb-${STAGE}" || true
fi

echo ""
if [[ "${STAGE}" == "prod" ]]; then
  echo "Delete legacy RDS Aurora clusters manually if they remain from an older deploy."
else
  echo "Stage ${STAGE}: Serverless API removed; CDK infra stacks destroyed (or were absent)."
fi