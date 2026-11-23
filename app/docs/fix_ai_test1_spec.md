# FIX-AI-TEST-1 Specification: Narrow Fix for Groq/OpenRouter Test Connection

## 1. Scope & Protected Files
- **Scope**: Narrow fix for Groq/OpenRouter "Test connection" failure (`empty completion message`) with reasoning models (`openai/gpt-oss-20b`, `openai/gpt-oss-120b`) and stale status when changing models.
- **Modified Source Files Only**:
  - `app/src/main/java/com/example/data/repository/OpenAiCompatibleAiProvider.kt` (`testConnection` path and dedicated test-response parser helper only)
  - `app/src/main/java/com/example/ui/viewmodel/ClinicalIntelligenceViewModel.kt` (`selectProviderModel` only)
- **New Unit Test File**:
  - `app/src/test/java/com/example/OpenAiTestConnectionParsingTest.kt` (pure JVM unit tests, no Robolectric, no new dependencies)
- **Protected Files (Untouched)**:
  `app/build.gradle.kts`, `app/google-services.json`, `firestore.rules`, `gradle/libs.versions.toml`, `settings.gradle.kts`, `gradle.properties`, `AppStrings.kt`, `PreferencesManager.kt`, `MainActivity.kt`, `AuthManager.kt`, `GeminiScientificAssistant.kt`, `AcademicNetworkClients.kt`, `AndroidManifest.xml`, `JournalDatabase.kt`, `debug.keystore*`, `AiCaseFailoverOrchestrator.kt`, `AiProviderModels.kt`, `AiCaseProvider.kt`, `ApiKeyVault.kt`.

## 2. Changes Required
### A. `OpenAiCompatibleAiProvider.testConnection`
1. Raise `max_tokens` from `12` to `512` using `private const val TEST_CONNECTION_MAX_TOKENS = 512` with a one-line comment explaining reasoning models spend tokens before content. Do not add `reasoning_effort` or provider-specific parameters.
2. Add an `internal` helper (`parseTestConnectionResponse`) used only by `testConnection` (do not alter `analyzeCase`, `extractAssistantMessageContent`, or failover classification):
   - Valid JSON with non-empty `choices[0].message.content`: returns success message containing `modelId`.
   - Valid JSON with empty/null `content`: checks `choices[0].finish_reason` and checks as boolean only whether `message.reasoning` or `message.reasoning_content` is a non-empty string (never logs or prints reasoning text).
     - If `finish_reason == "length"`: fails with `"<Provider>: model <modelId> used its token budget before answering (finish_reason=length)."` (and Arabic equivalent).
     - Otherwise: fails with `"empty completion message"` plus `modelId` (and Arabic equivalent).
   - Malformed JSON: keeps `"malformed provider JSON envelope"` failure message with `modelId`.
3. Every `testConnection` failure message and success message includes the model ID when a model ID is present/resolved.

### B. `ClinicalIntelligenceViewModel.selectProviderModel`
- Clear `testStatusMessage` and `testSucceeded` for that `providerId` in `providerUiStatusOverrides` and call `refreshProvidersSnapshot()`, leaving all other state untouched.

## 3. Verification
- Pure JVM unit tests covering success, `finish_reason=length`, `finish_reason=stop`, malformed JSON, and `selectProviderModel` clearing test status.
- Run unit tests and `compile_applet`.
- Verify `analyzeCase` request builder and Case Analyzer path remain unchanged.
- Verify Gate End SHA-256 hashes of all 14 protected files match Gate A.
