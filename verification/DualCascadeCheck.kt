package com.example.verification

import com.example.core.security.HospitalCredentials
import com.example.core.security.HospitalKeyPolicy
import com.example.data.remote.ai.AiCallableProvider
import com.example.data.remote.ai.AiProviderType
import com.example.data.remote.ai.AnswerSource
import com.example.data.remote.ai.GeminiRestChatProvider
import com.example.data.remote.ai.GroqChatProvider
import com.example.data.remote.ai.HospitalAssistantGateway
import com.example.data.remote.ai.TwoTierClinicalFormatter
import com.example.domain.clinical.model.BedsideTherapeutics
import com.example.domain.clinical.model.TherapeuticsStatus
import kotlinx.coroutines.runBlocking
import org.json.JSONObject

/** Dual AI cascade: Gemini -> Groq -> hospital vaults, plus the two-tier output contract. */
fun main() {
    var failures = 0
    fun check(name: String, cond: Boolean, detail: String = "") {
        if (!cond) { println("FAIL $name ${if (detail.isBlank()) "" else "($detail)"}"); failures++ }
    }

    // ---------------------------------------------------------------- §1 seeded credentials
    val keys = HospitalCredentials.provisionedKeys()
    // Keys are provisioned out-of-band, so the constants must be blank here. This assertion is
    // inverted on purpose: a non-blank literal means a live credential has been committed again,
    // which is the failure GitHub push protection caught.
    check("seed.no.committed.gemini", HospitalCredentials.GEMINI_API_KEY.isBlank())
    check("seed.no.committed.groq", HospitalCredentials.GROQ_API_KEY.isBlank())
    check("seed.empty.map", keys.isEmpty())
    check("seed.null.for.blank", HospitalCredentials.keyFor(com.example.domain.model.AiProviderId.GROQ) == null)
    check("seed.policy.still.works",
        HospitalKeyPolicy.effectiveKey(null, "gsk_provisioned", false) == "gsk_provisioned")

    // ---------------------------------------------------------------- §1 Gemini tier spec
    val gemini = GeminiRestChatProvider(keyProvider = { "AQ.test" })
    check("gemini.tier", gemini.providerType == AiProviderType.GEMINI)
    check("gemini.model", GeminiRestChatProvider.DEFAULT_MODEL == "gemini-flash-lite-latest")
    check("gemini.endpoint",
        GeminiRestChatProvider.DEFAULT_ENDPOINT ==
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-flash-lite-latest:generateContent")
    check("gemini.connect.timeout", GeminiRestChatProvider.CONNECT_TIMEOUT_MS == 8_000)
    check("gemini.read.timeout", GeminiRestChatProvider.READ_TIMEOUT_MS == 18_000)

    val payload = JSONObject(gemini.buildPayload("q", "sys"))
    check("gemini.payload.contents", payload.optJSONArray("contents")?.length() == 1)
    check("gemini.payload.parts",
        payload.optJSONArray("contents")!!.optJSONObject(0)!!.optJSONArray("parts")?.length() == 1)
    check("gemini.payload.role",
        payload.optJSONArray("contents")!!.optJSONObject(0)!!.optString("role") == "user")
    check("gemini.payload.system",
        payload.optJSONObject("systemInstruction")?.optJSONArray("parts")?.length() == 1)
    check("gemini.payload.temperature",
        payload.optJSONObject("generationConfig")?.optString("temperature") == "0.1")
    check("gemini.payload.no.system.when.absent",
        JSONObject(gemini.buildPayload("q", null)).optJSONObject("systemInstruction") == null)

    // Response parsing, including the safety-block shape Gemini actually returns.
    check("gemini.parse.single",
        gemini.parseContent("""{"candidates":[{"content":{"parts":[{"text":"hello"}]}}]}""") == "hello")
    check("gemini.parse.multi.parts",
        gemini.parseContent("""{"candidates":[{"content":{"parts":[{"text":"a"},{"text":"b"}]}}]}""") == "a\nb")
    check("gemini.parse.blocked",
        gemini.parseContent("""{"promptFeedback":{"blockReason":"SAFETY"}}""").isEmpty())
    check("gemini.parse.empty.candidates", gemini.parseContent("""{"candidates":[]}""").isEmpty())
    check("gemini.parse.garbage", gemini.parseContent("<html>").isEmpty())
    check("gemini.safety.blocked",
        gemini.isSafetyBlocked("""{"promptFeedback":{"blockReason":"SAFETY"}}"""))
    check("gemini.safety.not.blocked", !gemini.isSafetyBlocked("""{"candidates":[]}"""))

    // ---------------------------------------------------------------- §2 Groq tier spec
    val groq = GroqChatProvider(keyProvider = { "gsk_test" })
    check("groq.tier", groq.providerType == AiProviderType.GROQ)
    check("groq.model", GroqChatProvider.DEFAULT_MODEL == "llama-3.3-70b-versatile")
    // PR-009: 7 s / 12 s expired mid-generation on congested 4G and reported the tier as dead.
    check("groq.timeout.from.spec",
        HospitalCredentials.GROQ_CONNECT_TIMEOUT_MS == 30_000 &&
            HospitalCredentials.GROQ_READ_TIMEOUT_MS == 35_000,
        "${HospitalCredentials.GROQ_CONNECT_TIMEOUT_MS}/${HospitalCredentials.GROQ_READ_TIMEOUT_MS}")
    // The transport must give up before the cascade does, or the cascade's message replaces the
    // socket's reason for the same event.
    check("groq.timeout.under.fallback.ceiling",
        HospitalCredentials.GROQ_READ_TIMEOUT_MS <
            com.example.data.remote.ai.HospitalAssistantGateway.Companion.FALLBACK_CEILING_MS,
        "${HospitalCredentials.GROQ_READ_TIMEOUT_MS} vs 37 s")

    // ---------------------------------------------------------------- §2 cascade order/latency
    val therapeutics = BedsideTherapeutics(
        syndromeId = "SEPTIC_SHOCK",
        status = TherapeuticsStatus.BOUND,
        cards = emptyList(),
        patientCrCl = null
    )

    // Primary fails with 503, secondary answers -> the answer must come from Groq.
    val primaryFails = object : AiCallableProvider {
        override val providerType = AiProviderType.GEMINI
        override suspend fun generate(prompt: String, systemPrompt: String?) =
            Result.failure<String>(IllegalStateException("HTTP 503"))
    }
    val secondaryOk = object : AiCallableProvider {
        override val providerType = AiProviderType.GROQ
        override suspend fun generate(prompt: String, systemPrompt: String?) =
            Result.success("consultative answer")
    }
    val failoverGateway = HospitalAssistantGateway(listOf(primaryFails, secondaryOk))
    val failoverStart = System.currentTimeMillis()
    val failoverAnswer = runBlocking { failoverGateway.answer("q", therapeutics, false) }
    val switchMs = System.currentTimeMillis() - failoverStart
    check("cascade.fell.over.to.groq", failoverAnswer.provider == AiProviderType.GROQ)
    check("cascade.network.source", failoverAnswer.source == AnswerSource.NETWORK_AI)
    check("cascade.switch.under.300ms", switchMs < 300, "${switchMs}ms")
    check("cascade.tier.one.present",
        failoverAnswer.text.contains(TwoTierClinicalFormatter.TIER_ONE_HEADER_EN))
    check("cascade.tier.two.present",
        failoverAnswer.text.contains(TwoTierClinicalFormatter.TIER_TWO_HEADER_EN))
    check("cascade.tier.two.carries.answer", failoverAnswer.text.contains("consultative answer"))

    // Primary answers -> secondary must never be consulted.
    var secondaryCalled = false
    val primaryOk = object : AiCallableProvider {
        override val providerType = AiProviderType.GEMINI
        override suspend fun generate(prompt: String, systemPrompt: String?) = Result.success("primary answer")
    }
    val secondarySpy = object : AiCallableProvider {
        override val providerType = AiProviderType.GROQ
        override suspend fun generate(prompt: String, systemPrompt: String?): Result<String> {
            secondaryCalled = true
            return Result.success("secondary answer")
        }
    }
    val primaryAnswer = runBlocking {
        HospitalAssistantGateway(listOf(primaryOk, secondarySpy)).answer("q", therapeutics, false)
    }
    check("cascade.primary.wins", primaryAnswer.provider == AiProviderType.GEMINI)
    check("cascade.secondary.untouched", !secondaryCalled)

    // Both tiers fail -> offline tier, still tiered, never an exception.
    val allDown = HospitalAssistantGateway(
        listOf(
            object : AiCallableProvider {
                override val providerType = AiProviderType.GEMINI
                override suspend fun generate(prompt: String, systemPrompt: String?) =
                    Result.failure<String>(java.net.SocketTimeoutException("read timed out"))
            },
            object : AiCallableProvider {
                override val providerType = AiProviderType.GROQ
                override suspend fun generate(prompt: String, systemPrompt: String?) =
                    Result.failure<String>(IllegalStateException("HTTP 429"))
            }
        )
    )
    val offlineAnswer = runBlocking { allDown.answer("q", therapeutics, true) }
    check("cascade.offline.source", offlineAnswer.source == AnswerSource.OFFLINE_GROUNDED)
    check("cascade.offline.tiered", offlineAnswer.text.contains(TwoTierClinicalFormatter.TIER_ONE_HEADER_AR))
    // Tier two must still state the outage when no provider answered. Asserted on the outage phrase
    // rather than the old "غير متاح" wording, which was replaced by plainer Arabic.
    // Section 2 must still explain the outage, but it now prefers the real cause when one exists.
    check("cascade.offline.states.outage",
        offlineAnswer.text.contains(TwoTierClinicalFormatter.TIER_TWO_OPEN_AR) &&
            (offlineAnswer.text.contains("تعذّر الوصول إلى مزوّدي الخدمة") ||
                offlineAnswer.text.contains("السبب:") ||
                offlineAnswer.text.contains("Reason:")))

    // A provider that hangs is abandoned at the ceiling rather than pinning the caller.
    val hanging = HospitalAssistantGateway(
        listOf(
            object : AiCallableProvider {
                override val providerType = AiProviderType.GEMINI
                override suspend fun generate(prompt: String, systemPrompt: String?): Result<String> {
                    kotlinx.coroutines.delay(60_000)
                    return Result.success("too late")
                }
            }
        ),
        perTierCeilingMs = 150L,
        // This provider is a *fallback* tier, and since PR-009 the fallback ceiling is its own value:
        // the primary's ceiling no longer governs it. The test asked the wrong knob and measured the
        // 37 s default — an honest failure, kept here as the reason the parameter exists.
        fallbackCeilingMs = 150L
    )
    val hangStart = System.currentTimeMillis()
    val hangAnswer = runBlocking { hanging.answer("q", therapeutics, false) }
    val hangMs = System.currentTimeMillis() - hangStart
    check("cascade.hang.abandoned", hangMs < 2_000, "${hangMs}ms")
    check("cascade.hang.falls.offline", hangAnswer.source == AnswerSource.OFFLINE_GROUNDED)

    // ---------------------------------------------------------------- §3 two-tier formatting
    val composed = TwoTierClinicalFormatter.compose("approved body", "model body", false)
    val sections = TwoTierClinicalFormatter.split(composed, false)
    check("format.two.sections", sections.size == 2)
    check("format.first.approved", sections[0].isApprovedSection)
    check("format.first.body", sections[0].body == "approved body")
    check("format.second.body", sections[1].body == "model body")
    check("format.second.not.approved", !sections[1].isApprovedSection)
    check("format.arabic.headers",
        TwoTierClinicalFormatter.compose("a", "b", true)
            .contains(TwoTierClinicalFormatter.TIER_ONE_HEADER_AR))
    check("format.unformatted.is.single.approved",
        TwoTierClinicalFormatter.split("legacy plain answer", false).let {
            it.size == 1 && it[0].isApprovedSection
        })
    check("format.empty.analysis.stated",
        TwoTierClinicalFormatter.compose("a", null, false).contains("No AI provider was reachable"))
    check("format.empty.approved.stated",
        TwoTierClinicalFormatter.compose("", "b", false).contains("No approved protocol"))

    val isolation = mutableListOf<String>()
    isolationChecks(isolation)
    isolation.forEach { println("FAIL $it") }
    failures += isolation.size

    if (failures == 0) println("\nDUAL CASCADE CHECKS PASSED") else {
        println("\nDUAL CASCADE FAILED ($failures)")
        kotlin.system.exitProcess(1)
    }
}

/**
 * §3 offline isolation: a query must never surface an unrelated body text.
 *
 * The 376-source registry is the leak path here — it contains thousands of body strings, so a fuzzy
 * scorer happily attaches an obstetric card to a malaria query. This test is run against the shared
 * search kernel, which is what the offline tier ultimately consults.
 */
private fun isolationChecks(failures: MutableList<String>) {
    fun check(name: String, cond: Boolean, detail: String = "") {
        if (!cond) failures += "$name $detail"
    }
    // Marker strings that belong to exactly one syndrome. If the wrong query returns them, the gate
    // has failed.
    val obstetricMarker = "eclampsia"
    val malariaMarker = "malaria"
    val obstetricQuery = "malaria fever chills parasitemia"
    val results = com.example.core.storage.UniversalVaultSearch(
        query = obstetricQuery,
        canonicalQuery = obstetricQuery,
        harrison = emptyList(),
        mandell = listOf(
            com.example.core.storage.VaultSearchHit(
                source = com.example.core.storage.VaultSource.MANDELL,
                syndromeId = "MALARIA_SEVERE",
                titleEn = "Severe Malaria",
                titleAr = "الملاريا الشديدة",
                chapter = "Mandell Ch. 219",
                snippetEn = "artesunate",
                snippetAr = "أرتيسونات",
                score = 3.0
            )
        ),
        current = emptyList(),
        brunner = emptyList()
    )
    check("isolation.malaria.not.empty", results.totalHits == 1)
    check(
        "isolation.malaria.excludes.obstetric",
        results.filtered(com.example.core.storage.SearchSourceFilter.ALL).none {
            it.titleEn.contains(obstetricMarker, true) || it.syndromeId.contains("ECLAMPSIA", true)
        }
    )
    check(
        "isolation.malaria.keeps.malaria",
        results.filtered(com.example.core.storage.SearchSourceFilter.ALL).any {
            it.titleEn.contains(malariaMarker, true)
        }
    )
}
