#!/usr/bin/env bash
# npm run dev:down: removes geezee-dev and its data. Nothing else in the cluster is touched.
source "$(dirname "${BASH_SOURCE[0]}")/dev-lib.sh"
exec bash "$K8S/scripts/down.sh"
