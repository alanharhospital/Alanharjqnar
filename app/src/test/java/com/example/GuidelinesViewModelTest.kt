package com.example

import com.example.data.local.GuidelinesFollowStore
import com.example.data.local.KeyValueStorage
import com.example.data.remote.LiveGuidelineSearchOutcome
import com.example.domain.registry.AccessCode
import com.example.domain.registry.LiveGuidelineResult
import com.example.domain.registry.ProtocolLibraryStore
import com.example.domain.registry.ProtocolVerificationStatus
import com.example.domain.registry.SourceRegistryLoader
import com.example.ui.guidelines.GuidelinesRegistryViewModel
import com.example.ui.guidelines.GuidelinesSectionMode
import com.example.ui.guidelines.RegistryFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class GuidelinesViewModelTest {

    private class InMemoryKeyValueStorage : KeyValueStorage {
        private val strings = LinkedHashMap<String, String>()
        private val longs = LinkedHashMap<String, Long>()

        override fun getString(key: String): String? = strings[key]
        override fun putString(key: String, value: String) {
            strings[key] = value
        }

        override fun getLong(key: String, default: Long): Long = longs[key] ?: default
        override fun putLong(key: String, value: Long) {
            longs[key] = value
        }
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
        followStore: GuidelinesFollowStore? = null,
        legacyTopics: List<String> = emptyList(),
        protocolStore: ProtocolLibraryStore? = null,
        liveSearchRunner: (suspend (String) -> LiveGuidelineSearchOutcome)? = null
    ): GuidelinesRegistryViewModel {
        return GuidelinesRegistryViewModel(
            loader = { SourceRegistryLoader.parseJson(readAssetFile("source_registry.json")) },
            asyncDispatcher = null,
            userId = "test_user",
            followStore = followStore,
            legacyTopicsProvider = { legacyTopics },
            protocolStore = protocolStore,
            bundledProtocolsLoader = {
                protocolStore?.parseBundledJson(readAssetFile("curated_protocols.json")).orEmpty()
            },
            liveSearchRunner = liveSearchRunner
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
    fun unlimitedFollowing_storesOver25TopicsAndOver25SourceIdsWithoutCap() {
        val storage = InMemoryKeyValueStorage()
        val followStore = GuidelinesFollowStore(storage)
        val vm = createRealViewModel(
            followStore = followStore,
            legacyTopics = listOf("Legacy ARDS", "Legacy Sepsis")
        )

        // Legacy topics were imported seamlessly
        assertTrue(vm.uiState.value.followedTopics.contains("Legacy ARDS"))
        assertTrue(vm.uiState.value.followedTopics.contains("Legacy Sepsis"))

        // Follow 30 distinct clinical topics (> 25, proving no 20-item cap)
        for (i in 1..30) {
            vm.followTopic("Custom Clinical Topic $i")
        }
        assertEquals(32, vm.uiState.value.followedTopics.size)
        assertEquals(32, followStore.getFollowedTopics("test_user").size)

        // Follow 28 distinct registry source IDs (> 25, proving no 20-item cap)
        val sampleIds = vm.uiState.value.allRecords.take(28).map { it.id }
        assertEquals(28, sampleIds.size)
        sampleIds.forEach { vm.toggleSourceFollow(it) }

        assertEquals(28, vm.uiState.value.followedSourceIds.size)
        assertEquals(28, followStore.getFollowedSourceIds("test_user").size)
        assertEquals(28, vm.uiState.value.filterCounts[RegistryFilter.FOLLOWED])

        // Filter by FOLLOWED shows exact 28 sources
        vm.selectFilter(RegistryFilter.FOLLOWED)
        assertEquals(28, vm.uiState.value.shownCount)

        // Unfollow one source updates filter count & filtered list reactively
        vm.toggleSourceFollow(sampleIds.first())
        assertEquals(27, vm.uiState.value.followedSourceIds.size)
        assertEquals(27, vm.uiState.value.shownCount)

        // Unfollowing an imported legacy topic does not re-import it on reload
        vm.toggleTopicFollow("Legacy ARDS")
        assertFalse(vm.uiState.value.followedTopics.contains("Legacy ARDS"))
        val reloadedVm = createRealViewModel(
            followStore = followStore,
            legacyTopics = listOf("Legacy ARDS", "Legacy Sepsis")
        )
        assertFalse(reloadedVm.uiState.value.followedTopics.contains("Legacy ARDS"))
        assertTrue(reloadedVm.uiState.value.followedTopics.contains("Legacy Sepsis"))
    }

    @Test
    fun protocolLibraryStore_validatesHttpsSavesDeletesAndComputesDynamicCounts() {
        val storage = InMemoryKeyValueStorage()
        val protocolStore = ProtocolLibraryStore(storage)

        // Bundled asset parses cleanly as valid JSON array
        val bundled = protocolStore.parseBundledJson(readAssetFile("curated_protocols.json"))
        assertNotNull(bundled)

        // Rejects non-https URLs (http, javascript, blank)
        val httpReject = protocolStore.addUserProtocol(
            uid = "u1",
            titleEn = "Insecure Protocol",
            specialty = "Cardiology",
            organizationName = "ESC",
            sourceUrl = "http://example.org/protocol"
        )
        assertTrue(httpReject.isFailure)

        val jsReject = protocolStore.addUserProtocol(
            uid = "u1",
            titleEn = "Bad Scheme",
            specialty = "Cardiology",
            organizationName = "ESC",
            sourceUrl = "javascript:alert(1)"
        )
        assertTrue(jsReject.isFailure)

        // Accepts valid https entries & enforces UNVERIFIED status
        val first = protocolStore.addUserProtocol(
            uid = "u1",
            titleEn = "Sepsis Reference Bundle",
            specialty = "Sepsis & ICU",
            organizationName = "SCCM",
            sourceUrl = "https://www.sccm.org/SurvivingSepsisCampaign/Guidelines?utm_source=test",
            summaryNote = "Reference link only",
            updatedYear = 2024
        )
        assertTrue(first.isSuccess)
        val firstItem = first.getOrThrow()
        assertEquals(ProtocolVerificationStatus.UNVERIFIED, firstItem.verificationStatus)
        assertEquals("https://www.sccm.org/SurvivingSepsisCampaign/Guidelines", firstItem.sourceUrl)
        assertTrue(firstItem.isUserAdded)

        val second = protocolStore.addUserProtocol(
            uid = "u1",
            titleEn = "Asthma Reference Index",
            specialty = "Asthma & COPD",
            organizationName = "GINA",
            sourceUrl = "https://ginasthma.org/reports/"
        )
        assertTrue(second.isSuccess)

        val third = protocolStore.addUserProtocol(
            uid = "u1",
            titleEn = "ICU Ventilation Reference",
            specialty = "Sepsis & ICU",
            organizationName = "ESICM",
            sourceUrl = "https://www.esicm.org/guidelines/"
        )
        assertTrue(third.isSuccess)

        val all = protocolStore.getAllProtocols("u1", bundled)
        assertEquals(3 + bundled.size, all.size)

        val counts = protocolStore.computeSpecialtyCounts(all)
        assertEquals(2, counts["Sepsis & ICU"])
        assertEquals(1, counts["Asthma & COPD"])

        // Filter by specialty and search query
        val icuOnly = protocolStore.filterProtocols(all, query = "", specialtyFilter = "Sepsis & ICU")
        assertEquals(2, icuOnly.size)

        val esicmHit = protocolStore.filterProtocols(all, query = "ESICM", specialtyFilter = null)
        assertEquals(1, esicmHit.size)

        // Delete user-added protocol updates counts dynamically
        protocolStore.deleteUserProtocol("u1", firstItem.id)
        val afterDelete = protocolStore.getAllProtocols("u1", bundled)
        assertEquals(2 + bundled.size, afterDelete.size)
        assertEquals(1, protocolStore.computeSpecialtyCounts(afterDelete)["Sepsis & ICU"])
    }

    @Test
    fun viewModel_topicExplorerAndProtocolsMode_workReactively() {
        val followStore = GuidelinesFollowStore(InMemoryKeyValueStorage())
        val protocolStore = ProtocolLibraryStore(InMemoryKeyValueStorage())
        var capturedLiveQuery = ""
        val vm = createRealViewModel(
            followStore = followStore,
            protocolStore = protocolStore,
            liveSearchRunner = { query ->
                capturedLiveQuery = query
                LiveGuidelineSearchOutcome(
                    results = listOf(
                        LiveGuidelineResult(
                            id = "pmid:12345678",
                            title = "International Sepsis Guideline Update",
                            journalOrSource = "Intensive Care Med",
                            year = "2025",
                            pmid = "12345678",
                            doi = "10.1000/sepsis",
                            sourceDatabase = "PubMed",
                            url = "https://pubmed.ncbi.nlm.nih.gov/12345678/"
                        )
                    )
                )
            }
        )

        // Switch to Topics & Live Guidelines and select curated topic
        vm.selectMode(GuidelinesSectionMode.TOPICS_LIVE)
        assertEquals(GuidelinesSectionMode.TOPICS_LIVE, vm.uiState.value.selectedMode)

        vm.selectAndSearchTopic("Sepsis & ICU")
        assertEquals("sepsis intensive care", capturedLiveQuery)
        assertTrue(vm.uiState.value.matchingTopicRecords.isNotEmpty())
        assertEquals(1, vm.uiState.value.liveGuidelineResults.size)
        assertNull(vm.uiState.value.liveSearchError)

        // Switch to Protocols Library and verify ViewModel validation + add + delete
        vm.selectMode(GuidelinesSectionMode.PROTOCOLS_LIBRARY)
        assertFalse(
            vm.addUserProtocol(
                titleEn = "Bad URL",
                specialty = "Cardiology",
                organizationName = "ESC",
                sourceUrl = "http://insecure.org"
            )
        )
        assertNotNull(vm.uiState.value.protocolActionError)

        assertTrue(
            vm.addUserProtocol(
                titleEn = "Cardiology Reference",
                specialty = "Cardiology",
                organizationName = "ESC",
                sourceUrl = "https://www.escardio.org/Guidelines"
            )
        )
        assertNull(vm.uiState.value.protocolActionError)
        assertEquals(1, vm.uiState.value.filteredProtocols.size)

        val addedId = vm.uiState.value.filteredProtocols.first().id
        vm.deleteUserProtocol(addedId)
        assertEquals(0, vm.uiState.value.filteredProtocols.size)
    }
}
