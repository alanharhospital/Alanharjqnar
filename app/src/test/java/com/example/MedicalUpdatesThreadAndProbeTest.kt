package com.example

import com.example.data.remote.MedicalUpdatesFetcher
import com.example.domain.updates.MedicalUpdatesSourceRegistry
import com.example.domain.updates.SourceFetchStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.newSingleThreadContext
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MedicalUpdatesThreadAndProbeTest {

    private val testDispatcher = newSingleThreadContext("MedicalUpdatesMainTestThread")

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        testDispatcher.close()
    }

    @Test
    fun fetcher_runsNetworkCallsOnIoDispatcher_notCallingThread() = runTest {
        var networkCallThreadName = ""
        val fakeClient = okhttp3.OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                networkCallThreadName = Thread.currentThread().name
                val body = """{"esearchresult":{"idlist":["999999"]}}"""
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()

        val fetcher = MedicalUpdatesFetcher(
            httpClient = fakeClient,
            ioDispatcher = Dispatchers.IO
        )

        val callingThreadBefore = Thread.currentThread().name

        val url = fetcher.buildPubMedEsearchUrl("sepsis", guidelinesOnly = false)
        val result = fetcher.executeGetWithRetry(url)

        assertTrue(result.contains("999999"))
        assertTrue("Network call thread '$networkCallThreadName' should differ from calling thread '$callingThreadBefore'", networkCallThreadName != callingThreadBefore)
    }

    @Test
    fun skippedEuropePmcGuidelineProbe_reportsEmptyWithNotVerifiedReason() = runTest {
        val fakeClient = okhttp3.OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(404)
                    .message("Not Found")
                    .body("""{}""".toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()

        val fetcher = MedicalUpdatesFetcher(httpClient = fakeClient, ioDispatcher = Dispatchers.IO)
        val topics = listOf(
            com.example.domain.updates.FollowedTopic(
                id = "t1",
                label = "ARDS",
                query = "acute respiratory distress syndrome"
            )
        )
        val output = fetcher.fetchUpdatesForTopics(topics)
        val guidelineResult = output.sourceResults.first { it.sourceId == MedicalUpdatesSourceRegistry.SOURCE_EUROPE_PMC_GUIDELINES }

        assertEquals(SourceFetchStatus.EMPTY, guidelineResult.status)
        assertTrue(guidelineResult.reason.contains("NOT VERIFIED", ignoreCase = true))
    }
}
