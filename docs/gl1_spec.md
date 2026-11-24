# GL-1 Specification: Source Registry Data Layer

## Task
GL-1 SOURCE REGISTRY DATA LAYER FROM THE ATTACHED PDF. Gate A read-only, then implement, then tests, then short report, then STOP. No UI, no navigation changes, no network calls, no AI in this task.

## Rules
- Short plain text report. No tables. No pipe character in the report.
- Print sha256 raw. Write "not verified" when unverified.
- Do not expand scope. Do not press Suggestions.
- Save this whole spec to `docs/gl1_spec.md` first. If anything conflicts with the GL-0 findings, STOP and report before changing anything.
- Do not invent any record, URL, or field value. Copy every URL verbatim from the PDF.

## Protected Files (Do Not Modify)
- `app/build.gradle.kts`
- `app/google-services.json`
- `firestore.rules`
- `gradle/libs.versions.toml`
- `settings.gradle.kts`
- `gradle.properties`
- `app/src/main/java/com/example/core/i18n/AppStrings.kt`
- `app/src/main/java/com/example/data/local/PreferencesManager.kt`
- `app/src/main/java/com/example/MainActivity.kt`
- `app/src/main/java/com/example/core/firebase/AuthManager.kt`
- `app/src/main/java/com/example/data/repository/GeminiScientificAssistant.kt`
- `app/src/main/java/com/example/data/remote/AcademicNetworkClients.kt`
- `app/src/main/AndroidManifest.xml`
- `app/src/main/java/com/example/data/local/JournalDatabase.kt`
- `debug.keystore` / `debug.keystore.base64` files
- AI provider and failover files
- Medical Updates files
- No new dependencies. No Room changes.

## Gate A
Print sha256 of the 14 protected files. If any differs from the known baseline, STOP.

## Source
Attached PDF `public/assets/aistudio/____________53225857.pdf` ("مراجع مواقع.pdf") containing main table (~234 records with IDs ANH-0001 and up, plus filtered sheets and summary tables).

## Import Rules
- Run a script on the PDF to extract records cleanly without inventing any record, URL, or field value.
- Keep the original `id` (`ANH-xxxx`). One record per `id`. Merge duplicate appearances across sheets into one record.
- Fields per record:
  - `id`
  - `name_en` (the English name as in the PDF)
  - `name_ar` (nullable; fill only if the Arabic extraction is clean, otherwise `null` and report)
  - `url` (https only, copied verbatim, tracking parameters like `utm_source` and `trk` stripped; if the URL is truncated in the PDF, set `url` `null`, set `needs_url_check` `true`, keep the partial text in `notes`)
  - `source_type_raw` (raw PDF text, nullable, only if readable)
  - `specialty_raw` (raw PDF text, nullable, only if readable)
  - `content_type_raw` (raw PDF text, nullable, only if readable)
  - `access_raw` (raw PDF text, nullable, only if readable)
  - `integration_raw` (raw PDF text, nullable, only if readable)
  - `license_note_raw` (raw PDF text, nullable, only if readable)
  - `access_codes` (list normalized to `OA`, `SUB`, `MIX`, `FT`, `REG`, `MEM`; empty list means `UNKNOWN`; never guess)
  - `verification_status` (always `UNVERIFIED`)
  - `last_verified` (always `null`)
  - `reported_candidate` (`true` only for `ANH-0022`, `ANH-0032`, `ANH-0034`, which are 2026 release links to verify; store no counts, no numbers of recommendations, no "current version" claim)
  - `use_policy` (always `LINK_ONLY` in this task)
  - `no_content_use` (`true` for `ANH-0121`, `ANH-0193`, `ANH-0194`, `ANH-0195`, `ANH-0196`, `ANH-0197`, `ANH-0198`, `ANH-0199`, `ANH-0095`, `ANH-0096`, `ANH-0097`, `ANH-0098`, `ANH-0167`, `ANH-0049`; licensed or paid references: link only, never use their content or APIs)
  - `notes` (nullable)
  - `needs_url_check` (boolean)
- `ANH-0200` DrugBank: `use_policy` `LINK_ONLY` and a note `"license not checked"`.
- Do not merge records with the same URL; list them in the report instead.
- If a field cannot be read reliably, store `null` and list the affected ids in the report. Never reconstruct Arabic text by guessing.

## Code Requirements
- Bundled JSON asset (`app/src/main/assets/source_registry.json`) parsed with Moshi (the JSON library verified in GL-0).
- Pure parser and search functions in a new package, unit testable on the JVM.
- Loader rejects duplicate ids and non-https urls, and reports them instead of crashing. Null `url` is allowed only when `needs_url_check` is `true`.
- Search: case-insensitive, Arabic and English, matches `id`, `name_en`, `name_ar`, host of `url`, `specialty_raw`, `source_type_raw`. Rank: exact `id` or exact name token match, then name prefix, then contains. Reuse existing normalization or include a small normalizer in the new package.
- Counts computed from the loaded data only (total, per access code, per `use_policy`, reported candidates, null urls). No hardcoded totals.

## Tests (Pure JVM, No Robolectric, No New Dependencies)
- Load the real asset OK.
- Duplicate `id` rejected using a small test fixture.
- Non-https rejected.
- Tracking parameters stripped.
- Every record `UNVERIFIED` with `null` `last_verified`.
- `use_policy` `LINK_ONLY` for all.
- The three `reported_candidate` records flagged and no count fields exist.
- The `no_content_use` ids are flagged.
- Search by `id`, by acronym like `SCCM`, by an English name fragment, and by an Arabic fragment if any `name_ar` exists.
- Counts computed from data.

## Verification & Gate End
- Run pure JVM tests (`gradle :app:testDebugUnitTest --tests ...`).
- Run `compile_applet`.
- Gate End: sha256 of the 14 protected files again, must match baseline.
