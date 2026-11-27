#!/usr/bin/env bash
# Tear down Geezee API stacks (Api first, then Db — or cdk --all reverse order).
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
INFRA="${ROOT}/infra/aws"
REGION="us-east-1"

STAGE="${STAGE:-dev}"
FORCE="${FORCE:-false}"
CDK_APPROVAL="${CDK_APPROVAL:-never}"

usage() {
  cat <<'EOF'
Usage: npm run aws:destroy -- [options]

Environment:
  STAGE          dev (default) | prod
  FORCE          true — required for STAGE=prod (destroys Lambda/API only; see below)
  CDK_APPROVAL   never (default)

Behaviour:
  dev  — removes GeezeeApi-* and GeezeeDb-* (Aurora cluster deleted).
  prod — deletionProtection + RETAIN on Aurora; Api stack can be removed but Db stack
         often must be deleted manually in console or with protection disabled first.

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
  echo "error: prod teardown requires FORCE=true (Aurora may be RETAIN/protected)" >&2
  exit 1
fi

cd "${INFRA}"
if [[ ! -d node_modules ]]; then
  npm ci
fi

echo "Destroying stage ${STAGE} in ${REGION}…"
npx cdk destroy --all \
  -c "stage=${STAGE}" \
  --force \
  --require-approval "${CDK_APPROVAL}"

echo ""
if [[ "${STAGE}" == "prod" ]]; then
  echo "If GeezeeDb-prod remains: Aurora may be RETAIN/deletion-protected by design."
  echo "Remove the cluster in RDS console after disabling deletion protection if needed."
else
  echo "All ${STAGE} stacks removed (or nothing was deployed)."
fi