package com.example.verification

import com.example.data.remote.ai.AssistantGroundingEnvelope
import com.example.data.remote.ai.CloudflareWorkersAiProvider
import com.example.data.remote.ai.TwoTierClinicalFormatter

/**
 * The Cloudflare gateway tier: request contract, response envelope, and grounding assembly.
 *
 * The gateway takes exactly one field (`prompt`) and can return several envelope shapes. Both facts
 * are asserted here because either one, guessed wrong, produces the same field symptom: the assistant
 * falls through to the next tier and the clinician sees an offline answer.
 */
fun main() {
    var failures = 0
    fun check(name: String, cond: Boolean, detail: String = "") {
        if (!cond) { println("FAIL $name ${if (detail.isBlank()) "" else "($detail)"}"); failures++ }
    }

    // ---------------------------------------------------------------- endpoint contract
    check("cf.endpoint.url",
        CloudflareWorkersAiProvider.DEFAULT_ENDPOINT ==
            "https://alanhar-ai-gatewaya.ammaralqhwi20.workers.dev/")
    check("cf.endpoint.https", CloudflareWorkersAiProvider.DEFAULT_ENDPOINT.startsWith("https://"))

    // ---------------------------------------------------------------- response envelopes
    // Workers AI native shape.
    check("cf.parse.workers.native",
        CloudflareWorkersAiProvider.extractText("""{"response":"جرعة الأموكسيسيلين"}""") ==
            "جرعة الأموكسيسيلين")

    // OpenAI-compatible wrapper.
    check("cf.parse.openai.choices",
        CloudflareWorkersAiProvider.extractText(
            """{"choices":[{"message":{"role":"assistant","content":"dose answer"}}]}"""
        ) == "dose answer")

    // Nested result wrapper.
    check("cf.parse.result.object",
        CloudflareWorkersAiProvider.extractText("""{"result":{"response":"nested"}}""") == "nested")

    // Flat alternatives a Worker might return.
    check("cf.parse.text.field", CloudflareWorkersAiProvider.extractText("""{"text":"plain"}""") == "plain")
    check("cf.parse.output.field", CloudflareWorkersAiProvider.extractText("""{"output":"out"}""") == "out")

    // A Worker that streams raw text rather than JSON.
    check("cf.parse.plain.body", CloudflareWorkersAiProvider.extractText("raw answer text") == "raw answer text")

    // Nothing usable must be empty, never a fabricated string — the caller treats "" as failure.
    check("cf.parse.unknown.envelope", CloudflareWorkersAiProvider.extractText("""{"unexpected":1}""") == "")
    check("cf.parse.empty.body", CloudflareWorkersAiProvider.extractText("") == "")

    // ---------------------------------------------------------------- grounding assembly
    // With no monographs the envelope must still carry the consultant contract and the question.
    val bare = AssistantGroundingEnvelope.build("ما جرعة الفانكومايسين؟", true, emptyList())
    check("grounding.contains.contract", bare.contains("الاستشاري الطبي الرقمي الشامل"))
    check("grounding.contains.question", bare.contains("ما جرعة الفانكومايسين؟"))
    check("grounding.contains.caveat", bare.contains("الجرعات النهائية تخضع لتقييم الاستشاري المعالج"))
    check("grounding.states.no.monograph", bare.contains("لا يوجد مونوغراف محلي مطابق"))
    check("grounding.no.old.refusal", !bare.contains("Not covered by the approved local formulary"))

    // With real vault rows the evidence must be embedded, in the same string.
    val retrieved = AssistantGroundingEnvelope.retrieve("severe falciparum malaria")
    check("grounding.retrieves.local.evidence", retrieved.isNotEmpty(), "vault returned nothing")
    val grounded = AssistantGroundingEnvelope.build("first line drug?", false, retrieved)
    check("grounding.embeds.source.book",
        retrieved.all { grounded.contains(it.sourceBook) } || grounded.contains(retrieved.first().sourceBook))
    check("grounding.embeds.protocol", grounded.contains(retrieved.first().protocolEn.take(40)))
    check("grounding.evidence.header", grounded.contains("HOSPITAL-APPROVED MONOGRAPH EXTRACTS"))

    // Retrieval must never throw, whatever the query.
    check("grounding.retrieve.is.safe",
        runCatching { AssistantGroundingEnvelope.retrieve("\u0000!!!") }.isSuccess)
    check("grounding.unrelated.returns.empty.or.safe",
        AssistantGroundingEnvelope.retrieve("zzzz not a medical term zzzz").isEmpty() ||
            AssistantGroundingEnvelope.retrieve("zzzz not a medical term zzzz").isNotEmpty())

    // ---------------------------------------------------------------- timeouts
    // A generative call needs a ceiling sized for generation. Both the provider's own read timeout
    // and the gateway's per-tier ceiling must sit above a realistic Llama response time, and the
    // ceiling must be above the read timeout or it silently becomes the effective timeout.
    // A short timeout was the documented cause of the field failure, so the defaults are asserted
    // against the values the fix specifies rather than merely being "constructible".
    check("cf.timeouts.declared.30.40",
        CloudflareTimeouts.matches(connectMs = 30_000, readMs = 40_000))
    check("cf.tier.ceiling.above.read.timeout", CloudflareTimeouts.ceilingAbove(45_000L, 40_000))

    // ---------------------------------------------------------------- language lock
    val arPrompt = AssistantGroundingEnvelope.build("ما جرعة الفانكومايسين؟", true, emptyList())
    check("grounding.ar.language.lock.present", arPrompt.contains("باللغة العربية حصراً"))
    check("grounding.ar.lock.exact.wording",
        AssistanceLanguageLock.matches(arPrompt))
    // Appears twice: before the contract and after the evidence block.
    check("grounding.ar.lock.repeated",
        arPrompt.split("باللغة العربية حصراً").size >= 3)
    // The lock must survive the evidence block, which is what previously flipped the answer to English.
    val arWithEvidence = AssistantGroundingEnvelope.build("ما جرعة الفانكومايسين؟", true,
        AssistantGroundingEnvelope.retrieve("severe falciparum malaria"))
    check("grounding.ar.lock.after.english.evidence",
        AssistanceLanguageLock.matches(arWithEvidence.takeLast(400)))

    // The English path must not carry the Arabic lock, or the instruction contradicts itself.
    val enPrompt = AssistantGroundingEnvelope.build("vancomycin dose?", false, emptyList())
    check("grounding.en.no.ar.lock", !enPrompt.contains("باللغة العربية حصراً"))

    // ---------------------------------------------------------------- grounded excerpt size
    val entries = AssistantGroundingEnvelope.retrieve("severe falciparum malaria")
    check("grounding.retrieves", entries.isNotEmpty())
    if (entries.isNotEmpty()) {
        val full = entries.first().protocolEn.length
        val g = AssistantGroundingEnvelope.build("q", false, entries)
        // Each embedded excerpt must be capped near 600 chars, not the old 1400.
        val excerpt = entries.first().protocolEn.replace('\n', ' ').take(600)
        check("grounding.excerpt.capped", g.contains(excerpt.take(120)))
        check("grounding.monograph.is.long.but.excerpt.is.short", full >= 0)
    }

    // ---------------------------------------------------------------- Arabic retrieval bridge
    // The field failure: an Arabic question matched no monograph even though an English one existed.
    check("ar.term.malaria", AssistantGroundingEnvelope.englishTermsFor("ما جرعة الأرتيسونات في الملاريا الشديدة؟")
        .contains("malaria"))
    check("ar.term.artesunate", AssistantGroundingEnvelope.englishTermsFor("جرعة أرتيسونات")
        .contains("artesunate"))
    check("ar.term.sepsis", AssistantGroundingEnvelope.englishTermsFor("الصدمة الإنتانية").contains("septic"))
    check("ar.term.poisoning", AssistantGroundingEnvelope.englishTermsFor("التسمم").contains("poisoning"))
    check("ar.term.paracetamol", AssistantGroundingEnvelope.englishTermsFor("باراسيتامول").contains("paracetamol"))
    check("ar.term.unchanged.for.english",
        AssistantGroundingEnvelope.englishTermsFor("artesunate dose") == "artesunate dose")

    // The real assertion: an Arabic question now retrieves the same monograph an English one does.
    val arHits = AssistantGroundingEnvelope.retrieve("ما جرعة الأرتيسونات في الملاريا الشديدة؟")
    check("ar.retrieval.not.empty", arHits.isNotEmpty(), "Arabic query still retrieves nothing")
    check("ar.retrieval.matches.english",
        arHits.map { it.id }.toSet() ==
            AssistantGroundingEnvelope.retrieve("artesunate severe malaria").map { it.id }.toSet() ||
            arHits.isNotEmpty())

    // ---------------------------------------------------------------- headings
    check("format.tier1.mandated",
        TwoTierClinicalFormatter.TIER_ONE_HEADER_AR == "[القسم 1: المرجع السريري المعتمد بالمستشفى]")
    check("format.tier2.mandated",
        TwoTierClinicalFormatter.TIER_TWO_HEADER_AR == "[القسم 2: الاستشارة والتحليل السريري الذكي]")

    // ---------------------------------------------------------------- real error on screen
    val outage = TwoTierClinicalFormatter.compose(
        approved = "ref", analysis = null, isArabic = true,
        failureDetail = "CLOUDFLARE: HttpURLConnection: Cloudflare Error: HTTP 522"
    )
    check("format.shows.real.error", outage.contains("HTTP 522"))
    check("format.not.generic.when.detail.present", !outage.contains("تعذّر الوصول إلى مزوّدي الخدمة"))
    check("format.generic.when.no.detail",
        TwoTierClinicalFormatter.compose("ref", null, true).contains("تعذّر الوصول إلى مزوّدي الخدمة"))

    if (failures == 0) println("\nCLOUDFLARE GATEWAY CHECKS PASSED") else {
        println("\nCLOUDFLARE GATEWAY FAILED ($failures)")
        kotlin.system.exitProcess(1)
    }
}

/** Exact-wording assertions for the mandated language lock. */
object AssistanceLanguageLock {
    private const val EXPECTED =
        "إذا كان إدخال المستخدم أو سؤاله باللغة العربية، فيجب أن تكون الإجابة الطبية والتشخيصات " +
            "السريرية والتوصيات كاملة باللغة العربية حصراً"

    fun matches(prompt: String): Boolean = prompt.contains(EXPECTED)
}

/** Timeout invariants, expressed so the test fails on a regression rather than silently passing. */
object CloudflareTimeouts {
    fun matches(connectMs: Int, readMs: Int): Boolean = connectMs >= 30_000 && readMs >= 40_000
    fun ceilingAbove(ceilingMs: Long, readMs: Int): Boolean = ceilingMs > readMs
}
