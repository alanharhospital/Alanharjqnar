#!/usr/bin/env bash
# APK size gate — the only place the release budget is defined.
#
# The budget was a constant in a directive and nowhere in the build, so the published asset drifted
# 12,852 bytes past the 35.30 MB ceiling while CI reported success. A budget that is not checked by the
# thing that publishes the artifact is a wish. This script is called:
#
#   1. locally, on a built APK:            ./verification/apk_size_gate.sh <path-to.apk>
#   2. by CI, between the build and the publish step, where it fails the run.
set -uo pipefail

# 48.00 MB, decimal — PR-023 raised the ceiling from 38.00 MB to make room for the in-app capsule decks
# (Campbell's 15th and the merged Drive vault). Decimal MB because GitHub's asset listing and every size
# report in this repository use decimal MB; 42.5 MiB was the old unit confusion.
BUDGET_BYTES=${APK_BUDGET_BYTES:-48000000}
WARN_BYTES=$(( BUDGET_BYTES * 97 / 100 ))

APK="${1:-}"
if [ -z "$APK" ] || [ ! -f "$APK" ]; then
  echo "FAIL apk.size.gate: no APK at '${APK}'" >&2
  exit 2
fi

SIZE=$(wc -c < "$APK" | tr -d ' ')
HEADROOM=$(( BUDGET_BYTES - SIZE ))

printf 'APK: %s\n' "$APK"
printf 'size: %d bytes (%.2f MB)\n' "$SIZE" "$(awk -v s="$SIZE" 'BEGIN{print s/1000000}')"
printf 'budget: %d bytes (%.2f MB)\n' "$BUDGET_BYTES" "$(awk -v b="$BUDGET_BYTES" 'BEGIN{print b/1000000}')"
printf 'headroom: %d bytes\n' "$HEADROOM"

if [ "$SIZE" -gt "$BUDGET_BYTES" ]; then
  echo "FAIL apk.size: over the 48.00 MB ceiling by $(( SIZE - BUDGET_BYTES )) bytes" >&2
  echo "::error title=APK SIZE::${SIZE} bytes exceeds the ${BUDGET_BYTES}-byte ceiling"
  exit 1
fi

if [ "$SIZE" -gt "$WARN_BYTES" ]; then
  echo "WARN apk.size: within 3% of the ceiling (${HEADROOM} bytes left)"
  echo "::warning title=APK SIZE::${SIZE} bytes is within 3% of the ${BUDGET_BYTES}-byte ceiling"
fi

echo "APK SIZE GATE PASSED"
