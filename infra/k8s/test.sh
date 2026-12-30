#!/usr/bin/env bash
# Checks that every script here refuses any other cluster. kubectl, helm and docker are replaced by stand-ins that
# only write down what they were asked, so nothing real can change.
set -uo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
T="$(mktemp -d)" || exit 1   # small, and left for the system to clear
mkdir "$T/bin"
for c in kubectl helm docker; do
  printf '#!/usr/bin/env bash\necho "%s $*" >> "%s/calls"\n[[ "$*" != "config current-context" ]] || echo "$FAKE_CONTEXT"\n' "$c" "$T" > "$T/bin/$c"
done
chmod +x "$T/bin/"*
failed=0
for context in some-production-cluster geezee-runner ""; do
  for script in "$HERE"/scripts/*.sh; do
    [[ "$script" != */lib.sh ]] || continue
    : > "$T/calls"
    if PATH="$T/bin:$PATH" FAKE_CONTEXT="$context" GEEZEE_RUNNER_MARKER="$T/none" bash "$script" geezee_uat < /dev/null > "$T/out" 2>&1; then code=0; else code=$?; fi
    other="$(grep -v '^kubectl config current-context$' "$T/calls")"
    if [[ $code != 0 && -z "$other" ]]; then echo "✅ $(basename "$script") refuses '${context:-no context}'"
    else echo "❌ $(basename "$script") with '$context': exit $code, ran: $other"; failed=1; fi
  done
done
exit $failed
