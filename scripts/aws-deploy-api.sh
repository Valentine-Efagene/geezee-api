#!/usr/bin/env bash
# Deploy Nest API via Serverless Framework (Lambda + HTTP API).
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
STAGE="${STAGE:-dev}"
export STAGE
export SLS_STAGE="${STAGE}"

cd "${ROOT}"
echo "Building API (stage=${STAGE})…"
# Incremental tsbuildinfo can leave a truncated dist/db/schema.js after large schema edits.
rm -f tsconfig.build.tsbuildinfo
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
SLS_DEPLOY_ARGS=(--stage "${STAGE}")
if [[ "${SLS_FORCE_DEPLOY:-false}" == "true" ]]; then
  SLS_DEPLOY_ARGS+=(--force)
fi
npx serverless deploy "${SLS_DEPLOY_ARGS[@]}"

if [[ "${SKIP_NPM_PRUNE:-false}" != "true" ]]; then
  trap - EXIT
  restore_deps
fi