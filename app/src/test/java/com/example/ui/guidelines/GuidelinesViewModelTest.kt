package com.example.ui.guidelines

import android.content.SharedPreferences
import com.example.data.local.GuidelinesFollowStore
import com.example.domain.registry.AccessCode
import com.example.domain.registry.SourceRegistryCounts
import com.example.domain.registry.SourceRegistryLoadResult
import com.example.domain.registry.SourceRegistryLoader
import com.example.domain.registry.SourceRegistryRecord
import com.example.domain.registry.SourceUsePolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class GuidelinesViewModelTest {

    private class InMemorySharedPreferences : SharedPreferences {
        private val data = LinkedHashMap<String, Any?>()

        @Synchronized
        override fun getAll(): MutableMap<String, *> = LinkedHashMap(data)

        @Synchronized
        override fun getString(key: String?, defValue: String?): String? =
            (data[key] as? String) ?: defValue

        @Synchronized
        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? {
            val stored = data[key] as? Set<String>
            return stored?.let { LinkedHashSet(it) } ?: defValues?.let { LinkedHashSet(it) }
        }

        @Synchronized
        override fun getInt(key: String?, defValue: Int): Int = (data[key] as? Int) ?: defValue

        @Synchronized
        override fun getLong(key: String?, defValue: Long): Long = (data[key] as? Long) ?: defValue

        @Synchronized
        override fun getFloat(key: String?, defValue: Float): Float = (data[key] as? Float) ?: defValue

        @Synchronized
        override fun getBoolean(key: String?, defValue: Boolean): Boolean =
            (data[key] as? Boolean) ?: defValue

        @Synchronized
        override fun contains(key: String?): Boolean = data.containsKey(key)

        override fun edit(): SharedPreferences.Editor = InMemoryEditor()

        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) {}

        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) {}

        private inner class InMemoryEditor : SharedPreferences.Editor {
            private val pending = LinkedHashMap<String, Any?>()
            private val removals = LinkedHashSet<String>()
            private var clearRequested = false

            override fun putString(key: String?, value: String?): SharedPreferences.Editor = apply {
                if (key != null) { removals.remove(key); pending[key] = value }
            }

            override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor = apply {
                if (key != null) {
                    removals.remove(key)
                    pending[key] = values?.let { LinkedHashSet(it) }
                }
            }

            override fun putInt(key: String?, value: Int): SharedPreferences.Editor = apply {
                if (key != null) { removals.remove(key); pending[key] = value }
            }

            override fun putLong(key: String?, value: Long): SharedPreferences.Editor = apply {
                if (key != null) { removals.remove(key); pending[key] = value }
            }

            override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = apply {
                if (key != null) { removals.remove(key); pending[key] = value }
            }

            override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = apply {
                if (key != null) { removals.remove(key); pending[key] = value }
            }

            override fun remove(key: String?): SharedPreferences.Editor = apply {
                if (key != null) { pending.remove(key); removals.add(key) }
            }

            override fun clear(): SharedPreferences.Editor = apply {
                clearRequested = true
                pending.clear()
                removals.clear()
            }

            override fun commit(): Boolean {
                apply()
                return true
            }

            override fun apply() {
                synchronized(this@InMemorySharedPreferences) {
                    if (clearRequested) data.clear()
                    removals.forEach { data.remove(it) }
                    pending.forEach { (k, v) ->
                        if (v == null) data.remove(k) else data[k] = v
                    }
                }
            }
        }
    }

    private fun readRegistryJson(): String {
        val candidates = listOf(
            File("src/main/assets/source_registry.json"),
            File("app/src/main/assets/source_registry.json")
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Could not locate source_registry.json from ${File(".").absolutePath}")
        return file.readText(Charsets.UTF_8)
    }

    private fun createRealViewModel(
        prefs: InMemorySharedPreferences = InMemorySharedPreferences()
    ): GuidelinesRegistryViewModel {
        val store = GuidelinesFollowStore(prefs)
        return GuidelinesRegistryViewModel(
            loader = { SourceRegistryLoader.parseJson(readRegistryJson()) },
            asyncDispatcher = null,
            followStore = store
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
        assertEquals(RegistryFilter.ALL, state.selectedFilter)
        assertEquals(228, state.filterCounts[RegistryFilter.ALL])
        assertEquals(0, state.filterCounts[RegistryFilter.FOLLOWED])
        assertTrue((state.filterCounts[RegistryFilter.FULL_TEXT] ?: 0) > 0)
        assertEquals(100, state.filterCounts[RegistryFilter.MIXED])
        assertEquals(35, state.filterCounts[RegistryFilter.SUBSCRIPTION])
        assertEquals(3, state.filterCounts[RegistryFilter.REPORTED_2026])
    }

    @Test
    fun fullTextFilter_matchesFtAccessCodeAndFullTextDescription() {
        val vm = createRealViewModel()
        vm.selectFilter(RegistryFilter.FULL_TEXT)
        val ftState = vm.uiState.value

        assertTrue(ftState.filteredRecords.isNotEmpty())
        assertTrue(
            ftState.filteredRecords.all {
                AccessCode.FT in it.accessCodes ||
                    (it.accessRaw?.contains("Full", ignoreCase = true) == true)
            }
        )

        val syntheticRecords = listOf(
            SourceRegistryRecord(
                id = "ANH-9001",
                nameEn = "Full Text Raw Description Org",
                accessRaw = "Full text open archive",
                accessCodes = emptyList()
            ),
            SourceRegistryRecord(
                id = "ANH-9002",
                nameEn = "Subscription Only Org",
                accessRaw = "SUB",
                accessCodes = listOf(AccessCode.SUB)
            )
        )
        val syntheticVm = GuidelinesRegistryViewModel(
            loader = {
                SourceRegistryLoadResult(
                    records = syntheticRecords,
                    rejections = emptyList(),
                    counts = SourceRegistryCounts(
                        total = 2,
                        byAccessCode = mapOf(AccessCode.SUB to 1),
                        unknownAccessCount = 1,
                        byUsePolicy = mapOf(SourceUsePolicy.LINK_ONLY to 2),
                        reportedCandidates = 0,
                        nullUrls = 2,
                        noContentUse = 0
                    )
                )
            },
            asyncDispatcher = null,
            followStore = GuidelinesFollowStore(InMemorySharedPreferences())
        )
        syntheticVm.selectFilter(RegistryFilter.FULL_TEXT)
        assertEquals(listOf("ANH-9001"), syntheticVm.uiState.value.filteredRecords.map { it.id })
    }

    @Test
    fun onToggleFollow_updatesFollowedFilterAndPersistsAcrossInstances() {
        val prefs = InMemorySharedPreferences()
        val vm = createRealViewModel(prefs)

        vm.onToggleFollow("ANH-0001")
        vm.onToggleFollow("ANH-0002")

        assertEquals(setOf("ANH-0001", "ANH-0002"), vm.uiState.value.followedIds)
        assertEquals(2, vm.uiState.value.filterCounts[RegistryFilter.FOLLOWED])

        vm.selectFilter(RegistryFilter.FOLLOWED)
        assertEquals(listOf("ANH-0001", "ANH-0002"), vm.uiState.value.filteredRecords.map { it.id })

        vm.onToggleFollow("ANH-0001")
        assertEquals(setOf("ANH-0002"), vm.uiState.value.followedIds)
        assertEquals(listOf("ANH-0002"), vm.uiState.value.filteredRecords.map { it.id })

        val reloadedVm = createRealViewModel(prefs)
        assertEquals(setOf("ANH-0002"), reloadedVm.uiState.value.followedIds)
        reloadedVm.selectFilter(RegistryFilter.FOLLOWED)
        assertEquals(1, reloadedVm.uiState.value.shownCount)
    }

    @Test
    fun unlimitedFollows_supportsMoreThanTwentySources() {
        val vm = createRealViewModel()
        val ids = vm.uiState.value.allRecords.take(30).map { it.id }
        ids.forEach { vm.onToggleFollow(it) }

        vm.selectFilter(RegistryFilter.FOLLOWED)
        assertEquals(30, vm.uiState.value.followedIds.size)
        assertEquals(30, vm.uiState.value.shownCount)
    }
}
