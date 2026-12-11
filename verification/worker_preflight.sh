#!/usr/bin/env bash
# Does the hospital's Cloudflare Worker answer right now?
#
# This is the "verify before you download" half of the pre-flight. It talks to the real endpoint the APK
# talks to, with the same request the APK sends, and prints the parsed answer plus latency.
#
#   ./verification/worker_preflight.sh                    # malaria prompt, 40 s read timeout
#   PROMPT='ما جرعة الفانيومايسين؟' ./verification/worker_preflight.sh
#   ENDPOINT=https://... ./verification/worker_preflight.sh
#
# Exit codes: 0 = the Worker answered with usable text. 1 = it answered but the body had no text.
#             2 = transport failure (no route, TLS, HTTP error status).
#
# The request is one field, because that is the Worker's contract:
#     POST <endpoint>  Content-Type: application/json; charset=utf-8
#     {"prompt": "..."}
# and a usable answer is any of the envelopes CloudflareWorkersAiProvider.extractText accepts. The parse
# below mirrors that function's order so a passing probe means a working APK, not merely a 200.
set -uo pipefail

ENDPOINT=${ENDPOINT:-https://alanhar-ai-gatewaya.ammaralqhwi20.workers.dev/}
TIMEOUT=${TIMEOUT:-40}
PROMPT=${PROMPT:-'A 34-year-old man returns from West Africa with fever, rigors and confusion. Severe falciparum malaria is suspected. In one short paragraph: what confirms the diagnosis, and what is the first-line treatment with its dose? Reply in English.'}

BODY_FILE=$(mktemp)
trap 'rm -f "$BODY_FILE"' EXIT

# JSON-encode the prompt without needing jq: escape backslashes and quotes, then wrap.
ESCAPED=$(printf '%s' "$PROMPT" | sed -e 's/\\/\\\\/g' -e 's/"/\\"/g' | tr -d '\n')
PAYLOAD="{\"prompt\": \"$ESCAPED\"}"

echo "POST $ENDPOINT"
START_MS=$(date +%s%3N)
STATUS=$(curl -sS -o "$BODY_FILE" -w '%{http_code}' \
  --max-time "$TIMEOUT" \
  -X POST "$ENDPOINT" \
  -H 'Content-Type: application/json; charset=utf-8' \
  -H 'Accept: application/json' \
  --data-binary "$PAYLOAD" 2>/tmp/worker_preflight_err) || STATUS=000
END_MS=$(date +%s%3N)
LATENCY=$(( END_MS - START_MS ))

echo "HTTP $STATUS in ${LATENCY} ms"
if [ "$STATUS" = "000" ]; then
  echo "FAIL worker.transport: $(cat /tmp/worker_preflight_err 2>/dev/null)" >&2
  echo "::error title=WORKER PREFLIGHT::transport failure reaching $ENDPOINT"
  exit 2
fi

BODY=$(cat "$BODY_FILE")
if [ -z "$BODY" ]; then
  echo "FAIL worker.body: empty response" >&2
  echo "::error title=WORKER PREFLIGHT::HTTP $STATUS with an empty body"
  exit 1
fi
echo "first 400 bytes of the body:"
printf '%s\n' "$BODY" | head -c 400
echo

if [ "$STATUS" -lt 200 ] || [ "$STATUS" -ge 300 ]; then
  echo "FAIL worker.http: $STATUS (a non-2xx body is the Worker's own error text)" >&2
  echo "::error title=WORKER PREFLIGHT::HTTP $STATUS from the gateway"
  exit 2
fi

# Mirror extractText: response -> choices[0].message.content -> choices[0].text -> result.response ->
# result (string) -> text -> output -> plain body.
python3 - "$BODY_FILE" <<'PY'
import json, sys
raw = open(sys.argv[1], encoding="utf-8", errors="replace").read().strip()
try:
    obj = json.loads(raw)
except Exception:
    # A plain-text Worker response is a valid answer.
    print("PASS worker.answered.plain_text (%d chars)" % len(raw))
    sys.exit(0)
if isinstance(obj, str):
    print("PASS worker.answered.json_string (%d chars)" % len(obj)); sys.exit(0)
candidates = []
candidates.append(obj.get("response"))
choices = obj.get("choices") or []
if choices:
    first = choices[0] or {}
    candidates.append((first.get("message") or {}).get("content"))
    candidates.append(first.get("text"))
result = obj.get("result")
if isinstance(result, dict):
    candidates.append(result.get("response"))
elif isinstance(result, str):
    candidates.append(result)
candidates += [obj.get("text"), obj.get("output")]
for c in candidates:
    if isinstance(c, str) and c.strip():
        print("PASS worker.answered (%d chars, envelope recognised)" % len(c.strip()))
        sys.exit(0)
print("FAIL worker.envelope: none of the accepted shapes carried text: %s" % raw[:200])
sys.exit(1)
PY
CODE=$?
if [ "$CODE" -ne 0 ]; then
  echo "::error title=WORKER PREFLIGHT::the gateway answered but the body carried no usable text"
fi
exit $CODE
