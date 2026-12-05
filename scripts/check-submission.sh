#!/usr/bin/env bash
# Fails if SUBMISSION.md is over 800 words or still has <PLACEHOLDERS>. The SHA placeholder is reported separately
# because a commit cannot contain its own SHA: agree with the coordinator how it is delivered.
set -uo pipefail
cd "$(dirname "$0")/.."
words=$(wc -w < SUBMISSION.md); rc=0
echo "words: $words / 800"
[ "$words" -le 800 ] || { echo "FAIL: over 800 words"; rc=1; }
for p in '<NAME>' '<COLLEGE, ROLL>' '<REPOSITORY URL>'; do
  grep -qF "$p" SUBMISSION.md && { echo "FAIL: placeholder still present: $p"; rc=1; }
done
grep -qF '<SHA>' SUBMISSION.md && echo "NOTE: <SHA> placeholder remains (expected until the final commit exists)"
exit $rc
