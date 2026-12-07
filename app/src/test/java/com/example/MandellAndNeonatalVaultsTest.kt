package com.example

import com.example.core.i18n.ReferenceClinicalStringsProvider
import com.example.core.search.ClinicalZeroNoiseSearchEngine
import com.example.data.local.JournalDatabase
import com.example.data.repository.ClinicalKnowledgeRepository
import com.example.domain.model.ClinicalFacetFilter
import com.example.domain.model.ClinicalKnowledgeScope
import com.example.domain.model.ClinicalSpecialtyFacet
import com.example.domain.model.ClinicalVaultSource
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class MandellAndNeonatalVaultsTest {

    private fun findAsset(name: String): File {
        val candidates = listOf(
            File("app/src/main/assets/$name"),
            File("src/main/assets/$name"),
            File("../app/src/main/assets/$name")
        )
        return candidates.firstOrNull { it.exists() && it.isFile }
            ?: error("Asset $name not found")
    }

    @Test
    fun allThreeNewVaultAssetsExist_andParseCleanlyWithPageNumbers() = runBlocking {
        assertTrue(findAsset("mandell_infectious_diseases_vault.json").exists())
        assertTrue(findAsset("neonatal_respiratory_care_vault.json").exists())
        assertTrue(findAsset("mechanical_ventilation_neonates_vault.json").exists())

        val repo = ClinicalKnowledgeRepository(context = null)
        val mandell = repo.getMandellPearls()
        val donnSinha = repo.getNeonatalDonnSinhaPearls()
        val springer = repo.getVentilationSpringerPearls()

        assertEquals(5, mandell.size)
        assertEquals(
            setOf("man_endocarditis", "man_septic_shock", "man_cdiff", "man_febrile_neutropenia", "man_necrotizing_fasciitis"),
            mandell.map { it.id }.toSet()
        )
        assertTrue(mandell.all { it.sourceVault == ClinicalVaultSource.MANDELL && it.pageReference.startsWith("pp.") && it.isCached })

        assertEquals(3, donnSinha.size)
        assertEquals(setOf("neo_rds_lisa", "neo_pphn_ino", "neo_bpd_dart"), donnSinha.map { it.id }.toSet())
        assertTrue(donnSinha.all { it.sourceVault == ClinicalVaultSource.NEONATAL_DONN_SINHA && it.pageReference.startsWith("pp.") && it.isCached })

        assertEquals(3, springer.size)
        assertEquals(setOf("peds_hfov_mechanics", "peds_pards_palicc2", "peds_weaning_stridor"), springer.map { it.id }.toSet())
        assertTrue(springer.all { it.sourceVault == ClinicalVaultSource.VENTILATION_SPRINGER && it.pageReference.startsWith("pp.") && it.isCached })

        val arStrings = ReferenceClinicalStringsProvider.get(isArabic = true)
        val endocarditis = mandell.first { it.id == "man_endocarditis" }
        assertEquals("pp. 1045-1072", endocarditis.pageReference)
        assertTrue(
            arStrings.formatCitationWithRange(endocarditis.cleanBookTitle, endocarditis.pageReference, endocarditis.page)
                .contains("pp. 1045-1072")
        )
    }

    @Test
    fun clinicalSearchKeywords_allInfectiousAndNeonatalPedsQueriesReturnExactCardsWithPages() = runBlocking {
        val repo = ClinicalKnowledgeRepository(context = null)
        val allPearls = repo.getAllClinicalPearls()

        val expectedMatches = listOf(
            // Mandell Infectious Diseases (English & Arabic)
            "Endocarditis" to ("man_endocarditis" to "pp. 1045-1072"),
            "Sepsis" to ("man_septic_shock" to "pp. 980-1002"),
            "C. diff" to ("man_cdiff" to "pp. 1320-1335"),
            "Neutropenia" to ("man_febrile_neutropenia" to "pp. 3520-3542"),
            "Necrotizing Fasciitis" to ("man_necrotizing_fasciitis" to "pp. 1240-1258"),
            "التهاب الشغاف" to ("man_endocarditis" to "pp. 1045-1072"),
            "الصدمة الإنتانية" to ("man_septic_shock" to "pp. 980-1002"),
            "حمى قلة العدلات" to ("man_febrile_neutropenia" to "pp. 3520-3542"),
            // Donn & Sinha Neonatal + Springer 2022 Peds/Neo Ventilation (English & Arabic)
            "RDS" to ("neo_rds_lisa" to "pp. 210-238"),
            "LISA" to ("neo_rds_lisa" to "pp. 210-238"),
            "Surfactant" to ("neo_rds_lisa" to "pp. 210-238"),
            "PPHN" to ("neo_pphn_ino" to "pp. 415-442"),
            "iNO" to ("neo_pphn_ino" to "pp. 415-442"),
            "BPD" to ("neo_bpd_dart" to "pp. 520-545"),
            "DART" to ("neo_bpd_dart" to "pp. 520-545"),
            "HFOV" to ("peds_hfov_mechanics" to "pp. 145-180"),
            "PARDS" to ("peds_pards_palicc2" to "pp. 280-315"),
            "PALICC" to ("peds_pards_palicc2" to "pp. 280-315"),
            "Extubation" to ("peds_weaning_stridor" to "pp. 390-418"),
            "Stridor" to ("peds_weaning_stridor" to "pp. 390-418"),
            "أكسيد النيتريك" to ("neo_pphn_ino" to "pp. 415-442"),
            "السورفاكتانت" to ("neo_rds_lisa" to "pp. 210-238"),
            "التهوية الترددية" to ("peds_hfov_mechanics" to "pp. 145-180"),
            "صرير نزع الأنبوب" to ("peds_weaning_stridor" to "pp. 390-418")
        )

        for ((query, expectedPair) in expectedMatches) {
            val (expectedId, expectedPage) = expectedPair

            val faceted = repo.searchPearlsFaceted(query = query, facets = ClinicalFacetFilter(), limit = 20)
            val matchedFaceted = faceted.pearls.firstOrNull { it.id == expectedId }
            assertTrue(
                "Faceted search for '$query' must return $expectedId (got ${faceted.pearls.map { it.id }})",
                matchedFaceted != null
            )
            assertEquals("Page mismatch in faceted search for '$query'", expectedPage, matchedFaceted!!.pageReference)

            val discoverSnapshot = ClinicalZeroNoiseSearchEngine.searchDiscoverTabs(
                query = query,
                nursingPlans = emptyList(),
                clinicalPearls = allPearls,
                respiratoryCapsules = emptyList(),
                researchArticles = emptyList(),
                calculators = emptyList(),
                clinicalFacets = ClinicalFacetFilter()
            )
            val matchedDiscover = discoverSnapshot.referencePearls.firstOrNull { it.id == expectedId }
            assertTrue(
                "Discover Zero-Noise References tab for '$query' must return $expectedId (got ${discoverSnapshot.referencePearls.map { it.id }})",
                matchedDiscover != null
            )
            assertEquals("Page mismatch in Discover tab for '$query'", expectedPage, matchedDiscover!!.pageReference)
        }
    }

    @Test
    fun facetedSearchScopesAndSpecialties_isolateMandellAndNeonatalVentilationAndKeepRoomV3() = runBlocking {
        val repo = ClinicalKnowledgeRepository(context = null)

        val mandellScoped = repo.searchPearlsFaceted(
            query = "",
            facets = ClinicalFacetFilter(
                scope = ClinicalKnowledgeScope.MANDELL_INFECTIOUS_VAULT,
                specialty = ClinicalSpecialtyFacet.INFECTIOUS_DISEASES
            ),
            limit = 20
        )
        assertEquals(5, mandellScoped.totalMatches)
        assertTrue(mandellScoped.pearls.all { it.sourceVault == ClinicalVaultSource.MANDELL })

        val neoVentScoped = repo.searchPearlsFaceted(
            query = "",
            facets = ClinicalFacetFilter(
                scope = ClinicalKnowledgeScope.NEONATAL_VENTILATION_VAULT,
                specialty = ClinicalSpecialtyFacet.NEONATAL_PEDIATRICS
            ),
            limit = 20
        )
        assertEquals(6, neoVentScoped.totalMatches)
        assertTrue(
            neoVentScoped.pearls.all {
                it.sourceVault == ClinicalVaultSource.NEONATAL_DONN_SINHA ||
                    it.sourceVault == ClinicalVaultSource.VENTILATION_SPRINGER
            }
        )

        val schemaDir = listOf(
            File("app/schemas/com.example.data.local.JournalDatabase"),
            File("schemas/com.example.data.local.JournalDatabase"),
            File("../app/schemas/com.example.data.local.JournalDatabase")
        ).first { it.exists() && it.isDirectory }
        assertTrue("Room schema 3.json must exist", File(schemaDir, "3.json").exists())
        assertTrue("Room schema 4.json must not exist (DB pinned at v3)", !File(schemaDir, "4.json").exists())
    }
}
