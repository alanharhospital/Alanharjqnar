package com.example

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.example.core.i18n.ArabicStrings
import com.example.core.i18n.LocalAppStrings
import com.example.core.search.ClinicalZeroNoiseSearchEngine
import com.example.core.search.DiscoverResultTab
import com.example.data.repository.ClinicalInlineAiService
import com.example.data.repository.ClinicalKnowledgeRepository
import com.example.data.repository.InlineAiActionMode
import com.example.data.repository.InlineAiStage
import com.example.data.repository.InlineAiTarget
import com.example.data.repository.NursingCarePlanRepository
import com.example.data.repository.RespiratoryKnowledgeRepository
import com.example.data.repository.RespiratoryVaultRepository
import com.example.domain.model.ResearchArticle
import com.example.domain.model.SearchFilters
import com.example.domain.model.UiState
import com.example.ui.screens.DiscoverScreen
import com.example.ui.theme.AlAnharJournalTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ClinicalZeroNoiseAndInlineAiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun zeroNoiseSearch_rejectsAbstractOnlyNoiseAndCategorizesClinicalResults() = runBlocking {
        val nursingPlans = NursingCarePlanRepository(context = null).getAllPlans()
        val knowledgeRepo = ClinicalKnowledgeRepository(context = null)
        val pearls = knowledgeRepo.getAllClinicalPearls()
        val capsules = RespiratoryKnowledgeRepository(context = null).getAllUnifiedKnowledgeCapsules()
        val calculators = RespiratoryVaultRepository.loadUnifiedCatalog(context = null)

        val trueAsthmaStudy = ResearchArticle(
            articleKey = "pubmed_asthma_1",
            pmid = "39001122",
            title = "GINA 2025 Severe Bronchial Asthma Biologic & Bronchodilator Escalation",
            authors = "Al-Harbi A, Smith R",
            journal = "European Respiratory Journal",
            publicationDate = "2025-04-12",
            abstractText = "Prospective cohort evaluating inhaled corticosteroid-formoterol and anti-IL5 therapy in severe bronchial asthma.",
            keywords = listOf("Asthma", "Status Asthmaticus", "Bronchodilator"),
            sourceDatabase = "PubMed"
        )
        val noisyAbstractOnlyStudy = ResearchArticle(
            articleKey = "pubmed_noise_diabetes_1",
            pmid = "39009999",
            title = "Type 2 Diabetes Mellitus SGLT2 Cardiovascular Outcomes",
            authors = "Jones K",
            journal = "Diabetes Care",
            publicationDate = "2025-01-18",
            abstractText = "Patients with concomitant chronic conditions including asthma were excluded from baseline subgroup enrollment.",
            keywords = listOf("Type 2 Diabetes", "SGLT2 Inhibitors", "Cardiology"),
            sourceDatabase = "PubMed"
        )
        val trueHeartFailureStudy = ResearchArticle(
            articleKey = "pubmed_hf_1",
            pmid = "39002233",
            title = "Acute Decompensated Heart Failure & Pulmonary Edema Diuretic Protocol",
            authors = "Miller P",
            journal = "JACC Heart Failure",
            publicationDate = "2025-03-20",
            abstractText = "Early intravenous furosemide and GDMT titration in HFrEF pulmonary congestion.",
            keywords = listOf("Heart Failure", "Pulmonary Edema", "HFrEF"),
            sourceDatabase = "PubMed"
        )

        val articlesPool = listOf(trueAsthmaStudy, noisyAbstractOnlyStudy, trueHeartFailureStudy)

        // 1. Asthma query (English & Arabic) rejects abstract-only noise & maps PFT/airway calculators
        val asthmaSnapshotEn = ClinicalZeroNoiseSearchEngine.searchDiscoverTabs(
            query = "asthma",
            nursingPlans = nursingPlans,
            clinicalPearls = pearls,
            respiratoryCapsules = capsules,
            researchArticles = articlesPool,
            calculators = calculators
        )
        assertEquals(listOf("pubmed_asthma_1"), asthmaSnapshotEn.researchArticles.map { it.articleKey })
        assertFalse(asthmaSnapshotEn.researchArticles.any { it.articleKey == "pubmed_noise_diabetes_1" })
        assertTrue(
            "Asthma should match PFT/airway calculators including Raw (airway_resistance)",
            asthmaSnapshotEn.calculators.any { it.definition.id == "airway_resistance" } &&
                asthmaSnapshotEn.calculators.any { it.definition.id in setOf("fev1_fvc", "bd_reversibility") }
        )

        val asthmaSnapshotAr = ClinicalZeroNoiseSearchEngine.searchDiscoverTabs(
            query = "الربو",
            nursingPlans = nursingPlans,
            clinicalPearls = pearls,
            respiratoryCapsules = capsules,
            researchArticles = articlesPool,
            calculators = calculators
        )
        assertEquals(listOf("pubmed_asthma_1"), asthmaSnapshotAr.researchArticles.map { it.articleKey })
        assertTrue(asthmaSnapshotAr.calculators.isNotEmpty())

        // 2. Heart Failure query matches Brunner ncp_hf, Davidson, Hemodynamic calculators, and HF article
        val hfSnapshot = ClinicalZeroNoiseSearchEngine.searchDiscoverTabs(
            query = "heart failure",
            nursingPlans = nursingPlans,
            clinicalPearls = pearls,
            respiratoryCapsules = capsules,
            researchArticles = articlesPool,
            calculators = calculators
        )
        assertTrue(hfSnapshot.nursingPlans.any { it.id == "ncp_hf" })
        assertTrue(hfSnapshot.referencePearls.any { it.id == "dav_heart_failure" })
        assertTrue(
            "Default References tab should not duplicate Brunner plans already in Nursing tab",
            hfSnapshot.referencePearls.none { it.sourceVault == com.example.domain.model.ClinicalVaultSource.BRUNNER_NURSING }
        )
        assertEquals(listOf("pubmed_hf_1"), hfSnapshot.researchArticles.map { it.articleKey })
        assertTrue(hfSnapshot.calculators.any { it.definition.id in setOf("map", "svr_calc", "stroke_vol") })

        // 3. Brunner coverage check: HF study is covered by ncp_hf, Asthma study is NOT covered -> eligible for AI Nursing Plan
        assertTrue(ClinicalZeroNoiseSearchEngine.hasMatchingBrunnerPlan(trueHeartFailureStudy, nursingPlans))
        assertFalse(ClinicalZeroNoiseSearchEngine.hasMatchingBrunnerPlan(trueAsthmaStudy, nursingPlans))
    }

    @Test
    fun inlineAiService_failoverAndArabicNursingPlanSynthesis_areDeterministicAndZeroHang() = runBlocking {
        val asthmaArticle = ResearchArticle(
            articleKey = "pubmed_asthma_2",
            pmid = "39123456",
            title = "Severe Asthma Exacerbation & Magnesium Sulfate IV Adjunct Therapy",
            authors = "Al-Qahwi A",
            journal = "Chest",
            publicationDate = "2026-01-05",
            abstractText = "Early bronchodilator therapy with SpO2 target 93-95% and magnesium sulfate 2 g IV infusion reduces intubation rate in severe asthma.",
            keywords = listOf("Asthma", "Bronchodilator", "Magnesium Sulfate"),
            sourceDatabase = "PubMed"
        )
        val target = InlineAiTarget.fromArticle(asthmaArticle)

        // Stage 1, 2, 3 all fail -> Stage 4 offline clinical engine succeeds immediately
        val offlineFallbackService = ClinicalInlineAiService(
            context = null,
            stage1Gemini = { _, _, _, _ -> Result.failure(IllegalStateException("Gemini unavailable")) },
            stage2Groq = { _, _ -> Result.failure(IllegalStateException("Groq unavailable")) },
            stage3OpenRouter = { _, _ -> Result.failure(IllegalStateException("OpenRouter unavailable")) }
        )

        val simplified = offlineFallbackService.runAction(target, InlineAiActionMode.SIMPLIFY, isArabic = true)
        assertEquals(InlineAiStage.LOCAL_ENGINE, simplified.stageUsed)
        assertTrue(simplified.isOfflineEngine)
        assertTrue(simplified.mainText.contains("SpO2") || simplified.mainText.contains("الربو") || simplified.mainText.contains("Asthma"))

        val warnings = offlineFallbackService.runAction(target, InlineAiActionMode.CRITICAL_WARNINGS, isArabic = true)
        assertEquals(InlineAiStage.LOCAL_ENGINE, warnings.stageUsed)
        assertTrue(warnings.mainText.isNotBlank())

        val nursingResponse = offlineFallbackService.runAction(target, InlineAiActionMode.ARABIC_NURSING_PLAN, isArabic = true)
        assertEquals(InlineAiStage.LOCAL_ENGINE, nursingResponse.stageUsed)
        val plan = nursingResponse.nursingPlan
        assertNotNull(plan)
        assertTrue(plan!!.assessmentItems.isNotEmpty())
        assertTrue(plan.interventionItems.isNotEmpty())
        assertTrue(plan.redFlagItems.isNotEmpty())
        assertTrue(nursingResponse.mainText.contains("التقييم التمريضي"))
        assertTrue(nursingResponse.mainText.contains("التدخلات التمريضية المباشرة"))
        assertTrue(nursingResponse.mainText.contains("علامات الخطر"))

        // Verify Stage 2 Groq failover when Gemini fails
        val groqFailoverService = ClinicalInlineAiService(
            context = null,
            stage1Gemini = { _, _, _, _ -> Result.failure(IllegalStateException("Gemini timeout")) },
            stage2Groq = { _, _ ->
                Result.success(
                    """
                    🔍 التقييم التمريضي (Assessment):
                    - مراقبة الجهد التنفسي وتشبع الأكسجين SpO2 كل 15 دقيقة.
                    💉 التدخلات التمريضية المباشرة (Nursing Interventions):
                    - تطبيق موسعات القصبات الاستنشاقية ومتابعة تسريب كبريتات المغنيسيوم الوريدي.
                    🚨 علامات الخطر والمراقبة السريرية (Red Flags):
                    - الصدر الصامت أو ارتفاع PaCO2 المفاجئ يستدعي التبليغ الفوري.
                    """.trimIndent()
                )
            }
        )
        val groqNursing = groqFailoverService.runAction(target, InlineAiActionMode.ARABIC_NURSING_PLAN, isArabic = true)
        assertEquals(InlineAiStage.GROQ, groqNursing.stageUsed)
        assertFalse(groqNursing.isOfflineEngine)
        val groqPlan = requireNotNull(groqNursing.nursingPlan)
        assertTrue(groqPlan.assessmentItems.first().contains("SpO2"))
        assertTrue(groqPlan.interventionItems.first().contains("القصبات"))
        assertTrue(groqPlan.redFlagItems.first().contains("PaCO2"))
    }

    @Test
    fun discoverScreen_rendersFourTabsZeroNoiseResearchAndInlineAiBottomSheet() {
        val asthmaStudy = ResearchArticle(
            articleKey = "pub_asthma_ui",
            pmid = "39551100",
            title = "Severe Asthma Biologic Management in ICU",
            authors = "Al-Anhar Pulmonary Team",
            journal = "AJRCCM",
            publicationDate = "2026-02-10",
            abstractText = "Clinical protocol for severe asthma exacerbation and SpO2 94% monitoring.",
            keywords = listOf("Asthma", "Biologics"),
            sourceDatabase = "PubMed"
        )
        val noiseStudy = ResearchArticle(
            articleKey = "pub_noise_ui",
            pmid = "39559999",
            title = "Orthopedic Knee Arthroplasty Rehabilitation",
            authors = "Orthopedics Group",
            journal = "JBJS",
            publicationDate = "2026-01-12",
            abstractText = "Baseline asthma history was recorded in 2% of knee replacement patients.",
            keywords = listOf("Orthopedics", "Arthroplasty"),
            sourceDatabase = "PubMed"
        )
        val heartFailureStudy = ResearchArticle(
            articleKey = "pub_hf_ui",
            pmid = "39552200",
            title = "Heart Failure Pulmonary Edema Diuretic Titration",
            authors = "Cardiology Team",
            journal = "European Heart Journal",
            publicationDate = "2026-02-01",
            abstractText = "Loop diuretic infusion in acute heart failure.",
            keywords = listOf("Heart Failure", "Pulmonary Edema"),
            sourceDatabase = "PubMed"
        )

        var filtersState by mutableStateOf(SearchFilters(query = "asthma"))
        val deterministicAiService = ClinicalInlineAiService(
            context = null,
            stage1Gemini = { _, _, _, _ -> Result.failure(IllegalStateException("Offline test")) },
            stage2Groq = { _, _ -> Result.failure(IllegalStateException("Offline test")) },
            stage3OpenRouter = { _, _ -> Result.failure(IllegalStateException("Offline test")) }
        )

        composeRule.setContent {
            CompositionLocalProvider(LocalAppStrings provides ArabicStrings) {
                AlAnharJournalTheme(themeMode = "light", isArabic = true) {
                    DiscoverScreen(
                        filters = filtersState,
                        resultsState = UiState.Success(listOf(asthmaStudy, noiseStudy, heartFailureStudy)),
                        currentPage = 0,
                        libraryItems = emptyList(),
                        scholarImportMessage = null,
                        onUpdateFilters = { transform -> filtersState = transform(filtersState) },
                        onSearch = {},
                        onNextPage = {},
                        onPreviousPage = {},
                        onOpenArticle = {},
                        onToggleBookmark = { _, _ -> },
                        onBuildGoogleScholarUrl = { "https://scholar.google.com/?q=$it" },
                        onImportScholarAlert = {},
                        onClearScholarMsg = {},
                        inlineAiService = deterministicAiService
                    )
                }
            }
        }

        composeRule.waitForIdle()

        // All 4 category tabs are rendered
        DiscoverResultTab.entries.forEach { tab ->
            composeRule.onNodeWithTag("discover_tab_${tab.name}").assertExists()
        }

        // Wait for async Dispatchers.Default zero-noise search to populate the visible tab count
        composeRule.waitUntil(timeoutMillis = 10_000L) {
            composeRule.onAllNodes(
                hasTestTag("discover_tab_RESEARCH_PUBMED") and
                    androidx.compose.ui.test.hasText("📰 الأبحاث الحديثة (PubMed) (1)")
            ).fetchSemanticsNodes().isNotEmpty()
        }

        // Default Research tab: scroll down LazyColumn -> Asthma study IS shown, noisy abstract-only knee study is NOT shown
        composeRule.onNode(
            hasScrollToNodeAction() and androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(
                androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange
            )
        ).performScrollToNode(hasTestTag("article_card_pub_asthma_ui"))
        composeRule.onNodeWithTag("article_card_pub_asthma_ui").assertExists()
        composeRule.onNodeWithTag("article_card_pub_noise_ui").assertDoesNotExist()

        // Asthma study lacks a pre-authored Brunner plan -> offers Arabic Nursing Plan button + Explain with AI
        composeRule.onNodeWithTag("inline_generate_nursing_plan_btn_pub_asthma_ui").performScrollTo().assertExists()
        composeRule.onNodeWithTag("inline_ai_explain_btn_pub_asthma_ui").performScrollTo().performClick()
        composeRule.waitForIdle()

        // BottomSheet opens with the lightweight clinical options + synthesized Stage 4 response
        composeRule.onNodeWithTag("inline_ai_bottom_sheet").assertIsDisplayed()
        composeRule.onNodeWithText("اشرح لي هذه النتيجة سريرياً وببساطة").assertExists()
        composeRule.onNodeWithText("لخص أهم التوصيات العملية والجرعات").assertExists()
        composeRule.onNodeWithTag("inline_ai_mode_SIMPLIFY").assertExists()
        composeRule.onNodeWithTag("inline_ai_mode_KEY_TAKEAWAYS").assertExists()
        composeRule.onNodeWithTag("inline_ai_mode_CRITICAL_WARNINGS").assertExists()
        composeRule.waitUntil(timeoutMillis = 10_000L) {
            composeRule.onAllNodes(hasTestTag("inline_ai_response_container"))
                .fetchSemanticsNodes().isNotEmpty()
        }

        // Switch to Arabic Nursing Plan mode inside sheet -> 3 structured nursing sections render
        composeRule.onNodeWithTag("inline_ai_mode_ARABIC_NURSING_PLAN").performClick()
        composeRule.waitUntil(timeoutMillis = 10_000L) {
            composeRule.onAllNodes(androidx.compose.ui.test.hasText("🔍 التقييم التمريضي (Assessment)"))
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("🔍 التقييم التمريضي (Assessment)").assertExists()
        composeRule.onNodeWithText("💉 التدخلات التمريضية المباشرة (Nursing Interventions)").assertExists()
        composeRule.onNodeWithText("🚨 علامات الخطر والمراقبة السريرية (Red Flags)").assertExists()

        composeRule.onNodeWithTag("inline_ai_close_btn").performClick()
        composeRule.waitForIdle()

        // Switch to Calculators tab for "asthma" -> PFT/airway calculator card renders & calculates
        composeRule.waitUntil(timeoutMillis = 10_000L) {
            composeRule.onAllNodes(
                hasTestTag("discover_tab_CALCULATORS") and
                    androidx.compose.ui.test.hasText("(0)", substring = true).not()
            ).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("discover_tab_CALCULATORS").performClick()
        composeRule.waitForIdle()
        composeRule.onNode(
            hasScrollToNodeAction() and androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(
                androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange
            )
        ).performScrollToNode(hasTestTag("discover_calc_card_fev1_fvc"))
        composeRule.onNodeWithTag("discover_calc_card_fev1_fvc").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("discover_calc_run_fev1_fvc").performScrollTo().performClick()
        composeRule.waitForIdle()

        // Update query to "heart failure" and switch to Nursing tab -> Brunner ncp_hf displays
        composeRule.onNodeWithTag("discover_search_input").performTextClearance()
        composeRule.onNodeWithTag("discover_search_input").performTextInput("heart failure")
        composeRule.waitUntil(timeoutMillis = 10_000L) {
            composeRule.onAllNodes(
                hasTestTag("discover_tab_NURSING_BRUNNER") and
                    androidx.compose.ui.test.hasText("(1)", substring = true)
            ).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("discover_tab_NURSING_BRUNNER").performClick()
        composeRule.waitForIdle()
        composeRule.onNode(
            hasScrollToNodeAction() and androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(
                androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange
            )
        ).performScrollToNode(hasTestTag("discover_ncp_card_ncp_hf"))
        composeRule.onNodeWithTag("discover_ncp_card_ncp_hf").assertExists()
    }
}
