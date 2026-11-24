# GL-2 Specification: Guidelines & Protocols Registry UI and Main Tab Integration

## Task
GL-2 GUIDELINES & PROTOCOLS REGISTRY UI AND MAIN TAB INTEGRATION.

## Rules
- Short plain text report. No tables. No pipe character in the report.
- Print sha256 raw. Write "not verified" when unverified.
- Do not expand scope. Do not press Suggestions.
- Save this whole spec to `docs/gl2_spec.md` first.

## Explicit Exception Granted
`MainActivity.kt` is granted a STRICT MINIMAL EXCEPTION solely to add the "Guidelines & Protocols" navigation item, icon, and route to the bottom navigation bar and navigation graph. Show exact diff or line changes in the report.

## Protected Files (Do NOT modify, except MainActivity.kt under the minimal exception above)
- `app/build.gradle.kts`
- `app/google-services.json`
- `firestore.rules`
- `gradle/libs.versions.toml`
- `settings.gradle.kts`
- `gradle.properties`
- `app/src/main/java/com/example/core/i18n/AppStrings.kt`
- `app/src/main/java/com/example/data/local/PreferencesManager.kt`
- `app/src/main/java/com/example/core/firebase/AuthManager.kt`
- `app/src/main/java/com/example/data/repository/GeminiScientificAssistant.kt`
- `app/src/main/java/com/example/data/remote/AcademicNetworkClients.kt`
- `app/src/main/AndroidManifest.xml`
- `app/src/main/java/com/example/data/local/JournalDatabase.kt`
- Do not modify AI provider/failover files or Medical Updates files.
- No new dependencies. No Room changes.

## Gate A
Print sha256 of the 14 files before making any change.

## Scope & Requirements
1. Localization:
   - Create `com.example.ui.guidelines.GuidelinesStrings.kt` (English and clean Arabic) for all UI labels, filter chips, and badges.
   - Do NOT edit `AppStrings.kt`.
2. ViewModel:
   - Create `GuidelinesRegistryViewModel` that loads data using `SourceRegistryLoader` and performs queries via `SourceRegistrySearch`.
   - Keep UI state reactive (`StateFlow`).
3. UI Screen (`GuidelinesRegistryScreen.kt`):
   - Search bar (queries ID, acronyms, English names, host).
   - Filter chips: All, Open Access (OA/FT), Mixed (MIX), Subscription/Paid (SUB), Reported 2026.
   - Source Card:
     - Header: `name_en`, ID badge (e.g. `ANH-0001`).
     - Badges: Access code chips (FT/OA green, MIX orange, SUB gray/red), UNVERIFIED status chip (neutral style).
     - Notices: If `no_content_use` is `true`, display a subtle note "Link only / Reference". If `reported_candidate` is `true`, display "Reported update / Verification pending".
     - Action: "Open Source" button launching the URL in Chrome Custom Tabs (using the existing app Custom Tabs helper).
   - Header/Footer stats: Display live count (e.g., "Showing X of 228 sources") and standard disclaimer that links lead to external official organizations.
   - Clean scrolling, supports phone and tablet layouts, handles RTL/LTR properly.
4. Navigation Integration:
   - Minimal update to `MainActivity.kt` to hook up the new destination and Bottom Navigation item using a suitable medical icon (e.g., `Icons.Default.MenuBook` or `Icons.Default.LibraryBooks` or `Assignment`).

## Tests & Build Verification
- Pure JVM unit test for `GuidelinesRegistryViewModel` state filtering and searching (`app/src/test/java/com/example/GuidelinesViewModelTest.kt`).
- Run `compile_applet` / `compileDebugSources`.

## Gate End
- Print sha256 of the 14 files. Confirm only `MainActivity.kt` changed among the 14 protected files, and show its exact diff/line range.
