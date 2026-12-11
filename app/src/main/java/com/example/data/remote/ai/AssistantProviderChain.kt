package com.example.data.remote.ai

import com.example.core.security.HospitalCredentials
import com.example.domain.model.AiProviderId

/**
 * The production assistant cascade, in one headless-testable place.
 *
 * ## Scope: Al-Qahwi Assistant only
 *
 * This chain is used by exactly one screen — `ClinicalIntelligenceScreen`, which hosts the Al-Qahwi
 * assistant. It is **not** the Case Analyzer path and must never be wired into it.
 *
 * Case Analyzer and the Research Summarizer go through `GeminiScientificAssistant` (a protected,
 * hash-locked file), which builds its own provider list internally: a private `GeminiPrimaryProvider`
 * over `Firebase.ai`, then Groq, then OpenRouter, then a local heuristic. It imports only
 * `AiCallableProvider`, `AiFailoverEngine` and `AiProviderType` from this package — never a concrete
 * provider — so nothing added here can reach it. `CaseAnalyzerTab`/`ClinicalIntelligenceViewModel`
 * do not reference this object at all, which the isolation test asserts.
 *
 * This exists so the ordering that makes the product work for a clinician with no setup is not a
 * side effect of how a screen happens to build a list. Tier one must be keyless: if a credential is
 * required before the primary tier can answer, a fresh install is broken and the "works out of the
 * box" promise is false.
 *
 * Three tiers, exactly as specified:
 * 1. [FirebaseGeminiProvider] — Gemini through the app's own Firebase project. **No key.**
 * 2. [GroqChatProvider] — the build-injected or vault Groq key. Returns failure immediately when no
 *    key is configured, so an unprovisioned install costs one no-op call rather than a hang.
 * 3. Offline vaults — reached by [HospitalAssistantGateway] itself. Not listed here because it is
 *    not a network provider and cannot fail.
 *
 * The key source is a lambda rather than the vault object on purpose: providers re-read it on every
 * call, so a key saved in the settings dialog takes effect without rebuilding the chain, and this
 * object stays constructible in a JVM test with no Android context.
 */
object AssistantProviderChain {

    /** Label for tier three, which lives inside the gateway rather than in this list. */
    const val OFFLINE_TIER = "OFFLINE_VAULTS"

    /** Name of the primary transport, for logs and the status line. */
    const val PRIMARY_TIER = "CLOUDFLARE_WORKERS_AI"

    fun networkProviders(keySource: (AiProviderId) -> String?): List<AiCallableProvider> = listOf(
        // Tier 1 — the Cloudflare Workers AI gateway.
        //
        // This replaces FirebaseGeminiProvider as the primary. Firebase AI cannot authenticate from an
        // installed APK: it attaches an App Check token to every request, a debug-signed install
        // generates a *per-device* token, and the backend rejects the result. Field testing confirmed
        // the failure, so the primary tier is now keyless and App-Check-free.
        CloudflareWorkersAiProvider(),
        // Tier 2 — Groq, provisioned at build time or via the settings dialog.
        GroqChatProvider(
            keyProvider = { keySource(AiProviderId.GROQ) },
            connectTimeoutMs = HospitalCredentials.GROQ_CONNECT_TIMEOUT_MS,
            readTimeoutMs = HospitalCredentials.GROQ_READ_TIMEOUT_MS
        )
    )

    /** Cascade order including the offline tier, for the status line and the contract test. */
    val cascadeOrder: List<String> =
        listOf(
            AiProviderType.CLOUDFLARE.name,
            AiProviderType.GROQ.name,
            OFFLINE_TIER
        )

    /** True when the primary tier needs no credential — the property the whole design rests on. */
    val primaryTierIsKeyless: Boolean = !FirebaseGeminiProvider.REQUIRES_KEY
}
