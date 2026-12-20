#!/usr/bin/env bash
# PR-018b — the deploy probe's retry, executed rather than described.
#
# Why this file exists: the live deploy workflow prints "PROBE PASSED" or a red run, and for two
# consecutive runs on main it went red on a single slow model turn (the four sections were missing
# from one answer, then the dual envelope from another) while every other assertion in the same
# step passed and the worker had in fact deployed. A retry was added — but a retry is itself a
# claim: "one bad attempt costs 2 s, not a red gate", "a broken service still fails", "a healthy
# service is never retried".
#
# So the function is EXTRACTED FROM THE REAL WORKFLOW (not copied here — a copy would drift) and
# run against a stubbed curl with three scenarios. No network, no sleeps, ~0.2 s.
#
#   bash verification/ProbeRetryCheck.sh
set -uo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

WORKFLOW=".github/workflows/deploy_worker.yml"
CHECKS=0
FAILED=0

check() { # <name> <condition: 0 = pass> <detail>
    CHECKS=$((CHECKS + 1))
    if [ "$2" -ne 0 ]; then
        echo "FAIL $1 ${3:-}"
        FAILED=$((FAILED + 1))
    fi
}

if [ ! -f "$WORKFLOW" ]; then
    echo "FAIL probe.workflow.exists"
    echo "PROBE-RETRY FAILED (1 of 1)"
    exit 1
fi

# ---------------------------------------------------------------- 1. the function, from the workflow
# The probe step is indented by ten spaces; its closing brace is the only line at exactly that depth.
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT

sed -n '/post_probe() {/,/^          }$/p' "$WORKFLOW" | sed 's/^          //' > "$TMP/post_probe.sh"

grep -q 'post_probe() {' "$TMP/post_probe.sh"; check "probe.function.extracted" $? "post_probe() not found in $WORKFLOW"
grep -q 'return 1' "$TMP/post_probe.sh";            check "probe.function.has.failure.exit" $?

# ---------------------------------------------------------------- 2. the contract, as written
grep -q '\-ge 2' "$TMP/post_probe.sh";  check "probe.bounded.to.two.attempts" $? "an unbounded loop would hammer a broken service"
grep -q 'sleep 2' "$TMP/post_probe.sh";        check "probe.retry.waits.2s" $?
grep -q 'title=PROBE ATTEMPT' "$WORKFLOW";     check "probe.logs.every.attempt" $?
# The failure line must carry the body: "rejected" without the gateway's own words is not evidence.
grep -q 'POST prompt::no dual envelope after 2 attempts — body:' "$WORKFLOW";   check "probe.prompt.prints.body" $?
grep -q 'POST messages::no dual envelope after 2 attempts — body:' "$WORKFLOW"; check "probe.messages.prints.body" $?
grep -q 'missing sections' "$WORKFLOW";        check "probe.names.missing.sections" $?
# Both POSTs must actually go through the retrying helper, or the retry protects nothing.
[ "$(grep -c 'P[12]=\$(post_probe ' "$WORKFLOW")" -eq 2 ]; check "probe.both.posts.use.helper" $?
# The un-retried single-shot form must be gone.
grep -q 'P2=$(curl ' "$WORKFLOW" && check "probe.no.raw.curl.left" 1 "a raw curl POST survived the retry" || check "probe.no.raw.curl.left" 0

# ---------------------------------------------------------------- 3. the behaviour, executed
cat > "$TMP/harness.sh" <<'HARNESS'
set +e
BASE="https://stub"
COUNTER="${COUNTER_FILE:?}"
# One counter file: each `response=$(curl ...)` runs in its own subshell, so a shell variable
# would reset on every call and the stub would look healthy forever.
curl() {
    local n
    n=$(( $(cat "$COUNTER" 2>/dev/null || echo 0) + 1 ))
    echo "$n" > "$COUNTER"
    case "${STUB_MODE:-healthy}" in
        fail_once) if [ "$n" -eq 1 ]; then printf '{"error":"upstream timeout"}\n'; else printf '{"choices":[],"answer":"ok"}\n'; fi ;;
        always)    printf '{"error":"boom-500"}\n' ;;
        healthy)   printf '{"choices":[],"answer":"ok"}\n' ;;
    esac
}
sleep() { :; }   # the 2 s wait is asserted statically; here it must not cost anything
HARNESS

cat "$TMP/post_probe.sh" >> "$TMP/harness.sh"

run_case() { # <mode> — prints "rc|calls"
    STUB_MODE="$1"
    : > "$TMP/calls.txt"
    RESPONSE=$(COUNTER_FILE="$TMP/calls.txt" STUB_MODE="$1" bash -c "source '$TMP/harness.sh'; post_probe '{\"prompt\":\"x\"}'" 2>/dev/null)
    RC=$?
    CALLS=$(cat "$TMP/calls.txt" 2>/dev/null || echo 0)
    echo "$RC|$CALLS"
}

RECOVERS=$(run_case fail_once)
[ "$RECOVERS" = "0|2" ]; check "probe.behaviour.retry.recovers" $? "expected success after one retry, got $RECOVERS"

BOUNDED=$(run_case always)
[ "$BOUNDED" = "1|2" ]; check "probe.behaviour.gives.up.after.two" $? "expected failure after exactly two attempts, got $BOUNDED"

HEALTHY=$(run_case healthy)
[ "$HEALTHY" = "0|1" ]; check "probe.behaviour.no.retry.when.healthy" $? "expected a single attempt, got $HEALTHY"

# The stub must not be able to fake success on empty output either.
: > "$TMP/calls.txt"
EMPTY=$(COUNTER_FILE="$TMP/calls.txt" STUB_MODE=always bash -c "source '$TMP/harness.sh'; post_probe '{}'" 2>/dev/null; echo "rc=$?")
echo "$EMPTY" | grep -q 'rc=1'; check "probe.behaviour.empty.is.failure" $?

if [ "$FAILED" -eq 0 ]; then
    echo "PROBE-RETRY CHECKS PASSED ($CHECKS)"
else
    echo "PROBE-RETRY FAILED ($FAILED of $CHECKS)"
    exit 1
fi
