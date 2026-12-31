#!/usr/bin/env bash
# Tests worker.sh in a throwaway container, with AWS, npm, Maven and shutdown replaced by stand-ins. Needs Docker.
# The container has no network. It uses the image the API build already downloaded.
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
if [[ "${1:-}" != inside ]]; then
  exec docker run --rm --network none -v "$HERE:/runner:ro" --entrypoint bash maven:3.9-amazoncorretto-17 /runner/test-worker.sh inside
fi

mkdir -p /fake /s3 /src/web/e2e/uat/{account,delivery} /src/api
for j in account delivery; do echo "// $j" > "/src/web/e2e/uat/$j/$j.spec.ts"; done
cat > /fake/aws <<'E'
#!/bin/bash
# "s3://b/run/x" is the folder /s3/x.
args=(); recursive=0; excluded=""
while [[ $# -gt 0 ]]; do case "$1" in s3|--quiet) ;; --recursive) recursive=1;; --exclude) excluded="$2"; shift;; *) args+=("${1/#s3:\/\/b\/run//s3}");; esac; shift; done
action="${args[0]}" from="${args[1]}" to="${args[2]}"
case "$action" in
  cp) if [[ $recursive == 1 ]]; then mkdir -p "$to"; cp -R "$from/." "$to/" 2>/dev/null
      elif [[ "$from" == - ]]; then mkdir -p "$(dirname "$to")"; cat > "$to"
      else mkdir -p "$(dirname "$to")"; cp "$from" "$to"; fi;;
  sync) mkdir -p "$to"; cp -R "$from/." "$to/";;
esac
exit 0
E
cat > /fake/npm <<'E'
#!/bin/bash
echo "npm $*" >> /fake/calls
cat > /dev/null   # As kubectl exec -i does. The list of tests must survive it.
[[ "$*" == "run uat"* ]] || exit 0
shift 3
picked="$*"; code=0
for j in account delivery; do
  [[ -z "$picked" || "$picked" == *"uat/$j/"* ]] || continue
  result=PASS; if [[ "$j" == "$(cat /fake/broken 2>/dev/null)" ]]; then result=FAIL; code=1; mkdir -p test-results/$j; echo shot > test-results/$j/step-1.png; fi
  printf 'uat/%s\t%s\tnow\n' "$j" "$result" >> "$UAT_RESULTS"
done
[[ ! -f /fake/uncovered ]] || code=1
exit $code
E
for c in npx mvn; do printf '#!/bin/bash\necho "%s $*" >> /fake/calls\n' $c > /fake/$c; done
printf '#!/bin/bash\necho cluster-log\n' > /fake/kubectl
printf '#!/bin/bash\necho "$*" >> /fake/shutdown-calls\n' > /fake/shutdown
chmod +x /fake/*
export PATH="/fake:$PATH" GEEZEE_WORKER_INSTALLED=1

failed=0
is() { if [[ "$2" == "$3" ]]; then echo "✅ $1"; else echo "❌ $1: expected '$3', got '$2'"; failed=1; fi; }
n=0
prepare() { # tests..., with a clean server and bucket
  n=$((n + 1)); mkdir -p "/old/$n"
  for d in /s3 /opt/geezee /opt/in /opt/out /fake/calls /fake/shutdown-calls /fake/broken /fake/uncovered; do [[ ! -e "$d" ]] || mv "$d" "/old/$n/"; done
  mkdir -p /s3/in; touch /fake/calls
  tar -czf /s3/in/api.tgz -C /src/api .; tar -czf /s3/in/web.tgz -C /src/web .
  printf '%s\n' "$@" > /s3/in/tests.txt
}
work() { bash /runner/worker.sh s3://b/run > /root/worker.log 2>&1 || true; }
results() { cut -f1,2 /s3/out/results.tsv | tr '\t\n' '= '; }

prepare web-types web-tests api-tests api-e2e uats; work
is "runs everything" "$(results)" "web-types=PASS web-tests=PASS api-tests=PASS api-e2e=PASS uat/account=PASS uat/delivery=PASS "
is "says it passed" "$(cut -d: -f1 /s3/out/done)" passed
is "and powers off" "$(cat /fake/shutdown-calls)" "-P now"
is "a full browser run names no journeys, so coverage is checked" "$(grep 'run uat' /fake/calls)" "npm run uat --"

prepare uats; echo delivery > /fake/broken; work
is "a failed journey fails the run" "$(cut -d: -f1 /s3/out/done)" failed
is "and its screenshot is saved" "$(cat /s3/out/web/test-results/delivery/step-1.png)" shot
is "with the cluster's logs" "$(cat /s3/out/uats-cluster.log)" cluster-log
is "and it still powers off" "$(cat /fake/shutdown-calls)" "-P now"

prepare web-types uats; mkdir -p /s3/out; printf 'web-types\tPASS\tearlier\nuat/account\tPASS\tearlier\n' > /s3/out/results.tsv; work
is "after a reclaim it runs only what is left" "$(grep -c 'uat/account' /fake/calls || true) $(results)" "0 web-types=PASS uat/account=PASS uat/delivery=PASS "

prepare uats; touch /fake/uncovered; work
is "a missed screen or action fails the run" "$(tail -1 /s3/out/results.tsv | cut -f1,2 | tr '\t' '=')" "uats=FAIL"

prepare uat/account; work
is "one journey" "$(results)" "uat/account=PASS "
exit $failed
