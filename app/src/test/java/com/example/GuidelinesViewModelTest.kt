package com.example

import android.content.SharedPreferences
import com.example.data.local.GuidelinesFollowStore
import com.example.domain.registry.AccessCode
import com.example.domain.registry.SourceRegistryLoader
import com.example.ui.guidelines.GuidelinesRegistryViewModel
import com.example.ui.guidelines.RegistryFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class GuidelinesViewModelTest {

    private class InMemorySharedPreferences : SharedPreferences {
        private val data = LinkedHashMap<String, Any?>()

        override fun getAll(): MutableMap<String, *> = LinkedHashMap(data)

        override fun getString(key: String?, defValue: String?): String? =
            (data[key] as? String) ?: defValue

        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            (data[key] as? Set<String>)?.toMutableSet() ?: defValues

        override fun getInt(key: String?, defValue: Int): Int =
            (data[key] as? Int) ?: defValue

        override fun getLong(key: String?, defValue: Long): Long =
            (data[key] as? Long) ?: defValue

        override fun getFloat(key: String?, defValue: Float): Float =
            (data[key] as? Float) ?: defValue

        override fun getBoolean(key: String?, defValue: Boolean): Boolean =
            (data[key] as? Boolean) ?: defValue

        override fun contains(key: String?): Boolean = data.containsKey(key)

        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val staged = LinkedHashMap<String, Any?>()
            private val removals = LinkedHashSet<String>()
            private var clearAll = false

            override fun putString(key: String, value: String?): SharedPreferences.Editor = apply {
                staged[key] = value
            }

            override fun putStringSet(key: String, values: MutableSet<String>?): SharedPreferences.Editor = apply {
                staged[key] = values?.toSet()
            }

            override fun putInt(key: String, value: Int): SharedPreferences.Editor = apply {
                staged[key] = value
            }

            override fun putLong(key: String, value: Long): SharedPreferences.Editor = apply {
                staged[key] = value
            }

            override fun putFloat(key: String, value: Float): SharedPreferences.Editor = apply {
                staged[key] = value
            }

            override fun putBoolean(key: String, value: Boolean): SharedPreferences.Editor = apply {
                staged[key] = value
            }

            override fun remove(key: String): SharedPreferences.Editor = apply {
                removals.add(key)
            }

            override fun clear(): SharedPreferences.Editor = apply {
                clearAll = true
            }

            override fun commit(): Boolean {
                apply()
                return true
            }

            override fun apply() {
                if (clearAll) data.clear()
                removals.forEach { data.remove(it) }
                staged.forEach { (k, v) ->
                    if (v == null) data.remove(k) else data[k] = v
                }
            }
        }

        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) = Unit

        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) = Unit
    }

    private fun readAssetFile(name: String): String {
        val candidates = listOf(
            File("src/main/assets/$name"),
            File("app/src/main/assets/$name")
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Could not locate $name from ${File(".").absolutePath}")
        return file.readText(Charsets.UTF_8)
    }

    private fun createRealViewModel(
        followStore: GuidelinesFollowStore? = null
    ): GuidelinesRegistryViewModel {
        return GuidelinesRegistryViewModel(
            loader = { SourceRegistryLoader.parseJson(readAssetFile("source_registry.json")) },
            asyncDispatcher = null,
            followStore = followStore,
            liveSearchDebounceMs = 0L
        )
    }

    @Test
    fun initialState_loadsAllRecordsAndDynamicCounts() {
        val vm = createRealViewModel()
        val state = vm.uiState.value

        assertFalse(state.isLoading)
        assertNull(state.errorMessage)
        assertEquals(228, state.totalCount)
        assertEquals(228, state.shownCount)
        assertEquals(228, state.filteredRecords.size)
        assertEquals(RegistryFilter.ALL, state.selectedFilter)
        assertEquals(228, state.filterCounts[RegistryFilter.ALL])
        assertEquals(0, state.filterCounts[RegistryFilter.FOLLOWED])
        assertEquals(3, state.filterCounts[RegistryFilter.REPORTED_2026])
        assertEquals(100, state.filterCounts[RegistryFilter.MIXED])
        assertEquals(35, state.filterCounts[RegistryFilter.SUBSCRIPTION])
    }

    @Test
    fun selectFilter_filtersEachCategoryCorrectly() {
        val vm = createRealViewModel()

        vm.selectFilter(RegistryFilter.OPEN_ACCESS)
        val oaState = vm.uiState.value
        assertTrue(oaState.filteredRecords.isNotEmpty())
        assertTrue(
            oaState.filteredRecords.all {
                AccessCode.OA in it.accessCodes || AccessCode.FT in it.accessCodes
            }
        )
        assertEquals(oaState.filteredRecords.size, oaState.shownCount)
        assertEquals(228, oaState.totalCount)

        vm.selectFilter(RegistryFilter.MIXED)
        val mixState = vm.uiState.value
        assertEquals(100, mixState.shownCount)
        assertTrue(mixState.filteredRecords.all { AccessCode.MIX in it.accessCodes })

        vm.selectFilter(RegistryFilter.SUBSCRIPTION)
        val subState = vm.uiState.value
        assertEquals(35, subState.shownCount)
        assertTrue(subState.filteredRecords.all { AccessCode.SUB in it.accessCodes })

        vm.selectFilter(RegistryFilter.REPORTED_2026)
        val repState = vm.uiState.value
        assertEquals(3, repState.shownCount)
        assertEquals(
            listOf("ANH-0022", "ANH-0032", "ANH-0034"),
            repState.filteredRecords.map { it.id }.sorted()
        )
    }

    @Test
    fun updateQuery_andCombinedFilter_ranksAndFiltersReactively() {
        val vm = createRealViewModel()

        // Search by ID
        vm.updateQuery("ANH-0001")
        assertEquals("ANH-0001", vm.uiState.value.filteredRecords.first().id)

        // Search by acronym SCCM while on ALL
        vm.updateQuery("SCCM")
        assertTrue(vm.uiState.value.filteredRecords.any { it.id == "ANH-0020" })
        assertEquals("ANH-0020", vm.uiState.value.filteredRecords.first().id)

        // Combine SCCM query with REPORTED_2026 filter -> narrows to ANH-0022 (www.sccm.org)
        vm.selectFilter(RegistryFilter.REPORTED_2026)
        assertEquals(listOf("ANH-0022"), vm.uiState.value.filteredRecords.map { it.id })

        // Reset restores all records
        vm.clearFilters()
        assertEquals("", vm.uiState.value.query)
        assertEquals(RegistryFilter.ALL, vm.uiState.value.selectedFilter)
        assertEquals(228, vm.uiState.value.shownCount)
    }

    @Test
    fun unlimitedFollowing_storesOver25SourceIdsWithoutCap() {
        val prefs = InMemorySharedPreferences()
        val followStore = GuidelinesFollowStore(prefs)
        val vm = createRealViewModel(followStore = followStore)

        // Follow 28 distinct registry source IDs (> 25, proving no 20-item cap)
        val sampleIds = vm.uiState.value.allRecords.take(28).map { it.id }
        assertEquals(28, sampleIds.size)
        sampleIds.forEach { vm.onToggleFollow(it) }

        assertEquals(28, vm.uiState.value.followedIds.size)
        assertEquals(28, followStore.followedSourceIds.value.size)
        assertEquals(28, vm.uiState.value.filterCounts[RegistryFilter.FOLLOWED])

        // Filter by FOLLOWED shows exact 28 sources
        vm.selectFilter(RegistryFilter.FOLLOWED)
        assertEquals(28, vm.uiState.value.shownCount)

        // Unfollow one source updates filter count & filtered list reactively
        vm.onToggleFollow(sampleIds.first())
        assertEquals(27, vm.uiState.value.followedIds.size)
        assertEquals(27, vm.uiState.value.shownCount)
    }
}
