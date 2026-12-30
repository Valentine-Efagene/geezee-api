#!/usr/bin/env bash
# Decides whether a test run fits on this computer: where-to-run.sh <MB needed> <what runs> <runner test names>...
# Exit code 0: run it here. 4: it was sent to the spot runner. 3: do not run it.
# When memory is short it offers the spot runner, and never starts one without a typed "yes".
# TEST_LOCAL=1 skips the check, for when the user has already said to run here anyway.
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
need="$1" what="$2"; shift 2
[[ "${TEST_LOCAL:-}" != 1 && ! -f /etc/geezee-test-runner ]] || exit 0

if [[ -n "${GEEZEE_MEMORY:-}" ]]; then   # for the tests: "available total swap-used pressure"
  read -r free total swap pressure <<< "$GEEZEE_MEMORY"
elif [[ "$(uname)" == Darwin ]]; then
  # What macOS can hand out without swapping: free pages, and file caches it can drop.
  free="$(vm_stat | awk '/page size of/ {size=$8} /^Pages (free|speculative|purgeable)|^File-backed/ {gsub(/\./,"",$NF); n+=$NF} END {print int(n*size/1048576)}')"
  total="$(( $(sysctl -n hw.memsize) / 1048576 ))"
  swap="$(sysctl -n vm.swapusage | awk '{gsub(/M/,"",$6); print int($6)}')"
  case "$(sysctl -n kern.memorystatus_vm_pressure_level)" in 1) pressure=normal;; 2) pressure=high;; *) pressure=critical;; esac
else
  free="$(awk '/^MemAvailable/ {print int($2/1024)}' /proc/meminfo)"; total="$(awk '/^MemTotal/ {print int($2/1024)}' /proc/meminfo)"
  swap="$(awk '/^SwapTotal/ {t=$2} /^SwapFree/ {f=$2} END {print int((t-f)/1024)}' /proc/meminfo)"; pressure=normal
fi

why=()
(( free >= need )) || why+=("it needs about $need MB and $free MB is available")
[[ "$pressure" == normal ]] || why+=("memory pressure is $pressure")
(( swap * 4 < total * 3 )) || why+=("$swap MB is already swapped to disk")
if [[ ${#why[@]} == 0 ]]; then echo "Memory is fine for this run ($free MB available, about $need MB needed)."; exit 0; fi

echo "⚠️  This computer looks short of memory for: $what"
printf '   - %s\n' "${why[@]}"
if [[ ! -t 0 || ! -t 1 ]]; then
  cat <<TEXT
Nothing was started. Ask the user which they want:
  - the spot runner, a paid AWS server that ends itself:  bash "$HERE/runner.sh" start $*
  - this computer anyway:                                 run the same command with TEST_LOCAL=1 in front
TEXT
  exit 3
fi
read -r -p "Use the [s]pot runner (paid), run [h]ere anyway, or [q]uit? " choice || choice=q
case "$choice" in
  h|H) exit 0;;
  s|S) bash "$HERE/runner.sh" start "$@" || exit 3; exit 4;;   # it asks for a typed yes itself
  *) echo "Nothing was started."; exit 3;;
esac
