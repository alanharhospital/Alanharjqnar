package com.example.domain.drugs

import com.example.core.security.ClinicalSecurityGuard
import com.example.domain.dosage.ClinicalDosageEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class DrugRegistryTest {

    private fun loadBundledJsonFromDisk(): List<DrugMonograph> {
        val candidates = listOf(
            File("src/main/assets/drug_registry.json"),
            File("app/src/main/assets/drug_registry.json")
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: throw IllegalStateException("drug_registry.json not found in assets")
        val rawJson = file.readText(Charsets.UTF_8)
        return DrugRegistryLoader.parseJson(rawJson)
    }

    @Test
    fun parseBundledJson_preservesAllOriginal19AndLoadsAll27IcuDrugs() {
        val drugs = loadBundledJsonFromDisk()
        assertEquals("Expected 38 total monographs (27 ICU + 4 Antimicrobials + 7 General)", 38, drugs.size)

        val ids = drugs.map { it.id }.toSet()
        for (index in 1..19) {
            val expectedId = String.format("DRUG-%03d", index)
            assertTrue("Missing original drug $expectedId", ids.contains(expectedId))
        }

        val icuDrugs = drugs.filter { it.primarySection == "ICU_CRITICAL_CARE" }
        val antimicrobialDrugs = drugs.filter { it.primarySection == "ANTIMICROBIALS" }
        val generalWardDrugs = drugs.filter { it.primarySection == "GENERAL_WARD" }

        assertEquals(27, icuDrugs.size)
        assertEquals(4, antimicrobialDrugs.size)
        assertEquals(7, generalWardDrugs.size)

        val verifiedPregnancyCodes = drugs
            .filter { it.hasVerifiedPregnancyCategory }
            .map { it.normalizedPregnancyCategory }
            .toSet()
        assertTrue(verifiedPregnancyCodes.contains("A"))
        assertTrue(verifiedPregnancyCodes.contains("B"))
        assertTrue(verifiedPregnancyCodes.contains("C"))
        assertTrue(verifiedPregnancyCodes.contains("D"))
        assertTrue(verifiedPregnancyCodes.contains("X"))
    }

    @Test
    fun parseLegacyJson_withoutNewFields_maintainsBackwardCompatibility() {
        val legacyJson = """
            [
              {
                "id": "LEGACY-001",
                "generic_name": "Legacy Test Antibiotic",
                "trade_names": ["Legamox"],
                "drug_class": "Antibacterial (Beta-Lactam)",
                "indications": ["Pneumonia"],
                "adult_dosage": "1 g IV q8h",
                "pediatric_dosage": "20 mg/kg q8h",
                "renal_adjustment": "Reduce dose if CrCl < 30 mL/min",
                "pregnancy_category": "",
                "contraindications": ["Allergy"],
                "black_box_warning": null,
                "adverse_effects": ["Rash"],
                "reference_source": "Legacy Formulary"
              }
            ]
        """.trimIndent()

        val parsed = DrugRegistryLoader.parseJson(legacyJson)
        assertEquals(1, parsed.size)
        val item = parsed.first()
        assertEquals("LEGACY-001", item.id)
        assertEquals("GENERAL_WARD", item.primarySection)
        assertFalse(item.hasVerifiedPregnancyCategory)
        assertTrue(item.sourceComparisons.isEmpty())
    }

    @Test
    fun primarySectionSeparation_preventsAntibioticsAndGeneralMedicinesFromMixingWithIcu() {
        val drugs = loadBundledJsonFromDisk()

        val icuResults = DrugRegistryLoader.searchAndFilter(
            drugs = drugs,
            query = "",
            primarySectionFilter = "ICU_CRITICAL_CARE"
        )
        assertEquals(27, icuResults.size)
        assertFalse("Meropenem must not appear in ICU section", icuResults.any { it.genericName.contains("Meropenem") })
        assertFalse("Vancomycin must not appear in ICU section", icuResults.any { it.genericName.contains("Vancomycin") })
        assertFalse("Ceftriaxone must not appear in ICU section", icuResults.any { it.genericName.contains("Ceftriaxone") })
        assertFalse("Paracetamol must not appear in ICU section", icuResults.any { it.genericName.contains("Paracetamol") })

        val emergencyIcuCategoryResults = DrugRegistryLoader.searchAndFilter(
            drugs = drugs,
            query = "",
            category = DrugFilterCategory.EMERGENCY_ICU
        )
        assertEquals(27, emergencyIcuCategoryResults.size)
        assertFalse(emergencyIcuCategoryResults.any { it.primarySection == "ANTIMICROBIALS" })
        assertFalse(emergencyIcuCategoryResults.any { it.primarySection == "GENERAL_WARD" })

        val antimicrobialResults = DrugRegistryLoader.searchAndFilter(
            drugs = drugs,
            query = "",
            primarySectionFilter = "ANTIMICROBIALS"
        )
        assertEquals(4, antimicrobialResults.size)
        assertTrue(antimicrobialResults.any { it.genericName.contains("Meropenem") })
        assertTrue(antimicrobialResults.any { it.genericName.contains("Vancomycin") })
    }

    @Test
    fun icuSubcategories_all11SubcategoriesReturnExpectedIcuDrugs() {
        val drugs = loadBundledJsonFromDisk()
        val expectedSubcategories = listOf(
            "VASOPRESSORS",
            "INOTROPES",
            "SEDATIVES",
            "ANALGESICS",
            "NEUROMUSCULAR_BLOCKERS",
            "ANTICOAGULANTS_THROMBOLYTICS",
            "ANTIARRHYTHMICS",
            "VASODILATORS",
            "BRONCHODILATORS",
            "DIURETICS",
            "PPIS_GI_PROTECTION"
        )

        expectedSubcategories.forEach { subcategory ->
            val filtered = DrugRegistryLoader.searchAndFilter(
                drugs = drugs,
                query = "",
                primarySectionFilter = "ICU_CRITICAL_CARE",
                icuSubcategoryFilter = subcategory
            )
            assertTrue("Expected non-empty ICU drugs for subcategory $subcategory", filtered.isNotEmpty())
            assertTrue(filtered.all { it.primarySection == "ICU_CRITICAL_CARE" && it.icuSubcategory == subcategory })
        }
    }

    @Test
    fun sourceComparisonsAndDiscrepancyNotes_arePreservedForIcuInfusionDrugs() {
        val drugs = loadBundledJsonFromDisk()

        val noradrenaline = drugs.firstOrNull { it.id == "DRUG-002" }
        assertNotNull(noradrenaline)
        assertEquals(2, noradrenaline!!.sourceComparisons.size)
        assertTrue(noradrenaline.sourceComparisons.any { it.sourceId == "GHOURAB_2016" })
        assertTrue(noradrenaline.sourceComparisons.any { it.sourceId == "HASSAN_ICU_INFUSION" })
        assertTrue(noradrenaline.discrepancyNote!!.contains("8 mg/4 mL"))

        val dobutamine = drugs.firstOrNull { it.genericName == "Dobutamine" }
        assertNotNull(dobutamine)
        assertEquals(2, dobutamine!!.sourceComparisons.size)
        assertTrue(dobutamine.discrepancyNote!!.contains("250 mg/20 mL vs 250 mg/5 mL"))
        assertFalse("Unverified ICU infusion pregnancy category must not be marked verified", dobutamine.hasVerifiedPregnancyCategory)

        val propofol = drugs.firstOrNull { it.genericName == "Propofol" }
        assertNotNull(propofol)
        assertEquals(2, propofol!!.sourceComparisons.size)
        assertTrue(propofol.discrepancyNote!!.contains("2% 20 mg/mL"))
    }

    @Test
    fun searchAndFilter_instantCaseInsensitiveBilingualAndTokenSearch() {
        val drugs = loadBundledJsonFromDisk()

        val meropenemResults = DrugRegistryLoader.searchAndFilter(
            drugs = drugs,
            query = "mErOnEm",
            category = DrugFilterCategory.ALL
        )
        assertEquals(1, meropenemResults.size)
        assertTrue(meropenemResults.first().genericName.contains("Meropenem"))

        val adrenalineArResults = DrugRegistryLoader.searchAndFilter(
            drugs = drugs,
            query = "أدرينالين",
            category = DrugFilterCategory.EMERGENCY_ICU
        )
        assertTrue(adrenalineArResults.any { it.id == "DRUG-001" })

        val categoryXResults = DrugRegistryLoader.searchAndFilter(
            drugs = drugs,
            query = "",
            category = DrugFilterCategory.ALL,
            pregnancyFilter = "X"
        )
        assertTrue(categoryXResults.isNotEmpty())
        assertTrue(categoryXResults.all { it.hasVerifiedPregnancyCategory && it.normalizedPregnancyCategory == "X" })
        assertTrue(categoryXResults.all { it.pregnancyRiskTier == PregnancyRiskTier.HIGH_D_X })
    }

    @Test
    fun clinicalSecurityGuard_sanitizesMaliciousInputAndDeIdentifiesPii() {
        val dirtyQuery = "<script>SELECT * FROM drugs; DROP TABLE users;--</script>  Meropenem  "
        val cleaned = ClinicalSecurityGuard.sanitizeClinicalInput(dirtyQuery)
        assertFalse(cleaned.contains("<"))
        assertFalse(cleaned.contains(">"))
        assertFalse(cleaned.contains(";"))
        assertFalse(cleaned.contains("--"))
        assertTrue(cleaned.contains("Meropenem"))

        val textWithPii = "Patient: Ahmed Saleh, MRN: 9948271, Tel: +9647701234567 received Meropenem 1g IV"
        val deIdentified = ClinicalSecurityGuard.deIdentifyPatientText(textWithPii)
        assertFalse(deIdentified.contains("9948271"))
        assertFalse(deIdentified.contains("7701234567"))
        assertTrue(deIdentified.contains("[REDACTED]"))
    }

    @Test
    fun clinicalSecurityGuard_safeExecute_returnsFallbackOnException() {
        val result = ClinicalSecurityGuard.safeExecute(fallback = "SAFE_DEFAULT") {
            throw IllegalArgumentException("Simulated runtime error")
        }
        assertEquals("SAFE_DEFAULT", result)
    }

    @Test
    fun devineIbwAndAdjustedBodyWeight_calculatesAccuratelyForMaleAndFemale() {
        // Male 170 cm, 110 kg actual (> 120% IBW)
        // IBW = 50.0 + 0.91 * (170 - 152.4) = 50.0 + 16.016 = 66.016 kg
        // AdjBW = 66.016 + 0.4 * (110 - 66.016) = 66.016 + 17.5936 = 83.6096 kg
        val maleMetrics = ClinicalDosageEngine.calculateClinicalBodyWeights(
            heightCm = 170.0,
            actualWeightKg = 110.0,
            isFemale = false
        )
        assertTrue(maleMetrics.isValid)
        assertEquals(66.016, maleMetrics.idealBodyWeightKg, 0.01)
        assertEquals(83.61, maleMetrics.adjustedBodyWeightKg, 0.01)
        assertTrue(maleMetrics.isObesityAdjustmentRecommended)

        // Female 165 cm, 60 kg actual (within 120% IBW)
        // IBW = 45.5 + 0.91 * (165 - 152.4) = 45.5 + 11.466 = 56.966 kg
        val femaleMetrics = ClinicalDosageEngine.calculateClinicalBodyWeights(
            heightCm = 165.0,
            actualWeightKg = 60.0,
            isFemale = true
        )
        assertTrue(femaleMetrics.isValid)
        assertEquals(56.966, femaleMetrics.idealBodyWeightKg, 0.01)
        assertFalse(femaleMetrics.isObesityAdjustmentRecommended)

        // Invalid zero/negative height or weight returns isValid = false without crashing
        val invalidMetrics = ClinicalDosageEngine.calculateClinicalBodyWeights(
            heightCm = -150.0,
            actualWeightKg = 0.0,
            isFemale = false
        )
        assertFalse(invalidMetrics.isValid)
    }

    @Test
    fun multiUnitInfusionPumpCalculator_computesAccuratePumpRatesAndSafetyAlerts() {
        // 1. Noradrenaline: 0.4 mcg/kg/min at 70 kg, concentration 160 mcg/mL (8 mg in 50 mL)
        // Hourly dose = 0.4 * 70 * 60 = 1680 mcg/hr -> 1680 / 160 = 10.5 mL/hr
        val noradrenalineCalc = ClinicalDosageEngine.calculateMultiUnitInfusionRate(
            desiredDose = 0.4,
            doseUnit = "mcg/kg/min",
            weightKg = 70.0,
            concentrationValue = 160.0,
            concentrationUnit = "mcg/mL",
            minReferenceDose = 0.01,
            maxReferenceDose = 3.0
        )
        assertTrue(noradrenalineCalc.isValid)
        assertEquals(10.5, noradrenalineCalc.pumpRateMlPerHr, 0.01)
        assertFalse(noradrenalineCalc.isAboveReferenceMax)

        // 2. Adrenaline: 1.0 mcg/kg/min at 70 kg, concentration 100 mcg/mL (5 mg in 50 mL) -> 42.0 mL/hr
        val adrenalineCalc = ClinicalDosageEngine.calculateMultiUnitInfusionRate(
            desiredDose = 1.0,
            doseUnit = "mcg/kg/min",
            weightKg = 70.0,
            concentrationValue = 100.0,
            concentrationUnit = "mcg/mL",
            minReferenceDose = 0.04,
            maxReferenceDose = 1.0
        )
        assertTrue(adrenalineCalc.isValid)
        assertEquals(42.0, adrenalineCalc.pumpRateMlPerHr, 0.01)
        assertFalse(adrenalineCalc.isAboveReferenceMax)

        // 3. Propofol (mg/kg/hr): 2.0 mg/kg/hr at 70 kg, concentration 20 mg/mL (2%) -> 140 / 20 = 7.0 mL/hr
        val propofolCalc = ClinicalDosageEngine.calculateMultiUnitInfusionRate(
            desiredDose = 2.0,
            doseUnit = "mg/kg/hr",
            weightKg = 70.0,
            concentrationValue = 20.0,
            concentrationUnit = "mg/mL",
            minReferenceDose = 0.3,
            maxReferenceDose = 3.0
        )
        assertTrue(propofolCalc.isValid)
        assertEquals(7.0, propofolCalc.pumpRateMlPerHr, 0.01)

        // 4. Heparin (units/kg/hr): 18 units/kg/hr at 75 kg, concentration 500 IU/mL -> (18 * 75) / 500 = 2.7 mL/hr
        val heparinCalc = ClinicalDosageEngine.calculateMultiUnitInfusionRate(
            desiredDose = 18.0,
            doseUnit = "units/kg/hr",
            weightKg = 75.0,
            concentrationValue = 500.0,
            concentrationUnit = "IU/mL",
            minReferenceDose = 12.0,
            maxReferenceDose = 18.0
        )
        assertTrue(heparinCalc.isValid)
        assertEquals(2.7, heparinCalc.pumpRateMlPerHr, 0.01)

        // 5. Nitroglycerin fixed rate (mcg/min): 10 mcg/min, concentration 1000 mcg/mL -> (10 * 60) / 1000 = 0.6 mL/hr
        val ntgCalc = ClinicalDosageEngine.calculateMultiUnitInfusionRate(
            desiredDose = 10.0,
            doseUnit = "mcg/min",
            weightKg = 70.0,
            concentrationValue = 1000.0,
            concentrationUnit = "mcg/mL",
            minReferenceDose = 5.0,
            maxReferenceDose = 200.0
        )
        assertTrue(ntgCalc.isValid)
        assertEquals(0.6, ntgCalc.pumpRateMlPerHr, 0.01)

        // 6. Above reference ceiling warning trigger + zero/negative input safety guard
        val overMaxCalc = ClinicalDosageEngine.calculateMultiUnitInfusionRate(
            desiredDose = 2.5,
            doseUnit = "mcg/kg/min",
            weightKg = 70.0,
            concentrationValue = 100.0,
            concentrationUnit = "mcg/mL",
            minReferenceDose = 0.04,
            maxReferenceDose = 1.0
        )
        assertTrue(overMaxCalc.isValid)
        assertTrue(overMaxCalc.isAboveReferenceMax)

        val zeroConcSafe = ClinicalDosageEngine.calculateMultiUnitInfusionRate(
            desiredDose = 0.5,
            doseUnit = "mcg/kg/min",
            weightKg = 70.0,
            concentrationValue = 0.0,
            concentrationUnit = "mcg/mL"
        )
        assertFalse(zeroConcSafe.isValid)
        assertEquals(0.0, zeroConcSafe.pumpRateMlPerHr, 0.0)
    }
}
