#!/usr/bin/env bash
# Route53 + ACM + API Gateway mapping: https://api.geezeehairs.com → Serverless HTTP API.
set -euo pipefail

API_ROOT="$(cd "$(dirname "$0")/.." && pwd)"
INFRA="${API_ROOT}/infra/aws"
REGION="us-east-1"

STAGE="${STAGE:-prod}"
export STAGE
CDK_APPROVAL="${CDK_APPROVAL:-broadening}"
APEX_DOMAIN="${API_APEX_DOMAIN:-geezeehairs.com}"

usage() {
  cat <<'EOF'
Usage: npm run aws:deploy:api-domain

Maps api.<apex> to the deployed Serverless HTTP API (prod by default).

Environment:
  STAGE            prod (default)
  HTTP_API_ID      optional — skip Serverless lookup when set
  API_APEX_DOMAIN  geezeehairs.com (default)
  CDK_APPROVAL     broadening | never

Requires: Serverless stack already deployed (npm run aws:deploy:api).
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

resolve_http_api_id() {
  if [[ -n "${HTTP_API_ID:-}" ]]; then
    echo "$HTTP_API_ID"
    return
  fi
  local endpoint
  endpoint="$(
    cd "$API_ROOT"
    npx --yes serverless@4 info --stage "$STAGE" 2>/dev/null \
      | sed -n 's/^endpoint: ANY - //p' \
      | tr -d '[:space:]'
  )"
  if [[ -z "$endpoint" ]]; then
    echo "error: could not read HTTP API endpoint — deploy API first (npm run aws:deploy:api)" >&2
    exit 1
  fi
  local host="${endpoint#https://}"
  host="${host#http://}"
  echo "${host%%.*}"
}

HTTP_API_ID="$(resolve_http_api_id)"
ACCOUNT="$(aws sts get-caller-identity --query Account --output text)"
STACK="GeezeeApiDomain-${STAGE}"

echo "AWS account ${ACCOUNT}, region ${REGION}, stage ${STAGE}"
echo "HTTP API id: ${HTTP_API_ID} → https://api.${APEX_DOMAIN}"

cd "${INFRA}"
if [[ -f package-lock.json ]]; then
  npm ci
else
  npm install
fi

npx cdk bootstrap "aws://${ACCOUNT}/${REGION}" >/dev/null 2>&1 || true

npx cdk deploy "${STACK}" \
  -c "stage=${STAGE}" \
  -c "httpApiId=${HTTP_API_ID}" \
  -c "apiApexDomain=${APEX_DOMAIN}" \
  --require-approval "${CDK_APPROVAL}"

echo ""
echo "Custom API domain deployed."
echo "  NEXT_PUBLIC_API_URL=https://api.${APEX_DOMAIN}"
echo "  Paystack webhook:         https://api.${APEX_DOMAIN}/webhooks/paystack"
echo "Update Amplify env vars and Paystack, then smoke-test GET https://api.${APEX_DOMAIN}/health"