#!/usr/bin/env bash
# Tear down CDK Geezee-{stage} only (RDS, media, SSM). Does not remove Serverless Lambda.
set -euo pipefail

API_ROOT="$(cd "$(dirname "$0")/.." && pwd)"
INFRA="${API_ROOT}/infra/aws"
REGION="us-east-1"

STAGE="${STAGE:-dev}"
FORCE="${FORCE:-false}"
CDK_APPROVAL="${CDK_APPROVAL:-never}"

if [[ "${STAGE}" == "prod" && "${FORCE}" != "true" ]]; then
  echo "error: prod infra teardown requires FORCE=true" >&2
  exit 1
fi

cd "${INFRA}"
[[ -d node_modules ]] || npm ci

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
  aws cloudformation delete-stack --region "${REGION}" --stack-name "${name}"
  aws cloudformation wait stack-delete-complete --region "${REGION}" --stack-name "${name}"
}

if [[ -n "${CDK_INFRA_STACK:-}" ]]; then
  destroy_cdk_stack "${CDK_INFRA_STACK}"
else
  destroy_cdk_stack "Geezee-${STAGE}" || true
  destroy_cdk_stack "GeezeeDb-${STAGE}" || true
fi

echo ""
echo "Infra destroyed for stage=${STAGE}. Serverless API (if any) is still deployed."
echo "Delete orphaned Aurora/RDS instances in the console if CloudFormation RETAIN left them."