package com.example

import com.example.domain.calculators.CalculatorEvaluation
import com.example.domain.calculators.MedicalCalculatorRegistry
import com.example.domain.calculators.ReferenceCalculatorVault
import com.example.domain.calculators.UnitSystem
import com.example.domain.dosage.ClinicalDosageEngine
import com.example.domain.drugs.DrugRegistryLoader
import com.example.domain.drugs.ReferenceAuthorityTier
import com.example.domain.drugs.ReferenceDrugVaultLoader
import com.example.domain.drugs.StructuredDrugVaultProfile
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReferenceCalculatorsAndDrugVaultTest {

    @Test
    fun alanharCalculatorsJson_parsesAndProvidesVerifiedBookAndPageCitations() {
        val assetFile = File("src/main/assets/alanhar_calculators.json")
            .takeIf { it.exists() }
            ?: File("app/src/main/assets/alanhar_calculators.json")
        assertTrue("alanhar_calculators.json must exist in assets", assetFile.exists())

        val parsedFormulas = ReferenceCalculatorVault.parseJson(assetFile.readText(Charsets.UTF_8))
        assertTrue("alanhar_calculators.json must yield extracted formula entries", parsedFormulas.isNotEmpty())

        parsedFormulas.forEach { entry ->
            assertTrue(entry.citationBadgeAr.startsWith("مرجع موثق:"))
            assertTrue(entry.citationBadgeAr.contains("صـ"))
            assertTrue(entry.pageNumber > 0)
            assertTrue(entry.cleanBookTitle.isNotBlank())
        }

        val keyIds = ReferenceCalculatorVault.keyInteractiveCalculatorIds
        assertEquals(9, keyIds.size)
        keyIds.forEach { calcId ->
            assertTrue(ReferenceCalculatorVault.isReferenceFormulaCalculator(calcId, parsedFormulas))
            val citation = ReferenceCalculatorVault.getCitationForCalculator(calcId)
            assertTrue("Citation badge for $calcId must include verified prefix", citation.formattedBadgeAr.startsWith("مرجع موثق:"))
            assertTrue("Citation badge for $calcId must include page number", citation.formattedBadgeAr.contains("صـ ${citation.pageNumber}"))
        }
    }

    @Test
    fun keyInteractiveClinicalFormulas_computeLiveResultsCorrectly() {
        fun evalSuccess(id: String, inputs: Map<String, String>): com.example.domain.calculators.CalculatorResult {
            val res = MedicalCalculatorRegistry.evaluate(id, inputs, UnitSystem.CONVENTIONAL)
            assertTrue("Expected success for $id, got $res", res is CalculatorEvaluation.Success)
            return (res as CalculatorEvaluation.Success).result
        }

        // 1 & 2. Static & Dynamic Compliance: Cstat = 420 / (24 - 10) = 30.0, Cdyn = 420 / (30 - 10) = 21.0
        val compRes = evalSuccess("compliance", mapOf("vt_ml" to "420", "pplat" to "24", "pip" to "30", "peep" to "10"))
        assertEquals("30.0", compRes.primaryValueFormatted)
        assertEquals("21.0", compRes.secondaryValueFormatted)

        // 3. Driving Pressure: ΔP = Pplat - PEEP = 26 - 12 = 14.0 cmH2O
        val dpRes = evalSuccess("driving_pressure", mapOf("pplat" to "26", "peep" to "12"))
        assertEquals("14.0", dpRes.primaryValueFormatted)

        // 4. PaO2/FiO2 Ratio: 60 / 0.60 = 100.0 mmHg
        val pfRes = evalSuccess("pf_ratio", mapOf("pao2" to "60", "fio2" to "0.60"))
        assertEquals("100.0", pfRes.primaryValueFormatted)

        // 5. Oxygenation Index: (0.80 * 100 * 15) / 60 = 20.0
        val oiRes = evalSuccess("oxygenation_index", mapOf("fio2" to "0.80", "mpaw" to "15", "pao2" to "60"))
        assertEquals("20.0", oiRes.primaryValueFormatted)

        // 6. Anion Gap: 140 - (100 + 16) = 24.0
        val agRes = evalSuccess("anion_gap", mapOf("na" to "140", "cl" to "100", "hco3" to "16", "albumin" to "2.0"))
        assertEquals("29.0", agRes.primaryValueFormatted)

        // 7. Mean Arterial Pressure (MAP): (120 + 2*75)/3 = 90.0 mmHg
        val mapRes = evalSuccess("map", mapOf("sbp" to "120", "dbp" to "75"))
        assertEquals("90.0", mapRes.primaryValueFormatted)

        // 8. A-a Gradient
        val aaRes = evalSuccess("aa_gradient", mapOf("fio2" to "0.21", "pao2" to "95", "paco2" to "40", "patm" to "760", "rq" to "0.8"))
        assertEquals("4.7", aaRes.primaryValueFormatted)

        // 9. Serum Osmolality & Osmolar Gap
        val osmRes = evalSuccess("serum_osmolality", mapOf("na" to "140", "glucose" to "180", "bun" to "28", "measured_osm" to "315"))
        assertEquals("300.0", osmRes.primaryValueFormatted)
        assertEquals("15.0", osmRes.secondaryValueFormatted)
    }

    @Test
    fun alanharDrugsJson_parsesDeduplicatesAndEnforcesAuthorityHierarchy() {
        val drugsAsset = File("src/main/assets/alanhar_drugs.json")
            .takeIf { it.exists() }
            ?: File("app/src/main/assets/alanhar_drugs.json")
        assertTrue("alanhar_drugs.json must exist in assets", drugsAsset.exists())

        val profiles = ReferenceDrugVaultLoader.parseReferenceDrugsJson(drugsAsset.readText(Charsets.UTF_8))
        assertTrue("Parsed and deduplicated profiles must not be empty", profiles.isNotEmpty())

        // Ensure unique generic names after deduplication
        val normalizedNames = profiles.map { it.genericName.lowercase() }
        assertEquals(normalizedNames.distinct().size, normalizedNames.size)

        // Verify citation badges include book title and page number
        profiles.forEach { profile ->
            assertTrue(profile.citationBadgeText.startsWith("مرجع موثق:"))
            assertTrue(profile.citationBadgeText.contains("صـ ${profile.pageNumber}"))
            assertTrue(profile.standardAndLoadingDose.isNotBlank())
            assertTrue(profile.infusionAndTitrationProtocol.isNotBlank())
        }
    }

    @Test
    fun deduplicateByAuthorityHierarchy_prioritizesHandbookOverMarinoOverSpecialized() {
        val specializedEntry = StructuredDrugVaultProfile(
            id = "propofol_spec",
            genericName = "Propofol",
            tradeNames = listOf("Diprivan"),
            drugClass = "Sedative",
            primarySection = "ICU_CRITICAL_CARE",
            icuSubcategory = "SEDATION_ANALGESIA_DELIRIUM",
            primaryIndications = listOf("ICU sedation"),
            standardAndLoadingDose = "Specialized guide dose",
            infusionAndTitrationProtocol = "Specialized guide titration",
            criticalWarnings = listOf("Hypotension"),
            sourceBookTitle = "Rau's Respiratory Care Pharmacology",
            pageNumber = 112,
            authorityTier = ReferenceAuthorityTier.SPECIALIZED_PHARMACOLOGY_GUIDE,
            defaultStandardDoseMgPerKg = 1.0,
            defaultBolusDoseMgPerKg = 0.5,
            defaultInfusionMcgPerKgPerMin = 20.0,
            defaultConcentrationMcgPerMl = 10000.0
        )

        val marinoEntry = specializedEntry.copy(
            id = "propofol_marino",
            standardAndLoadingDose = "Marino ICU dose",
            sourceBookTitle = "Marino's The ICU Book",
            pageNumber = 240,
            authorityTier = ReferenceAuthorityTier.MARINO_ICU
        )

        val handbookEntry = specializedEntry.copy(
            id = "propofol_handbook",
            standardAndLoadingDose = "Handbook of Drugs in Intensive Care dose",
            sourceBookTitle = "Handbook of Drugs in Intensive Care",
            pageNumber = 45,
            authorityTier = ReferenceAuthorityTier.HANDBOOK_OF_DRUGS_IN_INTENSIVE_CARE
        )

        // Case 1: All three tiers present -> Handbook wins
        val dedupAll = ReferenceDrugVaultLoader.deduplicateByAuthorityHierarchy(
            listOf(specializedEntry, marinoEntry, handbookEntry)
        )
        assertEquals(1, dedupAll.size)
        assertEquals(ReferenceAuthorityTier.HANDBOOK_OF_DRUGS_IN_INTENSIVE_CARE, dedupAll.first().authorityTier)
        assertEquals("مرجع موثق: Handbook of Drugs in Intensive Care - صـ 45", dedupAll.first().citationBadgeText)

        // Case 2: Marino vs Specialized -> Marino wins
        val dedupMarinoSpec = ReferenceDrugVaultLoader.deduplicateByAuthorityHierarchy(
            listOf(specializedEntry, marinoEntry)
        )
        assertEquals(1, dedupMarinoSpec.size)
        assertEquals(ReferenceAuthorityTier.MARINO_ICU, dedupMarinoSpec.first().authorityTier)
        assertEquals("مرجع موثق: Marino's The ICU Book - صـ 240", dedupMarinoSpec.first().citationBadgeText)
    }

    @Test
    fun unifyAndDeduplicateDrugMonographs_mergesReferenceVaultWithBaselineRegistryAndMarksIsCached() {
        val baseFile = File("src/main/assets/drug_registry.json")
            .takeIf { it.exists() }
            ?: File("app/src/main/assets/drug_registry.json")
        val refFile = File("src/main/assets/alanhar_drugs.json")
            .takeIf { it.exists() }
            ?: File("app/src/main/assets/alanhar_drugs.json")

        val baseDrugs = DrugRegistryLoader.parseJson(baseFile.readText(Charsets.UTF_8))
        val refProfiles = ReferenceDrugVaultLoader.parseReferenceDrugsJson(refFile.readText(Charsets.UTF_8))

        val unified = ReferenceDrugVaultLoader.unifyAndDeduplicateDrugMonographs(baseDrugs, refProfiles)
        assertTrue("Unified drug vault should expand beyond baseline 38 drugs", unified.size > baseDrugs.size)
        assertTrue("All unified drugs must have isCached = true", unified.all { it.isCached })
    }

    @Test
    fun calculateWeightBasedLiveDosage_computesTotalDoseBolusAndInfusionRatesAccurately() {
        val result = ClinicalDosageEngine.calculateWeightBasedLiveDosage(
            weightKg = 70.0,
            standardDoseMgPerKg = 1.5,
            bolusDoseMgPerKg = 0.5,
            infusionRateMcgPerKgPerMin = 2.0,
            solutionConcentrationMcgPerMl = 100.0
        )

        assertTrue(result.isValid)
        // Total standard dose: 70 kg * 1.5 mg/kg = 105.0 mg
        assertEquals(105.0, result.totalStandardDoseMg, 0.001)
        // Loading/bolus dose: 70 kg * 0.5 mg/kg = 35.0 mg
        assertEquals(35.0, result.loadingBolusDoseMg, 0.001)
        // Micro-infusion rate: 2.0 mcg/kg/min
        assertEquals(2.0, result.continuousInfusionMcgPerKgPerMin, 0.001)
        // Mass rate in mg/kg/hr: (2.0 * 60) / 1000 = 0.12 mg/kg/hr
        assertEquals(0.12, result.continuousInfusionMgPerKgPerHr, 0.001)
        // Pump rate in ml/hr: (2.0 * 70 * 60) / 100 = 8400 / 100 = 84.0 ml/hr
        assertEquals(84.0, result.continuousInfusionMlPerHr, 0.001)

        val invalidResult = ClinicalDosageEngine.calculateWeightBasedLiveDosage(
            weightKg = 0.0,
            standardDoseMgPerKg = 1.0,
            bolusDoseMgPerKg = 0.5,
            infusionRateMcgPerKgPerMin = 1.0,
            solutionConcentrationMcgPerMl = 100.0
        )
        assertFalse(invalidResult.isValid)
    }

    @Test
    fun coreClinicalKnowledgeJson_indexesInPrefixTrieAndSearchesWithDiacriticsStrippingAndLevenshtein() = kotlinx.coroutines.runBlocking {
        val coreFile = File("src/main/assets/core_clinical_knowledge.json")
            .takeIf { it.exists() }
            ?: File("app/src/main/assets/core_clinical_knowledge.json")
        assertTrue("core_clinical_knowledge.json must exist in assets", coreFile.exists())

        val repo = com.example.data.repository.RespiratoryKnowledgeRepository(context = null)
        val all = repo.getAllUnifiedKnowledgeCapsules()
        assertTrue(all.any { it.specialty == "ICU_CRITICAL_CARE" })
        assertTrue(all.any { it.specialty == "INTERNAL_MEDICINE" })
        assertTrue(all.any { it.specialty == "SURGERY" })

        // 1. Arabic diacritics stripping search ("الصَّدْمَةُ الإِنْتانِيَّةُ") -> matches CORE-ICU-001
        val icuMatches = repo.searchCapsules("الصَّدْمَةُ الإِنْتانِيَّةُ", limit = 5)
        assertTrue(icuMatches.any { it.id == "CORE-ICU-001" })

        // 2. Internal Medicine search with diacritics ("قُصُورُ القَلْبِ الحَادُّ") -> matches CORE-IM-001
        val imMatches = repo.searchCapsules("قُصُورُ القَلْبِ الحَادُّ", limit = 5)
        assertTrue(imMatches.any { it.id == "CORE-IM-001" })

        // 3. Surgery typo-tolerant Levenshtein search ("hemorhagic shok") -> matches CORE-SURG-001
        val surgMatches = repo.searchCapsules("hemorhagic shok", limit = 5, maxEdits = 2)
        assertTrue(surgMatches.any { it.id == "CORE-SURG-001" })
    }
}
