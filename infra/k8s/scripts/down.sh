#!/usr/bin/env bash
# npm run test:down: removes geezee-test and its data. Nothing else in the cluster is touched.
source "$(dirname "${BASH_SOURCE[0]}")/lib.sh"
need helm
require_cluster
h uninstall "$STACK" --ignore-not-found >/dev/null
kubectl --context "$CONTEXT" delete namespace "$STACK" --ignore-not-found --timeout=3m
echo "✅ $STACK is gone"
