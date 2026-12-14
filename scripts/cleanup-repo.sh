#!/usr/bin/env bash
# Remove generated artifacts and optional legacy AWS Serverless stubs from disk.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
STAGE="${STAGE:-prod}"

echo "=== Disk cleanup ==="
rm -rf \
  "${ROOT}/infra/aws/cdk.out" \
  "${ROOT}/build" \
  "${ROOT}/.serverless"

if [[ -x "${ROOT}/mvnw" ]]; then
  (cd "${ROOT}" && ./mvnw -q clean) || true
elif command -v mvn >/dev/null 2>&1; then
  (cd "${ROOT}" && mvn -q clean) || true
fi

if [[ "${TEARDOWN_AWS:-0}" == "1" ]]; then
  echo "=== AWS Serverless remove (stage=${STAGE}) ==="
  npx --yes serverless@4 remove --stage "${STAGE}" || true
fi

echo "Done."