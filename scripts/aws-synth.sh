#!/usr/bin/env bash
# Validate CDK templates locally (requires AWS creds for default VPC lookup).
set -euo pipefail

API_ROOT="$(cd "$(dirname "$0")/.." && pwd)"
INFRA="${API_ROOT}/infra/aws"
STAGE="${STAGE:-dev}"

cd "${INFRA}"
[[ -d node_modules ]] || npm ci

npx cdk synth -c "stage=${STAGE}" "$@"