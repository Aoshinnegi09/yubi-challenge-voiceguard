#!/usr/bin/env bash
# Prints the immutable digest of each base image in the Dockerfile. Paste the result over the FROM lines.
set -euo pipefail
cd "$(dirname "$0")/.."
for img in $(grep -E '^FROM ' Dockerfile | awk '{print $2}' | sort -u); do
  docker pull -q "$img" >/dev/null
  docker inspect --format '{{index .RepoDigests 0}}' "$img" | sed "s|^|$img -> |"
done
