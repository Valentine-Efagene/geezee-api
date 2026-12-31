#!/usr/bin/env bash
# npm run dev:setup: a demo shop to click through, in its own namespace. Safe to run again, and keeps its data.
source "$(dirname "${BASH_SOURCE[0]}")/dev-lib.sh"
need docker helm curl
require_cluster
installed && exec bash "$K8S/scripts/dev-refresh.sh"
bash "$K8S/scripts/build-images.sh"
build_site
echo "▶ Installing $STACK"
install 1
wait_rollout
seed_dev
show
