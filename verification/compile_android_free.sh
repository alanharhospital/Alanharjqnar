#!/usr/bin/env bash
# Compiles the Android-free surface of the clinical core (0 new Gradle deps required).
#
# Requires the local verification toolchain in .cache/ (JDK + the K2 compiler that ships inside
# the Kotlin Jupyter kernel jar). Those binaries are gitignored because of their size; fetch them
# with verification/fetch_toolchain.sh if .cache/ is empty.
set -uo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

JAVA=${JAVA:-.cache/jdk/java-runtime/bin/java}
KJ=${KJ:-.cache/tools/kj/run_kotlin_kernel/jars}
# Tolerate a toolchain fetched without the `kj` alias (see fetch_toolchain.sh step 3).
if [ ! -d "$KJ" ] && [ -d .cache/tools/run_kotlin_kernel/jars ]; then
  KJ=.cache/tools/run_kotlin_kernel/jars
fi
CPX="$KJ/kotlin-stdlib-2.3.10-RC.jar:$KJ/kotlin-jupyter-kernel-0.19.0-944-all.jar"
A=app/src/main/java/com/example
OUT=${1:-.cache/out/core}

if [ ! -x "$JAVA" ] || [ ! -f "$KJ/kotlin-stdlib-2.3.10-RC.jar" ]; then
  echo "Toolchain missing. Run verification/fetch_toolchain.sh first." >&2
  exit 2
fi


# Guard: a blank or unterminated line inside a backslash-continued list silently truncates the
# file list, which previously meant the compiler never saw a required source and produced
# cascading "unresolved reference" errors far from the real cause.
python3 - "$0" <<'PYGUARD'
import sys, re
raw = open(sys.argv[1], encoding="utf-8").read()
# Strip the heredoc body so the guard's own source text can never be scanned as the file list.
raw = re.sub(r"<<'PYGUARD'.*?\nPYGUARD\n", "", raw, flags=re.S)
lines = raw.split("\n")
start = next((i for i, l in enumerate(lines) if "K2JVMCompiler" in l), None)
end = next((i for i, l in enumerate(lines) if "2>&1" in l and "grep" in l), None)
if start is not None and end is not None and end > start:
    broken = [i + 1 for i in range(start + 1, end)
              if lines[i].strip() and not lines[i].rstrip().endswith(chr(92))]
    if broken:
        sys.stderr.write("compile list has broken continuations at lines %s\n" % broken)
        sys.exit(3)
PYGUARD
if [ $? -ne 0 ]; then
  echo "COMPILE FAILED (script integrity)" >&2
  exit 3
fi

rm -rf "$OUT"
"$JAVA" --enable-native-access=ALL-UNNAMED -cp "$CPX" \
  org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
  -no-stdlib -cp "$CPX" -d "$OUT" \
  verification/StubModels.kt \
  verification/shims/android/AndroidShim.kt \
  verification/shims/android/LogShim.kt \
  verification/shims/android/ResourcesShim.kt \
  verification/shims/orgjson/JsonShim.kt \
  verification/shims/stubs/AiProviderIdStub.kt \
  $A/core/search/MedicalSearchAccelerator.kt \
  $A/core/search/ClinicalSearchResilience.kt \
  $A/core/clinical/HospitalCapsuleIndex.kt \
  $A/core/clinical/ClinicalTopicScopeGuard.kt \
  $A/core/clinical/ClinicalTopicHandoff.kt \
  $A/core/clinical/ClinicalProtocolResolver.kt \
  $A/core/clinical/GraphTextKernel.kt \
  $A/core/clinical/ClinicalGraphRuntimeEngine.kt \
  $A/domain/clinical/LocalClinicalVault.kt \
  $A/domain/clinical/ObstetricEmergency.kt \
  $A/domain/clinical/model/*.kt \
  $A/domain/labs/*.kt \
  $A/core/registration/ClinicianRegistration.kt \
  $A/core/registration/ClinicianRegistrationStore.kt \
  $A/data/remote/LiveLiteratureSearch.kt \
  $A/data/remote/ai/AiFailoverEngine.kt \
  $A/data/remote/ai/CloudflareWorkersAiProvider.kt \
  $A/data/remote/ai/AiRoutingGateway.kt \
  $A/data/remote/ai/ClinicalConsultantPrompt.kt \
  $A/data/remote/ai/ConsultLanguage.kt \
  $A/data/remote/ai/GatewayFailureText.kt \
  $A/data/remote/ai/ClinicalReasoning.kt \
  $A/data/remote/ai/CloudflareWorkersAiProvider.kt \
  $A/core/search/ClinicalDeepLinks.kt \
  $A/data/repository/AiCaseTierPlan.kt \
  $A/data/remote/ai/DynamicKnowledgeIngestion.kt \
  $A/data/remote/ai/ResearchVaultGrounding.kt \
  $A/data/remote/ai/AssistantGroundingEnvelope.kt \
  $A/data/remote/ai/GroqChatProvider.kt \
  $A/data/remote/ai/GeminiRestChatProvider.kt \
  $A/data/remote/ai/OfflineClinicalRetrieval.kt \
  $A/core/storage/ExtendedVaultLoader.kt \
  $A/core/storage/UniversalVaultSearch.kt \
  $A/core/security/HospitalKeyPolicy.kt \
  $A/core/security/HospitalCredentials.kt 2>&1 | grep -E "error:" | head -40

if [ -d "$OUT/com/example" ]; then
  echo "COMPILE OK -> $OUT"
else
  echo "COMPILE FAILED" >&2
  exit 1
fi
