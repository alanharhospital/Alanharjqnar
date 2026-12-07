package com.example

import com.alanhar.journal.data.repository.GlobalAuthorityTier
import com.alanhar.journal.data.repository.GlobalMedicalRegistryLoader
import com.example.core.search.ClinicalZeroNoiseSearchEngine
import com.example.data.remote.MultiDatabaseSearchService
import com.example.data.repository.ClinicalKnowledgeRepository
import com.example.data.repository.ClinicalSafetyScreener
import com.example.domain.clinical.DualTrackClinicalEngine
import com.example.domain.model.ClinicalCaseInput
import com.example.domain.model.ClinicalFacetFilter
import com.example.domain.model.PatientSex
import com.example.domain.model.ResearchArticle
import com.example.ui.guidelines.GuidelinesRegistryViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Master Surgical Verification Suite covering all 4 pillars:
 * 1. Universal Sepsis-3 Invariant & Stable Acute Febrile/SIRS protection
 * 2. Decoupled Evidence Matching (specialty vaults gated by objective evidence or primary impression)
 * 3. Search Forensic Rectification (Mandatory Disease Anchor, zero abstract-only/score==0 fallback, zero hardcoded ARDS)
 * 4. 376-Source Global Medical Registry (all 7 tiers + article-to-authority matching)
 */
class MasterSurgicalVerificationTest {

    @Test
    fun pillar1_universalSepsis3Invariant_stableFebrileTachycardiaNeverTriggersSepticShock() = runBlocking {
        val stableFebrile = ClinicalCaseInput(
            ageYears = "34",
            sex = PatientSex.MALE,
            chiefComplaint = "High fever, myalgia, headache, and tachycardia",
            preliminaryDiagnosis = "Acute Febrile Illness",
            bloodPressureMmHg = "122/76",
            heartRateBpm = "116",
            respiratoryRateBpm = "20",
            temperatureCelsius = "39.1",
            spo2Percent = "98",
            lactateMmolL = "1.4",
            labWbcKUl = "4.2",
            labPlateletsKUl = "115"
        )
        val safety = ClinicalSafetyScreener.screen(stableFebrile, isArabic = true)
        val base = DualTrackClinicalEngine.analyzePureDeterministicOnDefault(
            input = stableFebrile,
            safety = safety,
            isArabic = true
        )
        val enriched = DualTrackClinicalEngine.enrichDualTrackWithVaults(
            base = base,
            input = stableFebrile,
            context = null,
            isArabic = true
        )

        val candidateIds = enriched.candidateDifferentials.map { it.id }
        assertFalse("Stable febrile/tachycardic case MUST NOT trigger septic_shock, got $candidateIds", "septic_shock" in candidateIds)
        assertTrue("Stable febrile/tachycardic case MUST trigger acute_febrile_sirs, got $candidateIds", "acute_febrile_sirs" in candidateIds)

        val febrileCandidate = enriched.candidateDifferentials.first { it.id == "acute_febrile_sirs" }
        assertTrue(
            "Arabic protective fluid/vasopressor warning must be present",
            febrileCandidate.clinicalRationaleAr.contains("الدورة الدموية مستقرة") &&
                febrileCandidate.ruleInRuleOutPlanAr.any { it.contains("التسرب البلازمي") }
        )
        assertTrue(
            "Track 1 priorities must include hemodynamic stability warning",
            enriched.primaryTrack.prioritiesAr.any { it.contains("الدورة الدموية مستقرة") }
        )
        assertTrue(
            "Stable febrile patient must NEVER auto-receive Norepinephrine",
            (enriched.primaryTrack.matchedDrugs + febrileCandidate.matchedDrugs).none {
                it.genericName.contains("norepinephrine", ignoreCase = true)
            }
        )
    }

    @Test
    fun pillar1_universalSepsis3Invariant_trueHypotensionOrLactate4TriggersSepticShock() = runBlocking {
        val shockByMap = ClinicalCaseInput(
            ageYears = "65",
            sex = PatientSex.MALE,
            chiefComplaint = "Fever and hypotension",
            bloodPressureMmHg = "82/46",
            heartRateBpm = "124",
            temperatureCelsius = "38.9",
            labWbcKUl = "19.0",
            lactateMmolL = "2.6"
        )
        val resMap = DualTrackClinicalEngine.analyzePureDeterministicOnDefault(
            input = shockByMap,
            safety = ClinicalSafetyScreener.screen(shockByMap),
            isArabic = false
        )
        assertTrue("MAP < 65 & SBP < 90 MUST trigger septic_shock", resMap.candidateDifferentials.any { it.id == "septic_shock" })

        val shockByLactate = ClinicalCaseInput(
            ageYears = "70",
            sex = PatientSex.FEMALE,
            chiefComplaint = "Fever and rigors",
            bloodPressureMmHg = "108/68",
            heartRateBpm = "118",
            temperatureCelsius = "39.0",
            lactateMmolL = "4.5"
        )
        val resLac = DualTrackClinicalEngine.analyzePureDeterministicOnDefault(
            input = shockByLactate,
            safety = ClinicalSafetyScreener.screen(shockByLactate),
            isArabic = false
        )
        assertTrue("Lactate >= 4.0 MUST trigger septic_shock", resLac.candidateDifferentials.any { it.id == "septic_shock" })
    }

    @Test
    fun pillar1b_decoupledEvidenceMatching_blocksUnrelatedHepatologyAndNeonatalVaults() = runBlocking {
        val simplePneumonia = ClinicalCaseInput(
            ageYears = "52",
            sex = PatientSex.MALE,
            chiefComplaint = "Productive cough and fever",
            preliminaryDiagnosis = "Community Acquired Pneumonia",
            bloodPressureMmHg = "124/78",
            heartRateBpm = "104",
            respiratoryRateBpm = "24",
            temperatureCelsius = "38.7",
            spo2Percent = "91",
            labWbcKUl = "15.2",
            chestXray = "Right lower lobe consolidation"
        )
        val base = DualTrackClinicalEngine.analyzePureDeterministicOnDefault(
            input = simplePneumonia,
            safety = ClinicalSafetyScreener.screen(simplePneumonia),
            isArabic = false
        )
        val enriched = DualTrackClinicalEngine.enrichDualTrackWithVaults(
            base = base,
            input = simplePneumonia,
            context = null,
            isArabic = false
        )

        val allHighlights = enriched.primaryTrack.vaultReferences + enriched.candidateDifferentials.flatMap { it.vaultReferences }
        assertTrue(
            "Simple pneumonia without liver abnormality must not pull hepatology/cirrhosis pearls",
            allHighlights.none { hl ->
                val txt = "${hl.topicTitle} ${hl.chapter}".lowercase()
                txt.contains("cirrhosis") || txt.contains("hepatorenal") || txt.contains("liver failure")
            }
        )
        assertTrue(
            "Adult pneumonia must not pull neonatal/NICU pearls",
            allHighlights.none { hl ->
                val txt = "${hl.bookTitle} ${hl.topicTitle}".lowercase()
                txt.contains("donn & sinha") || txt.contains("neonatal")
            }
        )
    }

    @Test
    fun pillar2_searchForensicRectification_eliminatesKeywordLatchingAndScoreZeroFallbacks() = runBlocking {
        val heartFailureArticle = ResearchArticle(
            articleKey = "hf_1",
            title = "Heart Failure Guideline-Directed Medical Therapy",
            authors = "ACC/AHA Panel",
            journal = "JACC",
            publicationDate = "2026-01-15",
            abstractText = "Heart failure management with SGLT2i, ARNI, beta-blockers, and MRA.",
            keywords = listOf("Heart Failure", "Cardiology"),
            specialtyTrack = "liver_disease_failure" // intentionally adversarial specialtyTrack tag
        )
        val liverFailureArticle = ResearchArticle(
            articleKey = "alf_1",
            title = "Acute Liver Failure Intensive Care Management and N-Acetylcysteine",
            authors = "EASL Panel",
            journal = "Journal of Hepatology",
            publicationDate = "2025-11-01",
            abstractText = "Comprehensive EASL review of acute liver failure.",
            keywords = listOf("Acute Liver Failure", "Hepatology")
        )
        val abstractOnlyLiverArticle = ResearchArticle(
            articleKey = "abs_only_1",
            title = "Orthopedic Knee Arthroplasty Postoperative Rehabilitation",
            authors = "Ortho Group",
            journal = "JBJS",
            publicationDate = "2026-02-01",
            abstractText = "Patients with acute liver failure were excluded from this orthopedic trial.",
            keywords = listOf("Orthopedics", "Arthroplasty")
        )

        // 1. ClinicalZeroNoiseSearchEngine must NOT match heartFailureArticle on "failure" or specialtyTrack
        val zeroNoiseLiver = ClinicalZeroNoiseSearchEngine.filterResearchArticlesZeroNoise(
            query = "acute liver failure",
            articles = listOf(heartFailureArticle, abstractOnlyLiverArticle, liverFailureArticle)
        )
        assertEquals(listOf("alf_1"), zeroNoiseLiver.map { it.articleKey })

        // 2. MultiDatabaseSearchService BM25F must reject Heart Failure & abstract-only mentions
        assertEquals(0.0, MultiDatabaseSearchService.computeBm25fAndRecencyScore(heartFailureArticle, "acute liver failure"), 0.0001)
        assertEquals(0.0, MultiDatabaseSearchService.computeBm25fAndRecencyScore(abstractOnlyLiverArticle, "acute liver failure"), 0.0001)
        assertTrue(MultiDatabaseSearchService.computeBm25fAndRecencyScore(liverFailureArticle, "acute liver failure") > 0.0)

        // 3. rankAndFilterByBm25f MUST return emptyList() when nothing matches (NEVER fallback to `scored`)
        val emptyResult = MultiDatabaseSearchService.rankAndFilterByBm25f(
            articles = listOf(heartFailureArticle, abstractOnlyLiverArticle),
            rawQuery = "acute liver failure"
        )
        assertTrue("Expected emptyList() when all scores == 0.0, got ${emptyResult.size}", emptyResult.isEmpty())

        // 4. translateArabicToEnglishClinicalTerms MUST NOT inject hardcoded respiratory fallback
        assertEquals("", MultiDatabaseSearchService.translateArabicToEnglishClinicalTerms("   "))
        val unknownAr = MultiDatabaseSearchService.translateArabicToEnglishClinicalTerms("صداع نصفي نادر")
        assertFalse(
            "Unknown Arabic query must NEVER fall back to respiratory critical care",
            unknownAr.contains("respiratory", ignoreCase = true) || unknownAr.contains("mechanical ventilation", ignoreCase = true)
        )
        val liverAr = MultiDatabaseSearchService.translateArabicToEnglishClinicalTerms("أمراض الكبد")
        assertTrue("Arabic liver query must translate to liver terms, got '$liverAr'", liverAr.contains("liver", ignoreCase = true))

        // 5. Europe PMC scoped query wraps core anchors in TITLE:
        val epmcScoped = MultiDatabaseSearchService.buildEuropePmcScopedQuery("acute liver failure")
        assertTrue("Europe PMC query must scope with TITLE:, got '$epmcScoped'", epmcScoped.contains("TITLE:\"liver\""))

        // 6. Guidelines circuit-breaker MUST NOT leak ARDS on "acute liver failure"
        val cbLiver = GuidelinesRegistryViewModel.buildCircuitBreakerFallbackGuidelines("acute liver failure")
        assertTrue(
            "Circuit-breaker for 'acute liver failure' must NOT leak ARDS guidelines",
            cbLiver.none { it.title.contains("ARDS", ignoreCase = true) || it.title.contains("Heart Failure", ignoreCase = true) }
        )

        // 7. ClinicalKnowledgeRepository.searchPearlsFaceted MUST NOT latch Heart Failure on "liver failure"
        val repo = ClinicalKnowledgeRepository.getInstance(null)
        val liverPearls = repo.searchPearlsFaceted("acute liver failure", ClinicalFacetFilter(), limit = 10)
        assertTrue(
            "Faceted pearls for 'acute liver failure' must not return Heart Failure pearls",
            liverPearls.pearls.none { it.keyword.contains("Heart Failure", ignoreCase = true) }
        )
    }

    @Test
    fun pillar3_global376MedicalRegistry_loadsAll376SourcesAcross7TiersAndMatchesAuthorities() = runBlocking {
        val snapshot = GlobalMedicalRegistryLoader.loadFromAssetsOnIo(null)
        assertEquals(376, snapshot.totalSourcesCount)
        assertEquals(376, snapshot.sources.size)
        for (tier in GlobalAuthorityTier.entries) {
            val count = snapshot.countByTier[tier] ?: 0
            assertTrue("Expected positive count for $tier, got $count", count > 0)
        }

        // Verify matching by MEDLINE journal abbreviation, URL host, and organization keywords
        val nejm = GlobalMedicalRegistryLoader.matchAuthorityForArticle(
            articleUrl = "https://pubmed.ncbi.nlm.nih.gov/39001001/",
            journalTitle = "N Engl J Med",
            meshKeywords = listOf("ARDS")
        )
        assertNotNull("Expected NEJM match", nejm)
        assertEquals("NEJM", nejm!!.name)
        assertEquals(GlobalAuthorityTier.TIER_5_TOP_JOURNALS, nejm.tier)
        assertEquals("https://www.nejm.org", nejm.url)

        val who = GlobalMedicalRegistryLoader.matchAuthorityForArticle(
            articleUrl = "https://www.who.int/publications/guidelines",
            journalTitle = "Global Health Technical Report",
            meshKeywords = listOf("WHO")
        )
        assertNotNull("Expected WHO match", who)
        assertEquals("WHO", who!!.name)
        assertEquals(GlobalAuthorityTier.TIER_1_GOV_HTA, who.tier)

        val kdigo = GlobalMedicalRegistryLoader.matchAuthorityForArticle(
            articleUrl = "https://kdigo.org/guidelines/acute-kidney-injury/",
            journalTitle = "Kidney International",
            meshKeywords = listOf("KDIGO", "AKI")
        )
        assertNotNull("Expected Kidney International or KDIGO match", kdigo)
        assertTrue(kdigo!!.name == "Kidney International" || kdigo.name == "KDIGO")

        val easl = GlobalMedicalRegistryLoader.matchAuthorityForArticle(
            articleUrl = "https://journal-of-hepatology.eu/article/123",
            journalTitle = "J Hepatol",
            meshKeywords = listOf("EASL", "Cirrhosis")
        )
        assertNotNull("Expected Journal of Hepatology match", easl)
        assertEquals("Journal of Hepatology", easl!!.name)
        assertTrue(easl.displayName(isArabic = true).contains("الكبد"))
    }
}
