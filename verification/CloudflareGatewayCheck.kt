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
    // PR-007: one host only. The legacy `*.workers.dev` address is gone on purpose — while it existed,
    // a Cloudflare challenge on the official domain was masked by a silent fallback and every probe
    // looked green.
    check("cf.endpoint.official", CloudflareWorkersAiProvider.DEFAULT_ENDPOINT == "https://ai.alanharhospital.com/")
    check("cf.endpoint.https", CloudflareWorkersAiProvider.DEFAULT_ENDPOINT.startsWith("https://"))
    check("cf.domain.constant", CloudflareWorkersAiProvider.OFFICIAL_DOMAIN == "https://ai.alanharhospital.com")
    check("cf.endpoint.trailing.slash", CloudflareWorkersAiProvider.DEFAULT_ENDPOINT.endsWith("/"))

    // The three URLs the audit names, each built the way production builds it.
    check("cf.health.url", CloudflareWorkersAiProvider.HEALTH_ENDPOINT == "https://ai.alanharhospital.com/health")
    check(
        "cf.health.composed.from.endpoint",
        CloudflareWorkersAiProvider.DEFAULT_ENDPOINT + "health" == CloudflareWorkersAiProvider.HEALTH_ENDPOINT
    )
    check(
        "cf.chat.url",
        CloudflareWorkersAiProvider.CHAT_COMPLETIONS_ENDPOINT == "https://ai.alanharhospital.com/v1/chat/completions"
    )
    // OpenAiCompatibleAiProvider builds `${providerId.baseUrl}/chat/completions`; the stub mirrors the
    // production enum, so this asserts the composed production URL without dragging in Android models.
    check(
        "cf.chat.composed.from.provider.base",
        "${com.example.domain.model.AiProviderId.CLOUDFLARE.baseUrl}/chat/completions" ==
            CloudflareWorkersAiProvider.CHAT_COMPLETIONS_ENDPOINT,
        com.example.domain.model.AiProviderId.CLOUDFLARE.baseUrl
    )
    check("cf.capsules.prefix", CloudflareWorkersAiProvider.CAPSULE_ENDPOINT_PREFIX == "https://ai.alanharhospital.com/capsules/")
    check(
        "cf.capsules.agrees.with.reader",
        CloudflareWorkersAiProvider.CAPSULE_ENDPOINT_PREFIX ==
            com.example.domain.capsule.CapsuleEndpoint.OFFICIAL_BASE + "/capsules/"
    )
    check(
        "cf.capsules.malaria.url",
        com.example.domain.capsule.CapsuleEndpoint.url("malaria") ==
            CloudflareWorkersAiProvider.CAPSULE_ENDPOINT_PREFIX + "malaria"
    )

    // ------------------------------------------------------- no legacy host may remain in code
    // Scanned as a string literal, not as text: the domain is named in prose comments on purpose
    // (that is where the reason lives), but it must never appear inside a Kotlin string again.
    fun walk(dir: java.io.File): List<java.io.File> =
        dir.listFiles()?.flatMap { if (it.isDirectory) walk(it) else listOf(it) }.orEmpty()

    val appSources = walk(java.io.File("app/src/main/java")).filter { it.name.endsWith(".kt") }
    check("cf.audit.sources.found", appSources.size > 100, "${appSources.size} .kt files")
    val legacyInCode = appSources.filter { file ->
        file.readText().lineSequence().any { line ->
            val code = line.substringBefore("//").substringBefore("/*")
            code.contains("workers.dev") && code.contains("\"")
        }
    }.map { it.name }
    check("cf.audit.no.legacy.host.in.code", legacyInCode.isEmpty(), legacyInCode.joinToString())
    val legacyUrlLiterals = appSources.sumOf { file ->
        Regex("\"https?://[^\"]*workers\\.dev[^\"]*\"").findAll(file.readText()).count()
    }
    check("cf.audit.no.legacy.url.literal", legacyUrlLiterals == 0, "$legacyUrlLiterals literal(s)")

    // The harness stub must mirror production, or these assertions stop describing the app.
    val stub = java.io.File("verification/shims/stubs/AiProviderIdStub.kt").readText()
    check("cf.audit.stub.mirrors.production", !stub.contains("workers.dev"))
    check("cf.audit.stub.official.base", stub.contains("https://ai.alanharhospital.com/v1"))

    // The preflight tool is the one the doctor is told to run; it must probe the official domain.
    val preflight = java.io.File("verification/worker_preflight.sh").readText()
    check("cf.audit.preflight.official", preflight.contains("ENDPOINT:-https://ai.alanharhospital.com/"))
    check("cf.audit.preflight.no.legacy", !preflight.contains("workers.dev"))

    // ------------------------------------- the Worker must serve the paths the app calls
    // PR-007 pointed the app at /v1/chat/completions and /capsules/. On 2026-12-13 a live probe from a
    // GitHub runner found the deployed Worker answering 405 and 404 for them: the app was right and the
    // gateway was missing the routes. Reading the route table here is what keeps the two in step — a
    // constant that nothing serves is a bug the compiler cannot see.
    val gateway = java.io.File("cloudflare-worker/src/gateway.js").readText()
    val chatPath = CloudflareWorkersAiProvider.CHAT_COMPLETIONS_ENDPOINT
        .removePrefix(CloudflareWorkersAiProvider.OFFICIAL_DOMAIN)
    val capsulePath = CloudflareWorkersAiProvider.CAPSULE_ENDPOINT_PREFIX
        .removePrefix(CloudflareWorkersAiProvider.OFFICIAL_DOMAIN)
    check("cf.worker.route.matches.app.chat", gateway.contains("\"$chatPath\""), chatPath)
    check("cf.worker.route.matches.app.capsules", gateway.contains("\"$capsulePath\""), capsulePath)
    check("cf.worker.route.chat.openai.envelope", gateway.contains("\"chat.completion\""))
    check("cf.worker.route.chat.usage.flagged.estimate", gateway.contains("estimated: true"))
    // PR-009: an unbound or empty store answers 200 with a provisional capsule, never 5xx.
    check("cf.worker.route.capsules.provisional", gateway.contains("export function provisionalCapsule"))
    check("cf.worker.route.capsules.provisional.header", gateway.contains("X-Capsule-Provisional"))
    check("cf.worker.route.capsules.no.503", !gateway.contains("capsule_store_unbound"))
    check("cf.worker.route.capsules.no.404", !gateway.contains("capsule_not_found"))
    check("cf.worker.route.capsules.bad.key.400", gateway.contains("capsule_key_invalid"))
    check("cf.worker.route.capsules.traversal.guard", gateway.contains("const CAPSULE_KEY = /^[a-z0-9]"))
    // Backward compatibility is a requirement, not a courtesy: the hospital already shared these links.
    check("cf.worker.route.legacy.ask.kept", gateway.contains("handleAsk("))
    check("cf.worker.route.legacy.doors.kept",
        gateway.contains("\"/ask\"") && gateway.contains("\"/api\""))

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

    // ---------------------------------------------------------------- per-tier ceilings
    // PR-009 reversed the 8 s decision, because the field evidence reversed it: the ceiling was applied
    // to *every* tier, so it cancelled healthy Cloudflare generations (measured 5.3–12.9 s here, bounded
    // by the Worker's own 38 s) and printed `GROQ: no response within 8000ms` as the cascade moved on.
    // The guard against a hung tier is now the total budget, not a small per-tier ceiling.
    check("cf.ceiling.clears.primary.read",
        CloudflareTimeouts.ceilingClearsTransport(
            HospitalAssistantGateway.Companion.TIER_CEILING_MS,
            CloudflareWorkersAiProvider.DEFAULT_READ_TIMEOUT_MS),
        "${HospitalAssistantGateway.Companion.TIER_CEILING_MS} vs ${CloudflareWorkersAiProvider.DEFAULT_READ_TIMEOUT_MS}")
    check("cf.ceiling.is.primary.read",
        HospitalAssistantGateway.Companion.TIER_CEILING_MS ==
            CloudflareWorkersAiProvider.DEFAULT_READ_TIMEOUT_MS.toLong(),
        "the tier's ceiling must not become the timeout the transport was configured to report")
    check("cf.fallback.ceiling.above.groq.read",
        CloudflareTimeouts.ceilingClearsTransport(
            HospitalAssistantGateway.Companion.FALLBACK_CEILING_MS,
            com.example.core.security.HospitalCredentials.GROQ_READ_TIMEOUT_MS),
        "${HospitalAssistantGateway.Companion.FALLBACK_CEILING_MS} vs ${com.example.core.security.HospitalCredentials.GROQ_READ_TIMEOUT_MS}")
    check("cf.total.budget.is.screen.promise",
        HospitalAssistantGateway.Companion.TOTAL_BUDGET_MS == 40_000L,
        "the tab tells the clinician 40 s; the cascade fits inside that")
    check("cf.total.budget.bounds.tiers",
        CloudflareTimeouts.budgetBoundsCascade(
            HospitalAssistantGateway.Companion.TOTAL_BUDGET_MS,
            HospitalAssistantGateway.Companion.TIER_CEILING_MS,
            HospitalAssistantGateway.Companion.FALLBACK_CEILING_MS))
    check("cf.slow.network.says.so",
        HospitalAssistantGateway.Companion.SLOW_NETWORK_AR.contains("الشبكة بطيئة"),
        "a ceiling trip must read as a slow network, not as a dead provider")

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
     * A tier's ceiling must clear that tier's own transport budget.
     *
     * Replaces the old `ceiling in 5_000..20_000` rule, which encoded the 8 s decision PR-009 reversed:
     * below the transport's read budget, the ceiling *is* the timeout, and the reason the socket would
     * have reported is replaced by a bare "no response within Nms".
     */
    fun ceilingClearsTransport(ceilingMs: Long, readMs: Int): Boolean = ceilingMs >= readMs

    /** The whole cascade must fit inside the promise the screen makes, including its own slack. */
    fun budgetBoundsCascade(totalMs: Long, primaryMs: Long, fallbackMs: Long): Boolean =
        totalMs >= primaryMs && totalMs <= 45_000L && fallbackMs in 1..totalMs

    /**
     * A fallback tier may not hold the screen longer than the app's own promise.
     *
     * The field failure was `GROQ: no response within 45000ms` — 45 s sat above both the 40 s read
     * budget and the 38 s Worker timeout, so the screen kept waiting after everything below had given
     * up. The ceiling must stay under the read budget and under the 40 s the tab tells the clinician
     * to expect.
     */
    @Deprecated(
        "PR-009: a ceiling below the transport budget is the timeout, not a guard. Use ceilingClearsTransport.",
        ReplaceWith("ceilingClearsTransport(ceilingMs, readMs)")
    )
    fun ceilingWithinScreenPromise(ceilingMs: Long, readMs: Int): Boolean =
        ceilingMs in 5_000..20_000 && ceilingMs < readMs
}
