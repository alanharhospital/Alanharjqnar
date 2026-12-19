package com.example.verification

import com.example.data.remote.ai.AnswerSource
import com.example.data.remote.ai.AssistantPromptBuilder
import com.example.data.remote.ai.ClinicalConsultantPrompt
import com.example.data.remote.ai.GroundedCaseContext
import com.example.data.remote.ai.HospitalAssistantGateway
import com.example.data.remote.ai.TwoTierClinicalFormatter

/**
 * The assistant must behave as a universal clinical consultant.
 *
 * The failure this guards against is subtle and was real: a prompt that tells the model to answer
 * *only* from a bound formulary card turns a consultant into a lookup table that declines most
 * questions a physician actually asks. Every assertion below is a property of the shipped strings,
 * so a future "safety" edit that reintroduces the cage fails here rather than in the ward.
 */
fun main() {
    var failures = 0
    fun check(name: String, cond: Boolean, detail: String = "") {
        if (!cond) { println("FAIL $name ${if (detail.isBlank()) "" else "($detail)"}"); failures++ }
    }

    val oldRefusal = "Not covered by the approved local formulary"

    // ---------------------------------------------------------------- no refusal, anywhere
    check("ar.no.refusal", !ClinicalConsultantPrompt.UNIVERSAL_AR.contains(oldRefusal))
    check("en.no.refusal", !ClinicalConsultantPrompt.UNIVERSAL_EN.contains(oldRefusal))
    check("ar.no.reply.exactly", !ClinicalConsultantPrompt.UNIVERSAL_AR.contains("صراحة"))
    check("en.no.reply.exactly", !ClinicalConsultantPrompt.UNIVERSAL_EN.lowercase().contains("reply exactly"))

    // ---------------------------------------------------------------- mandated Arabic text
    check("ar.is.consultant", ClinicalConsultantPrompt.UNIVERSAL_AR.contains("الاستشاري الطبي الرقمي الشامل"))
    check("ar.all.specialties", listOf("الباطنة", "الأطفال", "الجراحة", "التوليد", "العناية المركزة", "التسمم")
        .all { ClinicalConsultantPrompt.UNIVERSAL_AR.contains(it) })
    check("ar.doses.required", ClinicalConsultantPrompt.UNIVERSAL_AR.contains("الجرعات المعتمدة علمياً"))
    check("ar.routes", ClinicalConsultantPrompt.UNIVERSAL_AR.contains("IV/Oral"))
    check("ar.references", listOf("Harrison 21st", "Nelson Pediatrics", "Mandell", "Williams Obstetrics", "WHO")
        .all { ClinicalConsultantPrompt.UNIVERSAL_AR.contains(it) })
    check("ar.caveat.verbatim",
        ClinicalConsultantPrompt.UNIVERSAL_AR.contains(ClinicalConsultantPrompt.DOSING_CAVEAT_AR))
    check("ar.caveat.exact.wording",
        ClinicalConsultantPrompt.DOSING_CAVEAT_AR ==
            "[الجرعات النهائية تخضع لتقييم الاستشاري المعالج وتعديل وظائف الكلى/الوزن في Case Analyzer]")

    // English contract keeps the substance but not the Arabic language rule.
    check("en.references", listOf("Harrison 21st", "Nelson Pediatrics", "Mandell", "Williams Obstetrics")
        .all { ClinicalConsultantPrompt.UNIVERSAL_EN.contains(it) })
    check("en.caveat", ClinicalConsultantPrompt.UNIVERSAL_EN.contains(ClinicalConsultantPrompt.DOSING_CAVEAT_EN))

    // ---------------------------------------------------------------- PR-012: master synthesis engine
    // The network prompt now carries the same three imperatives the gateway enforces server-side, so a
    // Groq/Gemini/Firebase fallback cannot answer like a different hospital.
    check("ar.multi.textbook.synthesis",
        listOf("Harrison 21st", "Davidson 24th", "Mandell", "IDSA", "Nelson Pediatrics", "Tintinalli")
            .all { ClinicalConsultantPrompt.UNIVERSAL_AR.contains(it) })
    check("ar.admissible.publishers",
        listOf("McGraw-Hill", "Elsevier", "Oxford", "KDIGO", "GINA", "GOLD", "ACC/AHA")
            .all { ClinicalConsultantPrompt.UNIVERSAL_AR.contains(it) })
    check("ar.zero.topic.drifting",
        ClinicalConsultantPrompt.UNIVERSAL_AR.contains("منع الانحراف الموضوعي") &&
            ClinicalConsultantPrompt.UNIVERSAL_AR.contains("سطر واحد"))
    check("ar.zero.informal.sources",
        ClinicalConsultantPrompt.UNIVERSAL_AR.contains("صفر مصادر غير رسمية") &&
            ClinicalConsultantPrompt.UNIVERSAL_AR.contains("تفريغات المحاضرات"))
    check("ar.not.available.fallback",
        ClinicalConsultantPrompt.UNIVERSAL_AR.contains("غير متوفر في المرجع المعتمد"))

    check("en.multi.textbook.synthesis",
        listOf("Davidson 24th", "Mandell", "IDSA", "Tintinalli").all {
            ClinicalConsultantPrompt.UNIVERSAL_EN.contains(it)
        })
    check("en.zero.topic.drifting", ClinicalConsultantPrompt.UNIVERSAL_EN.contains("Zero topic drifting"))
    check("en.zero.informal.sources", ClinicalConsultantPrompt.UNIVERSAL_EN.contains("Zero informal sources"))

    // The ban is only real if the names appear nowhere in what the app sends to a model — the gateway
    // scrubs them out of answers, and the client must never ask the model to use them in the first place.
    check("app.never.names.a.handout",
        listOf(ClinicalConsultantPrompt.UNIVERSAL_AR, ClinicalConsultantPrompt.UNIVERSAL_EN,
            ClinicalConsultantPrompt.GROUNDING_QUOTE_CONTRACT_AR,
            ClinicalConsultantPrompt.GROUNDING_QUOTE_CONTRACT_EN,
            ClinicalConsultantPrompt.systemContract(true), ClinicalConsultantPrompt.systemContract(false))
            .none { it.contains("عبد المتعال") || it.contains("عبدالمتعال") || it.contains("Bobby") })
    check("ar.caveat.still.closes.the.prompt",
        ClinicalConsultantPrompt.UNIVERSAL_AR.trimEnd().endsWith(ClinicalConsultantPrompt.DOSING_CAVEAT_AR))

    // ---------------------------------------------------------------- language routing
    // The contract sent to a tier is the universal instruction PLUS the citation contract. Asserted as
    // a composition rather than equality with the base constant, because the citation block is the
    // point: an answer that cannot say where a dose came from is not a grounded answer. What must not
    // change is the base instruction, which the checks above already pin verbatim.
    check("contract.ar.when.arabic",
        ClinicalConsultantPrompt.systemContract(true).startsWith(ClinicalConsultantPrompt.UNIVERSAL_AR) &&
            ClinicalConsultantPrompt.systemContract(true).contains(ClinicalConsultantPrompt.GROUNDING_QUOTE_CONTRACT_AR))
    check("contract.en.when.english",
        ClinicalConsultantPrompt.systemContract(false).startsWith(ClinicalConsultantPrompt.UNIVERSAL_EN) &&
            ClinicalConsultantPrompt.systemContract(false).contains(ClinicalConsultantPrompt.GROUNDING_QUOTE_CONTRACT_EN))
    check("gateway.contract.ar", GroundedCaseContext.systemContract(true).startsWith(ClinicalConsultantPrompt.UNIVERSAL_AR))
    check("gateway.contract.en", AssistantPromptBuilder.systemContract(false).startsWith(ClinicalConsultantPrompt.UNIVERSAL_EN))
    check("contract.ar.no.citation.contract.in.english",
        !ClinicalConsultantPrompt.systemContract(false).contains("عقد الاستشهاد"))
    check("contract.ar.forbids.fabrication",
        ClinicalConsultantPrompt.GROUNDING_QUOTE_CONTRACT_AR.contains("PMID") &&
            ClinicalConsultantPrompt.GROUNDING_QUOTE_CONTRACT_AR.contains("ممنوع"))
    check("contract.en.forbids.fabrication",
        ClinicalConsultantPrompt.GROUNDING_QUOTE_CONTRACT_EN.contains("Absolutely forbidden"))

    // ---------------------------------------------------------------- unbound prompt invites an answer
    val unbound = AssistantPromptBuilder.buildUnbound("ما جرعة الأموكسيسيلين في التهاب السحايا؟", true)
    check("unbound.no.refusal", !unbound.contains(oldRefusal))
    check("unbound.states.no.monograph", unbound.contains("لا يوجد مونوغراف محلي مطابق"))
    // The closing instruction is now the full mirrored rule rather than the old one-liner, because the
    // one-liner spoke last and overrode the fuller rule at the top of the prompt.
    check("unbound.answers.in.arabic",
        unbound.contains(com.example.data.remote.ai.LanguageMirror.ARABIC_REPLY_RULE_AR))
    check("unbound.answers.in.english",
        AssistantPromptBuilder.buildUnbound("amoxicillin dose in meningitis?", false)
            .contains(com.example.data.remote.ai.LanguageMirror.ENGLISH_REPLY_RULE_EN))

    // A question with no bound syndrome must still carry the consultant contract, not a decline.
    val emptyGateway = HospitalAssistantGateway(networkProviders = emptyList())
    val noNetwork = kotlinx.coroutines.runBlocking { emptyGateway.answer("any clinical question", false) }
    check("unbound.section1.is.explanatory",
        noNetwork.text.contains("not bound to a local monograph"))

    // ---------------------------------------------------------------- two-tier shape
    check("format.tier1.header", TwoTierClinicalFormatter.TIER_ONE_HEADER_AR ==
        "[القسم 1: المرجع السريري المعتمد بالمستشفى]")
    check("format.tier2.header", TwoTierClinicalFormatter.TIER_TWO_OPEN_AR ==
        "[القسم 2: التحليل والتوصية السريرية]")

    val unboundAr = TwoTierClinicalFormatter.compose(
        approved = "هذا الاستفسار غير مقيد بمونوغراف محلي صلب؛ يُعتمد التحليل الاستشاري الموسع أدناه.",
        analysis = "تحليل استشاري موسع",
        isArabic = true
    )
    val sections = TwoTierClinicalFormatter.split(unboundAr, true)
    check("format.splits.into.two", sections.size == 2)
    check("format.section2.has.analysis", sections.getOrNull(1)?.body?.contains("تحليل استشاري موسع") == true)

    // Section 2 must survive as the consultant's answer, not be replaced by an outage notice.
    check("format.section2.not.outage",
        sections.getOrNull(1)?.body?.contains("تعذّر الوصول") == false)

    if (failures == 0) println("\nUNIVERSAL CONSULTANT CHECKS PASSED") else {
        println("\nUNIVERSAL CONSULTANT FAILED ($failures)")
        kotlin.system.exitProcess(1)
    }
}
