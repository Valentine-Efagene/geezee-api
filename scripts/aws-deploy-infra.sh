#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
export DEPLOY_API=false
exec bash "${ROOT}/scripts/aws-deploy.sh" "$@"