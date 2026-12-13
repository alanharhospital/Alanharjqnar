# Headless verification suite — Al-Anhar clinical core (BATCH 1 + BATCH 2)

Everything here runs **without Android, without Gradle, and without network access at run time**.
It exists so the clinical logic can be proven correct on any machine, and so the evidence survives a
session reset.

```bash
./verification/fetch_toolchain.sh     # once: JDK + K2 compiler into .cache/ (~170 MB, gitignored)
./verification/run_all_checks.sh      # compiles the core and runs every suite
```

Last full run on branch `arena/abe57aee-alanharjqnar` → `ALL VERIFICATION SUITES PASSED`.

```
== BATCH 2 ==
  GRAPH          GRAPH CHECKS PASSED
  DRUGS          DRUG SYNONYM CHECKS PASSED
  MEMORY         MEMORY CHECKS PASSED
  ASSETS         ASSET INVENTORY PASSED
  CLOUDFLARE     CLOUDFLARE GATEWAY CHECKS PASSED
  CLINICAL       CLINICAL REASONING CHECKS PASSED
  CONSULTANT     UNIVERSAL CONSULTANT CHECKS PASSED
  PREFLIGHT      CLINICAL PREFLIGHT PASSED     <- malaria simulation, see docs/VERIFICATION.md
== BATCH 1 (regression) ==
  VAULT          VAULT CHECKS PASSED
  GATE           ALL CHECKS PASSED
  HANDOFF        HANDOFF ALL PASSED
  EMERGENCY      ALL NEW UNIT TESTS PASSED (7)
  CRCL           CRCL EVALUATOR CHECKS PASSED
  UI-CONTRACT    UI CONTRACT CHECKS PASSED
== SHA-256 GATE FILES ==
  GATE-HASHES    14/14 OK
```

## What each suite proves

| Suite | File | Proves |
|---|---|---|
| **GRAPH** | `GraphCheck.kt` | 258-node / 231-edge graph loads in ~93 ms; edge traversal resolves `ACS_STEMI` at 80 %; unknown ids return empty; **50/50 benchmark cases pass, 100.00 % diagnosis accuracy, 0 contraindicated suggestions, 0 protocol leaks** in ~340 ms |
| **DRUGS** | `DrugSynonymCheck.kt` | 13 pharmacopeia rows; every synonym key in the glossary resolves to a real drug; all four CrCl bands bucket correctly; null CrCl falls back to standard dose; supplement rows are flagged; a miss never fabricates a dose |
| **MEMORY** | `MemoryCheck.kt` | +504 KB for the whole runtime; +78 KB after 40 traversals + 40 full benchmark replays; singleton and snapshot are identical instances (no leak) |
| **ASSETS** | `AssetInventory.kt` | every declared asset constant exists on disk; the optional graph document is correctly reported absent; all vault files are non-trivial |
| **VAULT** | `VaultCheck.kt` | BATCH 1: 5 Mandell + 4 CMDT + 3 calculators + 7 tree nodes, warm access 0.0008 ms/call, topic-scoped capsule lookup, cold load < 1000 ms |
| **GATE** | `GateCheck.kt` | BATCH 1: typo-tolerant search (`maycardi infraction`), malaria topic never leaks cirrhosis/SBP, offline notices exact |
| **HANDOFF** | `HandoffCheck.kt` | case → guidelines topic hand-off, including the unresolved-topic notice |
| **EMERGENCY** | `EmergencyTests.kt` | 7 unit tests incl. the exact required AR/EN notice strings |
| **CRCL** | `EvaluatorCheck.kt` | the Cockcroft-Gault lambda used by `CalculatorsScreen` (male/female/comma/Arabic decimal separator/missing input) |
| **UI-CONTRACT** | `UiContractCheck.kt` | by reflection: every symbol the Compose layer calls actually exists with the expected arity |

## Why the shims exist

`org.json`, `android.util.Log` and `android.content.Context` are not on a desktop JVM.

* `shims/orgjson/JsonShim.kt` — a faithful subset of Android's bundled `org.json` (the app still uses
  the **real** one at run time; this shim is test-only and adds **zero** Gradle dependencies).
* `shims/android/AndroidShim.kt` — `Context`/`AssetManager` that read `app/src/main/assets`.
* `shims/android/LogShim.kt` — `android.util.Log`.

## Honest limits

Compose/AndroidX jars are not available in this environment, so `@Composable` code is **verified
structurally, not compiled** (brace balance + `UiContractCheck` reflection). `AiCaseFailoverOrchestrator`
also cannot compile here (Android Keystore/Base64). One `./gradlew :app:assembleDebug` on a developer
machine is still required before release.

`PREFLIGHT` therefore asserts the *decisions* around the network — which tier runs first, what each
timeout is, which investigations are demanded or suppressed, what the prompt is allowed to cite — and
never claims the Worker answered. The live half is `worker_preflight.sh`, documented in
`docs/VERIFICATION.md` and run by CI as an advisory step.

## Helper scripts

| Script | Purpose |
|---|---|
| `run_all_checks.sh` | the full suite, exit code 0 = green |
| `compile_android_free.sh` | compiles only the Android-free core (fast iteration) |
| `fetch_toolchain.sh` | rebuilds `.cache/` (JDK + K2 compiler) |
| `ApiAudit.py` | static check that every `Type.member` referenced by the UI exists |
| `apk_size_gate.sh <apk>` | the 38.00 MB release ceiling; CI runs it between build and publish |
| `worker_preflight.sh` | live probe of the hospital's Cloudflare Worker (see `docs/VERIFICATION.md` §1) |
| `DrugProbe.kt`, `GraphDebug.kt`, `GraphDebug2.kt`, `DebugTopic.kt`, `Dbg2.kt`, `Dbg3.kt` | exploratory probes kept as evidence of how the matchers were tuned |
