#!/usr/bin/env bash
# Runs the complete headless verification suite for BATCH 1 + BATCH 2.
#
#   ./verification/run_all_checks.sh
#
# Exit code 0 = every suite passed. Each suite prints its own PASS/FAIL lines.
set -uo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

JAVA=${JAVA:-.cache/jdk/java-runtime/bin/java}
KJ=${KJ:-.cache/tools/kj/run_kotlin_kernel/jars}
CPX="$KJ/kotlin-stdlib-2.3.10-RC.jar:$KJ/kotlin-jupyter-kernel-0.19.0-944-all.jar"
CORE=.cache/out/core

# Always rebuild: a stale partially-populated output dir silently breaks every suite.
rm -rf "$CORE"
bash verification/compile_android_free.sh "$CORE" || exit 2

FAIL=0
run() { # <label> <dir> <mainclass> [extra sources...]
  local label="$1" dir="$2" main="$3"; shift 3
  rm -rf ".cache/out/$dir"
  "$JAVA" --enable-native-access=ALL-UNNAMED -cp "$CPX" \
    org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -cp "$CPX:$CORE" \
    -d ".cache/out/$dir" "$@" 2>&1 | grep -E "error:" | head -5
  local out
  out=$("$JAVA" --enable-native-access=ALL-UNNAMED -cp "$CPX:$CORE:.cache/out/$dir" "$main" 2>&1 | grep -vE "^W/|^WARNING")
  local last
  last=$(echo "$out" | tail -1)
  echo "$out" | grep -E "^FAIL" | sed 's/^/     /'
  printf "  %-14s %s\n" "$label" "$last"
  echo "$last" | grep -qiE "PASSED" || FAIL=1
}

echo "== BATCH 2 =="
run "GRAPH"       g  GraphCheckKt        verification/GraphCheck.kt
run "DRUGS"       d  DrugSynonymCheckKt  verification/DrugSynonymCheck.kt
run "MEMORY"      m  MemoryCheckKt       verification/MemoryCheck.kt
run "ASSETS"      a  AssetInventoryKt    verification/AssetInventory.kt
run "SYNDROME-DRUG" sdb SyndromeDrugBindingCheckKt verification/SyndromeDrugBindingCheck.kt
run "BATCH4"       b4  Batch4FormularyCheckKt verification/Batch4FormularyCheck.kt
run "SPRINT5"      s5  Sprint5CheckKt      verification/Sprint5Check.kt app/src/main/java/com/example/domain/calculators/CalculatorModels.kt app/src/main/java/com/example/domain/calculators/UnitConverters.kt app/src/main/java/com/example/domain/calculators/BedsideNursingCalculators.kt app/src/main/java/com/example/domain/calculators/GeneralAndSeverityCalculators.kt app/src/main/java/com/example/domain/calculators/RespiratoryAbgCalculators.kt app/src/main/java/com/example/domain/calculators/RespiratoryBatchR1Calculators.kt app/src/main/java/com/example/domain/calculators/RespiratoryBatchBCalculators.kt app/src/main/java/com/example/domain/calculators/RespiratoryBatchCCalculators.kt app/src/main/java/com/example/domain/calculators/MedicalCalculatorRegistry.kt
run "SPRINT6"      s6  com.example.verification.Sprint6Probe verification/Sprint6Probe.kt
run "BRUNNER"      br  com.example.verification.BrunnerIntegrationCheckKt verification/BrunnerIntegrationCheck.kt
run "KEY-POLICY"   kp  com.example.verification.KeyPolishCheckKt verification/KeyPolishCheck.kt
run "DUAL-CASCADE" dc  com.example.verification.DualCascadeCheckKt verification/DualCascadeCheck.kt
run "ZERO-NOISE"   zn  com.example.verification.ZeroNoiseCheckKt verification/ZeroNoiseCheck.kt
run "CLOUDFLARE"   cf  com.example.verification.CloudflareGatewayCheckKt verification/CloudflareGatewayCheck.kt app/src/main/java/com/example/data/remote/ai/AssistantGroundingEnvelope.kt app/src/main/java/com/example/data/remote/ai/ClinicalConsultantPrompt.kt
# The Case Analyzer's clinical judgement lives in ClinicalReasoning, which is already in the core
# compile set, so this suite needs no extra sources.
run "CLINICAL"     cr  com.example.verification.ClinicalReasoningCheckKt verification/ClinicalReasoningCheck.kt
# The assistant screen + 8 s ceiling contract. Born from a request for "proof": the two things
# asked for (the four-section split, the 8 s ceiling) had NO executable check — the screen has
# never been headlessly compilable, and the fallback test file that was grepped does not exist.
run "ASSISTANT"    asc com.example.verification.AssistantScreenContractCheckKt verification/AssistantScreenContractCheck.kt
run "CONSULTANT"   uc  com.example.verification.UniversalConsultantCheckKt verification/UniversalConsultantCheck.kt
# Pre-flight clinical simulation: malaria case through the planner, budget, investigation rules and
# citation contract. No network — the live Worker probe is Verification.md §6.
run "PREFLIGHT"    pf  com.example.verification.ClinicalPreflightCheckKt verification/ClinicalPreflightCheck.kt
# PR-004 — the Case Analyzer's scan reader: catalog, unit conversions, parser, binder. Pure Kotlin,
# executed here because the Compose screen that hosts the camera button cannot be compiled headlessly.
run "LABSCAN"     ls com.example.verification.LabScanReaderCheckKt verification/LabScanReaderCheck.kt
# PR-004 — the MarkItDown decks produced by toolbox/markitdown, read back through the app's own parser.
run "MD-INGEST"   md com.example.verification.MarkdownIngestCheckKt verification/MarkdownIngestCheck.kt
# PR-006 — the four-quadrant capsule reader: JSON reader, schema gate, seven-day cacheDir envelope,
# endpoint classification and the load algorithm, all executed against the bot's own fixtures.
run "CAPSULE"     cp com.example.verification.ClinicalCapsuleCheckKt verification/ClinicalCapsuleCheck.kt
run "FIREBASE"     fb  com.example.verification.FirebaseProviderCheckKt verification/FirebaseProviderCheck.kt verification/shims/firebase/FirebaseAiStub.kt verification/shims/firebase/FirebaseAi.kt verification/shims/firebase/BuildConfigShim.kt verification/shims/firebase/FirebaseAppShim.kt verification/shims/firebase/appcheck/FirebaseAppCheckShim.kt verification/shims/android/IntentShim.kt verification/shims/android/ResourcesShim.kt verification/shims/firebase/appcheck/debug/DebugAppCheckProviderFactory.kt verification/shims/firebase/appcheck/recaptcha/RecaptchaAppCheckProviderFactory.kt app/src/main/java/com/example/core/firebase/AppCheckHelper.kt app/src/main/java/com/example/data/remote/ai/AiFailoverEngine.kt app/src/main/java/com/example/data/remote/ai/FirebaseGeminiProvider.kt app/src/main/java/com/example/data/remote/ai/AssistantProviderChain.kt app/src/main/java/com/example/data/remote/ai/CloudflareWorkersAiProvider.kt app/src/main/java/com/example/data/remote/ai/AssistantGroundingEnvelope.kt app/src/main/java/com/example/data/remote/ai/ClinicalConsultantPrompt.kt app/src/main/java/com/example/data/remote/ai/GroqChatProvider.kt
echo "== BATCH 1 (regression) =="
run "VAULT"       v  vaultcheck.VaultCheckKt verification/VaultCheck.kt
run "GATE"        gc GateCheckKt         verification/GateCheck.kt
run "HANDOFF"     h  HandoffCheckKt      verification/HandoffCheck.kt
run "EMERGENCY"   em gatestub.EmergencyTestsKt verification/EmergencyTests.kt app/src/main/java/com/example/ui/guidelines/GuidelinesStrings.kt
run "CRCL"        ev EvaluatorCheckKt    verification/EvaluatorCheck.kt app/src/main/java/com/example/domain/dosage/ClinicalDosageEngine.kt
run "UI-CONTRACT" u  UiContractCheckKt   verification/UiContractCheck.kt app/src/main/java/com/example/domain/dosage/ClinicalDosageEngine.kt
echo "== LOCALIZED COPY CONTRACT =="
rm -rf .cache/out/mus .cache/out/cons
"$JAVA" --enable-native-access=ALL-UNNAMED -cp "$CPX" \
  org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -cp "$CPX" -d .cache/out/mus \
  app/src/main/java/com/example/domain/updates/MedicalUpdatesModels.kt \
  app/src/main/java/com/example/ui/updates/MedicalUpdatesStrings.kt 2>&1 | grep -E "error:" | head -5
"$JAVA" --enable-native-access=ALL-UNNAMED -cp "$CPX" \
  org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -cp "$CPX:.cache/out/mus" \
  -d .cache/out/cons verification/LocalizedCopyContract.kt 2>&1 | grep -E "error:" | head -5
COPYOUT=$("$JAVA" --enable-native-access=ALL-UNNAMED -cp "$CPX:.cache/out/mus:.cache/out/cons" LocalizedCopyContractKt 2>&1)
echo "$COPYOUT" | grep -E "^FAIL" | sed 's/^/     /'
printf "  %-14s %s\n" "COPY-CONTRACT" "$(echo "$COPYOUT" | tail -1)"
echo "$COPYOUT" | grep -q "COPY CONTRACT PASSED" || FAIL=1

echo "== COMPOSE STATIC AUDIT =="
AUDITOUT=$(python3 verification/ApiAudit.py 2>&1)
echo "$AUDITOUT" | sed 's/^/     /'
echo "$AUDITOUT" | grep -q "API AUDIT PASSED" || FAIL=1

echo "== SHA-256 GATE FILES =="
python3 - <<'PY'
import hashlib, os
ok = tot = 0
for line in open('docs/gate_hashes.txt', encoding='utf-8'):
    parts = line.split()
    if len(parts) < 2 or line.startswith('#'):
        continue
    tot += 1
    ok += bool(os.path.exists(parts[-1]) and hashlib.sha256(open(parts[-1], 'rb').read()).hexdigest() == parts[0])
print(f"  GATE-HASHES    {ok}/{tot} OK")
raise SystemExit(0 if ok == tot else 1)
PY
[ $? -ne 0 ] && FAIL=1

echo "== WORKER GATEWAY (routes, envelopes, capsule store — pure, no account) =="
# The gateway is executed here, not read. `cloudflare-worker/verify-gateway.mjs` imports handleRequest and
# issues real Requests: the OpenAI door, the capsule route and the four failure codes around it, plus the
# 66 clinical and envelope checks that came before. Node only — no wrangler, no miniflare, no network.
if command -v node >/dev/null 2>&1; then
  WOUT=$( (cd cloudflare-worker && node verify-gateway.mjs) 2>&1 )
  echo "$WOUT" | grep -E "^FAIL " | sed 's/^/     /'
  printf "  %-14s %s\n" "WORKER-GATEWAY" "$(echo "$WOUT" | tail -1 | sed 's/^ *//')"
  echo "$WOUT" | grep -q "GATEWAY VERIFY PASSED" || FAIL=1

  # The account-side tooling is JavaScript too, and a syntax error there is discovered at the worst
  # possible moment (mid-incident, holding a phone). `node --check` costs milliseconds.
  for f in cloudflare/waf-exception.mjs cloudflare-worker/smoke-live.mjs cloudflare-worker/verify-gateway.mjs; do
    if node --check "$f" 2>/dev/null; then
      printf "  %-14s %s\n" "JS-SYNTAX" "$f OK"
    else
      printf "  %-14s %s\n" "JS-SYNTAX" "$f FAILED"; FAIL=1
    fi
  done
else
  printf "  %-14s %s\n" "WORKER-GATEWAY" "SKIPPED (no node on this machine)"
fi

echo "== KNOWLEDGE PIPELINE (Colab notebook + family parity) =="
python3 verification/knowledge_pipeline_check.py || FAIL=1

echo "== AUTONOMOUS WHO SYNC (workflow + script + evidence gate) =="
python3 verification/autonomous_sync_check.py || FAIL=1
echo
[ $FAIL -eq 0 ] && echo "ALL VERIFICATION SUITES PASSED" || echo "SOME SUITES FAILED"
exit $FAIL
