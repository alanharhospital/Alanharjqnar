package com.example.verification

import com.example.data.remote.ai.ClinicalReasoning
import com.example.data.repository.AiCaseTierPlan
import com.example.domain.model.AiProviderId
import com.example.domain.model.ClinicalCaseInput
import com.example.domain.model.PatientSex

/**
 * Pre-flight clinical simulation: a malaria case through the same rules the device runs.
 *
 * ## What this can and cannot prove here
 *
 * It runs on a JVM inside CI, with **no network**, so it cannot assert that the Worker answered — a test
 * that claimed to would be lying. What it does assert is every decision that sits between the clinician's
 * text and the wire, each of which the audit found broken at least once:
 *
 *  1. **Cloudflare is the executed primary.** The planner is fed a provider map that deliberately omits
 *     Cloudflare — exactly what `MainActivity` used to hand the orchestrator — and Cloudflare must still
 *     come out first in the plan. A plan whose head is Cloudflare is a request built for Cloudflare.
 *  2. **The tier ceiling is above the transport.** `TIER > TRANSPORT` and `CLOUDFLARE_TIER > TIER`.
 *  3. **No routine ABG, no routine chest film.** Suppressed on this case, demanded the moment a trigger
 *     exists — so the test cannot pass by the rule being dead.
 *  4. **The malaria bundle is the malaria bundle.** Giemsa films, RDT, CBC with platelets.
 *  5. **Artesunate 2.4 mg/kg is quotable from the shipped monograph**, with its attribution.
 *  6. **Offline is diagnosed, not faked.** A dead network resolves to a failure that names the cause.
 *
 * The live half (does the Worker answer?) is `verification/worker_preflight.sh`, which the CI job runs
 * with a prompt and asserts the envelope. Together they cover the two halves honestly; neither pretends to
 * be the other.
 */
fun main() {
    var failures = 0
    fun check(name: String, cond: Boolean, detail: String = "") {
        if (!cond) { failures++; println("FAIL $name ${if (detail.isBlank()) "" else "($detail)"}") }
        else println("PASS $name")
    }

    // ---------------------------------------------------------------- 1. Cloudflare is executed primary
    val plan = AiCaseTierPlan.build(
        nowMillis = 1_000L,
        isEnabled = { it == AiProviderId.CLOUDFLARE || it == AiProviderId.GEMINI },
        hasKey = { false },
        hasConsent = { true },
        cooldownUntilMillis = { 0L },
        // Resolution semantics of the orchestrator's `resolveProvider`: a keyless tier is constructible
        // on its own, a keyed tier only when the composition root registered it — and this map is
        // MainActivity's, which registers no Cloudflare.
        constructible = { id -> !id.requiresKey }
    )
    check("plan.not.empty", plan.ids.isNotEmpty(), plan.ids.toString())
    check("plan.cloudflare.first", plan.ids.firstOrNull() == AiProviderId.CLOUDFLARE, plan.ids.toString())
    check("plan.cloudflare.has.cloudflare.timeout",
        plan.timeoutFor(AiProviderId.CLOUDFLARE) == AiCaseTierPlan.Budget.CLOUDFLARE_TIER_TIMEOUT_MS)

    // A provider map that omits Cloudflare must still produce a Cloudflare-leading plan: the planner
    // hoists it, so a composition root cannot make the primary tier unreachable by omission.
    val withoutCloudflare = AiCaseTierPlan.build(
        nowMillis = 1_000L,
        isEnabled = { true },
        hasKey = { false },
        hasConsent = { true },
        cooldownUntilMillis = { 0L },
        constructible = { id -> !id.requiresKey }
    )
    check("plan.cloudflare.persists.without.map.entry",
        withoutCloudflare.ids.firstOrNull() == AiProviderId.CLOUDFLARE,
        withoutCloudflare.ids.toString())

    // A keyed provider that the root forgot to register is *reported*, never silently dropped.
    val withKeyNoProvider = AiCaseTierPlan.build(
        nowMillis = 1_000L,
        isEnabled = { true },
        hasKey = { it == AiProviderId.GROQ },
        hasConsent = { true },
        cooldownUntilMillis = { 0L },
        constructible = { id -> !id.requiresKey }
    )
    check("plan.unconstructible.reported",
        withKeyNoProvider.skipReason(AiProviderId.GROQ) == AiCaseTierPlan.SkipReason.NOT_CONSTRUCTIBLE,
        withKeyNoProvider.skipped.toString())
    check("plan.skip.described.not.silent",
        AiCaseTierPlan.describeSkips(withKeyNoProvider, isArabic = false).contains("not constructible"))

    // ---------------------------------------------------------------- 2. budget ordering
    check("budget.transport.is.20s", AiCaseTierPlan.Budget.TRANSPORT_READ_TIMEOUT_MS == 20_000L)
    check("budget.tier.above.transport",
        AiCaseTierPlan.Budget.TIER_TIMEOUT_MS > AiCaseTierPlan.Budget.TRANSPORT_READ_TIMEOUT_MS,
        "${AiCaseTierPlan.Budget.TIER_TIMEOUT_MS}")
    check("budget.cloudflare.above.tier",
        AiCaseTierPlan.Budget.CLOUDFLARE_TIER_TIMEOUT_MS > AiCaseTierPlan.Budget.TIER_TIMEOUT_MS)
    check("budget.total.covers.every.tier",
        AiCaseTierPlan.Budget.TOTAL_CEILING_MS >
            AiCaseTierPlan.Budget.CLOUDFLARE_TIER_TIMEOUT_MS + 3 * AiCaseTierPlan.Budget.TIER_TIMEOUT_MS,
        "${AiCaseTierPlan.Budget.TOTAL_CEILING_MS}")
    // The orchestrator's constants are asserted against this same object in the Robolectric unit
    // suite (ClinicalAndSearchUnitTest), where the orchestrator compiles. Here the budget itself is the
    // subject: it is the single source those constants read from.
    check("budget.order.is.declared", AiCaseTierPlan.DEFAULT_ORDER.first() == AiProviderId.CLOUDFLARE,
        AiCaseTierPlan.DEFAULT_ORDER.toString())

    // Offline fast-fail: a DNS failure must stop the cascade instead of being retried at every tier.
    check("fatal.network.dns",
        AiCaseTierPlan.isFatalNetworkFailure(java.net.UnknownHostException("alanhar.example")))
    check("fatal.network.refused", AiCaseTierPlan.isFatalNetworkFailure(java.net.ConnectException("refused")))
    check("fatal.network.timeout.is.not.fatal",
        !AiCaseTierPlan.isFatalNetworkFailure(java.net.SocketTimeoutException("read timed out")))

    // ---------------------------------------------------------------- 3. the malaria case
    val malaria = ClinicalCaseInput(
        chiefComplaint = "Fever with rigors and confusion for 3 days after returning from Africa",
        preliminaryDiagnosis = "Suspected severe falciparum malaria",
        medicalHistory = "No chronic illness",
        sex = PatientSex.MALE,
        temperatureCelsius = "39.4",
        heartRateBpm = "118",
        respiratoryRateBpm = "20",
        spo2Percent = "97",
        gcsScore = "14",
        bloodPressureMmHg = "104/62",
        // Deliberately below the 2 mmol/L ABG trigger: this is the "no routine gas" case.
        lactateMmolL = "1.2",
        labCreatinineMgDl = "1.4"
    )

    check("malaria.detected", ClinicalReasoning.isMalaria(malaria))
    // No respiratory trigger on this case: SpO2 97, RR 20, no entered gas, no focal findings.
    check("malaria.no.abg.without.trigger", !ClinicalReasoning.needsAbg(malaria))
    check("malaria.no.chest.imaging.without.trigger", !ClinicalReasoning.needsChestImaging(malaria))

    val investigations = ClinicalReasoning.investigationsFor(malaria, isArabic = false)
    val labels = investigations.map { it.investigationEn.lowercase() }
    fun has(vararg needles: String) = needles.all { n -> labels.any { it.contains(n) } }

    check("malaria.giemsa", has("giemsa"))
    check("malaria.thick.and.thin", labels.any { it.contains("thick") } && labels.any { it.contains("thin") })
    check("malaria.rdt", labels.any { it.contains("rapid") || it.contains("rdt") })
    check("malaria.cbc.platelets", labels.any { it.contains("platelet") })
    check("malaria.suppresses.abg", !labels.any { it == "arterial blood gas" || it.contains("abg") })
    check("malaria.suppresses.cxr", !labels.any { it.contains("chest x") || it.contains("chest radio") })

    // The trigger must actually work, or the suppression assertions above are vacuous.
    val hypoxic = malaria.copy(spo2Percent = "88")
    check("trigger.abg.on.hypoxia", ClinicalReasoning.needsAbg(hypoxic))
    check("trigger.imaging.on.hypoxia", ClinicalReasoning.needsChestImaging(hypoxic))
    // Lactate >= 2 is a documented ABG trigger on its own (rule 8b). A malaria case with a high lactate
    // must therefore ASK for the gas even with a normal SpO2 — that is the line between "no routine
    // testing" and "no testing at all", and it is the one a suppression rule can get wrong.
    check("trigger.abg.on.lactate", ClinicalReasoning.needsAbg(malaria.copy(lactateMmolL = "2.6")))

    // Ranked differential: most likely first, with reasons, and malaria on top for this case.
    val differential = ClinicalReasoning.deterministicDifferential(malaria, isArabic = false)
    check("differential.not.empty", differential.isNotEmpty())
    check("differential.malaria.first",
        differential.firstOrNull()?.conditionName?.lowercase()?.contains("malaria") == true,
        differential.firstOrNull()?.conditionName.orEmpty())
    check("differential.has.supporting.features",
        differential.first().supportingFeatures.isNotEmpty())
    check("differential.has.arguing.against",
        differential.first().featuresArguingAgainst.isNotEmpty())

    // ---------------------------------------------------------------- 4. artesunate 2.4 mg/kg is quotable
    val entries = com.example.data.remote.ai.AssistantGroundingEnvelope.retrieveShipped(
        "severe falciparum malaria artesunate"
    )
    check("grounding.malaria.monograph.present", entries.isNotEmpty())
    val malariaEntry = entries.firstOrNull { it.id == "vault_harrison_malaria" }
    check("grounding.malaria.is.harrison", malariaEntry != null, entries.map { it.id }.toString())
    malariaEntry?.let { entry ->
        check("grounding.artesunate.2.4", entry.protocolEn.contains("2.4 mg/kg"))
        check("grounding.attribution.harrison", entry.protocolEn.contains("Harrison"))
        check("grounding.no.cxr.for.malaria", !entry.protocolEn.contains("chest film"))
        // The prompt must carry it verbatim enough for the model to quote.
        val prompt = com.example.data.remote.ai.AssistantGroundingEnvelope.buildGrounded(
            question = "severe falciparum malaria — first line and dose?",
            isArabic = false,
            monographs = entries
        )
        check("prompt.carries.artesunate", prompt.contains("2.4 mg/kg"))
        check("prompt.carries.citation.contract",
            prompt.contains("CITATION CONTRACT") && prompt.contains("forbidden", ignoreCase = true))
        check("prompt.carries.chapter", prompt.contains("Ch. 225"))
    }

    // ---------------------------------------------------------------- 5. the ingested-book hook
    val ingested = com.example.data.remote.ai.DynamicKnowledgeIngestion.parse(
        mapOf(
            "clinical_knowledge/test_book.json" to """
            {
              "bookId": "preflight_book",
              "bookTitle": "Preflight Ingested Textbook",
              "publisher": "Test Press",
              "publicationYear": 2025,
              "family": "CRITICAL_GENERIC",
              "entries": [{
                "id": "preflight_septic_shock",
                "titleEn": "Septic shock preflight",
                "chapterReference": "Ch. 1",
                "topicKeys": ["septic shock preflight"],
                "protocolEn": "Norepinephrine first-line at MAP < 65 mmHg."
              }]
            }
            """.trimIndent()
        )
    )
    check("ingest.parses", ingested.entries.size == 1, ingested.failedAssets.toString())
    check("ingest.labels.source", ingested.entries.first().sourceBook.contains("Test Press"))
    check("ingest.rejects.bad.family",
        com.example.data.remote.ai.DynamicKnowledgeIngestion.parse(
            mapOf("x.json" to """{"bookTitle":"Bad","family":"NOT_A_FAMILY","entries":[{"titleEn":"t","protocolEn":"p"}]}""")
        ).isEmpty)
    com.example.data.remote.ai.AssistantGroundingEnvelope.installDynamicKnowledge(ingested)
    val merged = com.example.data.remote.ai.AssistantGroundingEnvelope.retrieve("septic shock preflight")
    check("ingest.reaches.retrieval", merged.any { it.id == "preflight_septic_shock" })
    // Shipped decks still lead: an ingested row must never displace the hospital's own monograph.
    val both = com.example.data.remote.ai.AssistantGroundingEnvelope.retrieve("severe falciparum malaria")
    check("ingest.does.not.displace.shipped",
        both.firstOrNull()?.id?.startsWith("vault_") == true, both.map { it.id }.toString())
    com.example.data.remote.ai.AssistantGroundingEnvelope.installDynamicKnowledge(
        com.example.data.remote.ai.DynamicKnowledgeIngestion.Pool()
    )

    // ---------------------------------------------------------------- 6. deep links
    val links = listOf(
        com.example.core.search.ClinicalDeepLinks.pubmedGuidelines("severe malaria"),
        com.example.core.search.ClinicalDeepLinks.pubmedMesh("Malaria"),
        com.example.core.search.ClinicalDeepLinks.forOrganization("WHO", "malaria"),
        com.example.core.search.ClinicalDeepLinks.forOrganization("IDSA / ATS", "pneumonia"),
        com.example.core.search.ClinicalDeepLinks.pubmedArticle("12345678"),
        com.example.core.search.ClinicalDeepLinks.doi("https://doi.org/10.1000/xyz")
    )
    check("links.none.forbidden",
        links.none { link -> com.example.core.search.ClinicalDeepLinks.forbiddenFragments.any { link.contains(it) } },
        links.firstOrNull { link ->
            com.example.core.search.ClinicalDeepLinks.forbiddenFragments.any { link.contains(it) }
        }.orEmpty())
    check("links.who.is.guidance",
        com.example.core.search.ClinicalDeepLinks.forOrganization("WHO", "malaria") ==
            com.example.core.search.ClinicalDeepLinks.WHO_GUIDELINES)
    check("links.pubmed.is.mesh",
        com.example.core.search.ClinicalDeepLinks.evidenceFor("Malaria").contains("MeSH"))
    check("links.http.not.used", links.all { it.startsWith("https://") })

    println(if (failures == 0) "CLINICAL PREFLIGHT PASSED" else "CLINICAL PREFLIGHT FAILED ($failures)")
    if (failures != 0) kotlin.system.exitProcess(1)
}
