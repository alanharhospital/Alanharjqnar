package com.example

import com.example.core.search.ClinicalZeroNoiseSearchEngine
import com.example.data.repository.ClinicalKnowledgeRepository
import com.example.data.repository.NursingCarePlanRepository
import com.example.data.repository.RespiratoryKnowledgeRepository
import com.example.domain.clinical.CaseDifferentialEngine
import com.example.domain.drugs.DrugRegistryLoader
import com.example.domain.drugs.MasterClinicalDrugsVaultLoader
import com.example.domain.drugs.ReferenceDrugVaultLoader
import com.example.domain.model.ClinicalFacetFilter
import com.example.domain.model.ClinicalKnowledgeScope
import com.example.ui.drugs.DrugCenterViewModel
import com.example.ui.guidelines.GuidelinesRegistryViewModel
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MasterDrugsAndHotfixVerificationTest {

    private fun openAssetFile(fileName: String): File {
        val candidates = listOf(
            File("app/src/main/assets/$fileName"),
            File("src/main/assets/$fileName"),
            File("../app/src/main/assets/$fileName")
        )
        return candidates.firstOrNull { it.exists() && it.isFile }
            ?: error("Asset $fileName not found in ${candidates.map { it.absolutePath }}")
    }

    @Test
    fun masterClinicalDrugsVault_loadsAll24Drugs_deduplicatesAndEnriches() = runTest {
        val masterDrugs = MasterClinicalDrugsVaultLoader.loadFromAssetsOnIo(context = null)
        assertEquals(24, masterDrugs.size)
        assertTrue(masterDrugs.all { it.id.startsWith("ICU-DRUG-") })
        assertTrue(masterDrugs.all { it.nameAr.isNotBlank() && it.genericName.isNotBlank() })

        val baseDrugs = openAssetFile("drug_registry.json").inputStream().use {
            DrugRegistryLoader.loadFromStream(it)
        }
        assertEquals(38, baseDrugs.size)

        val refProfiles = openAssetFile("alanhar_drugs.json").bufferedReader(Charsets.UTF_8).use {
            ReferenceDrugVaultLoader.parseReferenceDrugsJson(it.readText())
        }
        assertTrue(refProfiles.isNotEmpty())

        val unified = ReferenceDrugVaultLoader.unifyAndDeduplicateDrugMonographs(
            baseDrugs = baseDrugs,
            referenceProfiles = refProfiles,
            masterDrugs = masterDrugs
        )

        // Verify zero duplicate generic equivalents (e.g., Noradrenaline/Norepinephrine, Adrenaline/Epinephrine, Albuterol/Salbutamol)
        val norepiMatches = unified.filter {
            it.genericName.contains("norepinephrine", ignoreCase = true) ||
                it.genericName.contains("noradrenaline", ignoreCase = true)
        }
        assertEquals("Noradrenaline & Norepinephrine must unify cleanly", 1, norepiMatches.size)
        assertTrue(norepiMatches.first().nameAr.isNotBlank())
        assertTrue(norepiMatches.first().isHighAlert)
        assertTrue(norepiMatches.first().dilutionLabelAr.isNotBlank() || norepiMatches.first().dilutionLabelEn.isNotBlank())

        // Verify ANTIDOTES_REVERSAL filter chip is in ICU_SUBCATEGORIES and has populated drugs
        assertTrue("ANTIDOTES_REVERSAL" in DrugCenterViewModel.ICU_SUBCATEGORIES)
        val antidotes = DrugRegistryLoader.searchAndFilter(
            drugs = unified,
            query = "",
            icuSubcategoryFilter = "ANTIDOTES_REVERSAL"
        )
        assertTrue("Antidotes subcategory must contain Naloxone/Flumazenil/NAC/Protamine", antidotes.size >= 4)

        // Verify Arabic search works against newly enriched drugs (e.g. نالوكسون & بيبيراسيلين)
        val naloxoneAr = DrugRegistryLoader.searchAndFilter(drugs = unified, query = "نالوكسون")
        assertTrue("Arabic search for نالوكسون must match Naloxone", naloxoneAr.any {
            it.genericName.contains("Naloxone", ignoreCase = true)
        })
        val tazocinAr = DrugRegistryLoader.searchAndFilter(drugs = unified, query = "بيبيراسيلين")
        assertTrue("Arabic search for بيبيراسيلين must match Piperacillin/Tazobactam", tazocinAr.isNotEmpty())
        val firstTaz = tazocinAr.first()
        assertTrue(firstTaz.renalAdjustments.isNotEmpty())
        assertTrue(firstTaz.dialysisNoteEn.isNotBlank() || firstTaz.dialysisNoteAr.isNotBlank())
        val clipboardText = firstTaz.formatForClipboard()
        assertTrue(clipboardText.contains("Renal Adjustment") || clipboardText.contains("CrCl"))
    }

    @Test
    fun liverDiseaseSearch_strictHarrisonScope_excludesDavidsonHfSepsisAndRespiratoryCapsules() = runTest {
        val clinicalRepo = ClinicalKnowledgeRepository(context = null)
        val respRepo = RespiratoryKnowledgeRepository(context = null)
        val nursingRepo = NursingCarePlanRepository(context = null)

        val allPearls = clinicalRepo.getAllClinicalPearls()
        val allCapsules = respRepo.getAllUnifiedKnowledgeCapsules()
        val allNursing = nursingRepo.getAllPlans()

        val harrisonFacet = ClinicalFacetFilter(scope = ClinicalKnowledgeScope.HARRISON_VAULT)

        // 1. Query: "liver disease" with HARRISON_VAULT
        val facetedEn = clinicalRepo.searchPearlsFaceted(query = "liver disease", facets = harrisonFacet, limit = 10)
        assertTrue("Harrison liver disease pearls must not be empty", facetedEn.pearls.isNotEmpty())
        assertTrue(facetedEn.pearls.all { it.isHarrison })
        assertTrue(facetedEn.pearls.any {
            it.keyword.contains("Liver", true) || it.keyword.contains("Cirrhosis", true) || it.keyword.contains("Jaundice", true)
        })
        assertFalse(facetedEn.pearls.any {
            it.keyword.contains("Heart Failure", true) || it.keyword.contains("Sepsis", true)
        })

        val discoverEn = ClinicalZeroNoiseSearchEngine.searchDiscoverTabs(
            query = "liver disease",
            nursingPlans = allNursing,
            clinicalPearls = allPearls,
            respiratoryCapsules = allCapsules,
            researchArticles = emptyList(),
            calculators = emptyList(),
            clinicalFacets = harrisonFacet
        )
        assertTrue(discoverEn.referencePearls.isNotEmpty())
        assertTrue(discoverEn.referencePearls.all { it.isHarrison })
        assertTrue("Respiratory capsules must be strictly gated off under HARRISON_VAULT", discoverEn.referenceCapsules.isEmpty())

        // 2. Arabic Query: "أمراض الكبد" with HARRISON_VAULT
        val facetedAr = clinicalRepo.searchPearlsFaceted(query = "أمراض الكبد", facets = harrisonFacet, limit = 10)
        assertTrue("Arabic hepatology search in Harrison must return hepatology pearls", facetedAr.pearls.isNotEmpty())
        assertTrue(facetedAr.pearls.all { it.isHarrison })

        // 3. Unmatched gibberish MUST NOT return ARDS / Heart Failure / Sepsis fallback!
        val gibberish = "xyzqwertymissing123"
        val cbGibberish = GuidelinesRegistryViewModel.buildCircuitBreakerFallbackGuidelines(gibberish)
        assertTrue("Circuit breaker must return empty list on unmatched query, got $cbGibberish", cbGibberish.isEmpty())

        val cbBlank = GuidelinesRegistryViewModel.buildCircuitBreakerFallbackGuidelines("   ")
        assertTrue("Circuit breaker must return empty list on blank query", cbBlank.isEmpty())

        val facetedGibberish = clinicalRepo.searchPearlsFaceted(query = gibberish, facets = harrisonFacet, limit = 10)
        assertTrue(facetedGibberish.pearls.isEmpty())
    }

    @Test
    fun caseDifferentialEngine_extractsKeywordsAndPairsMedicalRefAndBrunnerNursingPlan() = runTest {
        val nursingPlans = NursingCarePlanRepository(context = null).getAllPlans()
        assertEquals(4, nursingPlans.size)

        // Scenario 1: Hepatology (jaundice + ascites + asterixis + cirrhosis)
        val liverCase = CaseDifferentialEngine.analyzeScenarioOnDefault(
            scenarioText = "62M cirrhosis with jaundice, tense ascites, asterixis and elevated ammonia",
            nursingPlans = nursingPlans,
            isArabic = false
        )
        assertTrue(liverCase.extractedKeywords.isNotEmpty())
        assertTrue(liverCase.suggestedDifferentials.isNotEmpty())
        val topLiver = liverCase.suggestedDifferentials.first()
        assertEquals("diff_liver_cirrhosis_he", topLiver.id)
        assertTrue(topLiver.medicalReference.bookAndEdition.contains("Harrison", ignoreCase = true))
        assertTrue(topLiver.nursingCarePlan.referenceBook.contains("Brunner", ignoreCase = true))
        assertTrue(topLiver.nursingCarePlan.nandaDiagnoses.isNotEmpty())
        assertTrue(topLiver.nursingCarePlan.redFlags.isNotEmpty())

        // Scenario 2: Septic shock (fever + hypotension + lactate) -> matches vault ncp_septic_shock
        val sepsisCase = CaseDifferentialEngine.analyzeScenarioOnDefault(
            scenarioText = "حمى شديدة مع هبوط ضغط وتسرع قلب ولاكتات lactate 4.5",
            nursingPlans = nursingPlans,
            isArabic = true
        )
        val topSepsis = sepsisCase.suggestedDifferentials.firstOrNull()
        assertNotNull(topSepsis)
        assertEquals("diff_sepsis_shock", topSepsis!!.id)
        assertEquals("ncp_septic_shock", topSepsis.nursingCarePlan.planId)
        assertNotNull(topSepsis.nursingCarePlan.fullPlan)

        // Scenario 3: Heart Failure (orthopnea + crackles + JVD) -> matches vault ncp_hf
        val hfCase = CaseDifferentialEngine.analyzeScenarioOnDefault(
            scenarioText = "Patient presents with orthopnea, bilateral crackles, JVD and pulmonary edema",
            nursingPlans = nursingPlans,
            isArabic = false
        )
        val topHf = hfCase.suggestedDifferentials.firstOrNull()
        assertNotNull(topHf)
        assertEquals("diff_heart_failure_pe", topHf!!.id)
        assertEquals("ncp_hf", topHf.nursingCarePlan.planId)
        assertEquals("pp. 784-802", topHf.nursingCarePlan.page)

        // Scenario 4: Gibberish yields 0 differentials (no static ARDS fallback!)
        val emptyCase = CaseDifferentialEngine.analyzeScenarioOnDefault(
            scenarioText = "xyzqwertymissing123",
            nursingPlans = nursingPlans,
            isArabic = false
        )
        assertTrue(emptyCase.suggestedDifferentials.isEmpty())
    }

    @Test
    fun level4Fallback_noHardcodedDrugsGuidelinesOrUnrelatedArdsStudies() = kotlinx.coroutines.test.runTest {
        val unrelatedArdsPaper = com.example.domain.model.ResearchArticle(
            articleKey = "ards_001",
            title = "Prone Positioning and PEEP Titration in Severe ARDS",
            authors = "ICU Study Group",
            journal = "Intensive Care Med",
            publicationDate = "2025-01-15",
            abstractText = "Berlin ARDS criteria and driving pressure."
        )

        val liverResult = com.example.data.repository.AiCaseFailoverOrchestrator.buildLevel4LocalClinicalAnalysis(
            caseInput = com.example.domain.model.ClinicalCaseInput(
                chiefComplaint = "Liver cirrhosis with ascites and jaundice",
                preliminaryDiagnosis = "Decompensated liver disease"
            ),
            evidenceRefs = listOf(unrelatedArdsPaper),
            isArabic = false
        )
        assertFalse(
            "Liver case must not inject Norepinephrine/Vancomycin/Meropenem ICU fallback",
            liverResult.establishedMedicalEvidence.contains("Norepinephrine") ||
                liverResult.establishedMedicalEvidence.contains("Vancomycin")
        )
        assertFalse(
            "Liver case must not inject lung-protective ventilator mechanics",
            liverResult.relevantInvestigations.any { it.contains("Lung-Protective Ventilation", ignoreCase = true) }
        )
        assertEquals(
            "No specific local research articles cached for this condition.",
            liverResult.researchFindingsSummary
        )
        assertTrue(
            "Liver case differentials must only include matched hepatology guideline (no ARDS/Sepsis fallback)",
            liverResult.differentialDiagnoses.all { it.conditionName.contains("Liver", ignoreCase = true) || it.conditionName.contains("Cirrhosis", ignoreCase = true) }
        )

        val unmatchedResult = com.example.data.repository.AiCaseFailoverOrchestrator.buildLevel4LocalClinicalAnalysis(
            caseInput = com.example.domain.model.ClinicalCaseInput(
                chiefComplaint = "Juvenile idiopathic arthritis with bilateral knee swelling",
                preliminaryDiagnosis = "Juvenile idiopathic arthritis"
            ),
            evidenceRefs = listOf(unrelatedArdsPaper),
            isArabic = false
        )
        assertFalse(
            "Unmatched case must not inject Norepinephrine/Vancomycin/Meropenem ICU fallback",
            unmatchedResult.establishedMedicalEvidence.contains("Norepinephrine") ||
                unmatchedResult.establishedMedicalEvidence.contains("Vancomycin")
        )
        assertEquals(
            "No specific local research articles cached for this condition.",
            unmatchedResult.researchFindingsSummary
        )
        assertTrue(unmatchedResult.differentialDiagnoses.isEmpty())

        val unmatchedPaperDiscussion = com.example.data.repository.AiCaseFailoverOrchestrator.buildLevel4PaperDiscussionFallback(
            article = com.example.domain.model.ResearchArticle(
                articleKey = "hep_001",
                title = "Lactulose and Rifaximin in Hepatic Encephalopathy",
                authors = "Hepatology Group",
                journal = "Hepatology",
                publicationDate = "2025-06-01",
                abstractText = "Cirrhosis management with lactulose."
            ),
            userQuestion = "What is the key takeaway?",
            isArabic = false
        )
        assertFalse(
            "Unmatched paper discussion must not inject Norepinephrine/Vancomycin",
            unmatchedPaperDiscussion.contains("Norepinephrine") || unmatchedPaperDiscussion.contains("Vancomycin")
        )
        assertFalse(
            "Unmatched paper discussion must not default to ARDS guideline",
            unmatchedPaperDiscussion.contains("ARDS", ignoreCase = true)
        )
    }
}
