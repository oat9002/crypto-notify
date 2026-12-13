#!/usr/bin/env bash
# Boot the packaged app with dummy credentials and check the HTTP routes.
# Uses no real keys and sends nothing: Telegram is unconfigured and the Notify cron is set to 2099.
# Usage: scripts/smoke-test.sh [--no-stage]
set -euo pipefail

cd "$(dirname "$0")/.."
port="${SMOKE_PORT:-18080}"
key="smoke-test-key"
log="target/smoke-test.log"

mkdir -p target
if [[ "${1:-}" != "--no-stage" ]]; then
  if ! sbt -batch stage >target/smoke-stage.log 2>&1; then
    echo "FAIL: sbt stage failed"
    tail -50 target/smoke-stage.log
    exit 1
  fi
fi

# Start from a clean environment so no real CRYPTO_NOTIFY_* value leaks in.
env -i PATH="$PATH" HOME="$HOME" ${JAVA_HOME:+JAVA_HOME="$JAVA_HOME"} \
  ${JAVA_TOOL_OPTIONS:+JAVA_TOOL_OPTIONS="$JAVA_TOOL_OPTIONS"} \
  CRYPTO_NOTIFY_PORT="$port" \
  CRYPTO_NOTIFY_API_KEY="$key" \
  CRYPTO_NOTIFY_SATANG_API_KEY=dummy \
  CRYPTO_NOTIFY_SATANG_API_SECRET=dummy \
  CRYPTO_NOTIFY_SATANG_API_USER_ID=0 \
  CRYPTO_NOTIFY_NOTIFY_CRON="0 0 0 1 1 ? 2099" \
  target/universal/stage/bin/crypto-notify >"$log" 2>&1 &
pid=$!
trap 'kill "$pid" 2>/dev/null || true; wait "$pid" 2>/dev/null || true' EXIT

started=false
for _ in $(seq 1 90); do
  if curl -s -o /dev/null "http://localhost:$port/"; then
    started=true
    break
  fi
  kill -0 "$pid" 2>/dev/null || { echo "FAIL: app exited during startup"; tail -50 "$log"; exit 1; }
  sleep 1
done
if [[ "$started" != true ]]; then
  echo "FAIL: app did not answer on port $port within 90s"
  tail -50 "$log"
  exit 1
fi

failures=0
check() { # name, expected status, curl args...
  local name=$1 expected=$2
  shift 2
  local status
  status=$(curl -s -o /dev/null -w '%{http_code}' "$@" || true)
  if [[ "$status" == "$expected" ]]; then
    echo "PASS $name -> $status"
  else
    echo "FAIL $name -> $status (expected $expected)"
    failures=$((failures + 1))
  fi
}

check "GET /"                        200 "http://localhost:$port/"
check "GET /healthCheck"             200 "http://localhost:$port/healthCheck"
check "GET /notify without apiKey"   400 "http://localhost:$port/notify"
check "GET /notify with wrong apiKey" 401 -H "apiKey: wrong" "http://localhost:$port/notify"

if grep -Eq 'Exception|\bERROR\b' "$log"; then
  echo "WARN errors in app log ($log):"
  grep -E 'Exception|\bERROR\b' "$log" | head -20
fi

[[ $failures -eq 0 ]] && echo "SMOKE TEST PASSED" || { echo "SMOKE TEST FAILED ($failures)"; exit 1; }
