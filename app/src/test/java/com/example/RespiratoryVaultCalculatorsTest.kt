package com.example

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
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
import androidx.compose.ui.text.input.ImeAction
import com.example.core.i18n.ArabicStrings
import com.example.core.i18n.LocalAppStrings
import com.example.data.repository.RespiratoryVaultRepository
import com.example.domain.calculators.CalculatorEvaluation
import com.example.domain.calculators.MedicalCalculatorRegistry
import com.example.domain.calculators.RespiratoryVaultCalculators
import com.example.domain.calculators.RespiratoryVaultCategory
import com.example.domain.calculators.UnitSystem
import com.example.ui.screens.CalculatorsScreen
import com.example.ui.theme.AlAnharJournalTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RespiratoryVaultCalculatorsTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun respiratoryVaultJson_parsesAll88CalculatorsAcross8Categories() = runBlocking {
        val entries = RespiratoryVaultRepository.loadRawVaultEntries(null)
        assertEquals(88, entries.size)
        val categoriesPresent = entries.mapNotNull { RespiratoryVaultCategory.fromKey(it.category) }.toSet()
        assertEquals(RespiratoryVaultCategory.entries.toSet(), categoriesPresent)
    }

    @Test
    fun unifiedCatalog_deduplicatesInPlaceWithZeroDuplicatesAnd108Tools() = runBlocking {
        val unified = RespiratoryVaultRepository.loadUnifiedCatalog(null)
        assertEquals(
            MedicalCalculatorRegistry.allCalculators.size + RespiratoryVaultCalculators.newDefinitions.size,
            unified.size
        )
        assertEquals(108, unified.size)
        assertEquals(unified.size, unified.map { it.definition.id }.distinct().size)

        val summary = RespiratoryVaultRepository.getSummarySnapshot()
        assertEquals(88, summary.totalRawCount)
        assertEquals(37, summary.deduplicatedExistingCount)
        assertEquals(51, summary.newlyAddedCount)

        listOf("pf_ratio", "driving_pressure", "anion_gap", "map", "static_compliance", "rsbi").forEach { id ->
            val matching = unified.filter { it.definition.id == id }
            assertEquals("Expected single deduplicated entry for $id", 1, matching.size)
            assertTrue(
                "Expected enriched clinicalImportanceAr for $id",
                matching.first().clinicalImportanceAr.isNotBlank()
            )
            assertTrue(
                "Expected non-blank normal range for $id",
                matching.first().normalRangeAr.isNotBlank()
            )
        }
    }

    @Test
    fun allNewCalculators_evaluateAccuratelyAcrossAll8Categories() {
        fun evalOk(id: String, inputs: Map<String, String>) =
            RespiratoryVaultRepository.evaluateAny(id, inputs, UnitSystem.CONVENTIONAL).also {
                assertTrue("Expected Success for $id, got $it", it is CalculatorEvaluation.Success)
            } as CalculatorEvaluation.Success

        // VENT_MECH
        assertEquals("4.0", evalOk("auto_peep", mapOf("total_peep" to "12", "set_peep" to "8")).result.primaryValueFormatted)
        assertEquals("40.0", evalOk("elastance", mapOf("pplat" to "26", "peep" to "10", "vt_l" to "0.4")).result.primaryValueFormatted)
        assertEquals("13.0", evalOk("peak_plat_diff", mapOf("ppeak" to "35", "pplat" to "22")).result.primaryValueFormatted)

        // OXYGENATION
        assertEquals("0.80", evalOk("a_a_ratio", mapOf("pao2" to "80", "cap_pao2" to "100")).result.primaryValueFormatted)
        assertEquals("10.0", evalOk("osi_noninvasive", mapOf("mpaw" to "15", "fio2" to "0.6", "spo2" to "90")).result.primaryValueFormatted)

        // ABG_VENT
        assertEquals("0.40", evalOk("vd_vt", mapOf("paco2" to "50", "petco2" to "30")).result.primaryValueFormatted)
        assertEquals("26.0", evalOk("acute_resp_comp", mapOf("paco2" to "60")).result.primaryValueFormatted)
        assertEquals("7.460", evalOk("abg_temp_corr", mapOf("ph_37" to "7.40", "paco2_37" to "40", "temp_c" to "33")).result.primaryValueFormatted)

        // HEMODYNAMICS
        assertEquals("960", evalOk("svr_calc", mapOf("map" to "70", "cvp" to "10", "co" to "5")).result.primaryValueFormatted)
        assertEquals("320", evalOk("pvr_calc", mapOf("mpap" to "30", "pcwp" to "10", "co" to "5")).result.primaryValueFormatted)
        assertEquals("62.5", evalOk("stroke_vol", mapOf("co" to "5.0", "hr" to "80")).result.primaryValueFormatted)

        // WEANING
        assertEquals("150", evalOk("cuff_leak", mapOf("insp_vt" to "500", "exp_vt" to "350")).result.primaryValueFormatted)
        assertEquals("45.0", evalOk("crop_score", mapOf("cstat" to "40", "mip_mag" to "30", "pao2" to "90", "cap_pao2" to "120", "rr" to "20")).result.primaryValueFormatted)

        // PFT
        assertEquals("60.0", evalOk("fev1_fvc", mapOf("fev1" to "2.4", "fvc" to "4.0")).result.primaryValueFormatted)
        assertEquals("20.0", evalOk("bd_reversibility", mapOf("pre_l" to "2.0", "post_l" to "2.4")).result.primaryValueFormatted)

        // NEO_PED
        assertEquals("9.0", evalOk("neo_ett_depth", mapOf("weight_kg" to "3.0")).result.primaryValueFormatted)
        assertEquals("10", evalOk("apgar_newborn", mapOf("appearance" to "2", "pulse" to "2", "grimace" to "2", "activity" to "2", "respiration" to "2")).result.primaryValueFormatted)
        assertEquals("250.0", evalOk("hfov_dco2", mapOf("freq_hz" to "10", "vt_hf_ml" to "5")).result.primaryValueFormatted)

        // O2_EQUIP
        assertEquals("1720", evalOk("liquid_o2_dur", mapOf("weight_lbs" to "10", "flow" to "2")).result.primaryValueFormatted)
        assertEquals("1000.0", evalOk("boyles_law", mapOf("p1" to "760", "v1" to "500", "p2" to "380")).result.primaryValueFormatted)
        assertEquals("16.0×", evalOk("poiseuille_law", mapOf("r1" to "4.0", "r2" to "2.0")).result.primaryValueFormatted)

        // Validation guards
        assertTrue(
            RespiratoryVaultRepository.evaluateAny(
                "elastance",
                mapOf("pplat" to "10", "peep" to "12", "vt_l" to "0.5"),
                UnitSystem.CONVENTIONAL
            ) is CalculatorEvaluation.ValidationError
        )
        assertTrue(
            RespiratoryVaultRepository.evaluateAny(
                "fev1_fvc",
                mapOf("fev1" to "5.0", "fvc" to "3.0"),
                UnitSystem.CONVENTIONAL
            ) is CalculatorEvaluation.ValidationError
        )
    }

    @Test
    fun calculatorsScreen_supports8RespiratoryCategoryChips_collapsibleCard_andImeDoneOnLastField() {
        composeRule.setContent {
            CompositionLocalProvider(LocalAppStrings provides ArabicStrings) {
                AlAnharJournalTheme(themeMode = "light", isArabic = true) {
                    CalculatorsScreen(
                        unitSystemName = UnitSystem.CONVENTIONAL.name,
                        favoriteIds = emptySet(),
                        history = emptyList(),
                        onBack = {},
                        onSetUnitSystem = {},
                        onToggleFavorite = {},
                        onRecordHistory = {},
                        onClearHistory = {}
                    )
                }
            }
        }

        composeRule.waitForIdle()
        // Verify all 8 category chips exist inside the scrollable chip row
        val horizontalRowMatcher = hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(
            androidx.compose.ui.semantics.SemanticsProperties.HorizontalScrollAxisRange
        )
        RespiratoryVaultCategory.entries.forEach { cat ->
            composeRule.onNode(horizontalRowMatcher).performScrollToNode(hasTestTag("resp_cat_chip_${cat.key}"))
            composeRule.onNodeWithTag("resp_cat_chip_${cat.key}").assertIsDisplayed()
        }

        // Filter to Hemodynamics and expand SVR collapsible card
        composeRule.onNode(horizontalRowMatcher).performScrollToNode(hasTestTag("resp_cat_chip_HEMODYNAMICS"))
        composeRule.onNodeWithTag("resp_cat_chip_HEMODYNAMICS").performClick()
        composeRule.waitForIdle()

        val verticalListMatcher = hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(
            androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange
        )
        composeRule.onNode(verticalListMatcher).performScrollToNode(hasTestTag("calc_card_svr_calc"))
        composeRule.onNodeWithTag("calc_card_svr_calc").performClick()
        composeRule.waitForIdle()

        // Non-last input has ImeAction.Next; last input has ImeAction.Done
        composeRule.onNodeWithTag("calc_input_map")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ImeAction, ImeAction.Next))
        composeRule.onNodeWithTag("calc_input_co")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ImeAction, ImeAction.Done))

        composeRule.onNodeWithTag("calc_input_map").performScrollTo().performTextClearance()
        composeRule.onNodeWithTag("calc_input_map").performTextInput("70")
        composeRule.onNodeWithTag("calc_input_cvp").performScrollTo().performTextClearance()
        composeRule.onNodeWithTag("calc_input_cvp").performTextInput("10")
        composeRule.onNodeWithTag("calc_input_co").performScrollTo().performTextClearance()
        composeRule.onNodeWithTag("calc_input_co").performTextInput("5")
        composeRule.onNodeWithTag("calc_calculate_btn").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("calc_result_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("960").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("calc_clinical_importance_svr_calc").performScrollTo().assertIsDisplayed()
    }
}
