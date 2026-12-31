#!/usr/bin/env bash
# Shared by the scripts here. Sourcing it stops unless kubectl points at a cluster these scripts may change.
set -euo pipefail

K8S="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
API_ROOT="$(cd "$K8S/../.." && pwd)"
STACK="${GEEZEE_STACK:-geezee-test}"   # The Helm release and its namespace. Nothing outside it is ever touched.
CHART="$K8S/helm/geezee-test"
VALUES="$CHART/values.yaml"
case "$STACK" in geezee-test) ;; geezee-dev) VALUES="$CHART/values-dev.yaml";; *) echo "❌ Unknown stack: $STACK" >&2; exit 1;; esac
RUNNER_MARKER="${GEEZEE_RUNNER_MARKER:-/etc/geezee-test-runner}"

die() { echo "❌ $*" >&2; exit 1; }
need() { local c; for c in "$@"; do command -v "$c" >/dev/null 2>&1 || die "Missing command: $c"; done; }

# These scripts drop databases and delete a namespace, so any other cluster is refused. The spot runner's own cluster
# is accepted only on the runner, which has the marker file.
need kubectl
CONTEXT="$(kubectl config current-context 2>/dev/null || true)"
case "$CONTEXT" in
  docker-desktop) ;;
  geezee-runner) [[ "$(uname)" == Linux && -f "$RUNNER_MARKER" ]] || die "The geezee-runner cluster can only be used on the spot runner. Nothing was changed.";;
  *) die "kubectl points at '${CONTEXT:-nothing}', not docker-desktop. Nothing was changed. Run: kubectl config use-context docker-desktop";;
esac

# Over WebSockets, kubectl exec sometimes discards output ("Unknown stream id 1").
export KUBECTL_REMOTE_COMMAND_WEBSOCKETS=false

# Every call names the cluster, so switching context while a script runs cannot redirect it.
k() { kubectl --context "$CONTEXT" -n "$STACK" "$@"; }
h() { helm --kube-context "$CONTEXT" -n "$STACK" "$@"; }

require_cluster() { kubectl --context "$CONTEXT" get --raw /readyz --request-timeout=10s >/dev/null 2>&1 || die "Kubernetes is not running. Turn it on in Docker Desktop → Settings → Kubernetes."; }
installed() { k get statefulset postgres >/dev/null 2>&1; }
require_stack() { require_cluster; installed || die "The test stack is not installed. Run: npm run test:setup"; }

# How many slots are installed.
slots() { k get deployments -l app.kubernetes.io/component=api -o name | wc -l | tr -d ' '; }
databases() { local i; for ((i = 0; i < $(slots); i++)); do database "$i"; done; }
database() { [[ "$1" == 0 ]] && echo geezee_uat || echo "geezee_uat_$1"; }
port() { awk -v name="$1:" '/^hostPorts:/ {on=1; next} /^[^ ]/ {on=0} on && $1 == name {print $2}' "$VALUES"; }
psql_in() { local db="$1"; shift; k exec -i postgres-0 -- env PGOPTIONS=--client-min-messages=warning psql -U geezee -d "$db" -qAt -v ON_ERROR_STOP=1 "$@"; }
secret() { k get secret geezee-test -o "jsonpath={.data.$1}" | base64 --decode; }

install() { # slots
  h upgrade --install "$STACK" "$CHART" -f "$VALUES" --create-namespace --set "slots=$1" >/dev/null
}
restart_apis() { k rollout restart deployments -l app.kubernetes.io/component=api >/dev/null; }
wait_rollout() {
  k rollout status statefulset/postgres --timeout=3m >/dev/null || return 1
  local d
  for d in $(k get deployments -o name); do
    k rollout status "$d" --timeout=5m >/dev/null || { k get pods; k logs "$d" --all-containers --tail=30; die "$d did not start"; }
  done
}
seed() { local db; for db in $(databases); do psql_in "$db" < "$K8S/seed.sql"; done; }
