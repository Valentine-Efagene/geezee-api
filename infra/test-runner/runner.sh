#!/usr/bin/env bash
# Runs Geezee's tests on one temporary AWS spot server, so they do not use this computer's memory.
#   runner.sh start [--queue] [--uncommitted] [--yes] [--api DIR] [--web DIR] <tests>...
#       all: everything below              checks: web type check, web unit tests, API unit tests
#       api-e2e: every API journey         uats: every browser journey, with coverage
#       uat/<journey>: one browser journey, such as uat/guest-checkout
#   runner.sh wait         waits for the run to finish, and replaces the server only if AWS says it took it back
#   runner.sh status | fetch DIR | stop | unlock
# It costs money, so it asks for a typed "yes". --yes is for an agent whose user has already approved this run.
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
export AWS_PROFILE="${GEEZEE_RUNNER_AWS_PROFILE:-default}" AWS_REGION=us-east-1 AWS_PAGER=""
STACK=GeezeeTestRunner TAG=geezee-test-runner LOCK=/geezee-test-runner/lock
TYPES="m7g.2xlarge m6g.2xlarge m8g.2xlarge r7g.2xlarge r6g.2xlarge"
HOURS=3 REPLACEMENTS=2                      # HOURS is also in stack.ts
RUN_FILE="${GEEZEE_RUN_FILE:-$HOME/.cache/geezee-test-runner/run}"   # line 1: the run's folder in S3. line 2: its server
PAUSE="${GEEZEE_RUNNER_PAUSE:-30}"          # seconds between questions to AWS
PATIENT=0

die() { echo "$*" >&2; exit 1; }
usage() { sed -n '2,/^set /{/^#/p;}' "$0"; }

# Runs a command that is safe to repeat. The AWS CLI exits with 255 when no answer came, such as with no connection.
# That says nothing about the server, so while PATIENT=1 it asks again. Any other error is passed on.
ask() {
  local code answer err; err="$(mktemp)"
  while :; do
    code=0; answer="$("$@" 2>"$err")" || code=$?
    [[ $code == 255 && $PATIENT == 1 ]] || break
    echo "$(date +%H:%M) No answer from AWS, asking again" >&2; sleep "$PAUSE"
  done
  cat "$err" >&2; rm -f "$err"
  [[ $code != 0 ]] || printf '%s\n' "$answer"
  return $code
}
out() { ask aws cloudformation describe-stacks --stack-name $STACK --query "Stacks[0].Outputs[?OutputKey=='$1'].OutputValue" --output text; }
# Servers that still exist, of any run.
alive() { ask aws ec2 describe-instances --filters "Name=tag:Project,Values=$TAG" "Name=instance-state-name,Values=pending,running,shutting-down,stopping,stopped" --query "Reservations[].Instances[].InstanceId" --output text; }

# --- What to send ----------------------------------------------------------------------------------------------------

# Packs a checkout without changing it or its staged files. Files Git ignores are never included.
pack() { # folder, output, uncommitted?
  local tree=HEAD index secrets
  if [[ "$3" == 1 ]]; then
    index="$(mktemp -u)"
    GIT_INDEX_FILE="$index" git -C "$1" read-tree HEAD
    GIT_INDEX_FILE="$index" git -C "$1" add -A 2>/dev/null
    tree="$(GIT_INDEX_FILE="$index" git -C "$1" write-tree)"; rm -f "$index"
  fi
  # A second look, in case someone's settings file is not in .gitignore.
  secrets="$(git -C "$1" ls-tree -r --name-only "$tree" | awk '/(^|\/)\.env/ && !/\.example$/ || /\.(pem|p12|key)$/ || /(^|\/)(id_rsa|credentials)/')"
  [[ -z "$secrets" ]] || die "Not sent: these look like secrets. Add them to .gitignore, or commit without them:
$secrets"
  git -C "$1" archive --format=tar.gz -o "$2" "$tree"
}
tests() { # web folder, names... Writes one line per thing to run.
  local web="$1" name; shift
  for name in "$@"; do
    case "$name" in
      all) printf '%s\n' web-types web-tests api-tests api-e2e uats;;
      checks) printf '%s\n' web-types web-tests api-tests;;
      api-e2e|uats) echo "$name";;
      uat/*) [[ -f "$web/e2e/$name/${name#uat/}.spec.ts" ]] || die "No such journey: $name"; echo "$name";;
      *) die "No such test: $name. Run runner.sh without anything to see the names.";;
    esac
  done
}

# --- One server at most ----------------------------------------------------------------------------------------------

lock() {   # Also true when an earlier try worked but its answer was lost.
  ask aws ssm put-parameter --name "$LOCK" --type String --value "$1" >/dev/null ||
    [[ "$(ask aws ssm get-parameter --name "$LOCK" --query Parameter.Value --output text 2>/dev/null)" == "$1" ]]
}
unlock() {
  local said; said="$(ask aws ssm delete-parameter --name "$LOCK" 2>&1)" || [[ "$said" == *ParameterNotFound* ]] || die "$said"
}
launch() { # run, attempt, queue?   Sets ID.
  local run="$1" me="$1-$$-$RANDOM" err subnets template type subnet token; err="$(mktemp)"; ID=""
  [[ $3 != 1 ]] || PATIENT=1
  while :; do
    if [[ -z "$(alive)" ]]; then
      if lock "$me" 2>"$err"; then
        PATIENT=1
        [[ -n "$(alive)" ]] || break   # Someone may have started one just before the lock.
        unlock
      elif ! grep -q ParameterAlreadyExists "$err"; then die "$(cat "$err")"
      elif [[ $3 != 1 ]]; then die "Someone else is starting a server. If that was over 10 minutes ago, run: runner.sh unlock"
      fi
    fi
    [[ $3 == 1 ]] || die "A test server is already running. Add --queue to wait for it."
    echo "$(date +%H:%M) Waiting for the other run to end"; sleep "$PAUSE"
  done
  trap unlock EXIT
  subnets="$(out Subnets)"; template="$(out TemplateId)"
  # A different kind of server each time, because AWS takes back whole kinds at once.
  for type in $(printf '%s\n' $TYPES $TYPES | awk -v skip="$2" 'NR > skip && NR <= skip + 5'); do
    for subnet in ${subnets//,/ }; do
      # With the same token, asking again after a lost answer returns the first server instead of starting a second.
      token="$(printf '%s' "$me $type $subnet" | shasum | cut -c1-40)"
      ID="$(ask aws ec2 run-instances --client-token "$token" --launch-template "LaunchTemplateId=$template,Version=\$Latest" \
        --instance-type "$type" --subnet-id "$subnet" --count 1 \
        --tag-specifications "ResourceType=instance,Tags=[{Key=Project,Value=$TAG},{Key=Name,Value=$TAG},{Key=RunId,Value=$run}]" \
        --query 'Instances[0].InstanceId' --output text 2>"$err")" && break 2 || ID=""
    done
  done
  [[ -n "$ID" ]] || die "$(cat "$err")
No spot server is available right now."
  until [[ "$(alive)" == *"$ID"* ]]; do sleep 2; done   # so the next person to look sees it before the lock goes
  unlock; trap - EXIT
  echo "Started $ID ($type) for run $run"
}

# --- Commands --------------------------------------------------------------------------------------------------------

start() {
  local api web queue=0 dirty=0 yes=0 work bucket run answer
  api="$(cd "$HERE/../.." && pwd)"; web="$(cd "$api/../web" 2>/dev/null && pwd || true)"
  while [[ "${1:-}" == --* ]]; do
    case "$1" in
      --queue) queue=1;; --uncommitted) dirty=1;; --yes) yes=1;;
      --api) api="$2"; shift;; --web) web="$2"; shift;;
      *) die "Unknown option $1";;
    esac
    shift
  done
  [[ $# -gt 0 ]] || { usage; exit 1; }
  [[ -d "$web/e2e" ]] || die "No web checkout next to the API. Add --web DIR"
  work="$(mktemp -d)"; mkdir "$work/in"
  tests "$web" "$@" > "$work/in/tests.txt" || exit 1
  pack "$api" "$work/in/api.tgz" $dirty
  pack "$web" "$work/in/web.tgz" $dirty

  echo "This starts one paid AWS spot server (AWS profile \"$AWS_PROFILE\")."
  echo "  Runs:  $(paste -sd' ' "$work/in/tests.txt")"
  echo "  Code:  api $(git -C "$api" rev-parse --short HEAD), web $(git -C "$web" rev-parse --short HEAD)$([[ $dirty == 1 ]] && echo ", with uncommitted work")"
  echo "  Cost:  usually well under \$0.50 an hour. It ends itself when done, and after $HOURS hours whatever happens."
  echo "         If AWS takes it back, up to $REPLACEMENTS replacements carry on, one at a time."
  if [[ $yes != 1 ]]; then
    [[ -t 0 ]] || { echo "Nothing was started. Ask the user first, then add --yes." >&2; exit 3; }
    read -r -p 'Type "yes" to start it: ' answer || answer=""
    [[ "$answer" == yes ]] || { echo "Nothing was started."; exit 3; }
  fi

  bucket="$(out Bucket)" || die "The runner is not set up in this AWS account. See $HERE/README.md"
  run="$(date +%Y%m%d-%H%M%S)-$RANDOM"
  aws s3 cp --quiet --recursive "$work/in" "s3://$bucket/runs/$run/in"
  aws s3 cp --quiet "$HERE/worker.sh" "s3://$bucket/runs/$run/worker.sh"
  rm -rf "$work"
  launch "$run" 0 $queue
  mkdir -p "$(dirname "$RUN_FILE")"
  printf '%s\n' "s3://$bucket/runs/$run" "$ID" > "$RUN_FILE"
  echo "Next: runner.sh wait, then runner.sh fetch <folder>"
}
current() { # line
  [[ -s "$RUN_FILE" ]] || die "No run has been started from here"
  sed -n "$1p" "$RUN_FILE"
}
finished() { # stops the script if AWS refuses to say
  local path n; path="$(current 1)"; path="${path#s3://}"
  n="$(ask aws s3api list-objects-v2 --no-paginate --bucket "${path%%/*}" --prefix "${path#*/}/out/done" --query KeyCount --output text)" || exit 1
  [[ "$n" != 0 ]]
}
# "running", "reclaimed" (AWS says it took the server back) or "ended" (anything else, such as the time limit or a crash).
fate() {
  local id state reason
  id="$(current 2)"
  read -r state reason <<< "$(ask aws ec2 describe-instances --filters "Name=instance-id,Values=$id" --query 'Reservations[].Instances[].[State.Name,StateReason.Code]' --output text)" || true
  case "$state" in pending|running|stopping|shutting-down) echo running; return;; esac
  # AWS forgets a server after about an hour, but the spot request says for longer why it ended.
  if [[ "$reason" != Server.SpotInstanceTermination ]]; then
    reason="$(ask aws ec2 describe-spot-instance-requests --filters "Name=instance-id,Values=$id" --query 'SpotInstanceRequests[0].Status.Code' --output text)" || exit 1
  fi
  case "$reason" in
    Server.SpotInstanceTermination|instance-terminated-by-price|instance-terminated-no-capacity|instance-terminated-capacity-oversubscribed) echo reclaimed;;
    *) echo ended;;
  esac
}
wait_for_run() {
  local url replaced=0 now; url="$(current 1)"; PATIENT=1
  until finished; do
    now="$(fate)" || exit 1
    if [[ "$now" != running ]]; then
      sleep "$PAUSE"; if finished; then break; fi   # it may have finished between the two questions
      [[ "$now" == reclaimed ]] || { status; die "The server ended before the tests did, and AWS does not say it took it back, so it was not replaced. runner.sh fetch gets what was saved."; }
      [[ $replaced -lt $REPLACEMENTS ]] || { status; die "AWS took back $((replaced + 1)) servers. Try again later."; }
      replaced=$((replaced + 1))
      echo "AWS took the server back. Carrying on with a new one, from the last saved result."
      launch "${url##*/}" "$replaced" 1
      printf '%s\n' "$url" "$ID" > "$RUN_FILE"
    fi
    sleep "$PAUSE"
  done
  status
  aws s3 cp --quiet "$url/out/done" - | grep -q '^passed' || exit 1
}
status() {
  local url; url="$(current 1)"
  aws s3 cp --quiet "$url/out/status.txt" - 2>/dev/null | tail -3 || echo "Starting up"
  aws s3 cp --quiet "$url/out/results.tsv" - 2>/dev/null || true
}
case "${1:-}" in
  start) shift; start "$@";;
  wait) wait_for_run;;
  status) status; echo "server: $(fate)";;
  fetch) aws s3 cp --quiet --recursive "$(current 1)/out" "${2:?Say which folder}"; echo "Results, logs and screenshots are in $2";;
  stop)
    ids="$(alive)"; [[ -n "$ids" ]] || { echo "No test server is running"; exit 0; }
    aws ec2 terminate-instances --instance-ids $ids --query 'TerminatingInstances[].CurrentState.Name' --output text;;
  unlock) unlock;;
  *) usage; exit 1;;
esac
