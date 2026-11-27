#!/usr/bin/env bash
# Writes infra/k8s/overlays/local/.generated/* from templates + GEEZEE_PG_HOST_PORT.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OVERLAY="${ROOT}/infra/k8s/overlays/local"
TEMPLATES="${OVERLAY}/templates"
OUT="${OVERLAY}/.generated"

PG_HOST_PORT="${GEEZEE_PG_HOST_PORT:-5435}"
if ! [[ "$PG_HOST_PORT" =~ ^[0-9]+$ ]] || [ "$PG_HOST_PORT" -lt 1 ] || [ "$PG_HOST_PORT" -gt 65535 ]; then
  echo "GEEZEE_PG_HOST_PORT must be a valid TCP port (got: ${PG_HOST_PORT})"
  exit 1
fi

export GEEZEE_PG_HOST_PORT="$PG_HOST_PORT"
mkdir -p "${OUT}"

for name in api-secret-patch.yaml api-wait-db-patch.yaml; do
  envsubst '${GEEZEE_PG_HOST_PORT}' < "${TEMPLATES}/${name}" > "${OUT}/${name}"
done