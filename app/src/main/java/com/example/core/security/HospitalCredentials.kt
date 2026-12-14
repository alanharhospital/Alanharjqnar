package com.example.core.security

import com.example.domain.model.AiProviderId

/**
 * Hospital-provisioned AI credentials, as Kotlin string constants.
 *
 * Why constants and not `.env`: the Secrets Gradle Plugin folds `.env` into *generated Java*, and a
 * stray quote there fails `compileDebugJavaWithJavac` with `illegal start of expression` while
 * pointing at no file. Kotlin constants have no such failure mode, and they are the single place IT
 * rotates a key.
 *
 * ## Why these constants are blank
 *
 * They were populated during development and the push was rejected by GitHub push protection:
 * the Gemini value is a live GCP service-account key ("GCP API Key Bound to a Service Account").
 * Committing it would have published a working credential in a repository history that cannot be
 * undone, and a key shipped inside an APK is recoverable with `strings` regardless.
 *
 * Provision them out-of-band instead — either store them as repository/CI secrets and let
 * `HospitalDefaultKeys` read the manifest entry, or set them as build-time values. When absent the
 * cascade simply starts one tier lower and the offline vault deck answers; nothing crashes and no
 * clinician is ever prompted.
 *
 * If a key is ever embedded here again, rotate it first: assume anything in this file is public.
 */
object HospitalCredentials {

    /**
     * Primary agent — Google Gemini `generateContent`.
     *
     * Blank disables the tier; the cascade then starts at Groq.
     */
    const val GEMINI_API_KEY: String = ""

    /** Secondary agent — Groq Cloud OpenAI-compatible endpoint. */
    const val GROQ_API_KEY: String = ""

    /** Timeouts pinned by the production spec, per provider. */
    const val GEMINI_CONNECT_TIMEOUT_MS: Int = 8_000
    const val GEMINI_READ_TIMEOUT_MS: Int = 18_000
    /**
     * Groq budgets, raised from 7 s / 12 s.
     *
     * The old pair assumed a Wi-Fi-grade link: on 4G in Sana'a a first-byte handshake alone can take
     * several seconds, so the transport expired before the generation began and the clinician saw
     * `GROQ: no response within ...`. 30 s connect / 35 s read sits under the cascade's 37 s fallback
     * ceiling, so the socket reports its own reason before the ceiling fires.
     */
    const val GROQ_CONNECT_TIMEOUT_MS: Int = 30_000
    const val GROQ_READ_TIMEOUT_MS: Int = 35_000

    /**
     * All provisioned keys, sanitised. A blank or placeholder constant is dropped rather than
     * seeded, so an unprovisioned build behaves exactly as it did before this feature existed.
     */
    fun provisionedKeys(): Map<AiProviderId, String> = buildMap {
        HospitalKeyPolicy.sanitize(GEMINI_API_KEY)?.let { put(AiProviderId.GEMINI, it) }
        HospitalKeyPolicy.sanitize(GROQ_API_KEY)?.let { put(AiProviderId.GROQ, it) }
    }

    /** Key for one provider, or null when that tier is not provisioned. */
    fun keyFor(providerId: AiProviderId): String? =
        HospitalKeyPolicy.sanitize(
            when (providerId) {
                AiProviderId.GEMINI -> GEMINI_API_KEY
                AiProviderId.GROQ -> GROQ_API_KEY
                else -> null
            }
        )
}
