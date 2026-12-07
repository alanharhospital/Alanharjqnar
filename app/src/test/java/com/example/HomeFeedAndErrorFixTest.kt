package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.CachedArticleEntity
import com.example.data.local.JournalDatabase
import com.example.data.local.PreferencesManager
import com.example.data.remote.AcademicHttpException
import com.example.data.remote.AcademicNetworkClients
import com.example.data.remote.MultiDatabaseSearchService
import com.example.data.remote.PdfDownloadService
import com.example.data.remote.SourceFailureReason
import com.example.data.remote.SourceStatusState
import com.example.data.remote.UnpaywallResult
import com.example.data.repository.FirestoreJournalRepository
import com.example.data.repository.GeminiScientificAssistant
import com.example.domain.model.HospitalConfig
import com.example.domain.model.ResearchArticle
import com.example.domain.model.SearchFilters
import com.example.domain.model.UiState
import com.example.ui.screens.HomeScreen
import com.example.ui.theme.AlAnharJournalTheme
import com.example.ui.viewmodel.HomeJournalFeed
import com.example.ui.viewmodel.JournalViewModel
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.net.UnknownHostException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HomeFeedAndErrorFixTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: JournalDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }
        db = Room.inMemoryDatabaseBuilder(context, JournalDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun sampleArticle(key: String, title: String) = ResearchArticle(
        articleKey = key,
        title = title,
        authors = "Clinician A, Clinician B",
        journal = "Respiratory Care Journal",
        publicationDate = "2026-10-01",
        abstractText = "Protective ventilation summary.",
        doi = "10.1000/$key",
        sourceDatabase = "PubMed",
        contributingSources = listOf("PubMed"),
        openAccess = true
    )

    private fun createViewModel(clients: AcademicNetworkClients): JournalViewModel {
        val searchService = MultiDatabaseSearchService(clients, db.cachedArticleDao(), db.syncLogDao())
        return JournalViewModel(
            firestoreRepo = FirestoreJournalRepository(context),
            searchService = searchService,
            geminiAssistant = GeminiScientificAssistant(),
            pdfService = PdfDownloadService(context),
            cachedArticleDao = db.cachedArticleDao(),
            preferencesManager = PreferencesManager(context),
            currentUserId = "test-user",
            autoLoad = false
        )
    }

    private fun awaitFeedLoaded(vm: JournalViewModel) {
        val start = System.currentTimeMillis()
        while (vm.homeFeedState.value is UiState.Loading && System.currentTimeMillis() - start < 5000L) {
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
    }

    @Test
    fun allSourcesFailed_withRoomCache_fallsBackToCacheAndNamesFailure() = runBlocking {
        db.cachedArticleDao().upsertAll(
            listOf(
                CachedArticleEntity.fromArticle(sampleArticle("cached_1", "Cached ARDS Study")),
                CachedArticleEntity.fromArticle(sampleArticle("cached_2", "Cached Sepsis Bundle"))
            )
        )

        val failingClients = object : AcademicNetworkClients() {
            override suspend fun searchPubMed(filters: SearchFilters, page: Int, pageSize: Int): List<ResearchArticle> =
                throw UnknownHostException("offline")

            override suspend fun searchEuropePmc(filters: SearchFilters, page: Int, pageSize: Int): List<ResearchArticle> =
                throw UnknownHostException("offline")

            override suspend fun searchOpenAlex(filters: SearchFilters, page: Int, pageSize: Int): List<ResearchArticle> =
                throw UnknownHostException("offline")

            override suspend fun searchSemanticScholar(filters: SearchFilters, page: Int, pageSize: Int): List<ResearchArticle> =
                throw UnknownHostException("offline")

            override suspend fun searchCrossref(filters: SearchFilters, page: Int, pageSize: Int): List<ResearchArticle> =
                throw UnknownHostException("offline")

            override suspend fun searchDoaj(filters: SearchFilters, page: Int, pageSize: Int): List<ResearchArticle> =
                throw UnknownHostException("offline")

            override suspend fun resolveUnpaywall(doi: String, email: String): UnpaywallResult? = null
        }

        val vm = createViewModel(failingClients)
        vm.refreshHomeFeeds()
        awaitFeedLoaded(vm)

        val state = vm.homeFeedState.value
        assertTrue("Expected cache fallback Success state, got $state", state is UiState.Success)
        val feed = (state as UiState.Success).data
        assertTrue(feed.showingOfflineCacheFallback)
        assertTrue(feed.latestAllSourcesFailed)
        assertEquals(2, feed.latestPublications.size)
        assertTrue(feed.cacheNoticeEn.contains("network", ignoreCase = true))
        assertTrue(feed.cacheNoticeEn.contains("cached", ignoreCase = true))
        assertTrue(feed.cacheNoticeAr.contains("الشبكة"))

        val logs = db.syncLogDao().observeSyncLogs().first()
        assertTrue(logs.any { it.status == "ERROR" })
    }

    @Test
    fun allSourcesFailed_withoutCache_emitsErrorAndNotEmptySuccess() = runBlocking {
        val rateLimitedClients = object : AcademicNetworkClients() {
            override suspend fun searchPubMed(filters: SearchFilters, page: Int, pageSize: Int): List<ResearchArticle> =
                throw AcademicHttpException(429, "HTTP 429 from eutils.ncbi.nlm.nih.gov")

            override suspend fun searchEuropePmc(filters: SearchFilters, page: Int, pageSize: Int): List<ResearchArticle> =
                throw AcademicHttpException(429, "HTTP 429 from www.ebi.ac.uk")

            override suspend fun searchOpenAlex(filters: SearchFilters, page: Int, pageSize: Int): List<ResearchArticle> =
                throw AcademicHttpException(429, "HTTP 429 from api.openalex.org")

            override suspend fun searchSemanticScholar(filters: SearchFilters, page: Int, pageSize: Int): List<ResearchArticle> =
                throw AcademicHttpException(429, "HTTP 429")

            override suspend fun searchCrossref(filters: SearchFilters, page: Int, pageSize: Int): List<ResearchArticle> =
                throw AcademicHttpException(429, "HTTP 429")

            override suspend fun searchDoaj(filters: SearchFilters, page: Int, pageSize: Int): List<ResearchArticle> =
                throw AcademicHttpException(429, "HTTP 429")
        }

        val vm = createViewModel(rateLimitedClients)
        vm.refreshHomeFeeds()
        awaitFeedLoaded(vm)

        val state = vm.homeFeedState.value
        assertTrue("Expected UiState.Error when all sources fail with empty cache, got $state", state is UiState.Error)
        val msg = (state as UiState.Error).message
        assertTrue(msg.contains("rate limit", ignoreCase = true))
    }

    @Test
    fun emptyWithHealthySources_showsNoMatchesAndExplicit90DayOption() = runBlocking {
        val emptyHealthyClients = object : AcademicNetworkClients() {
            override suspend fun searchPubMed(filters: SearchFilters, page: Int, pageSize: Int): List<ResearchArticle> = emptyList()
            override suspend fun searchEuropePmc(filters: SearchFilters, page: Int, pageSize: Int): List<ResearchArticle> = emptyList()
            override suspend fun searchOpenAlex(filters: SearchFilters, page: Int, pageSize: Int): List<ResearchArticle> = emptyList()
            override suspend fun searchSemanticScholar(filters: SearchFilters, page: Int, pageSize: Int): List<ResearchArticle> = emptyList()
            override suspend fun searchCrossref(filters: SearchFilters, page: Int, pageSize: Int): List<ResearchArticle> = emptyList()
            override suspend fun searchDoaj(filters: SearchFilters, page: Int, pageSize: Int): List<ResearchArticle> = emptyList()
        }

        val vm = createViewModel(emptyHealthyClients)
        vm.refreshHomeFeeds()
        awaitFeedLoaded(vm)

        val state = vm.homeFeedState.value as UiState.Success
        val feed = state.data
        assertTrue(feed.latestPublications.isEmpty())
        assertTrue(feed.latestAllSourcesHealthy)
        assertFalse(feed.showingOfflineCacheFallback)
        assertEquals(30, feed.latestWindowDays)
        assertEquals(3, feed.latestSourcesQueried)
        assertNotNull(feed.onSearchLast90Days)

        var widenClicked = false
        composeTestRule.setContent {
            AlAnharJournalTheme {
                HomeScreen(
                    hospitalConfig = HospitalConfig(),
                    isAdmin = false,
                    userEmail = "clinician@alanhar.org",
                    homeFeedState = UiState.Success(feed),
                    editorialState = UiState.Success(emptyList()),
                    monitoredState = UiState.Success(emptyList()),
                    libraryItems = emptyList(),
                    onRefresh = {},
                    onOpenDiscover = {},
                    onOpenClinicalIntel = {},
                    onOpenLibrary = {},
                    onOpenAdminPanel = {},
                    onOpenArticle = {},
                    onToggleBookmark = { _, _ -> },
                    onSearchLast90Days = { widenClicked = true }
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("home_feed_list")
            .performScrollToNode(hasTestTag("home_feed_window_summary"))
        composeTestRule.onNodeWithTag("home_feed_window_summary").assertIsDisplayed()
        composeTestRule.onNodeWithText(
            "Effective window: last 30 days • Home queried 3 sources (7 total in Discover)"
        ).assertIsDisplayed()
        composeTestRule.onNodeWithTag("home_feed_list")
            .performScrollToNode(hasTestTag("home_empty_or_failed_card"))
        composeTestRule.onNodeWithText(
            "No matches in the last 30 days across the 3 sources Home queried. Tap Refresh or search across all 7 databases in Discover."
        ).assertIsDisplayed()
        composeTestRule.onNodeWithTag("home_search_90_days_btn")
            .assertIsDisplayed()
            .performClick()
        assertTrue(widenClicked)
    }

    @Test
    fun multiDatabaseSearchService_propagatesPerSourceStatusAndLogsToSyncDao() = runBlocking {
        val mixedClients = object : AcademicNetworkClients() {
            override suspend fun searchPubMed(filters: SearchFilters, page: Int, pageSize: Int): List<ResearchArticle> =
                listOf(sampleArticle("pm_1", "ARDS Lung-Protective Ventilation Trial"))

            override suspend fun searchEuropePmc(filters: SearchFilters, page: Int, pageSize: Int): List<ResearchArticle> =
                emptyList()

            override suspend fun searchOpenAlex(filters: SearchFilters, page: Int, pageSize: Int): List<ResearchArticle> =
                throw AcademicHttpException(503, "HTTP 503 from api.openalex.org")
        }
        val service = MultiDatabaseSearchService(mixedClients, db.cachedArticleDao(), db.syncLogDao())
        val outcome = service.searchAcrossDatabasesWithStatus(
            SearchFilters(query = "ARDS", enabledDatabases = setOf("PubMed", "Europe PMC", "OpenAlex"))
        )

        assertEquals(1, outcome.articles.size)
        assertEquals(3, outcome.totalSourcesQueried)
        assertTrue(outcome.anySourceFailed)
        assertFalse(outcome.allSourcesFailed)
        assertEquals(SourceStatusState.OK, outcome.sourceStatuses.first { it.sourceName == "PubMed" }.state)
        assertEquals(SourceStatusState.EMPTY, outcome.sourceStatuses.first { it.sourceName == "Europe PMC" }.state)
        val openAlex = outcome.sourceStatuses.first { it.sourceName == "OpenAlex" }
        assertEquals(SourceStatusState.FAILED, openAlex.state)
        assertEquals(SourceFailureReason.SERVER, openAlex.failureReason)

        val logs = db.syncLogDao().observeSyncLogs().first()
        assertEquals(3, logs.size)
        assertTrue(logs.any { it.sourceName == "OpenAlex" && it.status == "ERROR" })
    }

    @Test
    fun homeScreen_sourcesFailedWithEmptyCache_distinguishesFailureFromNoMatches() {
        val failedFeed = HomeJournalFeed(
            latestPublications = emptyList(),
            latestWindowDays = 30,
            latestSourcesQueried = 3,
            sectionSourcesQueried = mapOf(0 to 3),
            sectionAnySourceFailed = mapOf(0 to true),
            sectionFailureReasonsEn = mapOf(0 to "server"),
            sectionFailureReasonsAr = mapOf(0 to "الخادم"),
            latestAllSourcesHealthy = false,
            latestAnySourceFailed = true,
            latestAllSourcesFailed = true,
            showingOfflineCacheFallback = false
        )

        composeTestRule.setContent {
            AlAnharJournalTheme {
                HomeScreen(
                    hospitalConfig = HospitalConfig(),
                    isAdmin = false,
                    userEmail = "clinician@alanhar.org",
                    homeFeedState = UiState.Success(failedFeed),
                    editorialState = UiState.Success(emptyList()),
                    monitoredState = UiState.Success(emptyList()),
                    libraryItems = emptyList(),
                    onRefresh = {},
                    onOpenDiscover = {},
                    onOpenClinicalIntel = {},
                    onOpenLibrary = {},
                    onOpenAdminPanel = {},
                    onOpenArticle = {},
                    onToggleBookmark = { _, _ -> }
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("home_feed_list")
            .performScrollToNode(hasTestTag("home_empty_or_failed_card"))
        composeTestRule.onNodeWithText(
            "Sources failed (server) across the 3 sources Home queried (not a no-match result). Tap Refresh to retry."
        ).assertIsDisplayed()
        composeTestRule.onNodeWithTag("home_search_90_days_btn").assertDoesNotExist()
    }
}
