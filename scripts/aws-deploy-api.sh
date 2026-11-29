#!/usr/bin/env bash
# Deploy Nest API via Serverless Framework (Lambda + HTTP API).
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
STAGE="${STAGE:-dev}"
export STAGE
export SLS_STAGE="${STAGE}"

cd "${ROOT}"
echo "Building API (stage=${STAGE})…"
# Incremental builds can ship stale dist (e.g. removed modules still imported in old .js).
rm -rf dist
rm -f tsconfig.build.tsbuildinfo tsconfig.tsbuildinfo
npm run build
if grep -rq "aurora-retry" dist/ 2>/dev/null; then
  echo "error: stale build still references removed aurora-retry (stop nest --watch, rm -rf dist, rebuild)" >&2
  exit 1
fi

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
rm -rf .serverless
SLS_STAGE_ARGS=(--stage "${STAGE}")
SLS_DEPLOY_ARGS=("${SLS_STAGE_ARGS[@]}")
if [[ "${SLS_FORCE_DEPLOY:-false}" == "true" ]]; then
  SLS_DEPLOY_ARGS+=(--force)
fi
npx serverless package "${SLS_STAGE_ARGS[@]}"
if grep -rq "aurora-retry" dist/ 2>/dev/null; then
  echo "error: stale build still references removed aurora-retry" >&2
  exit 1
fi
if unzip -l .serverless/geezee-api.zip 2>/dev/null | grep -q "aurora-retry"; then
  echo "error: Lambda package still contains aurora-retry artifacts" >&2
  exit 1
fi
npx serverless deploy "${SLS_DEPLOY_ARGS[@]}" --package .serverless

if [[ "${SKIP_NPM_PRUNE:-false}" != "true" ]]; then
  trap - EXIT
  restore_deps
fi