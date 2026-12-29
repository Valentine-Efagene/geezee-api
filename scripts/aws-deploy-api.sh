#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

export STAGE="${STAGE:-prod}"

if [[ "${SKIP_MIGRATE:-false}" != "true" ]]; then
  echo "Flyway migrate (stage=${STAGE}) before Lambda deploy…"
  bash "${ROOT}/scripts/flyway-migrate-aws.sh"
else
  echo "Skipping Flyway (SKIP_MIGRATE=true)…"
fi

if [[ -x ./mvnw ]]; then
  ./mvnw -q clean package -DskipTests
elif command -v mvn >/dev/null 2>&1; then
  mvn -q clean package -DskipTests
else
  echo "Maven not found (brew install maven)" >&2
  exit 1
fi
npx --yes serverless@4 deploy --stage "$STAGE"

if [[ "${STAGE}" == "prod" && "${SKIP_API_DOMAIN:-false}" != "true" ]]; then
  echo ""
  echo "Deploying custom API domain (api.geezeehairs.com)…"
  STAGE="${STAGE}" bash "${ROOT}/scripts/aws-deploy-api-domain.sh"
else
  echo ""
  echo "Deployed geezee-api-${STAGE}. Set NEXT_PUBLIC_API_URL after smoke test:"
  npx --yes serverless@4 info --stage "$STAGE"
fi