package com.example

import com.example.core.i18n.ReferenceClinicalStringsProvider
import com.example.data.repository.ClinicalKnowledgeRepository
import com.example.domain.model.ClinicalCategoryTag
import com.example.domain.model.ClinicalKnowledgeScope
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ClinicalKnowledgeRepositoryTest {

    @Test
    fun harrisonAndMasterClinicalKnowledge_parseLazilyAndMarkIsCachedTrue() = runBlocking {
        val harrisonFile = File("src/main/assets/harrison_core_pearls.json")
            .takeIf { it.exists() }
            ?: File("app/src/main/assets/harrison_core_pearls.json")
        val masterFile = File("src/main/assets/master_clinical_knowledge.json")
            .takeIf { it.exists() }
            ?: File("app/src/main/assets/master_clinical_knowledge.json")

        assertTrue("harrison_core_pearls.json must exist in assets", harrisonFile.exists())
        assertTrue("master_clinical_knowledge.json must exist in assets", masterFile.exists())

        val repo = ClinicalKnowledgeRepository(context = null)
        val harrison = repo.getHarrisonPearls()
        val master = repo.getMasterKnowledgePearls()
        val unified = repo.getAllClinicalPearls()

        assertEquals(66, harrison.size)
        assertEquals(2128, master.size)
        assertTrue("Unified knowledge base must merge both vaults without duplicates", unified.size > 2000)
        assertTrue("All Harrison entries must have isHarrison = true", harrison.all { it.isHarrison })
        assertTrue("All unified entries must have isCached = true", unified.all { it.isCached })

        val refStringsAr = ReferenceClinicalStringsProvider.get(isArabic = true)
        val sampleHarrison = harrison.first { it.page == 451 }
        assertEquals(
            "مرجع موثق: Harrison's Internal Medicine - صـ 451",
            refStringsAr.formatCitationBadge(sampleHarrison.cleanBookTitle, sampleHarrison.page)
        )
        assertFalse(unified.any { it.cleanBookTitle.endsWith(".pdf", ignoreCase = true) })
    }

    @Test
    fun harrisonAndMasterClinicalKnowledge_supportScopeFilteringAndPrefixTrieSuggestions() = runBlocking {
        val repo = ClinicalKnowledgeRepository(context = null)

        val harrisonOnly = repo.searchPearls(
            query = "neuropathic pain",
            scope = ClinicalKnowledgeScope.HARRISON_VAULT,
            limit = 10
        )
        assertTrue(harrisonOnly.isNotEmpty())
        assertTrue(harrisonOnly.all { it.isHarrison })
        assertTrue(harrisonOnly.any { it.categoryTag == ClinicalCategoryTag.TREATMENT })

        val protocolsOnly = repo.searchPearls(
            query = "diabetes mellitus",
            scope = ClinicalKnowledgeScope.DIAGNOSTIC_TREATMENT_PROTOCOLS,
            limit = 15
        )
        assertTrue(protocolsOnly.isNotEmpty())
        assertTrue(
            protocolsOnly.all {
                it.categoryTag in setOf(
                    ClinicalCategoryTag.TREATMENT,
                    ClinicalCategoryTag.DIAGNOSIS,
                    ClinicalCategoryTag.MANAGEMENT,
                    ClinicalCategoryTag.PROTOCOL,
                    ClinicalCategoryTag.DRUG
                )
            }
        )

        val suggestions = repo.suggestTopics("deliri", limit = 6)
        assertTrue("Trie must suggest delirium-related terms", suggestions.any { it.contains("delirium", ignoreCase = true) })
    }

    @Test
    fun harrisonAndMasterClinicalKnowledge_supportArabicLightStemmingAndTypoTolerantLevenshtein() = runBlocking {
        val repo = ClinicalKnowledgeRepository(context = null)

        // Arabic diacritics + hamza/taa marbuta normalization -> matches Kidney Failure / Fungal / Headache
        val arabicRenal = repo.searchPearls(
            query = "أَلَمٌ وَفَشَلٌ كَلَوِيٌّ",
            scope = ClinicalKnowledgeScope.HARRISON_VAULT,
            limit = 10
        )
        assertTrue(
            "Arabic normalized query should retrieve Harrison renal/pain pearls",
            arabicRenal.any { it.summary.contains("Kidney Failure", ignoreCase = true) || it.summary.contains("Renal Failure", ignoreCase = true) }
        )

        val arabicHeadache = repo.searchPearls(
            query = "الشقيقة والصداع",
            scope = ClinicalKnowledgeScope.HARRISON_VAULT,
            limit = 10
        )
        assertTrue(
            "Arabic migraine/headache query should match Harrison migraine pearls",
            arabicHeadache.any { it.summary.contains("migraine", ignoreCase = true) || it.summary.contains("headache", ignoreCase = true) }
        )

        // Typo-tolerant Levenshtein (maxEdits = 2): "delerium" -> "Delirium", "mycloma" -> "myeloma"
        val typoDelirium = repo.searchPearls(
            query = "delerium",
            scope = ClinicalKnowledgeScope.HARRISON_VAULT,
            limit = 10,
            maxEdits = 2
        )
        assertTrue(
            "Levenshtein maxEdits=2 must match Delirium for 'delerium'",
            typoDelirium.any { it.summary.contains("Delirium", ignoreCase = true) }
        )

        // Verify bilingual strings exist outside AppStrings.kt
        val ar = ReferenceClinicalStringsProvider.get(isArabic = true)
        val en = ReferenceClinicalStringsProvider.get(isArabic = false)
        assertEquals("هاريسون للباطنية", ar.harrisonVaultChip)
        assertEquals("Harrison Vault", en.harrisonVaultChip)
        assertEquals("التشخيص والمعالجة", ar.diagnosticTreatmentProtocolsChip)
        assertEquals("Diagnostic & Treatment Protocols", en.diagnosticTreatmentProtocolsChip)
        assertEquals("محتوى سريري مخزَّن", ar.cachedClinicalContentBadge)
    }
}
