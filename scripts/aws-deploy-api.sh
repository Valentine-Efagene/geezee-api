#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

export STAGE="${STAGE:-prod}"

if [[ -x ./mvnw ]]; then
  ./mvnw -q clean package -DskipTests
elif command -v mvn >/dev/null 2>&1; then
  mvn -q clean package -DskipTests
else
  echo "Maven not found (brew install maven)" >&2
  exit 1
fi
npx --yes serverless@4 deploy --stage "$STAGE"
echo ""
echo "Deployed geezee-api-${STAGE}. Set NEXT_PUBLIC_API_URL to the HTTP API URL below after smoke test:"
npx --yes serverless@4 info --stage "$STAGE"