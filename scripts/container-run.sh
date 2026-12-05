#!/bin/sh
# Container entry point. With no arguments it runs the same end-to-end check as `make run` and exits:
# tests, a 2,000-call sample audit with duplicate deliveries, audit-log verification, then the evaluation.
# With arguments it runs that CLI command instead, e.g. `docker run --rm -p 127.0.0.1:8080:8080 voiceguard serve`.
set -eu
if [ "$#" -gt 0 ]; then
  exec java -Xmx2g -cp out/main voiceguard.Main "$@"
fi
start=$(date +%s)
echo "== 1/3 tests"
java -cp out/main:out/test voiceguard.TestRunner
echo "== 2/3 sample audit (2,000 calls + 100 duplicate deliveries) and audit-log check"
java -Xmx2g -cp out/main voiceguard.Main demo
echo "== 3/3 evaluation (development, held-out and two sealed test sets)"
java -Xmx2g -cp out/main voiceguard.Main eval run/results.md --summary
echo "end-to-end run finished in $(( $(date +%s) - start )) s"
