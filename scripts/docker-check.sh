#!/usr/bin/env bash
# Clean-cache Docker build, service start, health wait, smoke test, timing. Run from the repository root: make docker-check
# The image's default command is the batch end-to-end run (`docker run --rm voiceguard`); this script checks the `serve` mode.
set -euo pipefail
cd "$(dirname "$0")/.."
NAME=voiceguard-check; PORT="${PORT:-18080}"; LIMIT=180
cleanup() { docker rm -f "$NAME" >/dev/null 2>&1 || true; }
trap cleanup EXIT
cleanup
start=$(date +%s)
docker build --no-cache -t voiceguard:check .
docker run -d --name "$NAME" -p "127.0.0.1:$PORT:8080" \
  --health-cmd "java -cp out/main voiceguard.Main healthcheck" --health-interval 2s --health-timeout 4s --health-retries 15 \
  voiceguard:check serve >/dev/null
for _ in $(seq 1 60); do
  [ "$(docker inspect -f '{{.State.Health.Status}}' "$NAME")" = healthy ] && break
  [ "$(docker inspect -f '{{.State.Running}}' "$NAME")" = true ] || { docker logs "$NAME"; echo "container exited" >&2; exit 1; }
  sleep 1
done
[ "$(docker inspect -f '{{.State.Health.Status}}' "$NAME")" = healthy ] || { docker logs "$NAME"; echo "never became healthy" >&2; exit 1; }
bash scripts/smoke.sh "http://127.0.0.1:$PORT"
elapsed=$(( $(date +%s) - start ))
echo "docker-check: ${elapsed}s (limit ${LIMIT}s)"
[ "$elapsed" -le "$LIMIT" ] || { echo "over the 3 minute limit" >&2; exit 1; }
