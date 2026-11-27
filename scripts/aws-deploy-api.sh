#!/usr/bin/env bash
# Deploy Nest API via Serverless Framework (Lambda + HTTP API).
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
STAGE="${STAGE:-dev}"
export STAGE
CORS_ORIGINS="${CORS_ORIGINS:-${CORS_ORIGIN:-http://localhost:3000}}"
export CORS_ORIGINS
export SLS_STAGE="${STAGE}"
export CDK_INFRA_STACK="${CDK_INFRA_STACK:-GeezeeDb-${STAGE}}"

cd "${ROOT}"
echo "Building API (stage=${STAGE})…"
npm run build

if [[ "${SKIP_NPM_PRUNE:-false}" != "true" ]]; then
  echo "Pruning devDependencies for Lambda package…"
  npm prune --omit=dev
  restore_deps() {
    echo "Restoring devDependencies…"
    npm ci
  }
  trap restore_deps EXIT
fi

echo "Serverless deploy (stage=${STAGE})…"
npx serverless deploy --stage "${STAGE}"

if [[ "${SKIP_NPM_PRUNE:-false}" != "true" ]]; then
  trap - EXIT
  restore_deps
fi