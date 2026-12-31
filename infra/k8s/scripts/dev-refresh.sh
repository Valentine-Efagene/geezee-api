#!/usr/bin/env bash
# npm run dev:refresh: puts the current API and site code, and new migrations, in the dev stack. Keeps the data.
source "$(dirname "${BASH_SOURCE[0]}")/dev-lib.sh"
need docker helm curl
require_cluster
installed || die "The dev stack is not installed. Run: npm run dev:setup"
before="$(docker image inspect -f '{{.Id}}' geezee-stand-ins:test 2>/dev/null || true)"
bash "$K8S/scripts/build-images.sh"
build_site
install 1
# The stand-ins remember payments in memory, so they only restart when their code changed.
restart="api-0 site"
[[ "$(docker image inspect -f '{{.Id}}' geezee-stand-ins:test)" == "$before" ]] || restart="$restart stand-ins-0"
for d in $restart; do k rollout restart "deployment/$d" >/dev/null; done
wait_rollout
seed_dev
show
