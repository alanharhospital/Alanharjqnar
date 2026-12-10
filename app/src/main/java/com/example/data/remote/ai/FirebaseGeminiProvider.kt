package com.example.data.remote.ai

import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Tier 1 of the assistant cascade: Gemini through **Firebase AI**, authenticated by the app's own
 * Firebase project (`google-services.json` + App Check) rather than by a client-side API key.
 *
 * This is the tier that makes the assistant work on first launch for every clinician with no setup:
 * there is no credential to embed, paste, or leak, because the identity is the app itself. It also
 * means a rotated key cannot break the product — there is no key.
 *
 * Deliberately a separate file from `GeminiScientificAssistant.kt` (gate-protected). That class owns
 * the structured case-analysis schemas; this one is a thin text-in/text-out adapter for the bedside
 * assistant, with its own timeout and its own failure surface.
 */
private const val FIREBASE_GEMINI_MODEL = "gemini-flash-lite-latest"
private const val FIREBASE_GEMINI_TIMEOUT_MS = 18_000L

class FirebaseGeminiProvider(
    private val modelId: String = FIREBASE_GEMINI_MODEL,
    private val timeoutMs: Long = FIREBASE_GEMINI_TIMEOUT_MS,
    private val modelFactory: () -> GenerativeModel = {
        Firebase.ai.generativeModel(modelName = FIREBASE_GEMINI_MODEL)
    }
) : AiCallableProvider {

    override val providerType: AiProviderType = AiProviderType.GEMINI

    /**
     * A lazily built model, never created during object construction.
     *
     * `Firebase.ai` throws when the app has not been initialised yet, and providers are constructed
     * during composition. Deferring means a missing or malformed `google-services.json` degrades to
     * "this tier is unavailable" instead of crashing the consult tab on open.
     */
    private val model: GenerativeModel by lazy { modelFactory() }

    override suspend fun generate(prompt: String, systemPrompt: String?): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                // Firebase AI takes one prompt string; the system contract is prepended so the model
                // still receives its grounding rules. Order matters: contract first, then data.
                val combined = if (systemPrompt.isNullOrBlank()) {
                    prompt
                } else {
                    "$systemPrompt\n\n$prompt"
                }
                val response = withTimeoutOrNull(timeoutMs) { model.generateContent(combined) }
                    ?: error("Gemini (Firebase) timed out after ${timeoutMs / 1000}s.")
                val text = response.text?.trim().orEmpty()
                if (text.isBlank()) error("Gemini (Firebase) returned a blank response.")
                text
            }
        }

    companion object {
        /**
         * The model id the directive pins for the assistant.
         *
         * If the Firebase project has not published this exact id, the call fails and the cascade
         * moves to Groq — which is the correct behaviour, and observable in the logs rather than a
         * silent hang.
         */
        const val DEFAULT_MODEL = FIREBASE_GEMINI_MODEL

        /** Firebase AI has no connect/read split, so one ceiling guards the whole call. */
        const val TIMEOUT_MS = FIREBASE_GEMINI_TIMEOUT_MS

        /**
         * Tier one needs no credential: Firebase AI authenticates the *app*, via
         * `google-services.json` and App Check, not the user. Asserted by the contract test, because
         * a future refactor that reintroduces a key here would silently break every fresh install.
         */
        const val REQUIRES_KEY = false
    }
}
