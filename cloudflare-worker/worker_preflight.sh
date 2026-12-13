#!/usr/bin/env bash
# Gateway pre-flight for CI.
#
# Runs the pure gate first (no network, no npm): it proves the clinical mandate, the three headings, the
# CORS policy and the JSON envelope. Then, only if the miniflare dev dependency happens to be installed,
# runs the real workerd gate. CI installs nothing here on purpose — a Worker change must never be able to
# break the Android build because npm was slow.
#
# Exit 0 = pass or skip, 1 = a gate failed, 2 = setup problem worth surfacing.
set -uo pipefail
cd "$(dirname "$0")"

FAIL=0

echo "== GATEWAY (pure) =="
PURE_OUT=$(node verify-gateway.mjs 2>&1)
echo "$PURE_OUT" | grep -E "^FAIL" | sed 's/^/     /'
echo "$PURE_OUT" | tail -1 | sed 's/^/     /'
echo "$PURE_OUT" | grep -q "GATEWAY VERIFY PASSED" && echo "  GATEWAY-PURE  PASSED" || { echo "  GATEWAY-PURE  FAILED"; FAIL=1; }

if [ -d node_modules/miniflare ]; then
  echo "== GATEWAY (workerd) =="
  RT_OUT=$(node verify-runtime.mjs 2>&1)
  echo "$RT_OUT" | grep -E "^FAIL|round-trip" | sed 's/^/     /'
  echo "$RT_OUT" | grep -q "RUNTIME VERIFY PASSED" && echo "  GATEWAY-RUNTIME  PASSED" || { echo "  GATEWAY-RUNTIME  FAILED"; FAIL=1; }
else
  echo "== GATEWAY (workerd) =="
  echo "     skipped — run 'npm install' in cloudflare-worker/ to enable the real-runtime gate"
fi

echo
[ "$FAIL" -eq 0 ] && echo "CLINICAL GATEWAY PREFLIGHT PASSED" || echo "CLINICAL GATEWAY PREFLIGHT FAILED"
exit "$FAIL"
