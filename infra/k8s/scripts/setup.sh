#!/usr/bin/env bash
# npm run test:setup: builds, installs, migrates and seeds the test stack. TEST_SLOTS sets how many shops (3).
source "$(dirname "${BASH_SOURCE[0]}")/lib.sh"
need docker helm curl
require_cluster
bash "$K8S/scripts/build-images.sh"
echo "▶ Installing $STACK"
installed && existed=1 || existed=0
install "${TEST_SLOTS:-3}"
[[ $existed == 0 ]] || k rollout restart deployments >/dev/null   # the images keep their names, so Helm sees no change
wait_rollout
seed
bash "$K8S/scripts/ready.sh"
