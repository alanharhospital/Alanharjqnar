package com.example

import com.example.core.search.ClinicalDeepLinks
import com.example.data.remote.ai.AssistantGroundingEnvelope
import com.example.data.remote.ai.ClinicalConsultantPrompt
import com.example.data.remote.ai.DynamicKnowledgeIngestion
import com.example.data.repository.AiCaseTierPlan
import com.example.domain.model.AiProviderId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Robolectric-free JVM tests for the four fixes in the master directive.
 *
 * These run on every `:app:testDebugUnitTest`, so the properties the pre-flight asserts are also
 * covered by the build the APK comes from — the headless suite is faster, this one is closer to the
 * artifact. Both are cheap; neither claims to prove the network.
 */
class DirectiveFixRegressionTest {

    // ---------------------------------------------------------------- §1 transport vs tier ceilings

    @Test
    fun transportTimeoutsAreWhatTheDirectiveSpecified() {
        assertEquals(20_000L, AiCaseTierPlan.Budget.TRANSPORT_READ_TIMEOUT_MS)
        assertEquals(20_000L, AiCaseTierPlan.Budget.TRANSPORT_CONNECT_TIMEOUT_MS)
    }

    @Test
    fun everyCeilingSitsAboveTheLayerItGuards() {
        // The audit's finding #3: a ceiling BELOW its transport records a timeout for a call that is
        // still arriving. These three inequalities are the whole fix; the literals are incidental.
        assertTrue(
            "tier ceiling must exceed the transport read timeout",
            AiCaseTierPlan.Budget.TIER_TIMEOUT_MS > AiCaseTierPlan.Budget.TRANSPORT_READ_TIMEOUT_MS
        )
        assertTrue(
            "the Cloudflare tier (full case JSON on Llama) must exceed the keyed-tier ceiling",
            AiCaseTierPlan.Budget.CLOUDFLARE_TIER_TIMEOUT_MS > AiCaseTierPlan.Budget.TIER_TIMEOUT_MS
        )
        assertTrue(
            "the cascade ceiling must exceed one full Cloudflare attempt plus every other tier",
            AiCaseTierPlan.Budget.TOTAL_CEILING_MS >
                AiCaseTierPlan.Budget.CLOUDFLARE_TIER_TIMEOUT_MS +
                3 * AiCaseTierPlan.Budget.TIER_TIMEOUT_MS
        )
    }

    @Test
    fun theOpenAiCompatibleClientUsesTheSharedTwentySecondBudget() {
        // The client is the layer that was 30 s while the ceiling that wrapped it was 15 s.
        assertEquals(20L, com.example.data.repository.OpenAiCompatibleAiProvider.TIMEOUT_SECONDS)
        assertEquals(AiCaseTierPlan.Budget.TRANSPORT_READ_TIMEOUT_MS / 1000L, 20L)
    }

    // ---------------------------------------------------------------- §2 Cloudflare is primary

    @Test
    fun cloudflareLeadsEvenWhenTheCompositionRootOmitsIt() {
        // `constructible` mirrors AiCaseFailoverOrchestrator.resolveProvider: keyless tiers resolve
        // without help, keyed tiers only if MainActivity registered them.
        val plan = AiCaseTierPlan.build(
            nowMillis = 0L,
            isEnabled = { it == AiProviderId.CLOUDFLARE || it == AiProviderId.GEMINI },
            hasKey = { false },
            hasConsent = { true },
            cooldownUntilMillis = { 0L },
            constructible = { id -> !id.requiresKey }
        )
        assertEquals(AiProviderId.CLOUDFLARE, plan.ids.first())
        assertTrue(plan.hasCloudflare)
    }

    @Test
    fun aForgottenKeyedProviderIsReportedNotSilentlyDropped() {
        val plan = AiCaseTierPlan.build(
            nowMillis = 0L,
            isEnabled = { true },
            hasKey = { it == AiProviderId.GROQ },
            hasConsent = { true },
            cooldownUntilMillis = { 0L },
            constructible = { id -> !id.requiresKey }
        )
        assertEquals(AiCaseTierPlan.SkipReason.NOT_CONSTRUCTIBLE, plan.skipReason(AiProviderId.GROQ))
        assertTrue(AiCaseTierPlan.describeSkips(plan, isArabic = false).contains("not constructible"))
    }

    @Test
    fun coolingDownIsNotReportedAsSwitchedOff() {
        val plan = AiCaseTierPlan.build(
            nowMillis = 10_000L,
            isEnabled = { true },
            hasKey = { false },
            hasConsent = { true },
            cooldownUntilMillis = { id -> if (id == AiProviderId.CLOUDFLARE) 40_000L else 0L },
            constructible = { id -> !id.requiresKey }
        )
        assertFalse(plan.hasCloudflare)
        assertEquals(AiCaseTierPlan.SkipReason.COOLING_DOWN, plan.skipReason(AiProviderId.CLOUDFLARE))
    }

    // ---------------------------------------------------------------- §3 the citation contract

    @Test
    fun theContractForbidsFabricationAndRequiresQuotation() {
        val en = ClinicalConsultantPrompt.groundingQuoteContract(false)
        assertTrue(en.contains("Absolutely forbidden"))
        assertTrue(en.contains("PMID"))
        assertTrue(en.contains("DOI"))
        assertTrue(en.contains("quoted"))
        val ar = ClinicalConsultantPrompt.groundingQuoteContract(true)
        assertTrue(ar.contains("ممنوع"))
        assertTrue(ar.contains("PMID"))
    }

    @Test
    fun theContractReachesEveryTierThroughSystemContract() {
        assertTrue(
            ClinicalConsultantPrompt.systemContract(false)
                .endsWith(ClinicalConsultantPrompt.GROUNDING_QUOTE_CONTRACT_EN)
        )
        // The English contract must not carry the Arabic block, or the model gets two languages of
        // instruction about the same rule.
        assertFalse(ClinicalConsultantPrompt.systemContract(false).contains("عقد الاستشهاد"))
    }

    @Test
    fun groundedPromptCarriesMonographsStudiesAndQuestionInOrder() {
        val monographs = AssistantGroundingEnvelope.retrieveShipped("severe falciparum malaria")
        val prompt = AssistantGroundingEnvelope.buildGrounded(
            question = "first line and dose?",
            isArabic = false,
            monographs = monographs,
            studies = listOf(
                AssistantGroundingEnvelope.DepositedStudy(
                    title = "Artesunate versus quinine in severe malaria",
                    journal = "Lancet",
                    date = "2010-07-01",
                    design = "Randomised controlled trial",
                    finding = "Mortality was lower with artesunate.",
                    pmid = "20609986"
                )
            )
        )
        val monographAt = prompt.indexOf("HOSPITAL-APPROVED MONOGRAPH EXTRACTS")
        val studyAt = prompt.indexOf("STUDIES DEPOSITED IN THE HOSPITAL RESEARCH VAULT")
        val questionAt = prompt.indexOf("PHYSICIAN QUESTION")
        assertTrue("monograph block present", monographAt >= 0)
        assertTrue("study block present", studyAt >= 0)
        assertTrue("question present", questionAt >= 0)
        assertTrue("evidence before the question", monographAt < questionAt && studyAt < questionAt)
        assertTrue("PMID is quoted verbatim, never generated", prompt.contains("PMID: 20609986"))
    }

    @Test
    fun depositedStudyCitationsAreVerbatim() {
        val study = AssistantGroundingEnvelope.DepositedStudy(
            title = "T",
            journal = "J",
            date = "2020",
            design = "RCT",
            pmid = "1",
            doi = "10.1/x"
        )
        assertEquals("T — J, 2020 [RCT] PMID: 1 DOI: 10.1/x", study.citation())
    }

    // ---------------------------------------------------------------- §4 deep links

    @Test
    fun noClinicalLinkPointsAtANewsroomOrFactSheet() {
        val links = listOf(
            ClinicalDeepLinks.pubmedGuidelines("malaria"),
            ClinicalDeepLinks.pubmedTherapy("malaria"),
            ClinicalDeepLinks.pubmedMesh("Malaria"),
            ClinicalDeepLinks.forOrganization("WHO", "malaria"),
            ClinicalDeepLinks.forOrganization("NICE", "sepsis"),
            ClinicalDeepLinks.forOrganization("IDSA / ATS", "pneumonia"),
            ClinicalDeepLinks.forOrganization("Some Unknown Society", "asthma"),
            ClinicalDeepLinks.evidenceFor("Sepsis")
        )
        links.forEach { link ->
            assertTrue("https only: $link", link.startsWith("https://"))
            ClinicalDeepLinks.forbiddenFragments.forEach { forbidden ->
                assertFalse("forbidden fragment '$forbidden' in $link", link.contains(forbidden, ignoreCase = true))
            }
        }
    }

    @Test
    fun whoResolvesToTheGuidelineProgrammeNotTheHomepage() {
        assertEquals(ClinicalDeepLinks.WHO_GUIDELINES, ClinicalDeepLinks.forOrganization("WHO", "malaria"))
        assertEquals(ClinicalDeepLinks.WHO_GUIDELINES, ClinicalDeepLinks.forOrganization("World Health Organization", "x"))
        assertFalse(ClinicalDeepLinks.WHO_GUIDELINES.trimEnd('/').endsWith("who.int"))
    }

    @Test
    fun pubmedLinksAreMeshOrPublicationTypeRestricted() {
        assertTrue(ClinicalDeepLinks.pubmedMesh("Malaria").contains("MeSH"))
        assertTrue(ClinicalDeepLinks.pubmedGuidelines("malaria").contains("Guideline"))
        assertTrue(ClinicalDeepLinks.pubmedTherapy("malaria").contains("Randomized"))
    }

    @Test
    fun anInvalidPmidFallsBackInsteadOfBuildingABrokenUrl() {
        assertEquals("https://pubmed.ncbi.nlm.nih.gov/12345678/", ClinicalDeepLinks.pubmedArticle("12345678"))
        assertTrue(ClinicalDeepLinks.pubmedArticle("not-a-pmid", "malaria").contains("Malaria"))
        assertTrue(ClinicalDeepLinks.pubmedArticle("", "malaria").contains("MeSH"))
    }

    // ---------------------------------------------------------------- §5 dynamic ingestion

    @Test
    fun anIngestedBookIsReadableLabelledAndAdditive() {
        val book = """
            {
              "bookTitle": "Test Textbook",
              "publisher": "Test Press",
              "publicationYear": 2025,
              "family": "INFECTIOUS",
              "entries": [{
                "id": "test_typhoid",
                "titleEn": "Typhoid fever",
                "chapterReference": "Ch. 5",
                "topicKeys": ["typhoid"],
                "protocolEn": "Blood cultures first; ceftriaxone is first-line."
              }]
            }
        """.trimIndent()
        val pool = DynamicKnowledgeIngestion.parse(mapOf("clinical_knowledge/test.json" to book))
        assertEquals(1, pool.entries.size)
        val entry = pool.entries.first()
        assertTrue("source is the ingested publisher, not the hospital deck",
            entry.sourceBook.contains("Test Press"))
        assertEquals("Ch. 5", entry.chapterReference)

        AssistantGroundingEnvelope.installDynamicKnowledge(pool)
        try {
            assertTrue(AssistantGroundingEnvelope.retrieve("typhoid fever")
                .any { it.id == "test_typhoid" })
            // A shipped monograph must still lead when both match.
            val malaria = AssistantGroundingEnvelope.retrieve("severe falciparum malaria")
            assertTrue(malaria.first().id.startsWith("vault_"))
        } finally {
            AssistantGroundingEnvelope.installDynamicKnowledge(DynamicKnowledgeIngestion.Pool())
        }
    }

    @Test
    fun aMalformedOrUnknownFamilyBookIsDroppedNotThrown() {
        val pool = DynamicKnowledgeIngestion.parse(
            mapOf(
                "clinical_knowledge/bad.json" to "{not json",
                "clinical_knowledge/wrongfamily.json" to
                    """{"bookTitle":"X","family":"ASTROLOGY","entries":[{"titleEn":"t","protocolEn":"p"}]}""",
                "clinical_knowledge/empty.json" to """{"bookTitle":"Y","family":"RENAL","entries":[]}"""
            )
        )
        assertTrue(pool.isEmpty)
        assertEquals(3, pool.failedAssets.size)
    }

    @Test
    fun markdownBooksAreAlsoIngestible() {
        val pool = DynamicKnowledgeIngestion.parse(
            mapOf(
                "clinical_knowledge/nelson.md" to
                    """
                    # Nelson Textbook of Pediatrics
                    family: INFECTIOUS
                    # Kawasaki disease
                    IVIG 2 g/kg over 12 hours plus aspirin.
                    """.trimIndent()
            )
        )
        assertEquals(1, pool.entries.size)
        assertTrue(pool.entries.first().protocolEn.contains("2 g/kg"))
    }
}
