#!/usr/bin/env bash
# Builds the API from the current code, and the stand-ins. Quick when nothing changed.
source "$(dirname "${BASH_SOURCE[0]}")/lib.sh"
need docker
docker info >/dev/null 2>&1 || die "Docker is not running"

# The builder that stores images where the cluster finds them, whichever one `docker buildx use` last picked.
build() { docker buildx build --builder "$(docker context show)" --load --quiet --label geezee-test=1 "$@" >/dev/null; }
echo "▶ Building the API and stand-ins"
build -t geezee-stand-ins:test "$K8S/stand-ins"
build -t geezee-api:test -f "$K8S/docker/api.Dockerfile" "$API_ROOT"
# Each build leaves the image it replaced behind.
docker image prune -f --filter label=geezee-test=1 >/dev/null
