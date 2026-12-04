# Al-Anhar Clinical Search, Circuit-Breaker & Level-4 Offline Pharmacological Specification

## 1. Scientific Boolean Query Builder (`buildClinicalQuery` — Batch 18)
- **File**: `app/src/main/java/com/example/data/remote/MultiDatabaseSearchService.kt`
- **Rule (`scientific-search-query-builder` B18)**:
  - Converts natural-language clinical queries such as `"mechanical ventilation and ards"` into structured Boolean expressions constrained with `[Title/Abstract]` tags.
  - Expands core respiratory and critical care acronyms (`ards` -> `"ards"[Title/Abstract] OR "acute respiratory distress syndrome"[Title/Abstract]`, `copd`, `hfnc`, `niv`, `vap`, `ecmo`, `aki`, `dka`, `pe`, `crrt`).
  - Preserves trailing publication-type filters (`AND ("Practice Guideline"[pt] OR "Guideline"[pt] OR "Consensus Development Conference"[pt] OR "Systematic Review"[pt])`).

## 2. BM25F + Recency Ranking & Irrelevant Result Filtering (`rankAndFilterByBm25f` — Batch 44)
- **File**: `app/src/main/java/com/example/data/remote/MultiDatabaseSearchService.kt`
- **Rule (`scientific-relevance-bm25f` B44)**:
  - Field weights: `Title = 3.5`, `Keywords/Journal = 2.0`, `Abstract = 1.0`, saturation `k1 = 1.5`, length normalization `b = 0.75`.
  - Phrase co-occurrence boost (`+4.5` in title, `+2.0` in abstract) and publication recency decay boost (`2.5 / (1 + 0.35 * ageYears)`).
  - Filters out zero-relevance / unrelated publications (`score == 0.0`) when specific clinical query terms are entered.

## 3. Never-Fail Circuit-Breaker & Level-4 Offline Clinical/Pharmacological Synthesis (Batch 2, Batch 4, Batch 10)
- **Files**:
  - `app/src/main/java/com/example/ui/viewmodel/ClinicalIntelligenceViewModel.kt`
  - `app/src/main/java/com/example/data/repository/AiCaseFailoverOrchestrator.kt`
  - `app/src/main/java/com/example/ui/screens/PaperDiscussionScreen.kt`
- **Rules**:
  - **PubMed Guideline Filter (B10)**: Appends `AND ("Practice Guideline"[pt] OR "Guideline"[pt] OR "Consensus Development Conference"[pt] OR "Systematic Review"[pt])` and merges evidence from 22 core medical societies (`ATS`, `ERS`, `ESICM`, `SCCM`, `CHEST`, `GOLD`, `GINA`, `AARC`, `BTS`, `IDSA`, `ESC`, `AHA`, `Surviving Sepsis Campaign`, `ARDSNet`, `NICE`, `WHO`, `CDC`, `ASN/KDIGO`, `ELSO`, `NCS`, `ESPEN`, `ANZICS`) and 58 diseases in `MedicalTaxonomy.kt`.
  - **Circuit-Breaker Never-Fail (B2)**: Bounds external network/AI calls with `withTimeoutOrNull(6000L)` and deterministically falls back to structured clinical protocol cards (`UiState.Success`) with zero user-facing failure states.
  - **Level-4 Local Pharmacological & Physiological Linkage (B4 & B10)**: Links `ClinicalSafetyScreener` (ABG & vitals red flags) with `ClinicalDosageEngine` (`Cockcroft-Gault CrCl`, `Devine IBW`, `AdjBW`, lung-protective `Vt 4-8 mL/kg IBW`), `drug_registry.json` monographs, and `MedicalTaxonomy.kt`.
