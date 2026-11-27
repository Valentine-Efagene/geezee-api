#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OVERLAY="${GEEZEE_K8S_OVERLAY:-infra/k8s/overlays/local}"

kubectl delete -k "${ROOT}/${OVERLAY}" --ignore-not-found