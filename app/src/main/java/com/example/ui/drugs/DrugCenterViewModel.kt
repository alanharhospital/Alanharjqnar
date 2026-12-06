package com.example.ui.drugs

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.domain.drugs.DrugFilterCategory
import com.example.domain.drugs.DrugMonograph
import com.example.domain.drugs.DrugRegistryLoader
import com.example.domain.drugs.ReferenceDrugVaultLoader
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DrugCenterUiState(
    val allDrugs: List<DrugMonograph> = emptyList(),
    val filteredDrugs: List<DrugMonograph> = emptyList(),
    val searchQuery: String = "",
    val selectedPrimarySection: String = "ALL",
    val selectedIcuSubcategory: String? = null,
    val selectedCategory: DrugFilterCategory = DrugFilterCategory.ALL,
    val selectedPregnancyFilter: String? = null,
    val onlyHighAlert: Boolean = false,
    val onlyRenalAdjusted: Boolean = false,
    val selectedDrugForSheet: DrugMonograph? = null
)

class DrugCenterViewModel(
    appContext: Context
) : ViewModel() {

    companion object {
        val PRIMARY_SECTIONS = listOf(
            "ALL",
            "ICU_CRITICAL_CARE",
            "ANTIMICROBIALS",
            "GENERAL_WARD"
        )

        val ICU_SUBCATEGORIES = listOf(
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
            "PPIS_GI_PROTECTION",
            "ANTIDOTES_REVERSAL"
        )
    }

    private val _uiState = MutableStateFlow(DrugCenterUiState())
    val uiState: StateFlow<DrugCenterUiState> = _uiState.asStateFlow()

    init {
        val loaded = DrugRegistryLoader.loadFromAssets(appContext)
        _uiState.value = DrugCenterUiState(
            allDrugs = loaded,
            filteredDrugs = loaded
        )
        viewModelScope.launch {
            val unified = ReferenceDrugVaultLoader.loadUnifiedDrugVaultOnIo(appContext)
            if (unified.isNotEmpty()) {
                _uiState.update { current ->
                    current.copy(
                        allDrugs = unified,
                        filteredDrugs = computeFiltered(
                            allDrugs = unified,
                            query = current.searchQuery,
                            primarySection = current.selectedPrimarySection,
                            icuSubcategory = current.selectedIcuSubcategory,
                            category = current.selectedCategory,
                            pregnancyFilter = current.selectedPregnancyFilter,
                            onlyHighAlert = current.onlyHighAlert,
                            onlyRenalAdjusted = current.onlyRenalAdjusted
                        )
                    )
                }
            }
        }
    }

    fun onSearchQueryChange(newQuery: String) {
        _uiState.update { current ->
            current.copy(
                searchQuery = newQuery,
                filteredDrugs = computeFiltered(
                    allDrugs = current.allDrugs,
                    query = newQuery,
                    primarySection = current.selectedPrimarySection,
                    icuSubcategory = current.selectedIcuSubcategory,
                    category = current.selectedCategory,
                    pregnancyFilter = current.selectedPregnancyFilter,
                    onlyHighAlert = current.onlyHighAlert,
                    onlyRenalAdjusted = current.onlyRenalAdjusted
                )
            )
        }
    }

    fun onPrimarySectionSelected(sectionCode: String) {
        _uiState.update { current ->
            val normalizedSection = sectionCode.trim().uppercase().ifEmpty { "ALL" }
            val nextIcuSub = if (normalizedSection == "ICU_CRITICAL_CARE") {
                current.selectedIcuSubcategory
            } else {
                null
            }
            val syncedCategory = when (normalizedSection) {
                "ICU_CRITICAL_CARE" -> DrugFilterCategory.EMERGENCY_ICU
                "ANTIMICROBIALS" -> DrugFilterCategory.ANTIBIOTICS
                else -> DrugFilterCategory.ALL
            }
            current.copy(
                selectedPrimarySection = normalizedSection,
                selectedIcuSubcategory = nextIcuSub,
                selectedCategory = syncedCategory,
                filteredDrugs = computeFiltered(
                    allDrugs = current.allDrugs,
                    query = current.searchQuery,
                    primarySection = normalizedSection,
                    icuSubcategory = nextIcuSub,
                    category = syncedCategory,
                    pregnancyFilter = current.selectedPregnancyFilter,
                    onlyHighAlert = current.onlyHighAlert,
                    onlyRenalAdjusted = current.onlyRenalAdjusted
                )
            )
        }
    }

    fun onIcuSubcategorySelected(subcategoryCode: String?) {
        _uiState.update { current ->
            val nextSub = if (current.selectedIcuSubcategory == subcategoryCode) null else subcategoryCode
            val nextPrimarySection = if (nextSub != null) "ICU_CRITICAL_CARE" else current.selectedPrimarySection
            val nextCategory = if (nextPrimarySection == "ICU_CRITICAL_CARE") {
                DrugFilterCategory.EMERGENCY_ICU
            } else {
                current.selectedCategory
            }
            current.copy(
                selectedPrimarySection = nextPrimarySection,
                selectedIcuSubcategory = nextSub,
                selectedCategory = nextCategory,
                filteredDrugs = computeFiltered(
                    allDrugs = current.allDrugs,
                    query = current.searchQuery,
                    primarySection = nextPrimarySection,
                    icuSubcategory = nextSub,
                    category = nextCategory,
                    pregnancyFilter = current.selectedPregnancyFilter,
                    onlyHighAlert = current.onlyHighAlert,
                    onlyRenalAdjusted = current.onlyRenalAdjusted
                )
            )
        }
    }

    fun onCategorySelected(category: DrugFilterCategory) {
        _uiState.update { current ->
            val mappedSection = when (category) {
                DrugFilterCategory.EMERGENCY_ICU -> "ICU_CRITICAL_CARE"
                DrugFilterCategory.ANTIBIOTICS -> "ANTIMICROBIALS"
                else -> "ALL"
            }
            val nextIcuSub = if (mappedSection == "ICU_CRITICAL_CARE") current.selectedIcuSubcategory else null
            current.copy(
                selectedPrimarySection = mappedSection,
                selectedIcuSubcategory = nextIcuSub,
                selectedCategory = category,
                filteredDrugs = computeFiltered(
                    allDrugs = current.allDrugs,
                    query = current.searchQuery,
                    primarySection = mappedSection,
                    icuSubcategory = nextIcuSub,
                    category = category,
                    pregnancyFilter = current.selectedPregnancyFilter,
                    onlyHighAlert = current.onlyHighAlert,
                    onlyRenalAdjusted = current.onlyRenalAdjusted
                )
            )
        }
    }

    fun togglePregnancyFilter(categoryCode: String?) {
        _uiState.update { current ->
            val nextFilter = if (current.selectedPregnancyFilter == categoryCode) null else categoryCode
            current.copy(
                selectedPregnancyFilter = nextFilter,
                filteredDrugs = computeFiltered(
                    allDrugs = current.allDrugs,
                    query = current.searchQuery,
                    primarySection = current.selectedPrimarySection,
                    icuSubcategory = current.selectedIcuSubcategory,
                    category = current.selectedCategory,
                    pregnancyFilter = nextFilter,
                    onlyHighAlert = current.onlyHighAlert,
                    onlyRenalAdjusted = current.onlyRenalAdjusted
                )
            )
        }
    }

    fun toggleHighAlertFilter() {
        _uiState.update { current ->
            val nextHighAlert = !current.onlyHighAlert
            current.copy(
                onlyHighAlert = nextHighAlert,
                filteredDrugs = computeFiltered(
                    allDrugs = current.allDrugs,
                    query = current.searchQuery,
                    primarySection = current.selectedPrimarySection,
                    icuSubcategory = current.selectedIcuSubcategory,
                    category = current.selectedCategory,
                    pregnancyFilter = current.selectedPregnancyFilter,
                    onlyHighAlert = nextHighAlert,
                    onlyRenalAdjusted = current.onlyRenalAdjusted
                )
            )
        }
    }

    fun toggleRenalFilter() {
        _uiState.update { current ->
            val nextRenal = !current.onlyRenalAdjusted
            current.copy(
                onlyRenalAdjusted = nextRenal,
                filteredDrugs = computeFiltered(
                    allDrugs = current.allDrugs,
                    query = current.searchQuery,
                    primarySection = current.selectedPrimarySection,
                    icuSubcategory = current.selectedIcuSubcategory,
                    category = current.selectedCategory,
                    pregnancyFilter = current.selectedPregnancyFilter,
                    onlyHighAlert = current.onlyHighAlert,
                    onlyRenalAdjusted = nextRenal
                )
            )
        }
    }

    fun openDrugMonograph(drug: DrugMonograph) {
        _uiState.update { it.copy(selectedDrugForSheet = drug) }
    }

    fun closeDrugMonograph() {
        _uiState.update { it.copy(selectedDrugForSheet = null) }
    }

    private fun computeFiltered(
        allDrugs: List<DrugMonograph>,
        query: String,
        primarySection: String,
        icuSubcategory: String?,
        category: DrugFilterCategory,
        pregnancyFilter: String?,
        onlyHighAlert: Boolean,
        onlyRenalAdjusted: Boolean
    ): List<DrugMonograph> {
        val sectionFilter = primarySection.takeIf { it.isNotBlank() && it != "ALL" }
        val base = DrugRegistryLoader.searchAndFilter(
            drugs = allDrugs,
            query = query,
            category = if (sectionFilter != null) DrugFilterCategory.ALL else category,
            pregnancyFilter = pregnancyFilter,
            primarySectionFilter = sectionFilter,
            icuSubcategoryFilter = icuSubcategory
        )
        return base.filter { drug ->
            val matchesHighAlert = !onlyHighAlert || drug.isHighAlert
            val matchesRenal = !onlyRenalAdjusted || drug.hasRenalWarning
            matchesHighAlert && matchesRenal
        }
    }

    class Factory(private val context: Context) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return DrugCenterViewModel(context.applicationContext) as T
        }
    }
}
