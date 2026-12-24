# PR-023 — Offline capsules and strict citation binding

**Branch** `arena/133d409d-alanharjqnar` · **Base** `df78d82` (PR-022) · builds on PR #14

---

## 1. What the directive asked for, and what could be built today

| Directive item | Result |
|---|---|
| Raise the APK budget 38 MB → 48 MB | ✅ `verification/apk_size_gate.sh` — the single place the ceiling is defined — now defaults to `48000000`, and `.github/workflows/main.yml` names the step `Enforce APK size budget (48.00 MB)`. |
| Bundle `campbell_orthopaedics_15th.json` (±5 MB) | ⚠️ **receiving scaffold created**, `entries: []`, `status: "AWAITING_CONTENT"`. The 5 MB Campbell capsule body was not supplied with the directive and does not exist anywhere in this repository or in the connected Drive. |
| Bundle `alanhar_drive_vault_merged.json` (219 capsules) | ⚠️ **receiving scaffold created**, `declared_entries: 219`, `entries: []`, `status: "AWAITING_CONTENT"`. The Drive folder connected to this workspace holds **no capsule file** (`name contains 'capsule'` → 0 results; the only `application/json` is an unrelated 1.3 KB file). |
| Index them at boot into `LocalClinicalVault` | ✅ `ClinicalKnowledgeRepository.installHospitalCapsules()` runs before the pearls, under its own 6 s ceiling; `LocalClinicalVault.attachHospitalCapsules(index)` turns each capsule into a `ClinicalVaultEntry` **whose `id` is the `capsule_id`**. |
| Bind every citation to a real `capsule_id` | ✅ `HospitalCapsuleIndex` — three deterministic rungs (`capsule_id` in the text → exact citation label → book + chapter), then annotation. |
| Label anything unbound `[غير مُتحقَّق منه من أصول المستشفى]` | ✅ identical wording in both the PDF exporter (§13) and `CaseFusion.fuse`, idempotent, and asserted 75 ways. |
| Update `docs/gate_hashes.txt` | ✅ nine new pins; `27/27 OK`. |
| `run_all_checks.sh` green | ✅ **ALL VERIFICATION SUITES PASSED** (36 suites, incl. the new `CAPSULE-BIND` at 75 checks). |

No capsule content was invented. An empty scaffold that says so is worth more than 219 plausible paragraphs
nobody can defend in a morbidity meeting — and `CapsuleBindingCheck.kt` pins that emptiness so it cannot be
filled silently and pass review.

## 2. The binding rule (no model, no fuzzy scoring)

```
reference ──► contains an indexed capsule_id?            → "… — [capsule_id]"        BOUND
           ──► equals a capsule's citationLabel?         → "… — [capsule_id]"        BOUND
           ──► carries book title AND chapter reference? → "… — [capsule_id]"        BOUND
           ──► otherwise                                 → "… [غير مُتحقَّق منه من أصول المستشفى]"
```

The seventeen compiled decks (`LocalClinicalVault`) are hospital assets in the strict sense — they ship in
the APK with an id each — so `compiledDeckDocument()` exposes them to the binder. `verification` executes the
real Harrison malaria deck through this path and asserts it resolves to `vault_harrison_malaria` while a
model-style "Harrison's … 21st Ed, Chapter 275 (STEMI)" line does not.

## 3. The duplicate defect from the audit (§4e) is closed at the source

`annotateAll` deduplicates **by `capsule_id` first**, and only falls back to normalised text. The old
`.distinct()` compared whole formatted strings, so one guideline written two ways survived twice. Section 13
now also prints a provenance line (`◇ أصول الكبسولات المدمجة: … 0/219 (AWAITING_CONTENT)`) instead of implying a
complete corpus.

## 4. Two readers, one folder

`assets/clinical_knowledge/` now holds pearl decks and capsule documents. `DynamicKnowledgeIngestion` gained
`skippedAssets` (`"schema": "alanhar.hospital-capsule.v1"` → routed to `HospitalCapsuleIndex`), so a capsule
file is no longer reported as a corrupt textbook. **Skipped ≠ failed**, and `AssetInventory.kt` asserts both.

## 5. What the user must know before the next deploy

1. **Both capsule documents are empty by design.** Until real content lands, section 13 labels every
   model-written reference unverified — which is the directive's rule, and today also the truth.
2. The APK does **not** grow yet: the scaffolds are ~2 KB each. The 48 MB ceiling is headroom for the content,
   not a claim that 5 MB arrived.
3. The compiled Harrison/Davidson/Mandell decks are bound (they have ids), so their citations are *not*
   labelled unverified — the label is reserved for strings with no artefact behind them.
