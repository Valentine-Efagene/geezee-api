#!/usr/bin/env bash
# Tests runner.sh and the memory check without AWS: `aws` is replaced by a stand-in
# that keeps its state in a folder. Nothing here can start a server.
set -uo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
ALL="$(mktemp -d)" || exit 1   # small, and left for the system to clear
mkdir -p "$ALL/bin"
export PATH="$ALL/bin:$PATH" GEEZEE_RUNNER_PAUSE=0 GIT_CONFIG_GLOBAL=/dev/null

cat > "$ALL/bin/aws" <<'AWS'
#!/usr/bin/env bash
echo "$*" >> "$FAKE/calls"
last() { [[ -f "$FAKE/server" ]] && cat "$FAKE/server"; }
case "$1 $2" in
  "cloudformation describe-stacks") case "$*" in *Bucket*) echo fake-bucket;; *Subnets*) echo subnet-1,subnet-2;; *) echo lt-1;; esac;;
  "ssm put-parameter") [[ ! -f "$FAKE/lock" ]] || { echo ParameterAlreadyExists >&2; exit 254; }; echo "${7}" > "$FAKE/lock";;
  "ssm get-parameter") cat "$FAKE/lock";;
  "ssm delete-parameter") [[ -f "$FAKE/lock" ]] || { echo ParameterNotFound >&2; exit 254; }; rm "$FAKE/lock";;
  "ec2 run-instances")
    if [[ -s "$FAKE/no-capacity" ]]; then sed -i.bak 1d "$FAKE/no-capacity"; echo InsufficientInstanceCapacity >&2; exit 254; fi
    n=$(( $(cat "$FAKE/started" 2>/dev/null || echo 0) + 1 )); echo $n > "$FAKE/started"; echo "i-$n running None" > "$FAKE/server"; echo "i-$n";;
  "ec2 terminate-instances") echo "x terminated Client.UserInitiatedShutdown" > "$FAKE/server"; echo shutting-down;;
  "ec2 describe-instances")
    if [[ "$*" == *instance-id* ]]; then
      if [[ -s "$FAKE/no-answer" ]]; then sed -i.bak 1d "$FAKE/no-answer"; echo "Could not connect" >&2; exit 255; fi
      # Each question moves the story on by one line.
      if [[ -s "$FAKE/story" ]]; then
        line="$(sed -n 1p "$FAKE/story")"; sed -i.bak 1d "$FAKE/story"
        [[ "$line" != done ]] || { mkdir -p "$FAKE/s3/out"; echo "passed: 3" > "$FAKE/s3/out/done"; line="terminated Client.InstanceInitiatedShutdown"; }
        echo "$(cut -d' ' -f1 "$FAKE/server") $line" > "$FAKE/server"
      fi
      last | cut -d' ' -f2- | tr ' ' '\t'
    else last | awk '$2 != "terminated" {print $1}'; fi;;
  "ec2 describe-spot-instance-requests") cat "$FAKE/spot" 2>/dev/null || echo None;;
  "s3api list-objects-v2") [[ -f "$FAKE/s3/out/done" ]] && echo 1 || echo 0;;
  "s3 cp") case "$*" in *out/done\ -) cat "$FAKE/s3/out/done";; *--recursive*runs/*/in) cp -R "$5/." "$FAKE/s3/" 2>/dev/null;; *out/*) exit 1;; esac;;
esac
exit 0
AWS
chmod +x "$ALL/bin/aws"

passed=0 failed=0
is() { if [[ "$2" == "$3" ]]; then passed=$((passed+1)); echo "✅ $1"; else failed=$((failed+1)); echo "❌ $1: expected '$3', got '$2'"; fi; }
has() { if [[ "$2" == *"$3"* ]]; then passed=$((passed+1)); echo "✅ $1"; else failed=$((failed+1)); echo "❌ $1: '$3' is not in: $2"; fi; }
cases=0
fresh() { # a new, empty state for the stand-in
  cases=$((cases+1)); T="$ALL/case-$cases"; mkdir -p "$T/s3"; touch "$T/calls"
  export FAKE="$T" GEEZEE_RUN_FILE="$T/run"
}
runner() { bash "$HERE/runner.sh" "$@" < /dev/null 2>&1; }
started() { cat "$T/started" 2>/dev/null || echo 0; }

# Two small checkouts, with a settings file Git ignores.
for r in api web; do
  mkdir -p "$ALL/$r"; git -C "$ALL/$r" init -q; echo .env.prod > "$ALL/$r/.gitignore"; echo LIVE > "$ALL/$r/.env.prod"; echo old > "$ALL/$r/file"
done
mkdir -p "$ALL/web/e2e/uat/account"; touch "$ALL/web/e2e/uat/account/account.spec.ts"; echo x > "$ALL/web/.env.example"
for r in api web; do git -C "$ALL/$r" add -A; git -C "$ALL/$r" -c user.name=t -c user.email=t@example.test commit -qm t; echo new > "$ALL/$r/file"; done
start() { runner start --api "$ALL/api" --web "$ALL/web" "$@"; }
sent() { tar -xzOf "$T/s3/$1.tgz" file; }

echo "# Asking first"
fresh; out="$(start checks)"; code=$?
is "without a yes it exits with 3" $code 3
is "and no server is started" "$(started)" 0
is "and AWS is not called at all" "$(wc -l < "$T/calls" | tr -d ' ')" 0

echo "# Starting"
fresh; out="$(start --yes all)"
is "starts one server" "$(started)" 1
is "gives the lock back" "$([[ -f "$T/lock" ]] && echo held || echo free)" free
is "sends the list of tests" "$(paste -sd' ' "$T/s3/tests.txt")" "web-types web-tests api-tests api-e2e uats"
is "sends the last commit" "$(sent api)" old
is "never sends ignored settings" "$(tar -tzf "$T/s3/api.tgz" | grep -c env.prod)" 0
has "a second one is refused" "$(start --yes checks)" "already running"
is "so there is still one" "$(started)" 1
fresh; start --yes --uncommitted uat/account > /dev/null
is "sends uncommitted work when asked" "$(sent web)" new
is "and does not stage it" "$(git -C "$ALL/web" diff --cached --name-only)" ""
fresh; echo KEY > "$ALL/api/.env.staging"
has "stops at a settings file Git does not ignore" "$(start --yes --uncommitted checks)" "look like secrets"
is "and starts nothing" "$(started)" 0
mv "$ALL/api/.env.staging" "$ALL/"
has "refuses an unknown journey" "$(start --yes uat/nope)" "No such journey"
fresh; echo other > "$T/lock"
has "refuses while someone else is starting one" "$(start --yes checks)" "Someone else is starting"
is "and leaves their lock alone" "$(cat "$T/lock")" other
fresh; printf 'x\nx\n' > "$T/no-capacity"; has "tries another kind of server when one is not available" "$(start --yes checks)" "m6g.2xlarge"

echo "# Queue"
fresh; echo "i-0 running None" > "$T/server"
( sleep 2; echo "i-0 terminated None" > "$T/server" ) &
GEEZEE_RUNNER_PAUSE=1 runner start --api "$ALL/api" --web "$ALL/web" --yes --queue checks > /dev/null
is "waits for the other run, then starts" "$(started)" 1

echo "# Waiting"
fresh; start --yes checks > /dev/null; printf 'running None\ndone\n' > "$T/story"
runner wait > /dev/null; is "ends well when the tests passed" $? 0
is "without another server" "$(started)" 1
fresh; start --yes checks > /dev/null; printf 'terminated Server.SpotInstanceTermination\nrunning None\ndone\n' > "$T/story"
has "carries on when AWS took the server back" "$(runner wait)" "took the server back"
is "with one new server" "$(started)" 2
fresh; start --yes checks > /dev/null; echo 'terminated Client.InstanceInitiatedShutdown' > "$T/story"
has "does not replace one that ended for another reason" "$(runner wait)" "was not replaced"
is "so none is started" "$(started)" 1
fresh; start --yes checks > /dev/null; echo 'terminated Client.UserInitiatedShutdown' > "$T/story"
runner wait > /dev/null; is "nor one the user stopped" "$(started)" 1
fresh; start --yes checks > /dev/null; printf 'x\nx\n' > "$T/no-answer"; printf 'running None\ndone\n' > "$T/story"
runner wait > /dev/null; is "no answer from AWS does not start another" "$(started)" 1
fresh; start --yes checks > /dev/null; echo "x terminated None" > "$T/server"; echo instance-terminated-no-capacity > "$T/spot"
printf 'terminated None\nrunning None\ndone\n' > "$T/story"
runner wait > /dev/null; is "believes the spot request once the server is forgotten" "$(started)" 2
fresh; start --yes checks > /dev/null; for _ in 1 2 3 4; do echo 'terminated Server.SpotInstanceTermination'; done > "$T/story"
has "gives up after two replacements" "$(runner wait)" "AWS took back 3 servers"
is "having started three in all" "$(started)" 3
fresh; start --yes checks > /dev/null; runner stop > /dev/null; is "stop ends the server" "$(cut -d' ' -f2 "$T/server")" terminated

echo "# Memory check"
where() { GEEZEE_MEMORY="$1" TEST_LOCAL="${2:-}" bash "$HERE/where-to-run.sh" 5000 "The journeys" uats < /dev/null 2>&1; }
fresh
out="$(where "9000 16384 500 normal")"; is "enough memory: runs here" $? 0
out="$(where "2000 16384 500 normal")"; is "too little available: does not run" $? 3
has "and offers the spot runner" "$out" "runner.sh\" start uats"
out="$(where "9000 16384 500 high")"; is "memory pressure: does not run" $? 3
out="$(where "9000 16384 13000 normal")"; is "mostly swapped: does not run" $? 3
out="$(where "2000 16384 13000 high" 1)"; is "TEST_LOCAL=1 runs here anyway" $? 0
is "the check never calls AWS" "$(wc -l < "$T/calls" | tr -d ' ')" 0

echo; echo "$passed passed, $failed failed"; [[ $failed == 0 ]]
