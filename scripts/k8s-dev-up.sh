#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
IMAGE="${GEEZEE_API_IMAGE:-geezee-api:local}"
OVERLAY="${GEEZEE_K8S_OVERLAY:-infra/k8s/overlays/local}"
export GEEZEE_PG_HOST_PORT="${GEEZEE_PG_HOST_PORT:-5435}"

if kubectl config get-contexts -o name 2>/dev/null | grep -qx "docker-desktop"; then
  if [ "$(kubectl config current-context 2>/dev/null)" != "docker-desktop" ]; then
    echo "Switching kubectl context to docker-desktop…"
    kubectl config use-context docker-desktop
  fi
fi

if ! kubectl cluster-info >/dev/null 2>&1; then
  echo "No Kubernetes cluster reachable."
  echo "Enable Kubernetes in Docker Desktop and wait until it shows Running."
  echo "If you use kind/minikube instead, run: kubectl config use-context <your-context>"
  exit 1
fi

bash "${ROOT}/scripts/k8s-render-local-overlay.sh"

echo "Starting local Postgres (Docker Compose, persistent volume, host :${GEEZEE_PG_HOST_PORT})…"
docker compose -f "${ROOT}/docker-compose.yml" up -d postgres
for i in $(seq 1 45); do
  if docker compose -f "${ROOT}/docker-compose.yml" exec -T postgres pg_isready -U geezee -d geezee >/dev/null 2>&1; then
    break
  fi
  if [ "$i" -eq 45 ]; then
    echo "Postgres did not become ready in time."
    exit 1
  fi
  sleep 2
done

echo "Building API image ${IMAGE} (production Nest target, not Lambda)…"
docker build -f "${ROOT}/Dockerfile" --target production -t "${IMAGE}" "${ROOT}"

echo "Applying ${OVERLAY}…"
kubectl delete deployment,service -n geezee postgres --ignore-not-found 2>/dev/null || true
kubectl apply -k "${ROOT}/${OVERLAY}"

kubectl rollout status deployment/geezee-api -n geezee --timeout=300s

echo ""
echo "API is up (Postgres: docker compose on host :${GEEZEE_PG_HOST_PORT})."
echo "  Forward:   kubectl port-forward -n geezee svc/geezee-api 30001:80"
echo "  Health:    curl -s http://localhost:30001/health"
echo "  OpenAPI:   http://localhost:30001/docs   (JSON: /docs/openapi.json)"
echo "  Web env:   NEXT_PUBLIC_API_URL=http://localhost:30001"
echo "  DB only:   npm run dev:db (in api repo; Postgres keeps running after k8s:down)"