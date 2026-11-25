package com.example.domain.drugs

import com.example.core.security.ClinicalSecurityGuard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun parseBundledJson_loadsEssentialMedicinesAcrossAllCategoriesAndPregnancyTiers() {
        val drugs = loadBundledJsonFromDisk()
        assertTrue("Expected at least 15 core medicines in registry", drugs.size >= 15)

        val pregnancyCodes = drugs.map { it.normalizedPregnancyCategory }.toSet()
        assertTrue("Registry must include Category A drug", pregnancyCodes.contains("A"))
        assertTrue("Registry must include Category B drug", pregnancyCodes.contains("B"))
        assertTrue("Registry must include Category C drug", pregnancyCodes.contains("C"))
        assertTrue("Registry must include Category D drug", pregnancyCodes.contains("D"))
        assertTrue("Registry must include Category X drug", pregnancyCodes.contains("X"))
    }

    @Test
    fun searchAndFilter_instantCaseInsensitiveBilingualAndTokenSearch() {
        val drugs = loadBundledJsonFromDisk()

        // Search by brand/generic case-insensitive
        val meropenemResults = DrugRegistryLoader.searchAndFilter(
            drugs = drugs,
            query = "mErOnEm",
            category = DrugFilterCategory.ALL
        )
        assertEquals(1, meropenemResults.size)
        assertTrue(meropenemResults.first().genericName.contains("Meropenem"))

        // Search by Arabic name
        val adrenalineArResults = DrugRegistryLoader.searchAndFilter(
            drugs = drugs,
            query = "أدرينالين",
            category = DrugFilterCategory.EMERGENCY_ICU
        )
        assertTrue(adrenalineArResults.any { it.id == "DRUG-001" })

        // Filter by category + pregnancy filter
        val categoryXResults = DrugRegistryLoader.searchAndFilter(
            drugs = drugs,
            query = "",
            category = DrugFilterCategory.ALL,
            pregnancyFilter = "X"
        )
        assertTrue(categoryXResults.isNotEmpty())
        assertTrue(categoryXResults.all { it.normalizedPregnancyCategory == "X" })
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
}
