package com.example

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.example.core.i18n.ArabicStrings
import com.example.core.i18n.LocalAppStrings
import com.example.core.i18n.ReferenceClinicalStringsProvider
import com.example.data.repository.ClinicalKnowledgeRepository
import com.example.data.repository.NursingCarePlanRepository
import com.example.domain.model.ClinicalCategoryTag
import com.example.domain.model.ClinicalFacetFilter
import com.example.domain.model.ClinicalKnowledgeScope
import com.example.domain.model.ClinicalSpecialtyFacet
import com.example.domain.model.ClinicalVaultSource
import com.example.domain.nursing.NursingProcessFacet
import com.example.ui.nursing.NursingCarePlansTab
import com.example.ui.nursing.nursingHubCopy
import com.example.ui.theme.AlAnharJournalTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BrunnerDavidsonFacetedSearchTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun assetFilesExist_andParseBrunnerAndDavidsonVaults() = runBlocking {
        val davidsonFile = File("src/main/assets/davidsons_clinical_vault.json")
            .takeIf { it.exists() }
            ?: File("app/src/main/assets/davidsons_clinical_vault.json")
        val brunnerFile = File("src/main/assets/master_nursing_care_vault.json")
            .takeIf { it.exists() }
            ?: File("app/src/main/assets/master_nursing_care_vault.json")

        assertTrue("davidsons_clinical_vault.json must exist", davidsonFile.exists())
        assertTrue("master_nursing_care_vault.json must exist", brunnerFile.exists())

        val nursingRepo = NursingCarePlanRepository(context = null)
        val plans = nursingRepo.getAllPlans()
        assertEquals(4, plans.size)
        assertEquals(setOf("ncp_hf", "ncp_ards", "ncp_dka", "ncp_septic_shock"), plans.map { it.id }.toSet())
        assertTrue(plans.all { it.isCached })
        assertTrue(plans.all { it.assessment.isNotEmpty() && it.diagnosis.isNotEmpty() && it.interventions.isNotEmpty() && it.redFlags.isNotEmpty() })

        val knowledgeRepo = ClinicalKnowledgeRepository(context = null)
        val davidsonPearls = knowledgeRepo.getDavidsonPearls()
        val brunnerPearls = knowledgeRepo.getBrunnerNursingPearls()

        assertEquals(3, davidsonPearls.size)
        assertEquals(4, brunnerPearls.size)
        assertTrue(davidsonPearls.all { it.sourceVault == ClinicalVaultSource.DAVIDSON && it.isCached })
        assertTrue(brunnerPearls.all { it.sourceVault == ClinicalVaultSource.BRUNNER_NURSING && it.isCached })

        val hfDavidson = davidsonPearls.first { it.id == "dav_heart_failure" }
        assertEquals("pp. 542-560", hfDavidson.pageReference)
        assertTrue(hfDavidson.pharmacotherapy.any { it.contains("Fantastic Four") })
        assertTrue(hfDavidson.redFlags.isNotEmpty())

        val refStrings = ReferenceClinicalStringsProvider.get(isArabic = true)
        assertEquals(
            "مرجع موثق: Davidson's Medicine (24th Ed) - صـ pp. 542-560",
            refStrings.formatCitationWithRange(hfDavidson.cleanBookTitle, hfDavidson.pageReference, hfDavidson.page)
        )
    }

    @Test
    fun facetedSearch_filtersAcrossDavidsonBrunnerHarrisonWithLiveCounts() = runBlocking {
        val repo = ClinicalKnowledgeRepository(context = null)

        val allHf = repo.searchPearlsFaceted(
            query = "heart failure",
            facets = ClinicalFacetFilter(),
            limit = 30
        )
        assertTrue(allHf.totalMatches > 0)
        assertTrue((allHf.countsByScope[ClinicalKnowledgeScope.DAVIDSON_VAULT] ?: 0) >= 1)
        assertTrue((allHf.countsByScope[ClinicalKnowledgeScope.BRUNNER_NURSING_VAULT] ?: 0) >= 1)
        assertTrue(allHf.redFlagsMatchCount >= 2)

        val davidsonOnly = repo.searchPearlsFaceted(
            query = "heart failure",
            facets = ClinicalFacetFilter(
                scope = ClinicalKnowledgeScope.DAVIDSON_VAULT,
                specialty = ClinicalSpecialtyFacet.CARDIOLOGY,
                categoryTag = ClinicalCategoryTag.TREATMENT,
                hasRedFlagsOnly = true
            ),
            limit = 10
        )
        assertTrue(davidsonOnly.pearls.isNotEmpty())
        assertTrue(davidsonOnly.pearls.all { it.sourceVault == ClinicalVaultSource.DAVIDSON })
        assertTrue(davidsonOnly.pearls.all { it.redFlags.isNotEmpty() })

        val dkaNursing = NursingCarePlanRepository(context = null).searchPlans(
            query = "DKA",
            facet = NursingProcessFacet.RED_FLAGS,
            limit = 10
        )
        assertEquals(1, dkaNursing.size)
        assertEquals("ncp_dka", dkaNursing.first().id)
        assertTrue(dkaNursing.first().buildSbarInsertSnippet(isArabic = true).contains("pp. 1432-1448"))
    }

    @Test
    fun nursingCarePlansTab_rendersBrunnerCardsAndFiltersByNandaFacet() {
        composeRule.setContent {
            CompositionLocalProvider(LocalAppStrings provides ArabicStrings) {
                AlAnharJournalTheme(themeMode = "light", isArabic = true) {
                    NursingCarePlansTab(
                        copy = nursingHubCopy(isArabic = true),
                        isArabic = true
                    )
                }
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodes(androidx.compose.ui.test.hasTestTag("ncp_card_ncp_hf")).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("nursing_care_plans_search_input").assertIsDisplayed()
        composeRule.onNodeWithTag("ncp_card_ncp_hf").assertIsDisplayed()
        composeRule.onNodeWithText("فشل القلب والوذمة الرئوية", useUnmergedTree = true).assertIsDisplayed()

        composeRule.onNodeWithTag("ncp_facet_${NursingProcessFacet.RED_FLAGS.name}")
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag("nursing_care_plans_search_input").performTextInput("DKA")
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodes(androidx.compose.ui.test.hasTestTag("ncp_card_ncp_dka")).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("ncp_card_ncp_dka").assertIsDisplayed()
    }
}
