#!/usr/bin/env bash
# Usage: scripts/fill-submission.sh "Full Name" "College Name, Roll Number" "https://github.com/you/yubi-challenge-voiceguard" [SHA]
# Replaces the header placeholders. Pass the SHA only if the coordinator accepts a SHA that is not inside the commit it names.
set -euo pipefail
cd "$(dirname "$0")/.."
[ $# -ge 3 ] || { echo "usage: $0 NAME 'COLLEGE, ROLL' REPO_URL [SHA]" >&2; exit 2; }
python3 - "$@" <<'PY'
import sys
name, college, url = sys.argv[1:4]
sha = sys.argv[4] if len(sys.argv) > 4 else None
s = open('SUBMISSION.md').read()
for old, new in (('<NAME>', name), ('<COLLEGE, ROLL>', college), ('<REPOSITORY URL>', url)):
    s = s.replace(old, new)
if sha: s = s.replace('<SHA>', sha)
open('SUBMISSION.md', 'w').write(s)
PY
scripts/check-submission.sh || true
