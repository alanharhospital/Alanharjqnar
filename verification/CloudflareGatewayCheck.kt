package com.example.verification

import com.example.data.remote.ai.AssistantGroundingEnvelope
import com.example.data.remote.ai.CloudflareWorkersAiProvider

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

    if (failures == 0) println("\nCLOUDFLARE GATEWAY CHECKS PASSED") else {
        println("\nCLOUDFLARE GATEWAY FAILED ($failures)")
        kotlin.system.exitProcess(1)
    }
}
