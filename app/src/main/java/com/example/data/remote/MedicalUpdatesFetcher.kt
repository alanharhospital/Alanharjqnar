package com.example.data.remote

import com.example.domain.updates.FollowedTopic
import com.example.domain.updates.MedicalUpdateDraft
import com.example.domain.updates.MedicalUpdatesSourceRegistry
import com.example.domain.updates.SourceFetchStatus
import com.example.domain.updates.SourceSyncResult
import com.example.domain.updates.TopicQueryValidator
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class MedicalUpdatesHttpException(
    val statusCode: Int,
    message: String
) : IOException(message)

class HostRateLimiter(
    private val nowMillis: () -> Long = { System.currentTimeMillis() },
    private val sleepMillis: suspend (Long) -> Unit = { delay(it) }
) {
    private val guard = Mutex()
    private val nextAllowedByHost = mutableMapOf<String, Long>()

    fun minIntervalForHost(host: String): Long {
        return if (host.equals("eutils.ncbi.nlm.nih.gov", ignoreCase = true)) {
            340L // <= 3 requests/sec documented NCBI E-utilities limit without API key
        } else {
            1000L // Conservative default (<= 1 req/s), not a documented limit
        }
    }

    suspend fun acquire(host: String) {
        val normalizedHost = host.lowercase()
        val intervalMs = minIntervalForHost(normalizedHost)
        val waitDuration = guard.withLock {
            val now = nowMillis()
            val allowedAt = nextAllowedByHost[normalizedHost] ?: now
            val scheduledAt = if (now >= allowedAt) now else allowedAt
            nextAllowedByHost[normalizedHost] = scheduledAt + intervalMs
            (scheduledAt - now).coerceAtLeast(0L)
        }
        if (waitDuration > 0L) {
            sleepMillis(waitDuration)
        }
    }
}

data class UpdatesSourceFetchOutput(
    val sourceResults: List<SourceSyncResult>,
    val drafts: List<MedicalUpdateDraft>,
    val europePmcGuidelineVariantVerified: Boolean
)

class MedicalUpdatesFetcher(
    private val httpClient: OkHttpClient = defaultClient(),
    private val rateLimiter: HostRateLimiter = HostRateLimiter(),
    private val nowMillis: () -> Long = { System.currentTimeMillis() },
    private val ioDispatcher: kotlinx.coroutines.CoroutineDispatcher = kotlinx.coroutines.Dispatchers.IO
) {

    @Volatile
    var europePmcGuidelineVariantVerifiedAtRuntime: Boolean? = null
        private set

    fun buildPubMedEsearchUrl(
        topicQuery: String,
        guidelinesOnly: Boolean = false,
        retMax: Int = 15
    ): String {
        val sanitized = TopicQueryValidator.sanitizeQuery(topicQuery)
        require(TopicQueryValidator.isValidQuery(sanitized)) {
            "Topic query must be 1..100 non-blank characters"
        }
        val term = if (guidelinesOnly) {
            "($sanitized) AND (\"Practice Guideline\"[pt] OR \"Guideline\"[pt] OR \"Consensus Development Conference\"[pt] OR \"Systematic Review\"[pt])"
        } else {
            "($sanitized)"
        }
        return "https://eutils.ncbi.nlm.nih.gov/entrez/eutils/esearch.fcgi" +
            "?db=pubmed&term=${encode(term)}&retmode=json&retmax=$retMax&sort=pub+date&reldate=90&datetype=edat"
    }

    fun buildPubMedJournalBatchEsearchUrl(
        topicQueries: List<String>,
        journals: List<String>,
        retMax: Int = 15
    ): String {
        val validTopics = topicQueries.map { TopicQueryValidator.sanitizeQuery(it) }
            .filter { TopicQueryValidator.isValidQuery(it) }
        require(validTopics.isNotEmpty()) { "At least one valid topic query is required" }
        require(journals.isNotEmpty()) { "At least one journal is required" }

        val topicClause = validTopics.joinToString(" OR ") { "($it)" }
        val journalClause = journals.joinToString(" OR ") { "\"$it\"[Journal]" }
        val fullTerm = "($topicClause) AND ($journalClause)"
        return "https://eutils.ncbi.nlm.nih.gov/entrez/eutils/esearch.fcgi" +
            "?db=pubmed&term=${encode(fullTerm)}&retmode=json&retmax=$retMax&sort=pub+date&reldate=90&datetype=edat"
    }

    fun buildPubMedEfetchUrl(pmids: List<String>): String {
        val cleanIds = pmids.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        require(cleanIds.isNotEmpty()) { "At least one PMID is required" }
        return "https://eutils.ncbi.nlm.nih.gov/entrez/eutils/efetch.fcgi" +
            "?db=pubmed&id=${encode(cleanIds.joinToString(","))}&retmode=xml"
    }

    fun buildEuropePmcUrl(
        topicQuery: String,
        pageSize: Int = 15
    ): String {
        val sanitized = TopicQueryValidator.sanitizeQuery(topicQuery)
        require(TopicQueryValidator.isValidQuery(sanitized)) {
            "Topic query must be 1..100 non-blank characters"
        }
        val chronologicalQuery = if (sanitized.contains("sort_date:y", ignoreCase = true)) {
            sanitized
        } else {
            "$sanitized sort_date:y"
        }
        return "https://www.ebi.ac.uk/europepmc/webservices/rest/search" +
            "?query=${encode(chronologicalQuery)}&format=json&resultType=core&pageSize=$pageSize&sort=P_PDATE_D%20desc"
    }

    /**
     * Guideline-filtered query variant for Europe PMC.
     * Gated by runtime verification because PUB_TYPE syntax coverage depends on server behavior.
     */
    fun buildEuropePmcGuidelineVariantUrl(
        topicQuery: String,
        pageSize: Int = 10
    ): String {
        val sanitized = TopicQueryValidator.sanitizeQuery(topicQuery)
        require(TopicQueryValidator.isValidQuery(sanitized)) {
            "Topic query must be 1..100 non-blank characters"
        }
        val query = "($sanitized) AND (PUB_TYPE:\"Guideline\" OR PUB_TYPE:\"Practice Guideline\" OR PUB_TYPE:\"Systematic Review\") sort_date:y"
        return "https://www.ebi.ac.uk/europepmc/webservices/rest/search" +
            "?query=${encode(query)}&format=json&resultType=core&pageSize=$pageSize&sort=P_PDATE_D%20desc"
    }

    /**
     * Executes GET only.
     * Retries at most once on HTTP 5xx or timeout/transient IO error.
     * Zero retries on HTTP 4xx.
     */
    suspend fun executeGetWithRetry(url: String): String = kotlinx.coroutines.withContext(ioDispatcher) {
        val parsedUrl = url.toHttpUrlOrNull()
            ?: throw IllegalArgumentException("Invalid HTTP URL")
        val host = parsedUrl.host

        var lastError: Exception? = null
        for (attempt in 0..1) {
            rateLimiter.acquire(host)
            val request = Request.Builder().url(parsedUrl).get().build()
            try {
                httpClient.newCall(request).execute().use { response ->
                    val code = response.code
                    if (code in 200..299) {
                        return@withContext response.body?.string().orEmpty()
                    }
                    val err = MedicalUpdatesHttpException(
                        statusCode = code,
                        message = "HTTP $code from $host"
                    )
                    if (code in 400..499) {
                        // Never retry 4xx
                        throw err
                    }
                    if (code in 500..599 && attempt == 0) {
                        lastError = err
                        return@use
                    }
                    throw err
                }
            } catch (e: MedicalUpdatesHttpException) {
                if (e.statusCode in 400..499 || attempt == 1) throw e
                lastError = e
            } catch (e: SocketTimeoutException) {
                if (attempt == 1) throw e
                lastError = e
            } catch (e: IOException) {
                if (attempt == 1) throw e
                lastError = e
            }
        }
        throw lastError ?: IOException("Unknown network failure for $host")
    }

    /**
     * Runtime probe verifying whether Europe PMC supports PUB_TYPE guideline filtering cleanly.
     */
    suspend fun verifyEuropePmcGuidelineQuery(topicQuery: String): Boolean = kotlinx.coroutines.withContext(ioDispatcher) {
        try {
            val probeUrl = buildEuropePmcGuidelineVariantUrl(topicQuery, pageSize = 3)
            val body = executeGetWithRetry(probeUrl)
            val parsed = MedicalUpdatesParser.parseEuropePmcJson(
                json = body,
                sourceId = MedicalUpdatesSourceRegistry.SOURCE_EUROPE_PMC_GUIDELINES,
                topicKeys = setOf(topicQuery),
                fetchedAtMillis = nowMillis()
            )
            val verified = parsed.any { it.isGuideline }
            europePmcGuidelineVariantVerifiedAtRuntime = verified
            verified
        } catch (_: Exception) {
            europePmcGuidelineVariantVerifiedAtRuntime = false
            false
        }
    }

    suspend fun fetchUpdatesForTopics(topics: List<FollowedTopic>): UpdatesSourceFetchOutput {
        val enabledTopics = topics.filter { it.enabled && TopicQueryValidator.isValidQuery(it.query) }
        if (enabledTopics.isEmpty()) {
            return UpdatesSourceFetchOutput(
                sourceResults = listOf(
                    SourceSyncResult(
                        sourceId = "topics",
                        displayName = "Followed Topics",
                        status = SourceFetchStatus.EMPTY,
                        reason = "No enabled followed topics",
                        itemCount = 0
                    )
                ),
                drafts = emptyList(),
                europePmcGuidelineVariantVerified = europePmcGuidelineVariantVerifiedAtRuntime == true
            )
        }

        val fetchedAt = nowMillis()
        val allDrafts = mutableListOf<MedicalUpdateDraft>()
        val results = mutableListOf<SourceSyncResult>()

        // 1. PubMed followed topics query
        val pubMedDrafts = mutableListOf<MedicalUpdateDraft>()
        var pubMedFailure: String? = null
        for (topic in enabledTopics) {
            try {
                val searchUrl = buildPubMedEsearchUrl(
                    topicQuery = topic.query,
                    guidelinesOnly = topic.guidelinesOnly,
                    retMax = 12
                )
                val searchJson = executeGetWithRetry(searchUrl)
                val pmids = MedicalUpdatesParser.parsePubMedEsearchIds(searchJson)
                if (pmids.isNotEmpty()) {
                    val xml = executeGetWithRetry(buildPubMedEfetchUrl(pmids))
                    val parsed = MedicalUpdatesParser.parsePubMedXml(
                        xml = xml,
                        sourceId = MedicalUpdatesSourceRegistry.SOURCE_PUBMED,
                        topicKeys = setOf(topic.label),
                        fetchedAtMillis = fetchedAt
                    )
                    pubMedDrafts.addAll(parsed)
                }
            } catch (e: Exception) {
                pubMedFailure = shortErrorReason(e)
            }
        }
        allDrafts.addAll(pubMedDrafts)
        results.add(
            when {
                pubMedFailure != null && pubMedDrafts.isEmpty() -> SourceSyncResult(
                    sourceId = MedicalUpdatesSourceRegistry.SOURCE_PUBMED,
                    displayName = "PubMed",
                    status = SourceFetchStatus.FAILED,
                    reason = pubMedFailure,
                    itemCount = 0
                )
                pubMedFailure != null -> SourceSyncResult(
                    sourceId = MedicalUpdatesSourceRegistry.SOURCE_PUBMED,
                    displayName = "PubMed",
                    status = SourceFetchStatus.FAILED,
                    reason = "Partial: $pubMedFailure",
                    itemCount = pubMedDrafts.size
                )
                pubMedDrafts.isEmpty() -> SourceSyncResult(
                    sourceId = MedicalUpdatesSourceRegistry.SOURCE_PUBMED,
                    displayName = "PubMed",
                    status = SourceFetchStatus.EMPTY,
                    reason = "No matching items returned",
                    itemCount = 0
                )
                else -> SourceSyncResult(
                    sourceId = MedicalUpdatesSourceRegistry.SOURCE_PUBMED,
                    displayName = "PubMed",
                    status = SourceFetchStatus.OK,
                    itemCount = pubMedDrafts.size
                )
            }
        )

        // 2. Curated Journals (14 unique ICU/neuro/respiratory journals queried via PubMed [Journal])
        val journalDrafts = mutableListOf<MedicalUpdateDraft>()
        var journalFailure: String? = null
        val topicQueries = enabledTopics.map { it.query }.take(5)
        val topicLabels = enabledTopics.map { it.label }.toSet()
        for (batch in MedicalUpdatesSourceRegistry.curatedJournalNames.chunked(7)) {
            try {
                val url = buildPubMedJournalBatchEsearchUrl(
                    topicQueries = topicQueries,
                    journals = batch,
                    retMax = 12
                )
                val searchJson = executeGetWithRetry(url)
                val pmids = MedicalUpdatesParser.parsePubMedEsearchIds(searchJson)
                if (pmids.isNotEmpty()) {
                    val xml = executeGetWithRetry(buildPubMedEfetchUrl(pmids))
                    val parsed = MedicalUpdatesParser.parsePubMedXml(
                        xml = xml,
                        sourceId = MedicalUpdatesSourceRegistry.SOURCE_CURATED_JOURNALS,
                        topicKeys = topicLabels,
                        fetchedAtMillis = fetchedAt
                    )
                    journalDrafts.addAll(parsed)
                }
            } catch (e: Exception) {
                journalFailure = shortErrorReason(e)
            }
        }
        allDrafts.addAll(journalDrafts)
        results.add(
            when {
                journalFailure != null && journalDrafts.isEmpty() -> SourceSyncResult(
                    sourceId = MedicalUpdatesSourceRegistry.SOURCE_CURATED_JOURNALS,
                    displayName = "Curated Journals (14)",
                    status = SourceFetchStatus.FAILED,
                    reason = journalFailure,
                    itemCount = 0
                )
                journalFailure != null -> SourceSyncResult(
                    sourceId = MedicalUpdatesSourceRegistry.SOURCE_CURATED_JOURNALS,
                    displayName = "Curated Journals (14)",
                    status = SourceFetchStatus.FAILED,
                    reason = "Partial: $journalFailure",
                    itemCount = journalDrafts.size
                )
                journalDrafts.isEmpty() -> SourceSyncResult(
                    sourceId = MedicalUpdatesSourceRegistry.SOURCE_CURATED_JOURNALS,
                    displayName = "Curated Journals (14)",
                    status = SourceFetchStatus.EMPTY,
                    reason = "No matching recent journal items",
                    itemCount = 0
                )
                else -> SourceSyncResult(
                    sourceId = MedicalUpdatesSourceRegistry.SOURCE_CURATED_JOURNALS,
                    displayName = "Curated Journals (14)",
                    status = SourceFetchStatus.OK,
                    itemCount = journalDrafts.size
                )
            }
        )

        // 3. Europe PMC followed topics query
        val epmcDrafts = mutableListOf<MedicalUpdateDraft>()
        var epmcFailure: String? = null
        for (topic in enabledTopics.filter { !it.guidelinesOnly }) {
            try {
                val url = buildEuropePmcUrl(topicQuery = topic.query, pageSize = 12)
                val json = executeGetWithRetry(url)
                val parsed = MedicalUpdatesParser.parseEuropePmcJson(
                    json = json,
                    sourceId = MedicalUpdatesSourceRegistry.SOURCE_EUROPE_PMC,
                    topicKeys = setOf(topic.label),
                    fetchedAtMillis = fetchedAt
                )
                epmcDrafts.addAll(parsed)
            } catch (e: Exception) {
                epmcFailure = shortErrorReason(e)
            }
        }
        allDrafts.addAll(epmcDrafts)
        results.add(
            when {
                epmcFailure != null && epmcDrafts.isEmpty() -> SourceSyncResult(
                    sourceId = MedicalUpdatesSourceRegistry.SOURCE_EUROPE_PMC,
                    displayName = "Europe PMC",
                    status = SourceFetchStatus.FAILED,
                    reason = epmcFailure,
                    itemCount = 0
                )
                epmcFailure != null -> SourceSyncResult(
                    sourceId = MedicalUpdatesSourceRegistry.SOURCE_EUROPE_PMC,
                    displayName = "Europe PMC",
                    status = SourceFetchStatus.FAILED,
                    reason = "Partial: $epmcFailure",
                    itemCount = epmcDrafts.size
                )
                epmcDrafts.isEmpty() -> SourceSyncResult(
                    sourceId = MedicalUpdatesSourceRegistry.SOURCE_EUROPE_PMC,
                    displayName = "Europe PMC",
                    status = SourceFetchStatus.EMPTY,
                    reason = "No matching items returned",
                    itemCount = 0
                )
                else -> SourceSyncResult(
                    sourceId = MedicalUpdatesSourceRegistry.SOURCE_EUROPE_PMC,
                    displayName = "Europe PMC",
                    status = SourceFetchStatus.OK,
                    itemCount = epmcDrafts.size
                )
            }
        )

        // 4. Europe PMC Guideline Query Variant (runtime probe + guarded fetch)
        val guidelineVariantDrafts = mutableListOf<MedicalUpdateDraft>()
        val sampleTopic = enabledTopics.first().query
        val verified = verifyEuropePmcGuidelineQuery(sampleTopic)
        if (verified) {
            var variantFailure: String? = null
            for (topic in enabledTopics.take(5)) {
                try {
                    val url = buildEuropePmcGuidelineVariantUrl(topic.query, pageSize = 8)
                    val json = executeGetWithRetry(url)
                    val parsed = MedicalUpdatesParser.parseEuropePmcJson(
                        json = json,
                        sourceId = MedicalUpdatesSourceRegistry.SOURCE_EUROPE_PMC_GUIDELINES,
                        topicKeys = setOf(topic.label),
                        fetchedAtMillis = fetchedAt
                    ).filter { it.isGuideline }
                    guidelineVariantDrafts.addAll(parsed)
                } catch (e: Exception) {
                    variantFailure = shortErrorReason(e)
                }
            }
            allDrafts.addAll(guidelineVariantDrafts)
            results.add(
                when {
                    variantFailure != null && guidelineVariantDrafts.isEmpty() -> SourceSyncResult(
                        sourceId = MedicalUpdatesSourceRegistry.SOURCE_EUROPE_PMC_GUIDELINES,
                        displayName = "Europe PMC Guidelines",
                        status = SourceFetchStatus.FAILED,
                        reason = variantFailure
                    )
                    guidelineVariantDrafts.isEmpty() -> SourceSyncResult(
                        sourceId = MedicalUpdatesSourceRegistry.SOURCE_EUROPE_PMC_GUIDELINES,
                        displayName = "Europe PMC Guidelines",
                        status = SourceFetchStatus.EMPTY,
                        reason = "Verified filter returned 0 guideline records"
                    )
                    else -> SourceSyncResult(
                        sourceId = MedicalUpdatesSourceRegistry.SOURCE_EUROPE_PMC_GUIDELINES,
                        displayName = "Europe PMC Guidelines",
                        status = SourceFetchStatus.OK,
                        itemCount = guidelineVariantDrafts.size
                    )
                }
            )
        } else {
            results.add(
                SourceSyncResult(
                    sourceId = MedicalUpdatesSourceRegistry.SOURCE_EUROPE_PMC_GUIDELINES,
                    displayName = "Europe PMC Guidelines",
                    status = SourceFetchStatus.EMPTY,
                    reason = "NOT VERIFIED / غير متحقق: Skipped PUB_TYPE guideline filter"
                )
            )
        }

        return UpdatesSourceFetchOutput(
            sourceResults = results,
            drafts = allDrafts,
            europePmcGuidelineVariantVerified = verified
        )
    }

    private fun shortErrorReason(e: Exception): String {
        val detail = when (e) {
            is MedicalUpdatesHttpException -> "HTTP ${e.statusCode}"
            is SocketTimeoutException -> "Request timed out"
            else -> (e.message ?: e::class.java.simpleName).take(80)
        }
        val exName = e::class.java.simpleName
        return "تعذر استرداد البيانات • Network retrieval failed [$exName]: $detail"
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    companion object {
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val req = chain.request().newBuilder()
                    .header(
                        "User-Agent",
                        "AlAnharScientificJournal/1.0 (Al-Anhar Specialized Hospital; mailto:research@alanharhospital.org)"
                    )
                    .build()
                chain.proceed(req)
            }
            .build()
    }
}
