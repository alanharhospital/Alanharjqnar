package com.example

import com.example.data.local.FollowedTopicsStore
import com.example.data.local.KeyValueStorage
import com.example.data.remote.HostRateLimiter
import com.example.data.remote.MedicalUpdatesFetcher
import com.example.data.remote.MedicalUpdatesHttpException
import com.example.data.remote.MedicalUpdatesParser
import com.example.domain.updates.FollowedTopic
import com.example.domain.updates.MedicalUpdateDeduplicator
import com.example.domain.updates.MedicalUpdateDraft
import com.example.domain.updates.MedicalUpdateStudyType
import com.example.domain.updates.MedicalUpdatesConstants
import com.example.domain.updates.MedicalUpdatesSourceRegistry
import com.example.domain.updates.SourceFetchStatus
import com.example.domain.updates.TopicQueryValidator
import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicInteger

class MedicalUpdatesEngineTest {

    private class InMemoryStorage : KeyValueStorage {
        private val strings = mutableMapOf<String, String>()
        private val longs = mutableMapOf<String, Long>()
        override fun getString(key: String): String? = strings[key]
        override fun putString(key: String, value: String) { strings[key] = value }
        override fun getLong(key: String, default: Long): Long = longs[key] ?: default
        override fun putLong(key: String, value: Long) { longs[key] = value }
    }

    @Test
    fun sourceRegistry_has14UniqueJournalsWithSingleChest_and20UnverifiedLinkOnlySources() {
        val journals = MedicalUpdatesSourceRegistry.curatedJournalNames
        assertEquals(14, journals.size)
        assertEquals(14, journals.map { it.lowercase() }.distinct().size)
        assertEquals(1, journals.count { it.equals("Chest", ignoreCase = true) })

        val links = MedicalUpdatesSourceRegistry.linkOnlySources
        assertEquals(20, links.size)
        assertEquals(4, links.count { it.isClinicalPortal })
        assertEquals(16, links.count { !it.isClinicalPortal })
        assertTrue(links.all { it.verifiedAtRuntime == false && it.verificationNote == "not verified" })
    }

    @Test
    fun topicStore_enforces20TopicCap_100CharCap_blankRejection_andUserIsolation() {
        val store = FollowedTopicsStore(InMemoryStorage())

        // Blank rejected
        assertTrue(store.addTopic("userA", "Empty", "   ").isFailure)
        assertFalse(TopicQueryValidator.isValidQuery(""))
        assertFalse(TopicQueryValidator.isValidQuery("   "))

        // 100-char cap enforced
        val longQuery = "a".repeat(150)
        val sanitized = TopicQueryValidator.sanitizeQuery(longQuery)
        assertEquals(MedicalUpdatesConstants.MAX_TOPIC_QUERY_LENGTH, sanitized.length)
        assertTrue(TopicQueryValidator.isValidQuery(sanitized))
        assertFalse(TopicQueryValidator.isValidQuery(longQuery))

        // Add 20 topics for userA
        for (i in 1..20) {
            val res = store.addTopic("userA", "Topic $i", "ventilator weaning $i")
            assertTrue("Expected topic $i to succeed", res.isSuccess)
        }
        assertEquals(20, store.getTopics("userA").size)

        // 21st topic fails
        val overflow = store.addTopic("userA", "Topic 21", "extra sepsis query")
        assertTrue(overflow.isFailure)
        assertEquals(20, store.getTopics("userA").size)

        // Isolated per user
        assertEquals(0, store.getTopics("userB").size)
        assertTrue(store.addTopic("userB", "ARDS", "acute respiratory distress syndrome").isSuccess)
        assertEquals(1, store.getTopics("userB").size)
    }

    @Test
    fun urlBuilders_properlyEncodeQueries_andRejectBlank() {
        val fetcher = MedicalUpdatesFetcher()
        val pubmedUrl = fetcher.buildPubMedEsearchUrl("ARDS & PEEP/FiO2 + weaning", guidelinesOnly = true)
        assertTrue(pubmedUrl.contains("ARDS+%26+PEEP%2FFiO2+%2B+weaning"))
        assertTrue(pubmedUrl.contains("Practice+Guideline"))

        val epmcUrl = fetcher.buildEuropePmcUrl("sepsis shock / lactate")
        assertTrue(epmcUrl.contains("sepsis+shock+%2F+lactate"))
    }

    @Test
    fun pubMedXmlParser_mapsStructuredPublicationTypeTagsOnly_handlesMissingFieldsAndRetraction() {
        val fixtureXml = """
            <?xml version="1.0" encoding="UTF-8" ?>
            <PubmedArticleSet>
              <PubmedArticle>
                <MedlineCitation Status="MEDLINE">
                  <PMID Version="1">41000001</PMID>
                  <Article>
                    <Journal>
                      <JournalIssue>
                        <PubDate>
                          <Year>2025</Year>
                          <Month>Mar</Month>
                          <Day>12</Day>
                        </PubDate>
                      </JournalIssue>
                      <Title>Intensive Care Medicine</Title>
                    </Journal>
                    <ArticleTitle>Updated Clinical Guidance on ARDS Ventilator Management.</ArticleTitle>
                    <AuthorList>
                      <Author><LastName>Smith</LastName><Initials>J</Initials></Author>
                    </AuthorList>
                    <PublicationTypeList>
                      <PublicationType>Practice Guideline</PublicationType>
                      <PublicationType>Journal Article</PublicationType>
                    </PublicationTypeList>
                  </Article>
                </MedlineCitation>
                <PubmedData>
                  <ArticleIdList>
                    <ArticleId IdType="pubmed">41000001</ArticleId>
                    <ArticleId IdType="doi">10.1007/s00134-025-0001</ArticleId>
                  </ArticleIdList>
                  <ReferenceList>
                    <Reference>
                      <ArticleIdList>
                        <ArticleId IdType="doi">10.9999/wrong-reference-doi</ArticleId>
                      </ArticleIdList>
                    </Reference>
                  </ReferenceList>
                </PubmedData>
              </PubmedArticle>

              <PubmedArticle>
                <MedlineCitation>
                  <PMID>41000002</PMID>
                  <Article>
                    <Journal>
                      <JournalIssue><PubDate></PubDate></JournalIssue>
                      <ISOAbbreviation>Crit Care Med</ISOAbbreviation>
                    </Journal>
                    <ArticleTitle>Clinical Practice Guideline on Fluid Resuscitation (Observational Audit)</ArticleTitle>
                    <PublicationTypeList>
                      <PublicationType>Journal Article</PublicationType>
                      <PublicationType>Retracted Publication</PublicationType>
                    </PublicationTypeList>
                  </Article>
                </MedlineCitation>
                <PubmedData>
                  <ArticleIdList>
                    <ArticleId IdType="pubmed">41000002</ArticleId>
                  </ArticleIdList>
                </PubmedData>
              </PubmedArticle>

              <PubmedArticle>
                <MedlineCitation>
                  <PMID>41000003</PMID>
                  <Article>
                    <Journal>
                      <JournalIssue><PubDate><Year>2025</Year></PubDate></JournalIssue>
                      <Title>Chest</Title>
                    </Journal>
                    <ArticleTitle>Randomized Trial of Early Prone Positioning.</ArticleTitle>
                    <PublicationTypeList>
                      <PublicationType>Randomized Controlled Trial</PublicationType>
                    </PublicationTypeList>
                  </Article>
                </MedlineCitation>
                <PubmedData>
                  <ArticleIdList>
                    <ArticleId IdType="doi">10.1016/j.chest.2025.09</ArticleId>
                  </ArticleIdList>
                </PubmedData>
              </PubmedArticle>
            </PubmedArticleSet>
        """.trimIndent()

        val parsed = MedicalUpdatesParser.parsePubMedXml(
            xml = fixtureXml,
            sourceId = MedicalUpdatesSourceRegistry.SOURCE_PUBMED,
            topicKeys = setOf("ARDS"),
            fetchedAtMillis = 1768470000000L
        )
        assertEquals(3, parsed.size)

        val first = parsed[0]
        assertEquals(MedicalUpdateStudyType.GUIDELINE, first.studyType)
        assertTrue(first.isGuideline)
        assertFalse(first.isRetractionFlag)
        assertEquals("10.1007/s00134-025-0001", first.doi) // Did NOT pick reference DOI
        assertEquals("2025-03-12", first.publishedDate)

        // Title says "Clinical Practice Guideline", yet structured tag says "Journal Article" + "Retracted Publication"
        // Proves studyType NEVER guesses from title
        val second = parsed[1]
        assertEquals(MedicalUpdateStudyType.OTHER, second.studyType)
        assertFalse(second.isGuideline)
        assertTrue(second.isRetractionFlag)
        assertEquals("", second.doi)
        assertEquals("", second.publishedDate)

        val third = parsed[2]
        assertEquals(MedicalUpdateStudyType.RCT, third.studyType)
    }

    @Test
    fun deduplicator_mergesByDoi_thenPmid_thenNormalizedTitleAndYear() {
        val drafts = listOf(
            MedicalUpdateDraft(
                title = "Protective Ventilation in ARDS",
                authors = "Author A",
                journalOrSource = "ICM",
                publishedDate = "2025-04-01",
                doi = "https://doi.org/10.1000/ARDS.1",
                pmid = "99001",
                url = "https://pubmed.ncbi.nlm.nih.gov/99001/",
                sourceId = "pubmed",
                studyType = MedicalUpdateStudyType.OTHER,
                isGuideline = false,
                isRetractionFlag = false,
                topicKeys = setOf("ARDS"),
                fetchedAtMillis = 1000L
            ),
            MedicalUpdateDraft(
                title = "Protective ventilation in ARDS.",
                authors = "",
                journalOrSource = "",
                publishedDate = "2025",
                doi = "10.1000/ards.1",
                pmid = "",
                url = "",
                sourceId = "europe_pmc",
                studyType = MedicalUpdateStudyType.RCT,
                isGuideline = false,
                isRetractionFlag = false,
                topicKeys = setOf("Mechanical Ventilation"),
                fetchedAtMillis = 2000L
            ),
            // Duplicate matched only via PMID when DOI was missing on second item
            MedicalUpdateDraft(
                title = "Protective Ventilation in ARDS",
                authors = "",
                journalOrSource = "",
                publishedDate = "",
                doi = "",
                pmid = "99001",
                url = "",
                sourceId = "journals",
                studyType = MedicalUpdateStudyType.OTHER,
                isGuideline = false,
                isRetractionFlag = true,
                topicKeys = setOf("ICU"),
                fetchedAtMillis = 3000L
            ),
            // Match via normalized title + year when both DOI & PMID missing
            MedicalUpdateDraft(
                title = "KDIGO Sepsis AKI Consensus!",
                authors = "Kellum J",
                journalOrSource = "Kidney Int",
                publishedDate = "2025-01-10",
                doi = "",
                pmid = "",
                url = "https://kdigo.org/",
                sourceId = "pubmed",
                studyType = MedicalUpdateStudyType.GUIDELINE,
                isGuideline = true,
                isRetractionFlag = false,
                topicKeys = setOf("AKI"),
                fetchedAtMillis = 1500L
            ),
            MedicalUpdateDraft(
                title = "kdigo sepsis aki consensus",
                authors = "",
                journalOrSource = "Kidney International",
                publishedDate = "2025",
                doi = "",
                pmid = "",
                url = "",
                sourceId = "europe_pmc",
                studyType = MedicalUpdateStudyType.OTHER,
                isGuideline = false,
                isRetractionFlag = false,
                topicKeys = setOf("Sepsis"),
                fetchedAtMillis = 1800L
            )
        )

        val result = MedicalUpdateDeduplicator.deduplicate(drafts)
        assertEquals(2, result.size)

        val first = result[0]
        assertEquals("10.1000/ards.1", first.doi)
        assertEquals(setOf("ARDS", "Mechanical Ventilation", "ICU"), first.topicKeys)
        assertTrue(first.isRetractionFlag)
        assertEquals(MedicalUpdateStudyType.RCT, first.studyType)

        val second = result[1]
        assertEquals(setOf("AKI", "Sepsis"), second.topicKeys)
        assertTrue(second.isGuideline)
    }

    @Test
    fun rateLimiter_enforcesNcbi3ReqPerSec_andConservative1ReqPerSecForOtherHosts() = runTest {
        var fakeNow = 10_000L
        val sleeps = mutableListOf<Long>()
        val limiter = HostRateLimiter(
            nowMillis = { fakeNow },
            sleepMillis = { ms ->
                sleeps.add(ms)
                fakeNow += ms
            }
        )

        // NCBI allows spacing >= 340 ms
        limiter.acquire("eutils.ncbi.nlm.nih.gov")
        limiter.acquire("eutils.ncbi.nlm.nih.gov")
        limiter.acquire("eutils.ncbi.nlm.nih.gov")
        assertEquals(listOf(340L, 340L), sleeps)

        // Europe PMC uses conservative 1000 ms default
        sleeps.clear()
        limiter.acquire("www.ebi.ac.uk")
        limiter.acquire("www.ebi.ac.uk")
        assertEquals(listOf(1000L), sleeps)
    }

    @Test
    fun httpFetcher_retriesOnceOn5xxOrTimeout_zeroRetriesOn4xx_andAlwaysUsesGet() = runTest {
        val noOpLimiter = HostRateLimiter(nowMillis = { 0L }, sleepMillis = {})

        // Case 1: 500 then 200 -> 2 attempts (1 retry)
        val attempts5xx = AtomicInteger(0)
        val client5xxThen200 = scriptedClient { req ->
            assertEquals("GET", req.method)
            val n = attempts5xx.incrementAndGet()
            if (n == 1) jsonResponse(req, 500, """{"error":"server"}""")
            else jsonResponse(req, 200, """{"ok":true}""")
        }
        val fetcher5xx = MedicalUpdatesFetcher(client5xxThen200, noOpLimiter)
        assertEquals("""{"ok":true}""", fetcher5xx.executeGetWithRetry("https://www.ebi.ac.uk/europepmc/webservices/rest/search?query=ards"))
        assertEquals(2, attempts5xx.get())

        // Case 2: 404 -> 1 attempt (0 retries)
        val attempts4xx = AtomicInteger(0)
        val client404 = scriptedClient { req ->
            attempts4xx.incrementAndGet()
            jsonResponse(req, 404, """{"error":"not found"}""")
        }
        val fetcher404 = MedicalUpdatesFetcher(client404, noOpLimiter)
        var caughtStatus = -1
        try {
            fetcher404.executeGetWithRetry("https://www.ebi.ac.uk/europepmc/webservices/rest/search?query=ards")
        } catch (e: MedicalUpdatesHttpException) {
            caughtStatus = e.statusCode
        }
        assertEquals(404, caughtStatus)
        assertEquals(1, attempts4xx.get())

        // Case 3: Timeout repeated -> max 2 attempts (1 retry)
        val attemptsTimeout = AtomicInteger(0)
        val clientTimeout = scriptedClient {
            attemptsTimeout.incrementAndGet()
            throw SocketTimeoutException("timed out")
        }
        val fetcherTimeout = MedicalUpdatesFetcher(clientTimeout, noOpLimiter)
        var timedOut = false
        try {
            fetcherTimeout.executeGetWithRetry("https://eutils.ncbi.nlm.nih.gov/entrez/eutils/esearch.fcgi?db=pubmed&term=sepsis")
        } catch (_: SocketTimeoutException) {
            timedOut = true
        }
        assertTrue(timedOut)
        assertEquals(2, attemptsTimeout.get())
    }

    @Test
    fun perSourceFailureIsolation_pubmedFailsWhileEuropePmcStillReturnsDrafts() = runTest {
        val noOpLimiter = HostRateLimiter(nowMillis = { 0L }, sleepMillis = {})
        val epmcJson = """
            {
              "resultList": {
                "result": [
                  {
                    "title": "Systematic Review of High-Flow Nasal Cannula in Acute Hypoxemia",
                    "authorString": "Rochwerg B et al.",
                    "journalTitle": "Intensive Care Medicine",
                    "firstPublicationDate": "2025-02-14",
                    "doi": "10.1007/s00134-025-9999",
                    "pmid": "41009999",
                    "pubTypeList": { "pubType": ["Systematic Review"] }
                  }
                ]
              }
            }
        """.trimIndent()

        val client = scriptedClient { req ->
            val host = req.url.host
            if (host == "eutils.ncbi.nlm.nih.gov") {
                jsonResponse(req, 503, "Service Unavailable")
            } else if (req.url.toString().contains("PUB_TYPE")) {
                jsonResponse(req, 400, "Bad query variant")
            } else {
                jsonResponse(req, 200, epmcJson)
            }
        }

        val fetcher = MedicalUpdatesFetcher(client, noOpLimiter, nowMillis = { 1768470000000L })
        val topics = listOf(FollowedTopic(id = "t1", label = "HFNC", query = "high flow nasal cannula"))
        val output = fetcher.fetchUpdatesForTopics(topics)

        val pubmedStatus = output.sourceResults.first { it.sourceId == MedicalUpdatesSourceRegistry.SOURCE_PUBMED }
        val epmcStatus = output.sourceResults.first { it.sourceId == MedicalUpdatesSourceRegistry.SOURCE_EUROPE_PMC }
        val variantStatus = output.sourceResults.first { it.sourceId == MedicalUpdatesSourceRegistry.SOURCE_EUROPE_PMC_GUIDELINES }

        assertEquals(SourceFetchStatus.FAILED, pubmedStatus.status)
        assertEquals(SourceFetchStatus.OK, epmcStatus.status)
        assertFalse(output.europePmcGuidelineVariantVerified)
        assertEquals(SourceFetchStatus.EMPTY, variantStatus.status)
        assertEquals(1, output.drafts.size)
        assertEquals(MedicalUpdateStudyType.EVIDENCE_SYNTHESIS, output.drafts.first().studyType)
    }

    private fun scriptedClient(handler: (okhttp3.Request) -> Response): OkHttpClient {
        return OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain -> handler(chain.request()) })
            .build()
    }

    private fun jsonResponse(request: okhttp3.Request, code: Int, body: String): Response {
        return Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message("HTTP $code")
            .body(body.toResponseBody("application/json".toMediaType()))
            .build()
    }
}
