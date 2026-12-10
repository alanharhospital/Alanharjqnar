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

/**
 * Why a Firebase AI attempt failed, classified by what the caller can usefully do about it.
 *
 * App Check is not installed as an error the user can fix, and it is not a reason to stop trying —
 * a project with enforcement disabled answers fine without a registered token. Collapsing it into
 * the generic "failed" bucket was hiding that distinction, so the failure is classified instead.
 */
enum class FirebaseAiFailure {
    /** Model construction failed: no FirebaseApp, bad google-services.json. Retrying cannot help. */
    UNAVAILABLE,

    /** App Check token rejected or missing on an enforcing project. Skip the tier, don't retry. */
    APP_CHECK_REJECTED,

    /** The App Check token could not even be fetched. Same effect at this layer. */
    APP_CHECK_TOKEN_UNAVAILABLE,

    /** Socket/first-token failure. A later question may well succeed. */
    TRANSIENT,

    /** Alive but produced nothing usable, or exceeded the ceiling. */
    EMPTY_OR_TIMEOUT
}

/**
 * Classification of a thrown [Throwable].
 *
 * Matched on exception type names rather than by importing the concrete exception classes, on
 * purpose: `FirebaseAppCheckTokenException` lives in `firebase-appcheck` while this class lives in
 * `firebase-ai`, and hard-linking them would add a compile-time dependency between two artifacts
 * that are versioned separately. The class names are stable, and a miss simply degrades to a broader
 * bucket, which is safe here — every bucket ends in "advance to the next tier".
 */
fun classifyFirebaseAiFailure(e: Throwable): FirebaseAiFailure {
    val names = generateSequence(e) { it.cause }.map { it.javaClass.name }.toList()
    val messages = generateSequence(e) { it.cause }.mapNotNull { it.message?.lowercase() }.toList()

    fun anyName(vararg fragments: String) =
        names.any { name -> fragments.any { name.contains(it, ignoreCase = true) } }

    fun anyMessage(vararg fragments: String) =
        messages.any { msg -> fragments.any { msg.contains(it) } }

    return when {
        // A token that could not be obtained is distinct from one that was refused, but both mean
        // "App Check is the obstacle", which is what the diagnostics want to say.
        anyName("FirebaseAppCheckTokenException") ||
            anyMessage("app check token", "appcheck token") -> FirebaseAiFailure.APP_CHECK_TOKEN_UNAVAILABLE

        anyName("FirebaseAppCheckException") ||
            anyMessage("app check", "appcheck", "permission_denied", "unauthenticated") ->
            FirebaseAiFailure.APP_CHECK_REJECTED

        // Missing FirebaseApp is permanent for the life of the process; do not blame the network.
        anyName("IllegalStateException") && anyMessage("default firebaseapp", "firebaseapp") ->
            FirebaseAiFailure.UNAVAILABLE

        anyMessage("blank", "timed out", "timeout") -> FirebaseAiFailure.EMPTY_OR_TIMEOUT

        else -> FirebaseAiFailure.TRANSIENT
    }
}

class FirebaseGeminiProvider(
    private val modelId: String = FIREBASE_GEMINI_MODEL,
    private val timeoutMs: Long = FIREBASE_GEMINI_TIMEOUT_MS,
    private val modelFactory: () -> GenerativeModel = {
        Firebase.ai.generativeModel(modelName = FIREBASE_GEMINI_MODEL)
    },
    private val logger: (String) -> Unit = {}
) : AiCallableProvider {

    override val providerType: AiProviderType = AiProviderType.GEMINI

    /**
     * The most recent classified failure, for the settings screen's diagnostics.
     *
     * Deliberately mutable state read by the UI rather than an exception thrown at the caller: the
     * cascade contract is that this tier never throws, and a clinician must never see an API error.
     */
    @Volatile
    var lastFailure: FirebaseAiFailure? = null
        private set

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
            try {
                // Firebase AI takes one prompt string; the system contract is prepended so the model
                // still receives its grounding rules. Order matters: contract first, then data.
                val combined = if (systemPrompt.isNullOrBlank()) {
                    prompt
                } else {
                    "$systemPrompt\n\n$prompt"
                }
                // Inference is attempted unconditionally. Whether App Check is enforced is a
                // property of the Firebase project, not of this call, and a project with
                // enforcement off (or a debug token already registered) answers here without ever
                // consulting the token. Pre-emptively skipping the call because a token looked
                // doubtful would break working installs to guard against a case the SDK already
                // reports.
                val response = withTimeoutOrNull(timeoutMs) { model.generateContent(combined) }
                    ?: return@withContext fail(FirebaseAiFailure.EMPTY_OR_TIMEOUT, "timed out after ${timeoutMs / 1000}s")
                val text = response.text?.trim().orEmpty()
                if (text.isBlank()) {
                    return@withContext fail(FirebaseAiFailure.EMPTY_OR_TIMEOUT, "returned a blank response")
                }
                lastFailure = null
                Result.success(text)
            } catch (e: kotlinx.coroutines.CancellationException) {
                // Never convert cancellation into an AI failure: it would make a cancelled screen
                // look like a broken provider and hide real cancellation from the caller.
                throw e
            } catch (e: Throwable) {
                val failure = classifyFirebaseAiFailure(e)
                fail(failure, "${e.javaClass.simpleName}: ${e.message}")
            }
        }

    private fun fail(failure: FirebaseAiFailure, detail: String): Result<String> {
        lastFailure = failure
        // Warn, not error: on a debug-signed install this is the expected path and the cascade
        // handles it. The classification is what makes it diagnosable in field logs.
        logger("Firebase Gemini unavailable [$failure]: $detail")
        return Result.failure(IllegalStateException("Firebase Gemini $failure: $detail"))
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
