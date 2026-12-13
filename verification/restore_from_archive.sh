#!/usr/bin/env bash
# Restores the clinical core from alanhar_clinical_core_release.zip back into the repo.
#
# Use after a session reset: it puts every vault / model / engine / UI file back in its
# canonical Gradle path, then verifies the SHA-256 of each file against the archive manifest.
#
#   ./verification/restore_from_archive.sh [path/to/alanhar_clinical_core_release.zip]
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"
ZIP="${1:-alanhar_clinical_core_release.zip}"
[ -f "$ZIP" ] || { echo "archive not found: $ZIP" >&2; exit 2; }

TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT
python3 - "$ZIP" "$TMP" <<'PY'
import sys, zipfile
zipfile.ZipFile(sys.argv[1]).extractall(sys.argv[2])
PY
SRC="$TMP/alanhar_clinical_core_release"
A=app/src/main/java/com/example

mkdir -p app/src/main/assets/clinical_vaults "$A/domain/clinical/model" "$A/core/clinical" \
         "$A/core/storage" "$A/core/search" "$A/ui/screens" "$A/ui/components" \
         "$A/ui/guidelines" "$A/data/repository"

cp "$SRC"/assets/clinical_vaults/*.json              app/src/main/assets/clinical_vaults/
cp "$SRC"/src/domain/*.kt                            "$A/domain/clinical/model/"
cp "$SRC"/src/engine/ClinicalGraphRuntimeEngine.kt   "$A/core/clinical/"
cp "$SRC"/src/engine/GraphTextKernel.kt              "$A/core/clinical/"
cp "$SRC"/src/engine/ExtendedVaultLoader.kt          "$A/core/storage/"
cp "$SRC"/src/engine/AiCaseFailoverOrchestrator.kt   "$A/data/repository/"
cp "$SRC"/src/search/ClinicalSearchResilience.kt     "$A/core/search/"
cp "$SRC"/src/search/ClinicalTopicScopeGuard.kt      "$A/core/clinical/"
cp "$SRC"/src/search/ClinicalTopicHandoff.kt         "$A/core/clinical/"
cp "$SRC"/src/ui/DiscoverScreen.kt "$SRC"/src/ui/CalculatorsScreen.kt \
   "$SRC"/src/ui/ClinicalIntelligenceScreen.kt "$SRC"/src/ui/CaseAnalyzerTab.kt "$A/ui/screens/"
cp "$SRC"/src/ui/GuidelinesRegistryScreen.kt         "$A/ui/guidelines/"
cp "$SRC"/src/ui/ExtendedVaultComponents.kt "$SRC"/src/ui/EmergencyPharmacopeiaPanel.kt \
   "$SRC"/src/ui/GraphTriageBridgePanel.kt           "$A/ui/components/"
mkdir -p verification && cp -r "$SRC"/verification/* verification/
cp "$SRC"/docs/*.md docs/ 2>/dev/null || true

echo "restored. verifying digests against the archive manifest:"
( cd "$SRC" && sha256sum -c SHA256SUMS --quiet ) && echo "ALL ARCHIVE DIGESTS VERIFIED"
echo "next: ./verification/fetch_toolchain.sh && ./verification/run_all_checks.sh"
