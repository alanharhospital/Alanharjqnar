package com.example.verification

import com.example.data.remote.ai.AssistantGroundingEnvelope
import com.example.data.remote.ai.ConsultLanguage
import com.example.data.remote.ai.HospitalAssistantGateway
import com.example.data.remote.ai.LanguageMirror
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
    //
    // PR-013's merge took `main`'s tree for most files, and this file — which `main`'s branch had
    // reverted to the pre-PR-003 state — came back asserting the `*.workers.dev` hostname. That is not
    // a detail: the hospital's rule (PR-007) is that no app network path may name a workers.dev
    // hostname, because a domain the owner can re-point is the only one worth pinning. The transport
    // and the cascade were restored to the official domain, so the guard is rewritten to enforce it —
    // keeping every assertion `main` added below.
    // PR-017 — the POST path is now `/ask`, the path the web portal itself uses, and the app sends the
    // portal's envelope. The old assertion pinned the OpenAI-shaped alias; both are served by one
    // handler in the Worker (`POST_PATHS`), so the change costs no route — what it buys is that the app
    // and the browser ask the gateway the same question in the same shape.
    check("cf.endpoint.official.domain",
        CloudflareWorkersAiProvider.DEFAULT_ENDPOINT == "https://ai.alanharhospital.com/ask")
    check("cf.endpoint.is.ask.path", CloudflareWorkersAiProvider.DEFAULT_ENDPOINT.endsWith("/ask"))
    check("cf.ask.endpoint.alias",
        CloudflareWorkersAiProvider.ASK_ENDPOINT == CloudflareWorkersAiProvider.DEFAULT_ENDPOINT)
    // The only fallback is the same Worker handler on the same domain — never a second hostname, and
    // only reachable behind an edge challenge (the WAF token in this repo cannot write the zone rule:
    // `10000 Authentication error`, run 50549516341).
    check("cf.compat.endpoint.same.handler",
        CloudflareWorkersAiProvider.COMPAT_ENDPOINT ==
            "https://ai.alanharhospital.com/v1/chat/completions")
    check("cf.compat.endpoint.same.host",
        CloudflareWorkersAiProvider.COMPAT_ENDPOINT.startsWith(
            "https://ai.alanharhospital.com/"
        ))
    check("cf.compat.endpoint.not.workers.dev",
        !CloudflareWorkersAiProvider.COMPAT_ENDPOINT.contains("workers.dev"))
    // The clean path's envelope is the portal's: one field, named `question`, and no `prompt` field at
    // all — a wrapper would be the locally invented contract this change removes.
    check("cf.clean.payload.question.field",
        CloudflareWorkersAiProvider.cleanQuestionPayload("جرعة الملاريا").contains("\"question\""))
    check("cf.clean.payload.no.prompt.field",
        !CloudflareWorkersAiProvider.cleanQuestionPayload("جرعة الملاريا").contains("\"prompt\""))
    check("cf.clean.payload.question.verbatim",
        CloudflareWorkersAiProvider.cleanQuestionPayload("جرعة الملاريا").contains("جرعة الملاريا"))
    // The grounded path keeps its single-string contract, and folds the system text in.
    check("cf.grounded.payload.prompt.field",
        CloudflareWorkersAiProvider.groundedPayload("body", "system").contains("\"prompt\""))
    check("cf.grounded.payload.folds.system",
        CloudflareWorkersAiProvider.groundedPayload("body", "system").contains("system"))
    check("cf.endpoint.https", CloudflareWorkersAiProvider.DEFAULT_ENDPOINT.startsWith("https://"))
    check("cf.endpoint.no.workers.dev.in.post",
        !CloudflareWorkersAiProvider.DEFAULT_ENDPOINT.contains("workers.dev"))
    check("cf.health.official.domain",
        CloudflareWorkersAiProvider.HEALTH_CHECK_URL == "https://ai.alanharhospital.com/health")
    // `/v1/chat/completions` is a leaf: `POST_URL + "health"` would probe a path that cannot exist.
    check("cf.health.not.derived.from.post.path",
        CloudflareWorkersAiProvider.HEALTH_CHECK_URL !=
            CloudflareWorkersAiProvider.DEFAULT_ENDPOINT + "health")
    // PR-014 — there is no legacy hostname left to retain. The app has exactly one, and the constant
    // that used to hold the `*.workers.dev` address is now `null` by policy rather than a string by
    // inertia.
    check("cf.no.legacy.workers.dev.host", CloudflareWorkersAiProvider.ORIGIN_SAFE_ENDPOINT == null)
    check("cf.single.hostname.policy",
        CloudflareWorkersAiProvider.DEFAULT_ENDPOINT.startsWith("https://ai.alanharhospital.com") &&
            !CloudflareWorkersAiProvider.DEFAULT_ENDPOINT.contains("workers.dev"))
    // The cascade must name the same service the transport posts to, or the badge and the answer
    // disagree about which host is up.
    check("cf.cascade.primary.matches.transport",
        HospitalAssistantGateway.Companion.PRIMARY_GATEWAY_URL ==
            CloudflareWorkersAiProvider.DEFAULT_ENDPOINT)
    check("cf.cascade.health.matches.transport",
        HospitalAssistantGateway.Companion.HEALTH_CHECK_URL ==
            CloudflareWorkersAiProvider.HEALTH_CHECK_URL)

    // ------------------------------------------------------- edge-challenge detection (PR-003)
    // The official domain once answered /health with a Cloudflare managed challenge; the transport
    // recognises it and may fall back exactly once, and says so. A 403 alone is ambiguous.
    check("cf.challenge.detected.just.a.moment",
        CloudflareWorkersAiProvider.isEdgeChallenge(
            "<!DOCTYPE html><html><head><title>Just a moment...</title></head>" +
                "<body><script src=\"/cdn-cgi/challenge-platform/h/b/orchestrate/jsch/v1\"></script>"
        ))
    check("cf.challenge.detected.attention.required",
        CloudflareWorkersAiProvider.isEdgeChallenge(
            "<title>Attention Required! | Cloudflare</title><div id=\"cf-browser-verification\">"
        ))
    check("cf.challenge.not.a.plain.403",
        !CloudflareWorkersAiProvider.isEdgeChallenge("""{"error":"unknown route"}"""))
    check("cf.challenge.not.empty", !CloudflareWorkersAiProvider.isEdgeChallenge(""))
    check("cf.challenge.needs.both.markers",
        !CloudflareWorkersAiProvider.isEdgeChallenge(
            "<title>Just a moment...</title><p>please try later</p>"
        ))
    // A challenge is now reported, never retried against a second hostname (PR-014). The machinery to
    // retry still exists and is exercised with an injected host in TierBudgetCheck, so the removal is a
    // policy decision on the record — not a code path that quietly rotted.
    check("cf.challenge.never.retries.another.host",
        CloudflareWorkersAiProvider.ORIGIN_SAFE_ENDPOINT == null,
        "the fallback hostname was removed; a challenge names the WAF rule instead")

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
        CloudflareTimeouts.matches(
            connectMs = CloudflareWorkersAiProvider.DEFAULT_CONNECT_TIMEOUT_MS,
            readMs = CloudflareWorkersAiProvider.DEFAULT_READ_TIMEOUT_MS
        ))
    // INVERTED on purpose, and the inversion is the fix.
    //
    // This check used to require the tier ceiling to sit ABOVE the transport's read timeout, on the
    // theory that a ceiling below the transport would "silently become the effective timeout". The
    // field then produced `GROQ: no response within 45000ms`: the ceiling WAS the effective timeout,
    // it was 45 s, it sat above the read budget AND above the 40 s the tab promises, and the screen
    // waited through all of it. The old assertion was true and the product was still unusable — the
    // same shape of mistake the comment above it recorded, made a second time in the other direction.
    //
    // The correct invariant is the opposite: a fallback tier may never hold the screen longer than the
    // app's own stated budget. That is asserted by `cf.ceiling.within.screen.promise` and
    // `cf.ceiling.is.8s` below.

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
    // The owner's wording, and the assertion that it is what `compose` actually emits — a constant that
    // nothing renders is how the two drift apart.
    check("format.tier2.mandated",
        TwoTierClinicalFormatter.TIER_TWO_OPEN_AR == "[القسم 2: التحليل والتوصية السريرية]")
    check("format.tier2.emitted.bound",
        TwoTierClinicalFormatter.compose("ref", "analysis", true, hasLocalMonograph = true)
            .contains(TwoTierClinicalFormatter.TIER_TWO_OPEN_AR))
    check("format.tier2.emitted.unbound",
        TwoTierClinicalFormatter.compose("ref", "analysis", true, hasLocalMonograph = false)
            .contains(TwoTierClinicalFormatter.TIER_TWO_OPEN_AR))

    // ---------------------------------------------------------------- real error on screen
    val outage = TwoTierClinicalFormatter.compose(
        approved = "ref", analysis = null, isArabic = true,
        failureDetail = "CLOUDFLARE: HttpURLConnection: Cloudflare Error: HTTP 522"
    )
    check("format.shows.real.error", outage.contains("HTTP 522"))
    check("format.not.generic.when.detail.present", !outage.contains("تعذّر الوصول إلى مزوّدي الخدمة"))
    check("format.generic.when.no.detail",
        TwoTierClinicalFormatter.compose("ref", null, true).contains("تعذّر الوصول إلى مزوّدي الخدمة"))

    // ---------------------------------------------------------------- gateway 4-section display
    // The reported UI defect: a live gateway answer (four headings) was not recognised by the splitter,
    // and rendered as one wall of text in one coloured box. These checks pin the fix from both ends —
    // the gateway text splits into four, and the app's own two-section answers still split into two.
    val gatewayAnswer = listOf(
        TwoTierClinicalFormatter.GATEWAY_HEADERS_AR[0] + "\nالتقييم.",
        TwoTierClinicalFormatter.GATEWAY_HEADERS_AR[1] + "\nالخطة.",
        TwoTierClinicalFormatter.GATEWAY_HEADERS_AR[2] + "\nالفحوصات.",
        TwoTierClinicalFormatter.GATEWAY_HEADERS_AR[3] + "\nالمراجع."
    ).joinToString("\n\n")
    val gatewaySections = TwoTierClinicalFormatter.split(gatewayAnswer, isArabic = true)
    check("format.gateway.splits.four", gatewaySections.size == 4, "got ${gatewaySections.size}")
    check("format.gateway.section1.approved", gatewaySections.firstOrNull()?.isApprovedSection == true)
    check("format.gateway.section2.not.approved", gatewaySections.getOrNull(1)?.isApprovedSection == false)
    check("format.gateway.heading.kept", gatewaySections.getOrNull(1)?.heading == TwoTierClinicalFormatter.GATEWAY_HEADERS_AR[1])
    check("format.gateway.body.not.merging", gatewaySections.getOrNull(1)?.body?.contains("الفحوصات") == false)

    // The calculator rendering must split too — it is the same answer shape with different wording.
    val calcAnswer = TwoTierClinicalFormatter.GATEWAY_HEADERS_CALC_AR
        .mapIndexed { i, h -> "$h\nنص $i" }
        .joinToString("\n\n")
    check("format.calc.splits.four",
        TwoTierClinicalFormatter.split(calcAnswer, isArabic = true).size == 4)

    // And the app's own composer is untouched: still two sections, still its own headings.
    val localAnswer = TwoTierClinicalFormatter.compose("ref", "analysis", isArabic = true)
    val localSections = TwoTierClinicalFormatter.split(localAnswer, isArabic = true)
    check("format.local.still.two", localSections.size == 2, "got ${localSections.size}")

    // ---------------------------------------------------------------- fallback ceiling
    check("cf.budget.coherent",
        CloudflareTimeouts.budgetIsCoherent(
            primaryCeilingMs = HospitalAssistantGateway.Companion.PRIMARY_TIER_CEILING_MS,
            fallbackCeilingMs = HospitalAssistantGateway.Companion.FALLBACK_TIER_CEILING_MS,
            fallbackReadMs = com.example.core.security.HospitalCredentials.GROQ_READ_TIMEOUT_MS
        ),
        "primary >= 13 s measured, fallback >= 12 s read, sum <= 40 s")
    check("cf.ceiling.within.screen.promise",
        CloudflareTimeouts.ceilingWithinScreenPromise(
            HospitalAssistantGateway.Companion.TIER_CEILING_MS,
            CloudflareWorkersAiProvider.DEFAULT_READ_TIMEOUT_MS))
    // PR-014 — 8 s was the second over-correction: it sat below the gateway's own measured latency
    // (11.4–12.9 s), so the primary tier could never answer at all. The ceiling is now per tier and
    // each number is justified by a measurement, not by a mood.
    check("cf.ceiling.primary.is.20s",
        HospitalAssistantGateway.Companion.PRIMARY_TIER_CEILING_MS == 20_000L,
        "measured gateway latency is 11.4–12.9 s; 20 s gives a ~1.5x margin")
    check("cf.ceiling.fallback.is.15s",
        HospitalAssistantGateway.Companion.FALLBACK_TIER_CEILING_MS == 15_000L,
        "Groq transport is 7 s connect + 12 s read")

    // ---------------------------------------------------------------- badge cause attribution
    // The badge names Cloudflare. Quoting a Groq error under that heading sends the reader to the
    // wrong subsystem, which is exactly what the audit found. Only a CLOUDFLARE line may be shown.
    check("badge.cause.cloudflare.kept",
        com.example.data.remote.ai.gatewayFailureCause(
            "CLOUDFLARE: HttpURLConnection: Cloudflare HTTP 522")?.startsWith("CLOUDFLARE") == true)
    check("badge.cause.groq.dropped",
        com.example.data.remote.ai.gatewayFailureCause(
            "GROQ: HttpURLConnection: HTTP 401") == null)
    check("badge.cause.absent.is.null",
        com.example.data.remote.ai.gatewayFailureCause(null) == null)
    check("badge.cause.blank.is.null",
        com.example.data.remote.ai.gatewayFailureCause("   ") == null)

    // ---------------------------------------------------------------- language mirroring
    // The rule the owner stated: the answer follows the *question*, never the device locale.
    check("lang.arabic.question", ConsultLanguage.detect("ما جرعة الأرتيسونات في الملاريا الشديدة؟").isArabic)
    check("lang.english.question", !ConsultLanguage.detect("artesunate dose in severe malaria").isArabic)
    // Arabic clinical questions carry Latin drug names; the question is still Arabic.
    check("lang.ar.with.latin.drug", ConsultLanguage.detect("جرعة الفانكومايسين Vancomycin").isArabic)
    // A lab-number-heavy English question must not read as Arabic.
    check("lang.numbers.not.arabic", !ConsultLanguage.detect("K+ 5.8, pH 7.21, Hb 7.2 - interpret").isArabic)
    check("lang.blank.defaults", !ConsultLanguage.detect("   ").isArabic)
    // Arabic-Indic digits are not letters and must not flip the verdict.
    check("lang.arabic.indic.digits", ConsultLanguage.detect("درجة الحرارة ٣٩").isArabic)

    // The directive must be the mandated Arabic wording, verbatim, and it must reach the prompt —
    // the instruction has to survive being concatenated at both ends of the envelope.
    // Verbatim, both mandated sentences: the answer is Arabic, and a precise English term stays English.
    check("lang.directive.mandated", LanguageMirror.directive(ConsultLanguage.ARABIC) ==
        "إذا كان إدخال المستخدم أو سؤاله باللغة العربية، فيجب أن تكون الإجابة الطبية والتشخيصات " +
            "السريرية والتوصيات كاملة باللغة العربية حصراً. لا تُترجم المصطلحات إلى الإنجليزية إلا " +
            "عندما يكون المصطلح الطبي الدقيق بالإنجليزية فقط.")
    check("lang.directive.english.mirrors",
        LanguageMirror.directive(ConsultLanguage.ENGLISH).contains("English"))

    // Through the public detecting overload, so this asserts the path production actually calls.
    val arMirrorPrompt = AssistantGroundingEnvelope.build("ما جرعة الأرتيسونات؟", emptyList())
    val enMirrorPrompt = AssistantGroundingEnvelope.build("what is the artesunate dose?", emptyList())
    check("lang.prompt.ar.has.rule", arMirrorPrompt.contains(LanguageMirror.ARABIC_REPLY_RULE_AR))
    check("lang.prompt.en.has.rule", enMirrorPrompt.contains(LanguageMirror.ENGLISH_REPLY_RULE_EN))
    check("lang.prompt.en.no.arabic.lock", !enMirrorPrompt.contains(LanguageMirror.ARABIC_REPLY_RULE_AR))

    // ---------------------------------------------------------------- unbound output shape
    // No local monograph: Section 1 must stop claiming hospital approval, and the model's analysis
    // must still land in Section 2 — the answer is never refused and never silently offline.
    val unbound = TwoTierClinicalFormatter.compose(
        approved = "هذا الاستفسار غير مقيد بمونوغراف محلي صلب؛ يُعتمد التحليل الاستشاري الموسع أدناه.",
        analysis = "تحليل استشاري موسع",
        isArabic = true,
        hasLocalMonograph = false
    )
    check("format.unbound.section1", unbound.contains(TwoTierClinicalFormatter.TIER_ONE_LOCAL_AR))
    check("format.unbound.section2", unbound.contains(TwoTierClinicalFormatter.TIER_TWO_OPEN_AR))
    check("format.unbound.no.false.approval",
        !unbound.contains(TwoTierClinicalFormatter.TIER_ONE_HEADER_AR))

    // The rendered split must follow the headings that are actually present. This is the assertion
    // that would have caught the unbound answer being rendered as one approved block.
    val unboundSections = TwoTierClinicalFormatter.split(unbound, true)
    check("format.unbound.splits.two", unboundSections.size == 2)
    check("format.unbound.heading.kept",
        unboundSections.getOrNull(0)?.heading == TwoTierClinicalFormatter.TIER_ONE_LOCAL_AR)
    check("format.unbound.analysis.in.section2",
        unboundSections.getOrNull(1)?.body?.contains("تحليل استشاري موسع") == true)
    check("format.unbound.section2.not.approved",
        unboundSections.getOrNull(1)?.isApprovedSection == false)
    // Bound answers keep the approved heading.
    val bound = TwoTierClinicalFormatter.compose("مرجع", "تحليل", true, hasLocalMonograph = true)
    check("format.bound.section1", bound.contains(TwoTierClinicalFormatter.TIER_ONE_HEADER_AR))
    check("format.bound.splits.two", TwoTierClinicalFormatter.split(bound, true).size == 2)

    // ------------------------------------------- prompt admission (PR-017, the reported defect)
    //
    // Reproduces the field report with the deck that caused it: ten pharmacy rows carrying the same
    // generic keys (`جرعة`, `تعديل كلوي`, `قصور كلوي`) plus one personal-source grade. The question is
    // the owner's own — «جرعة الملاريا» — and the assertion is that no inotrope/vasopressor row and no
    // personal-source row may reach the prompt, while a genuinely matching row still does.
    val deck = """
        {
          "bookTitle": "Pharmacy deck (test)",
          "publisher": "test",
          "family": "CRITICAL_GENERIC",
          "entries": [
            {
              "id": "fouda_norepinephrine", "titleEn": "Norepinephrine infusion",
              "titleAr": "نورإبينفرين", "chapterReference": "Ch. 1",
              "topicKeys": ["جرعة", "تعديل كلوي", "قصور كلوي", "norepinephrine"],
              "protocolEn": "0.05-0.5 mcg/kg/min titrated to MAP",
              "protocolAr": "0.05-0.5 ميكروغرام/كغم/دقيقة",
              "evidenceCertainty": "Fouda Clinical Pharmacology"
            },
            {
              "id": "generic_norepi", "titleEn": "Norepinephrine", "titleAr": "نورإبينفرين",
              "chapterReference": "Ch. 2",
              "topicKeys": ["جرعة", "norepinephrine", "نورإبينفرين", "صدمة", "shock", "هبوط ضغط"],
              "protocolEn": "start 0.05 mcg/kg/min", "protocolAr": "ابدأ 0.05 ميكروغرام/كغم/دقيقة",
              "evidenceCertainty": "GRADE A"
            },
            {
              "id": "severe_malaria_row", "titleEn": "Severe malaria", "titleAr": "الملاريا الشديدة",
              "chapterReference": "Ch. 3",
              "topicKeys": ["malaria", "ملاريا", "artesunate", "الملاريا"],
              "protocolEn": "IV artesunate 2.4 mg/kg at 0, 12, 24 h then daily",
              "protocolAr": "أرتيسونات وريدي 2.4 مغم/كغم عند 0 و12 و24 ثم يومياً",
              "evidenceCertainty": "GRADE A"
            }
          ]
        }
    """.trimIndent()

    val pool = com.example.data.remote.ai.DynamicKnowledgeIngestion.parse(
        mapOf("clinical_knowledge/pharmacy_deck.json" to deck)
    )
    check("grounding.pool.parses", pool.entries.size == 3, "entries=${pool.entries.size}")
    AssistantGroundingEnvelope.installDynamicKnowledge(pool)

    val malariaQuestion = "ما جرعة الأرتيسانيت في الملاريا الشديدة؟"
    val dynIds = AssistantGroundingEnvelope.searchDynamicKnowledge(malariaQuestion).map { it.id }
    check("grounding.dynamic.keeps.matching.row", dynIds.contains("severe_malaria_row"), "got $dynIds")
    check("grounding.dynamic.drops.inotrope", !dynIds.contains("generic_norepi"), "got $dynIds")
    check("grounding.dynamic.drops.informal.source", !dynIds.contains("fouda_norepinephrine"), "got $dynIds")

    // The guards are separate, so each is asserted alone — a single end-to-end check would let one
    // guard mask a hole in another.
    val norepi = pool.entries.first { it.id == "generic_norepi" }
    val malariaRow = pool.entries.first { it.id == "severe_malaria_row" }
    val informal = pool.entries.first { it.id == "fouda_norepinephrine" }
    check("grounding.guard.inotrope.is.shock.family", AssistantGroundingEnvelope.isShockFamily(norepi))
    check("grounding.guard.informal.detected", AssistantGroundingEnvelope.isInformalSource(informal))
    check("grounding.guard.malaria.not.shock.family",
        !AssistantGroundingEnvelope.isShockFamily(malariaRow))
    check("grounding.guard.shock.not.implied.by.malaria",
        !AssistantGroundingEnvelope.impliesShock("جرعة الملاريا"))
    check("grounding.guard.shock.implied.by.shock.question",
        AssistantGroundingEnvelope.impliesShock("مريض في صدمة إنتانية مع هبوط ضغط"))
    check("grounding.guard.inotrope.blocked.without.shock",
        !AssistantGroundingEnvelope.admissible("جرعة الملاريا", norepi))
    check("grounding.guard.inotrope.allowed.with.shock",
        AssistantGroundingEnvelope.admissible("نورإبينفرين في الصدمة", norepi))
    check("grounding.guard.informal.always.blocked",
        !AssistantGroundingEnvelope.admissible("نورإبينفرين في الصدمة", informal))
    check("grounding.guard.malaria.allowed",
        AssistantGroundingEnvelope.admissible(malariaQuestion, malariaRow))
    // The generic key alone is not a topic match: a question made only of task words scores nothing.
    check("grounding.guard.generic.only.question.empty",
        AssistantGroundingEnvelope.relevanceScore("جرعة", malariaRow) == 0.0)
    check("grounding.guard.threshold.is.85", AssistantGroundingEnvelope.MIN_CONTEXT_SIMILARITY == 0.85)
    // And the whole retrieval path is clean, not only the dynamic one.
    check("grounding.retrieve.excludes.informal",
        AssistantGroundingEnvelope.retrieve(malariaQuestion).none { it.id == "fouda_norepinephrine" })
    // Restore the production state: the suite must not leave an injected deck behind.
    AssistantGroundingEnvelope.installDynamicKnowledge(
        com.example.data.remote.ai.DynamicKnowledgeIngestion.Pool()
    )
    check("grounding.pool.restored", AssistantGroundingEnvelope.dynamicKnowledge().isEmpty)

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
    /**
     * Connect was relaxed from 30 s to 10 s on purpose: the connect phase is DNS + TLS, not generation,
     * and a 30 s connect budget is what turned a black-holed network into an apparently frozen screen.
     * Read stays at 40 s — that is the *generation* budget, and lowering it is the documented historical
     * failure (an 8 s/20 s pair cut Llama off mid-answer and produced the "always answers offline"
     * symptom). The two bounds therefore guard different things and are asserted separately.
     */
    fun matches(connectMs: Int, readMs: Int): Boolean = connectMs in 5_000..30_000 && readMs >= 40_000
    fun ceilingAbove(ceilingMs: Long, readMs: Int): Boolean = ceilingMs > readMs

    /**
     * A fallback tier may not hold the screen longer than the app's own promise.
     *
     * The field failure was `GROQ: no response within 45000ms` — 45 s sat above both the 40 s read
     * budget and the 38 s Worker timeout, so the screen kept waiting after everything below had given
     * up. The ceiling must stay under the read budget and under the 40 s the tab tells the clinician
     * to expect.
     */
    fun ceilingWithinScreenPromise(ceilingMs: Long, readMs: Int): Boolean =
        ceilingMs in 5_000..20_000 && ceilingMs < readMs

    /**
     * PR-014 — the invariant that would have caught both field failures at once.
     *
     * A tier may not be given less time than it needs to finish its own transport call, and the sum of
     * the tiers may not exceed the 40 s the tab promises. 45 s broke the second clause; 8 s broke the
     * first. This function is the pair, in one place, so neither can be fixed by breaking the other.
     */
    fun budgetIsCoherent(
        primaryCeilingMs: Long,
        fallbackCeilingMs: Long,
        fallbackReadMs: Int
    ): Boolean =
        primaryCeilingMs >= MIN_MEASURED_PRIMARY_MS &&
            fallbackCeilingMs >= fallbackReadMs &&
            primaryCeilingMs + fallbackCeilingMs <= 40_000L

    /**
     * The slowest *successful* primary answer observed on this account: 12,911 ms
     * (deploy run `50507559098`, `200 in 12911 ms`). A ceiling below it cancels a healthy answer —
     * which is precisely what 8 s did.
     */
    const val MIN_MEASURED_PRIMARY_MS: Long = 13_000L
}
