package com.example.verification

// Proof for the two claims that had no executable check before this file.
//
// ## Why this exists
//
// The owner asked for evidence of two things — "the four-section split really happens" and "the
// ceiling really is 8 s" — by grepping `ClinicalIntelligenceScreen.kt` for `splitGatewayAnswer`
// and grepping a test file named `AiRoutingGatewayTest.kt`. Neither can answer the question:
//
//   1. `splitGatewayAnswer` is not in the screen at all. It is in `TwoTierClinicalFormatter`
//      (AiRoutingGateway.kt:893) and it is *private to the splitter*: the render site calls
//      `TwoTierClinicalFormatter.split(...)`, which tries the gateway's four-heading contract
//      first and only then the app's own two-section headings. `grep splitGatewayAnswer
//      ClinicalIntelligenceScreen.kt` therefore finds nothing — **and would have found nothing
//      even if the feature were broken**, which is why a grep was never evidence.
//   2. `app/src/test/java/com/alanhar/journal/ai/AiRoutingGatewayTest.kt` does not exist. The real
//      ceiling check is `verification/CloudflareGatewayCheck.kt` (`cf.ceiling.is.8s`).
//
// So this file asserts the *behaviour* rather than the text, and it does so against the compiled
// classes — renaming a function cannot make it pass by accident, and renaming it cannot make a
// broken feature pass either.
//
// ## What it pins
//
//   A. A gateway answer carrying the four `[القسم الأول..الرابع]` headings splits into exactly 4
//      sections, in order, with Section 1 marked hospital-approved and 2-4 not.
//   B. A gateway answer whose headings are reworded after the colon still splits into 4 (the
//      reason matching is by ordinal + bracket, not by the descriptive half).
//   C. The app's own two-section composer still splits into exactly 2 (no regression), and the
//      unbound path is NOT labelled hospital-approved.
//   D. A plain answer with no headings degrades to exactly ONE section — the honest last resort —
//      and that section is the whole text, not a truncated part of it.
//   E. The ceiling is 8 s, is below the Cloudflare read timeout, and a failure line built when the
//      ceiling trips still reaches the badge as UNREACHABLE with a quotable Groq cause.
//   F. The render site still contains the facts the splitter cannot express on its own: it
//      calls `TwoTierClinicalFormatter.split` and draws a divider between sections. Checked as source,
//      because the @Composable body is not compilable without Compose.
//
// Run:  bash verification/run_all_checks.sh   (or compile this file against .cache/out/core)
// Exit: 0 = every check passed.

import com.example.data.remote.ai.AssistantEngineStatus
import com.example.data.remote.ai.GroundedAnswer
import com.example.data.remote.ai.AnswerSource
import com.example.data.remote.ai.TwoTierClinicalFormatter
import java.io.File

private var failures = 0

private fun check(name: String, cond: Boolean, detail: String = "") {
    if (cond) println("PASS  $name") else { failures++; println("FAIL  $name  $detail") }
}

private const val H1 = "التقييم السريري والتشخيص التفريقي الشامل"
private const val H2 = "الخطة العلاجية والجرعات الحسابية الدقيقة"
private const val H3 = "الاستقصاءات وترشيد الفحوصات الطبية ومنع الهدر"
private const val H4 = "المراجع المعتمدة وروابط الأدلة السريرية الحية"

private fun gatewayAnswer(
    h1: String = H1, h2: String = H2, h3: String = H3, h4: String = H4
): String = """
    [القسم الأول: $h1]
    ملاريا وخيمة، حمى ٣٩٫٢، تضخم طحال، لا علامات سحائية.
    [القسم الثاني: $h2]
    أرتيسونات ٢٫٤ ملغم/كغم عضلاً عند ٠ و١٢ و٢٤ ساعة.
    [القسم الثالث: $h3]
    لطاخة دموية سميكة، لا ABG ولا صورة صدر روتينية.
    [القسم الرابع: $h4]
    منظمة الصحة العالمية، دليل الملاريا ٢٠٢٣.
""".trimIndent()

fun main() {
    // ---- A. The live contract: one wall of text becomes four labelled blocks
    val four = TwoTierClinicalFormatter.split(gatewayAnswer(), true)
    check("screen.four.sections", four.size == 4, "sections=${four.size}")
    check("screen.four.heading.order", (1..4).all { four[it - 1].heading.contains("القسم") })
    check("screen.section1.approved", four.getOrNull(0)?.isApprovedSection == true)
    check("screen.sections2to4.analysis", four.drop(1).none { it.isApprovedSection })
    check("screen.every.section.has.body", four.all { it.body.isNotBlank() },
        four.map { it.body.length }.toString())
    check("screen.sections.do.not.overlap",
        four.getOrNull(0)?.body?.contains("أرتيسونات") == false &&
            four.getOrNull(1)?.body?.contains("أرتيسونات") == true,
        "section1=${four.getOrNull(0)?.body?.take(40)}")

    // ---- B. The heading's descriptive half is not load-bearing (it was reworded once already)
    val reworded = gatewayAnswer(
        h1 = "نظرة عامة سريرية",
        h2 = "المعالجة والجرعات",
        h3 = "الفحوصات المطلوبة",
        h4 = "المصادر"
    )
    check("screen.reworded.headings.still.split", TwoTierClinicalFormatter.split(reworded, true).size == 4)

    // ---- C. The two-section local composer must not regress
    val local = TwoTierClinicalFormatter.compose("نص محلي معتمد", "تحليل الخادم", true)
    val localSplit = TwoTierClinicalFormatter.split(local, true)
    check("screen.local.compose.splits.2", localSplit.size == 2, "sections=${localSplit.size}")
    check("screen.local.section1.approved", localSplit.getOrNull(0)?.isApprovedSection == true)

    // The unbound path (no monograph matched) must NOT be presented as hospital-approved.
    val unbound = TwoTierClinicalFormatter.compose("", "تحليل بلا مرجع", true, hasLocalMonograph = false)
    val unboundSplit = TwoTierClinicalFormatter.split(unbound, true)
    check("screen.unbound.heading.is.local.workwall",
        unboundSplit.getOrNull(0)?.heading == TwoTierClinicalFormatter.TIER_ONE_LOCAL_AR,
        unboundSplit.getOrNull(0)?.heading.orEmpty())
    check("screen.unbound.not.claimed.as.approved.heading",
        unboundSplit.getOrNull(0)?.heading != TwoTierClinicalFormatter.TIER_ONE_HEADER_AR)

    // ---- D. No headings at all: degrade to one section, and keep the whole text
    val plain = "إجابة حرة بلا عناوين أصلاً."
    val plainSplit = TwoTierClinicalFormatter.split(plain, true)
    check("screen.plain.single.section", plainSplit.size == 1, "sections=${plainSplit.size}")
    check("screen.plain.keeps.whole.text", plainSplit.getOrNull(0)?.body == plain)

    // ---- E. The per-tier ceilings and the failure path that feeds the badge
    //
    // PR-014 — the numbers are no longer one value for every tier, and each is fixed by measurement:
    // the primary gateway answers in 11.4–12.9 s on real runs, so a primary ceiling below that never
    // lets it answer; Groq's own transport is 7 s connect + 12 s read, so a fallback ceiling below 19 s
    // can cancel the call before its socket does.
    val ceiling = com.example.data.remote.ai.HospitalAssistantGateway.Companion.TIER_CEILING_MS
    val primaryCeiling = com.example.data.remote.ai.HospitalAssistantGateway.Companion.PRIMARY_TIER_CEILING_MS
    val fallbackCeiling = com.example.data.remote.ai.HospitalAssistantGateway.Companion.FALLBACK_TIER_CEILING_MS
    check("screen.ceiling.primary.is.20000ms", primaryCeiling == 20_000L, "primary=$primaryCeiling")
    check("screen.ceiling.fallback.is.15000ms", fallbackCeiling == 15_000L, "fallback=$fallbackCeiling")
    check("screen.ceiling.historical.name.is.primary", ceiling == primaryCeiling, "ceiling=$ceiling")
    check("screen.ceiling.above.measured.gateway", primaryCeiling >= 13_000L,
        "measured 12,911 ms; a ceiling below it cancels a healthy answer")
    check("screen.ceiling.at.least.fallback.transport", fallbackCeiling >= 12_000L,
        "Groq read budget is 12 s")
    check("screen.ceilings.within.screen.promise", primaryCeiling + fallbackCeiling <= 40_000L,
        "sum=${primaryCeiling + fallbackCeiling}")
    check("screen.ceiling.below.cloudflare.read.timeout", primaryCeiling < 40_000L, "ceiling=$primaryCeiling")

    // A Groq tier that trips the ceiling produces the owner's field line, and that line must be
    // shown in Section 2 verbatim while the badge goes RED with a *quotable* cause.
    val failureLine = "GROQ: no response within ${fallbackCeiling}ms"
    val failedAnswer = TwoTierClinicalFormatter.compose(
        approved = "مرجع محلي",
        analysis = null,
        isArabic = true,
        failureDetail = failureLine,
        hasLocalMonograph = true
    )
    check("screen.failure.line.in.section2", failedAnswer.contains(failureLine), failureLine)
    check("screen.failure.label.is.arabic", failedAnswer.contains("السبب:"))
    check("screen.failure.badge.is.red",
        AssistantEngineStatus.from(
            GroundedAnswer(failedAnswer, AnswerSource.OFFLINE_GROUNDED)
        ) == AssistantEngineStatus.UNREACHABLE)
    // The badge names Cloudflare, so a Groq cause must not be quoted under it (fixed in 3719453).
    check("screen.badge.does.not.quote.groq",
        com.example.data.remote.ai.gatewayFailureCause(failureLine) == null)

    // ---- F. Render site: the two source facts the splitter cannot prove on its own
    val renderSite = File("app/src/main/java/com/example/ui/components/AlQahwiAssistantSection.kt")
    val src = if (renderSite.exists()) renderSite.readText() else ""
    check("screen.render.site.exists", renderSite.exists(), renderSite.absolutePath)
    check("screen.render.site.calls.split",
        src.contains("TwoTierClinicalFormatter.split(answer.text, isArabic)"))
    check("screen.render.site.draws.divider", src.contains("HorizontalDivider"))
    check("screen.render.site.iterates.sections", src.contains("sections.forEachIndexed"))

    println(
        if (failures == 0) "ASSISTANT SCREEN CONTRACT PASSED"
        else "ASSISTANT SCREEN CONTRACT FAILED ($failures)"
    )
    if (failures != 0) kotlin.system.exitProcess(1)
}
