# Al-Anhar Scientific Journal & Clinical Intelligence — Wave 1 / BUILD-2 Specification (`docs/w1_spec.md`)

## 0. Protected Files & Architectural Invariants
- **Zero-Touch Protected Files (13 + 1)**:
  1. `app/build.gradle.kts`
  2. `app/google-services.json`
  3. `firestore.rules`
  4. `gradle/libs.versions.toml`
  5. `settings.gradle.kts`
  6. `gradle.properties`
  7. `app/src/main/java/com/example/core/i18n/AppStrings.kt` (all new UI strings must reside in feature-scoped string files)
  8. `app/src/main/java/com/example/data/local/PreferencesManager.kt`
  9. `app/src/main/java/com/example/MainActivity.kt`
  10. `app/src/main/java/com/example/core/firebase/AuthManager.kt`
  11. `app/src/main/java/com/example/data/repository/GeminiScientificAssistant.kt` (`2265f9449c0a03a31d234128746d88b1120f1a497f357b70d30a85204043f4fd`)
  12. `app/src/main/java/com/example/data/remote/AcademicNetworkClients.kt`
  13. `app/src/main/AndroidManifest.xml`
  14. `app/src/main/java/com/example/data/local/JournalDatabase.kt` (no new Room tables, no schema version bump)
- **Zero New Dependencies**: Use only libraries currently declared in `app/build.gradle.kts`.

---

## 1. Prerequisite Gate: `HARDEN-1` (4 Batches)
1. **Explicit `isCached` Badge & Attribution (`HARDEN-1.1`)**:
   - Every locally cached or deterministic fallback response (articles from Room `cached_articles`, offline guidelines, local protocol syntheses) carries `isCached: Boolean = true` and displays an explicit `isCached` badge in UI (`"مخزّن محلياً (Cached)"` / `"Cached / Offline Reference"`).
2. **15,000ms Timeout + Explicit Retry Action + Zero-Hang `finally` (`HARDEN-1.2`)**:
   - All live clinical/protocol/search operations enforce `withTimeoutOrNull(15_000L)` with guaranteed `finally` state cleanup (never leaving `UiState.Loading` hanging) and expose an explicit Retry callback when showing cached/fallback data.
3. **Background Sync Restricted to User-Followed Topics Only (`HARDEN-1.3`)**:
   - `MedicalUpdatesWorker` (WorkManager periodic background job) syncs **only** user-enabled followed topics (`preferences.getTopics(uid).filter { it.enabled }`); if none are followed, it exits cleanly with `Result.success()` without network traffic. Manual `"تحديث الآن"` in foreground UI remains enabled with taxonomy fallback.
4. **Dedicated `asthma` & `diabetes` Verification Tests (`HARDEN-1.4`)**:
   - Dedicated unit tests verifying end-to-end query expansion, field-constrained Boolean generation, BM25F ranking, guideline `[pt]` filtering, and `isCached` fallback for both `asthma` (`الربو`) and `diabetes` (`مرض السكري`).

---

## 2. Wave A — Medical Synonym Dictionary & Offline Trie Autocomplete
1. **`app/src/main/assets/medical_synonyms.json`**:
   - Exactly 100 verified clinical entries covering Respiratory Care, Critical Care, Diabetes/Endocrinology, and Common Acute Conditions.
   - Schema per entry:
     ```json
     {
       "id": "asthma",
       "termAr": "ربو",
       "synonymsAr": ["الربو", "ربو شعبي", "نوبة ربو"],
       "termEn": "asthma",
       "synonymsEn": ["bronchial asthma", "acute asthma exacerbation"],
       "meshTerm": "Asthma",
       "specialty": "RESPIRATORY_CARE",
       "relatedConcepts": ["status asthmaticus", "bronchodilator agents", "inhaled corticosteroids"]
     }
     ```
2. **Injection into `buildClinicalQuery` (`MultiDatabaseSearchService.kt`)**:
   - Resolves Arabic/English terms via `medical_synonyms.json` (e.g., `"ربو"` → `asthma`, `"diabetes"` → `type 2 diabetes mellitus` + related concepts).
   - Preserves field constraints (`[MeSH Terms]`, `[Title/Abstract]`) and caps expansion at **maximum 6 synonyms per concept** to prevent Boolean query explosion.
3. **Offline In-Memory Trie Autocomplete**:
   - Lazy-initialized only when the Search/Discover screen is opened (never in `MainActivity.onCreate`).
   - Built in-memory from `medical_synonyms.json` + `MedicalTaxonomy.allDefaultCategories` + cached Room article titles (`CachedArticleDao`).
   - Lookup pipeline: Exact prefix match first, followed by Fuzzy match (`Levenshtein distance <= 2`), bilingual (Arabic & English), `300ms` debounce, `<= 150ms` execution latency, **zero network requests while typing**.

---

## 3. Wave B — `TopicExplorerScreen` & Evidence-Extracted Protocol Tab
1. **`TopicExplorerScreen` (3 Tabs)**:
   - **Tab 1 — Latest Research**: Ranked by `BM25F` with 90-day recent publications prioritized first.
   - **Tab 2 — Guidelines**: Filtered strictly with PubMed `[pt]` filter (`"Practice Guideline"[pt] OR "Guideline"[pt] OR "Consensus Development Conference"[pt] OR "Systematic Review"[pt]`).
   - **Tab 3 — Medical Updates**: Streamed Offline-First from Room `medical_updates` table for the active topic.
2. **Smart Topic Partitioning**:
   - Separates results into **[Primary Search Matches]** vs **[Related Clinical Sub-Topics]** (e.g., for `diabetes`: primary glycemic/DKA studies vs related cardiovascular/renal comorbidities) — never an unpartitioned random mix.
3. **Protocol Tab (Zero LLM Hallucination Rule)**:
   - **Latest Guideline Card**: Displays publication year + issuing society verified from `source_registry.json`.
   - **Latest Study Card**: Displays top verified primary study with PMID/DOI.
   - **Treatment Patterns Section**: Extracted **exclusively** from retrieved study abstracts and verified registry records with explicit source attribution per bullet. Never generated from ungrounded model memory. Any cached/offline content displays the `isCached` badge.

---

## 4. Wave C — Offline Citation Engine & Open-License Reference Reader
1. **One-Tap Offline Citation Engine**:
   - Generates **Vancouver**, **APA 7**, and **MLA** citations directly from `ArticleDetailScreen` and `LibraryScreen`, working 100% offline for Room-cached studies.
2. **Open-License Reference Reader & Copyright Guard**:
   - Supports only verified open-license sources: **NCBI Bookshelf / StatPearls**, **OpenStax**, and **Google Books (`viewability == "ALL_PAGES"` / Full View only)** via `Intent` or `PdfRenderer`.
   - Automatically rejects commercial/restricted sources with a documented rejection reason.
   - Prohibits storing copyrighted full text; any verbatim quote is strictly capped at **<= 25 words** with mandatory source citation.

---

## 5. Wave D — Drug Interactions Schema Specification (Spec Only — Awaiting Approval)
- Target asset path (not yet created; awaiting user approval): `app/src/main/assets/drug_interactions.json`.
- Mandatory JSON schema:
  ```json
  {
    "schemaVersion": "1.0.0",
    "generatedAt": "2026-12-03",
    "policy": "Educational clinical reference only. Every interaction requires a named authoritative source and mandatory clinical pharmacist review.",
    "interactions": [
      {
        "interactionId": "meropenem_valproic_acid",
        "drugAId": "meropenem",
        "drugANameEn": "Meropenem",
        "drugANameAr": "ميروبينيم",
        "drugBId": "valproic_acid",
        "drugBNameEn": "Valproic Acid / Sodium Valproate",
        "drugBNameAr": "حمض الفالبرويك",
        "severity": "CONTRAINDICATED_OR_MAJOR",
        "mechanismEn": "Carbapenems rapidly reduce serum valproic acid concentrations by 60-90% via inhibition of acylpeptide hydrolase and increased glucuronidation.",
        "mechanismAr": "تخفض مركبات الكاربابينيم تركيز حمض الفالبرويك في الدم بنسبة 60-90% خلال 24 ساعة مما يعرض المريض لنوبات صرعية.",
        "clinicalManagementEn": "Avoid concomitant use; consult clinical pharmacist for alternative antimicrobial or anticonvulsant regimen.",
        "clinicalManagementAr": "تجنب الجمع بينهما؛ استشر الصيدلي السريري لاختيار مضاد حيوي أو مضاد اختلاج بديل.",
        "source": "FDA Meropenem Prescribing Information & Lexicomp/BNF Critical Care Monograph",
        "sourceUrl": "https://dailymed.nlm.nih.gov/",
        "reviewStatus": "needs_pharmacist_review"
      }
    ]
  }
  ```
- **Validation Rules for Wave D**:
  1. Every record MUST contain a non-blank named `source` and `reviewStatus == "needs_pharmacist_review"`.
  2. Any record missing `source` or having a different `reviewStatus` is rejected by the loader.
