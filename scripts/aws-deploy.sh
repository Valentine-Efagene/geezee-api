#!/usr/bin/env bash
# Optional all-in-one: CDK infra + (optionally) Serverless API. Prefer split deploys.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"

DEPLOY_API="${DEPLOY_API:-false}"

usage() {
  cat <<'EOF'
Usage: npm run aws:deploy

Runs CDK infra, then Serverless only when DEPLOY_API=true (default: false).

Prefer:
  npm run aws:deploy:infra              # RDS, media, SSM
  npm run aws:deploy:api                # Lambda only

Environment:
  DEPLOY_API     true — also run Serverless after CDK
  RUN_MIGRATE    passed to aws:deploy:infra
  RUN_SEED       passed to aws:deploy:infra
  STAGE          dev | prod

Examples:
  RUN_MIGRATE=true npm run aws:deploy:infra
  npm run aws:deploy:api
  DEPLOY_API=true npm run aws:deploy
EOF
}

if [[ "${1:-}" == "-h" || "${1:-}" == "--help" ]]; then
  usage
  exit 0
fi

bash "${ROOT}/scripts/aws-deploy-infra.sh"

if [[ "${DEPLOY_API}" == "true" ]]; then
  bash "${ROOT}/scripts/aws-deploy-api.sh"
fi