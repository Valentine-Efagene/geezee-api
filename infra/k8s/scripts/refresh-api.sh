#!/usr/bin/env bash
# npm run test:refresh-api: puts the current code, and any new migrations, in the running stack. Keeps the data.
source "$(dirname "${BASH_SOURCE[0]}")/lib.sh"
require_stack
bash "$K8S/scripts/build-images.sh"
k rollout restart deployments >/dev/null
wait_rollout
bash "$K8S/scripts/ready.sh"
