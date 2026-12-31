#!/usr/bin/env bash
# Shared by the dev:* scripts: the same helpers as the test stack, pointed at geezee-dev.
export GEEZEE_STACK=geezee-dev
source "$(dirname "${BASH_SOURCE[0]}")/lib.sh"
[[ "$CONTEXT" == docker-desktop ]] || die "The dev stack only runs on docker-desktop. Nothing was changed."
WEB_ROOT="${GEEZEE_WEB_DIR:-$API_ROOT/../web}"

build_site() { # reads products from the running API, as the live build does
  [[ -f "$WEB_ROOT/package.json" ]] || die "The site is not at $WEB_ROOT. Set GEEZEE_WEB_DIR."
  echo "▶ Building the site (a few minutes the first time)"
  docker buildx build --builder "$(docker context show)" --load --quiet --label geezee-test=1 -t geezee-site:dev \
    --build-arg "NEXT_PUBLIC_API_URL=http://localhost:$(port api)" --build-arg "NEXT_PUBLIC_SITE_URL=http://localhost:$(port site)" \
    -f "$K8S/docker/site.Dockerfile" "$WEB_ROOT" >/dev/null
}
seed_dev() { seed; psql_in geezee_uat < "$K8S/seed-dev.sql"; }
answers() { # name, url
  local i; for i in $(seq 60); do curl -sf -m 5 -o /dev/null "$2" && { echo "✅ $1  $2"; return; }; sleep 1; done
  k get pods; die "$1 does not answer at $2"
}
show() {
  answers "Site    " "http://localhost:$(port site)/shop"
  answers "API     " "http://localhost:$(port api)/health/ready"
  answers "Emails  " "http://localhost:$(port standIns)/inbox/owner@geezee.test"
  echo "Sign-in details for the demo owner and shopper are in infra/k8s/README.md"
}
