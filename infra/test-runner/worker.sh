#!/usr/bin/env bash
# Runs on the temporary server: installs the test stack, runs what tests.txt lists, and saves each result as it comes.
# After a server is reclaimed, the next one starts from the results already saved.
set -uo pipefail
RUN="$1"
export HOME=/root DEBIAN_FRONTEND=noninteractive KUBECONFIG=/root/.kube/config
A=/opt/geezee IN=/opt/in L=/opt/out
mkdir -p $A/api $A/web $IN $L /root/.kube
touch /etc/geezee-test-runner   # lets the cluster scripts use this machine's own cluster, and skips the memory check
aws s3 cp --quiet --recursive "$RUN/out" $L
touch $L/results.tsv

save() {
  cp /root/worker.log $L/ 2>/dev/null
  # What a browser run leaves: screenshots and traces of failures, the report, and each journey's own page.
  for f in test-results playwright-report; do [ -d "$A/web/$f" ] && mkdir -p "$L/web/$f" && cp -R "$A/web/$f/." "$L/web/$f/" 2>/dev/null; done
  (cd "$A/web" 2>/dev/null && cp --parents e2e/uat/*/report.md e2e/uat/coverage.md "$L/web/" 2>/dev/null)
  aws s3 sync --quiet $L "$RUN/out" --exclude done
}
say() { echo "$(date -u +%H:%M:%S) $*" | tee -a $L/status.txt; aws s3 cp --quiet $L/status.txt "$RUN/out/status.txt"; }
finish() { # passed or failed, why
  kill "${saver:-0}" 2>/dev/null
  say "$1: $2"; save
  echo "$1: $2" | aws s3 cp --quiet - "$RUN/out/done"
  shutdown -P now
  exit 0
}
step() { # name, command...
  local n="$1"; shift; say "$n"
  "$@" > "$L/$n.log" 2>&1 || { tail -30 "$L/$n.log"; finish failed "could not get past: $n"; }
}

# The k3s version is named because looking up the newest one hangs while update.k3s.io is down.
system_packages() {
  local f
  timeout 600 apt-get install -yq docker.io docker-buildx openjdk-25-jdk-headless maven xz-utils &&
  curl -fsSL --retry 3 --max-time 180 https://nodejs.org/dist/latest-v24.x/SHASUMS256.txt -o /tmp/sums &&
  f=$(awk '/linux-arm64.tar.xz/ {print $2}' /tmp/sums) &&
  curl -fsSL --retry 3 --max-time 180 "https://nodejs.org/dist/latest-v24.x/$f" -o "/tmp/$f" && (cd /tmp && grep " $f\$" sums | sha256sum -c) &&
  tar -xJf "/tmp/$f" -C /usr/local --strip-components=1 &&
  curl -fsSL --retry 3 --max-time 180 https://get.k3s.io | INSTALL_K3S_VERSION=v1.37.4+k3s1 INSTALL_K3S_EXEC="--docker --disable traefik --disable metrics-server --write-kubeconfig-mode 600" timeout 300 sh - &&
  curl -fsSL --retry 3 --max-time 180 https://raw.githubusercontent.com/helm/helm/main/scripts/get-helm-3 | bash &&
  sed 's/: default$/: geezee-runner/' /etc/rancher/k3s/k3s.yaml > "$KUBECONFIG" && chmod 600 "$KUBECONFIG" &&
  timeout 180 sh -c 'until kubectl get nodes 2>/dev/null | grep -q .; do sleep 2; done' &&
  kubectl wait --for=condition=Ready node --all --timeout=180s
}
code() {
  aws s3 cp --quiet --recursive "$RUN/in" $IN && tar -xzf $IN/api.tgz -C $A/api && tar -xzf $IN/web.tgz -C $A/web
}
web_packages() { cd $A/web && npm ci --no-audit --no-fund && npx playwright install --with-deps chromium; }

tested() { grep -q "^$1	" $L/results.tsv; }
record() { printf '%s\t%s\t%s\n' "$1" "$2" "$(date -u '+%d %b %H:%M')" >> $L/results.tsv; save; }
check() { # name, folder, command...
  local n="$1" d="$2"; shift 2; tested "$n" && return; say "running $n"
  # No input: anything that read it would eat the rest of the list of tests.
  if (cd "$d" && "$@") < /dev/null > "$L/$n.log" 2>&1; then record "$n" PASS; else record "$n" FAIL; fi
}
# Journeys write their own lines to results.tsv as they finish: see web/e2e/uat/support/results-reporter.ts.
journeys() { # name for the log, then the journeys to run, or none for a full run with the coverage check
  local n="$1" code before; shift
  before=$(grep -c '	FAIL	' $L/results.tsv)
  (cd $A/web && UAT_RESULTS=$L/results.tsv npm run uat -- $(printf '%s\n' "$@" | sed 's#^uat/\(.*\)#uat/\1/\1.spec#')) < /dev/null > "$L/$n.log" 2>&1; code=$?
  kubectl -n geezee-test logs -l app.kubernetes.io/part-of=geezee-test --all-containers --prefix --tail=-1 > "$L/$n-cluster.log" 2>&1
  # The next journey writes over these, including why the site did not build.
  [ -d "$A/web/test-results/stack" ] && mkdir -p "$L/$n-stack" && cp "$A/web/test-results/stack/"*.log "$L/$n-stack/" 2>/dev/null
  # Nothing failed but the run did: a screen or action was not covered, or the stack did not start.
  if [ $code != 0 ] && [ "$(grep -c '	FAIL	' $L/results.tsv)" = "$before" ]; then record "$n" FAIL; fi
}
uats() {
  local all left=() j
  all=$(cd $A/web/e2e && for f in uat/*/*.spec.ts; do dirname "$f"; done)
  for j in $all; do tested "$j" || left+=("$j"); done
  [ ${#left[@]} -gt 0 ] || return 0
  if [ ${#left[@]} = "$(echo "$all" | wc -l)" ]; then journeys uats; else
    say "carrying on with ${#left[@]} journeys, so there is no coverage check"; journeys uats "${left[@]}"
  fi
}

( while sleep 20; do save; done ) & saver=$!
[ "${GEEZEE_WORKER_INSTALLED:-}" = 1 ] || step system-packages system_packages   # set by test-worker.sh
step code code
step web-packages web_packages
while read -r t; do
  case "$t" in
    web-types) check web-types $A/web sh -c 'npx next typegen && npx tsc --noEmit';;
    web-tests) check web-tests $A/web npm test;;
    api-tests) check api-tests $A/api mvn -q test;;
    api-e2e) check api-e2e $A/api npm run test:e2e;;
    uats) uats;;
    uat/*) tested "$t" || journeys "$(echo "$t" | tr / -)" "$t";;
  esac
done < $IN/tests.txt
failed=$(grep -c '	FAIL	' $L/results.tsv)
[ "$failed" = 0 ] && [ -s $L/results.tsv ] && finish passed "$(wc -l < $L/results.tsv) checks and journeys" || finish failed "$failed did not pass"
