#!/usr/bin/env bash
# Tear down Geezee API (Serverless) then CDK Db stack.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
INFRA="${ROOT}/infra/aws"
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
  3. Geezee-* CDK destroy (shared infra)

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

cd "${ROOT}"
echo "Removing Serverless stack (geezee-api, stage=${STAGE})…"
npx serverless remove --stage "${STAGE}" 2>/dev/null || true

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

CDK_STACK="${CDK_INFRA_STACK:-GeezeeDb-${STAGE}}"
echo "Destroying CDK infra ${CDK_STACK}…"
npx cdk destroy "${CDK_STACK}" \
  -c "stage=${STAGE}" \
  --force \
  --require-approval "${CDK_APPROVAL}"

echo ""
if [[ "${STAGE}" == "prod" ]]; then
  echo "If Geezee-prod remains: Aurora may be RETAIN/deletion-protected by design."
else
  echo "Stage ${STAGE}: Serverless API removed and ${CDK_STACK} destroyed (or was absent)."
fi