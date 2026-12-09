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
CPX="$KJ/kotlin-stdlib-2.3.10-RC.jar:$KJ/kotlin-jupyter-kernel-0.19.0-944-all.jar"
A=app/src/main/java/com/example
OUT=${1:-.cache/out/core}

if [ ! -x "$JAVA" ] || [ ! -f "$KJ/kotlin-stdlib-2.3.10-RC.jar" ]; then
  echo "Toolchain missing. Run verification/fetch_toolchain.sh first." >&2
  exit 2
fi

rm -rf "$OUT"
"$JAVA" --enable-native-access=ALL-UNNAMED -cp "$CPX" \
  org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
  -no-stdlib -cp "$CPX" -d "$OUT" \
  verification/StubModels.kt \
  verification/shims/android/AndroidShim.kt \
  verification/shims/android/LogShim.kt \
  verification/shims/orgjson/JsonShim.kt \
  $A/core/search/MedicalSearchAccelerator.kt \
  $A/core/search/ClinicalSearchResilience.kt \
  $A/core/clinical/ClinicalTopicScopeGuard.kt \
  $A/core/clinical/ClinicalTopicHandoff.kt \
  $A/core/clinical/ClinicalProtocolResolver.kt \
  $A/core/clinical/GraphTextKernel.kt \
  $A/core/clinical/ClinicalGraphRuntimeEngine.kt \
  $A/domain/clinical/LocalClinicalVault.kt \
  $A/domain/clinical/ObstetricEmergency.kt \
  $A/domain/clinical/model/*.kt \
  $A/core/registration/ClinicianRegistration.kt \
  $A/core/registration/ClinicianRegistrationStore.kt \
  $A/data/remote/LiveLiteratureSearch.kt \
  $A/data/remote/ai/AiFailoverEngine.kt \
  $A/data/remote/ai/AiRoutingGateway.kt \
  $A/data/remote/ai/OfflineClinicalRetrieval.kt \
  $A/core/storage/ExtendedVaultLoader.kt \
  $A/core/storage/UniversalVaultSearch.kt 2>&1 | grep -E "error:" | head -40

if [ -d "$OUT/com/example" ]; then
  echo "COMPILE OK -> $OUT"
else
  echo "COMPILE FAILED" >&2
  exit 1
fi
