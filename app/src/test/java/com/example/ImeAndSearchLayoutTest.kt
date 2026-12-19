package com.example

import android.view.inputmethod.EditorInfo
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import com.example.core.i18n.EnglishStrings
import com.example.core.i18n.LocalAppStrings
import com.example.domain.calculators.UnitSystem
import com.example.domain.model.ResearchArticle
import com.example.domain.model.SearchFilters
import com.example.domain.model.UiState
import com.example.ui.components.NO_EXTRACT_PRIVATE_IME_OPTION
import com.example.ui.components.applyNoExtractFlags
import com.example.ui.components.noExtractKeyboardOptions
import com.example.ui.screens.CalculatorsScreen
import com.example.ui.screens.DiscoverScreen
import com.example.ui.theme.AlAnharJournalTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ImeAndSearchLayoutTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun noExtractKeyboardOptions_setsFlagNoExtractUiAndPreservesImeAction() {
        val nextDecimal = noExtractKeyboardOptions(
            keyboardType = KeyboardType.Decimal,
            imeAction = ImeAction.Next
        )
        assertEquals(KeyboardType.Decimal, nextDecimal.keyboardType)
        assertEquals(ImeAction.Next, nextDecimal.imeAction)
        assertEquals(NO_EXTRACT_PRIVATE_IME_OPTION, nextDecimal.platformImeOptions?.privateImeOptions)

        val searchText = noExtractKeyboardOptions(
            keyboardType = KeyboardType.Text,
            imeAction = ImeAction.Search
        )
        assertEquals(ImeAction.Search, searchText.imeAction)
        assertEquals(NO_EXTRACT_PRIVATE_IME_OPTION, searchText.platformImeOptions?.privateImeOptions)
    }

    @Test
    fun applyNoExtractFlags_setsBothNoExtractAndNoFullscreenWhilePreservingImeAction() {
        val info = EditorInfo().apply {
            imeOptions = EditorInfo.IME_ACTION_NEXT
        }
        applyNoExtractFlags(info)

        assertTrue((info.imeOptions and EditorInfo.IME_FLAG_NO_EXTRACT_UI) != 0)
        assertTrue((info.imeOptions and EditorInfo.IME_FLAG_NO_FULLSCREEN) != 0)
        assertEquals(EditorInfo.IME_ACTION_NEXT, info.imeOptions and EditorInfo.IME_MASK_ACTION)
    }

    @Test
    fun calculatorsScreen_inlineAndWorkspaceInputsAcceptFocusAndComputeWithoutTakeover() {
        composeRule.setContent {
            CompositionLocalProvider(LocalAppStrings provides EnglishStrings) {
                AlAnharJournalTheme(themeMode = "light", isArabic = false) {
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
        composeRule.onNodeWithTag("calculators_search_input").assertIsDisplayed()
        composeRule.onNodeWithTag("inline_ref_calc_input_static_compliance_vt_ml")
            .performScrollTo()
            .assertIsDisplayed()

        // Verify inline Reference Vault input works seamlessly without full-screen takeover
        composeRule.onNodeWithTag("inline_ref_calc_input_static_compliance_vt_ml").performTextClearance()
        composeRule.onNodeWithTag("inline_ref_calc_input_static_compliance_vt_ml").performTextInput("600")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("inline_ref_calc_result_static_compliance", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()

        // Filter catalog using pinned search bar and open P/F ratio workspace calculator
        composeRule.onNodeWithTag("calculators_search_input").performTextInput("P/F")
        composeRule.waitForIdle()
        composeRule.onNode(
            hasScrollToNodeAction() and androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(
                androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange
            )
        ).performScrollToNode(hasTestTag("calc_card_pf_ratio"))
        composeRule.onNodeWithTag("calc_card_pf_ratio").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("calc_input_pao2").performScrollTo()
        composeRule.onNodeWithTag("calc_input_pao2").performTextClearance()
        composeRule.onNodeWithTag("calc_input_pao2").performTextInput("80")
        composeRule.onNodeWithTag("calc_input_fio2").performScrollTo()
        composeRule.onNodeWithTag("calc_input_fio2").performTextClearance()
        composeRule.onNodeWithTag("calc_input_fio2").performTextInput("0.4")
        composeRule.onNodeWithTag("calc_calculate_btn").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("calc_result_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("200.0").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun discoverScreen_searchBarRemainsPinnedAtTopAndAcceptsFocusAboveInlineResults() {
        val sampleArticles = (1..10).map { idx ->
            ResearchArticle(
                articleKey = "art_$idx",
                title = "Clinical Trial $idx on Sepsis and Ventilation",
                authors = "Clinician $idx",
                journal = "Journal of Critical Care",
                publicationDate = "2025-02-0$idx",
                abstractText = "Prospective evaluation of respiratory mechanics $idx.",
                doi = "10.1000/test.$idx"
            )
        }
        var filtersState by mutableStateOf(SearchFilters(query = ""))

        composeRule.setContent {
            CompositionLocalProvider(LocalAppStrings provides EnglishStrings) {
                AlAnharJournalTheme(themeMode = "light", isArabic = false) {
                    DiscoverScreen(
                        filters = filtersState,
                        resultsState = UiState.Success(sampleArticles),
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
                        onClearScholarMsg = {}
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("discover_search_input").assertIsDisplayed()
        composeRule.onNodeWithTag("discover_search_input").performTextInput("sepsis")
        composeRule.waitForIdle()

        // Search bar remains pinned and visible at top even after typing and displaying results
        composeRule.onNodeWithTag("discover_search_input").assertIsDisplayed()
        composeRule.onNodeWithTag("discover_run_search_button").assertIsDisplayed()
        assertEquals("sepsis", filtersState.query)
    }
}
