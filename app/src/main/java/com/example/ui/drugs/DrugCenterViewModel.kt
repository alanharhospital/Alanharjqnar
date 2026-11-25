package com.example.ui.drugs

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.domain.drugs.DrugFilterCategory
import com.example.domain.drugs.DrugMonograph
import com.example.domain.drugs.DrugRegistryLoader
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class DrugCenterUiState(
    val allDrugs: List<DrugMonograph> = emptyList(),
    val filteredDrugs: List<DrugMonograph> = emptyList(),
    val searchQuery: String = "",
    val selectedCategory: DrugFilterCategory = DrugFilterCategory.ALL,
    val selectedPregnancyFilter: String? = null,
    val onlyHighAlert: Boolean = false,
    val onlyRenalAdjusted: Boolean = false,
    val selectedDrugForSheet: DrugMonograph? = null
)

class DrugCenterViewModel(
    appContext: Context
) : ViewModel() {

    private val _uiState = MutableStateFlow(DrugCenterUiState())
    val uiState: StateFlow<DrugCenterUiState> = _uiState.asStateFlow()

    init {
        val loaded = DrugRegistryLoader.loadFromAssets(appContext)
        _uiState.value = DrugCenterUiState(
            allDrugs = loaded,
            filteredDrugs = loaded
        )
    }

    fun onSearchQueryChange(newQuery: String) {
        _uiState.update { current ->
            current.copy(
                searchQuery = newQuery,
                filteredDrugs = computeFiltered(
                    allDrugs = current.allDrugs,
                    query = newQuery,
                    category = current.selectedCategory,
                    pregnancyFilter = current.selectedPregnancyFilter,
                    onlyHighAlert = current.onlyHighAlert,
                    onlyRenalAdjusted = current.onlyRenalAdjusted
                )
            )
        }
    }

    fun onCategorySelected(category: DrugFilterCategory) {
        _uiState.update { current ->
            current.copy(
                selectedCategory = category,
                filteredDrugs = computeFiltered(
                    allDrugs = current.allDrugs,
                    query = current.searchQuery,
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
        category: DrugFilterCategory,
        pregnancyFilter: String?,
        onlyHighAlert: Boolean,
        onlyRenalAdjusted: Boolean
    ): List<DrugMonograph> {
        val base = DrugRegistryLoader.searchAndFilter(
            drugs = allDrugs,
            query = query,
            category = category,
            pregnancyFilter = pregnancyFilter
        )
        return base.filter { drug ->
            val matchesHighAlert = !onlyHighAlert || !drug.blackBoxWarning.isNullOrBlank()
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
