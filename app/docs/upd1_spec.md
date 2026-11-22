# UPD-1 Specification: Al-Anhar Medical Updates Engine

## 1. Scope & Constraints
- **Mode**: Additive-only medical updates engine (followed topics, literature & guideline feeds, local Room cache, periodic WorkManager sync, and one dedicated Compose screen).
- **Zero AI Calls**: No Gemini/Groq/OpenRouter or LLM inference anywhere in this feature.
- **No Notifications**: Periodic background worker refreshes Room metadata only and must not post Android system notifications or Firestore notifications.
- **Protected Files Untouched**: `app/build.gradle.kts`, `app/google-services.json`, `firestore.rules`, `gradle/libs.versions.toml`, `settings.gradle.kts`, `gradle.properties`, `AppStrings.kt`, `PreferencesManager.kt`, `MainActivity.kt`, `AuthManager.kt`, `GeminiScientificAssistant.kt`, `AcademicNetworkClients.kt`, `AndroidManifest.xml`.
- **Single Database Exception**: `JournalDatabase.kt` modified strictly to register `MedicalUpdateEntity` (`medical_updates`), increment database version `2 -> 3`, expose `medicalUpdateDao()`, and provide `MIGRATION_2_3`.

## 2. Local Persistence (`medical_updates`)
- **Table Name**: `medical_updates`
- **Columns**:
  - `id: String` (PrimaryKey) — lowercase SHA-256 hex digest of canonical deduplication key (`doi:<norm>`, `pmid:<id>`, or `ty:<norm_title>|<year>`).
  - `title: String` — clean article title (no abstract, no full text stored).
  - `authors: String` — short formatted author summary.
  - `journalOrSource: String` — journal or issuing source name.
  - `publishedDate: String` — ISO-like publication date or year.
  - `doi: String` — normalized DOI if present, else empty.
  - `pmid: String` — PubMed ID if present, else empty.
  - `url: String` — canonical external link (publisher/PubMed/Europe PMC/DOI).
  - `sourceId: String` — originating feed/source identifier.
  - `studyType: String` — `GUIDELINE`, `RCT`, `EVIDENCE_SYNTHESIS`, `REVIEW`, or `OTHER` (mapped strictly from structured publication type tags, never guessed from title).
  - `isGuideline: Boolean` — `true` for verified guideline publication types.
  - `isRetractionFlag: Boolean` — `true` when publication types contain `Retracted Publication` or `Retraction of Publication`.
  - `topicKeys: String` — comma-delimited matched topic IDs / labels.
  - `fetchedAtMillis: Long` — epoch timestamp of fetch.
  - `isNew: Boolean` — `true` on initial discovery; cleared (`false`) when opened in UI.
- **Indices**:
  - `index_medical_updates_fetchedAtMillis` on `(fetchedAtMillis)`
  - `index_medical_updates_isGuideline` on `(isGuideline)`
  - `index_medical_updates_studyType` on `(studyType)`
- **Retention Cap**:
  - Maximum `1500` total rows enforced after sync by deleting oldest non-guideline (`isGuideline = 0`) rows while keeping all `isGuideline = 1` records protected.

## 3. Source Registry & Rate Limiting
- **APIs Queried (GET only)**:
  1. **PubMed E-utilities** (`eutils.ncbi.nlm.nih.gov`): `esearch.fcgi` + `efetch.fcgi` XML parsing `<PublicationType>`, `<ArticleId IdType="doi">`, `<PMID>`, title, journal, pub date, authors.
  2. **Europe PMC REST** (`www.ebi.ac.uk/europepmc/webservices/rest/search`): JSON core search parsing `pubTypeList.pubType`, `doi`, `pmid`, `pmcid`, `title`, `journalTitle`, `firstPublicationDate`/`pubYear`, `authorString`.
  3. **Europe PMC Guideline Query Variant**: Experimental `PUB_TYPE:"Guideline" OR PUB_TYPE:"Practice Guideline"` filter, gated by a runtime verification check (`verifiedAtRuntime`); skipped with an explicit status reason if not verified at runtime.
  4. **14 Deduplicated Curated Journals** (`JOURNAL_QUERY`, queried via PubMed `[Journal]`):
     - `Neurosurgery`
     - `Journal of Neurosurgery`
     - `Neurocritical Care`
     - `Journal of Neurotrauma`
     - `Lancet Neurology`
     - `Stroke`
     - `Spine`
     - `Critical Care Medicine`
     - `Intensive Care Medicine`
     - `Critical Care`
     - `Chest` (deduplicated to 1 entry)
     - `American Journal of Respiratory and Critical Care Medicine`
     - `Kidney International`
     - `Journal of Hepatology`
  5. **20 `LINK_ONLY` Societies, Programs & Clinical Reference Portals** (homepage domain roots only, all marked `verifiedAtRuntime = false` / `not verified` in code):
     - Societies/Programs (16): SCCM, ESICM, ATS, ERS, AARC, CHEST, GOLD, GINA, KDIGO, Neurocritical Care Society, Brain Trauma Foundation, AANS, CNS, WFNS, AO Spine, NICE.
     - Clinical Reference Portals (4): Medscape, UpToDate, BMJ, DynaMed.
- **Networking & Rate Limiting**:
  - Dedicated `OkHttpClient` (does not alter `AcademicNetworkClients.kt`).
  - `eutils.ncbi.nlm.nih.gov`: `>= 340 ms` spacing (`<= 3 req/s`).
  - Any other host: `>= 1000 ms` spacing (`<= 1 req/s`, conservative default, not a documented limit).
  - HTTP GET only: maximum 1 retry on 5xx or timeout; 0 retries on 4xx.
  - Per-source isolated execution returning `SourceSyncResult(sourceId, status = OK | EMPTY | FAILED, reason, count)`.

## 4. Followed Topics & Background Sync
- Stored in dedicated per-user `SharedPreferences` (`alanhar_medical_updates_prefs`).
- Hard cap: `20` followed topics per user; query text max `100` characters; blank queries rejected; URL-encoded when building network queries.
- Per-topic toggles: `enabled`, `guidelinesOnly`.
- Quick-add suggestions sourced directly from `MedicalTaxonomy.allDefaultCategories`.
- `MedicalUpdatesWorker` scheduled via `WorkManager` with `ExistingPeriodicWorkPolicy.KEEP`, `12` hours interval, `NetworkType.CONNECTED`, triggered from `MedicalUpdatesScreen` without editing `MainActivity.kt` or `AndroidManifest.xml`.

## 5. User Interface & Legal Attribution
- Entry point inside `DiscoverScreen.kt` opening `MedicalUpdatesScreen` with `BackHandler` return and Chrome Custom Tabs (`openExternalUrl`).
- Tabs: `Latest`, `Guidelines`, `Evidence`, `My Topics`.
- Displays exact disclaimer: *"Titles and metadata only; see the source for full text. Quality and clinical impact are not assessed by the app."*
- Displays a single `CopyrightFooter`.
