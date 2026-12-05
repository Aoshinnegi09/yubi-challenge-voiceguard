#!/usr/bin/env bash
# Usage: scripts/smoke.sh http://127.0.0.1:8080
# Black-box check of a running VoiceGuard: health, submit, duplicate, verdict, metrics, page. Exit 1 on the first failure.
set -euo pipefail
BASE="${1:?usage: smoke.sh BASE_URL}"
CALL="$(head -1 "$(dirname "$0")/../data/heldout-sample-for-hand-labelling.jsonl")"
ID="$(printf '%s' "$CALL" | sed -E 's/.*"call_id":"([^"]+)".*/\1/')"
fail() { echo "SMOKE FAIL: $*" >&2; exit 1; }
code() { curl -s -o /dev/null -w '%{http_code}' "$@"; }

[ "$(code "$BASE/health")" = 200 ] || fail "/health is not 200"
first="$(printf '%s' "$CALL" | curl -s -o /dev/null -w '%{http_code}' -XPOST --data-binary @- "$BASE/calls")"
case "$first" in 202|200) ;; *) fail "first POST /calls gave $first";; esac
[ "$(printf '%s' "$CALL" | curl -s -o /dev/null -w '%{http_code}' -XPOST --data-binary @- "$BASE/calls")" = 200 ] || fail "duplicate POST was not 200"
for _ in $(seq 1 50); do [ "$(code "$BASE/verdicts/$ID")" = 200 ] && break; sleep 0.2; done
body="$(curl -s "$BASE/verdicts/$ID")"
printf '%s' "$body" | grep -Eq '"verdict":"(PASS|VIOLATION|HUMAN_REVIEW)"' || fail "no verdict for $ID: $body"
curl -s "$BASE/metrics" | grep -q '"audited"' || fail "/metrics has no audited field"
curl -s "$BASE/" | grep -q 'VoiceGuard' || fail "dashboard page missing"
[ "$(code -XPOST --data-binary 'nonsense' "$BASE/calls")" = 400 ] || fail "malformed body was not rejected with 400"
echo "SMOKE OK: $ID -> $(printf '%s' "$body" | sed -E 's/.*"verdict":"([A-Z_]+)".*/\1/')"
