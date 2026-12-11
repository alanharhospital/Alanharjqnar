package com.example.domain.model

/**
 * Headless stand-in for the production enum, compiled only by the verification toolchain.
 * Same tier order and base URLs as `domain/model/AiProviderModels.kt`, so an assertion such as
 * "Groq is the first keyed tier" stays meaningful without dragging in ClinicalModels.kt.
 *
 * `CLOUDFLARE` is mirrored here for the same reason it is in production: the analyzer's failover order
 * now starts with a keyless tier, and a stub without it would test an order the app never runs.
 */
enum class AiProviderId(
    val orderIndex: Int,
    val requiresKey: Boolean,
    val baseUrl: String
) {
    CLOUDFLARE(-1, false, "https://alanhar-ai-gatewaya.ammaralqhwi20.workers.dev/"),
    GEMINI(0, false, ""),
    GROQ(1, true, "https://api.groq.com/openai/v1"),
    OPENROUTER(2, true, "https://openrouter.ai/api/v1")
}
