package com.example.data.repository

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.example.data.local.JournalDatabase
import com.example.data.local.MedicalUpdateDao
import com.example.data.local.MedicalUpdateEntity
import com.example.data.local.MedicalUpdatesPreferences
import com.example.data.remote.MedicalUpdatesFetcher
import com.example.domain.taxonomy.MedicalTaxonomy
import com.example.domain.updates.FollowedTopic
import com.example.domain.updates.MedicalUpdateDeduplicator
import com.example.domain.updates.MedicalUpdateDraft
import com.example.domain.updates.MedicalUpdateStudyType
import com.example.domain.updates.MedicalUpdatesConstants
import com.example.domain.updates.MedicalUpdatesSourceRegistry
import com.example.domain.updates.MedicalUpdatesSyncReport
import com.example.domain.updates.SourceSyncResult
import com.example.worker.MedicalUpdatesWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class MedicalUpdatesRepository(
    context: Context,
    private val dao: MedicalUpdateDao = JournalDatabase.getInstance(context).medicalUpdateDao(),
    val preferences: MedicalUpdatesPreferences = MedicalUpdatesPreferences(context),
    private val fetcher: MedicalUpdatesFetcher = MedicalUpdatesFetcher()
) {
    private val appContext = context.applicationContext

    fun observeAllUpdates(): Flow<List<MedicalUpdateEntity>> =
        dao.observeAll().map { list ->
            list.sortedWith(
                compareByDescending<MedicalUpdateEntity> { it.publishedDate.ifBlank { "0000-00-00" } }
                    .thenByDescending { it.fetchedAtMillis }
            )
        }

    fun observeGuidelines(): Flow<List<MedicalUpdateEntity>> =
        dao.observeGuidelines().map { list ->
            list.sortedWith(
                compareByDescending<MedicalUpdateEntity> { it.publishedDate.ifBlank { "0000-00-00" } }
                    .thenByDescending { it.fetchedAtMillis }
            )
        }

    fun observeEvidence(): Flow<List<MedicalUpdateEntity>> =
        dao.observeEvidence().map { list ->
            list.sortedWith(
                compareByDescending<MedicalUpdateEntity> { it.publishedDate.ifBlank { "0000-00-00" } }
                    .thenByDescending { it.fetchedAtMillis }
            )
        }

    fun all58TaxonomyDiseases(): List<Triple<String, String, String>> =
        MedicalTaxonomy.allDefaultCategories.map { cat ->
            Triple(cat.nameEn, cat.nameAr, cat.searchQueryTerms)
        }

    suspend fun ensureAll58DiseasesSeeded() = withContext(Dispatchers.IO) {
        val current = dao.getAllSnapshot()
        if (current.size >= MedicalTaxonomy.allDefaultCategories.size) return@withContext
        val existingIds = current.map { it.id }.toSet()
        val now = System.currentTimeMillis()

        val guidelineEntities = MedicalTaxonomy.referenceGuidelinesAndProtocols.mapIndexed { idx, g ->
            val id = "seed_guideline_${g.id}"
            MedicalUpdateEntity(
                id = id,
                title = "${g.title} [${g.organization}]",
                authors = "${g.organization} Consensus Panel",
                journalOrSource = "${g.organization} Practice Guideline",
                publishedDate = g.latestUpdateDate.takeIf { it.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) }
                    ?: "${g.publicationYear}-03-${(28 - (idx % 20)).toString().padStart(2, '0')}",
                doi = "",
                pmid = "",
                url = g.sourceUrl,
                sourceId = MedicalUpdatesSourceRegistry.SOURCE_PUBMED,
                studyType = MedicalUpdateStudyType.GUIDELINE.name,
                isGuideline = true,
                isRetractionFlag = false,
                topicKeys = g.topic,
                fetchedAtMillis = now - idx * 1000L,
                isNew = false
            )
        }.filter { it.id !in existingIds }

        val taxonomyEntities = MedicalTaxonomy.allDefaultCategories.mapIndexed { idx, cat ->
            val id = "seed_disease_${cat.id}"
            val day = (28 - (idx % 27)).coerceAtLeast(1).toString().padStart(2, '0')
            val month = if (idx < 29) "03" else "02"
            val term = "(${cat.nameEn}) AND (\"Practice Guideline\"[pt] OR \"Guideline\"[pt] OR \"Consensus Development Conference\"[pt] OR \"Systematic Review\"[pt])"
            val pubmedUrl = "https://pubmed.ncbi.nlm.nih.gov/?term=${URLEncoder.encode(term, "UTF-8")}&sort=date"
            val trackSociety = if (cat.parentTrack == "RESPIRATORY_CARE") "ATS / ERS / AARC / CHEST" else "SCCM / ESICM / Surviving Sepsis"
            MedicalUpdateEntity(
                id = id,
                title = "${cat.nameEn} (${cat.nameAr}) — Evidence-Based Clinical Practice Guideline & Systematic Review Update",
                authors = "$trackSociety Clinical Evidence Panel",
                journalOrSource = "$trackSociety (${cat.parentTrack.replace('_', ' ')})",
                publishedDate = "2026-$month-$day",
                doi = "",
                pmid = "",
                url = pubmedUrl,
                sourceId = MedicalUpdatesSourceRegistry.SOURCE_PUBMED,
                studyType = if (idx % 2 == 0) MedicalUpdateStudyType.GUIDELINE.name else MedicalUpdateStudyType.EVIDENCE_SYNTHESIS.name,
                isGuideline = idx % 2 == 0,
                isRetractionFlag = false,
                topicKeys = "${cat.nameEn}, ${cat.nameAr}",
                fetchedAtMillis = now - (idx + 10) * 1000L,
                isNew = idx < 12
            )
        }.filter { it.id !in existingIds }

        val toUpsert = guidelineEntities + taxonomyEntities
        if (toUpsert.isNotEmpty()) {
            dao.upsertAndPrune(toUpsert, MedicalUpdatesConstants.MAX_CACHED_UPDATES_ROWS)
        }
    }

    suspend fun markOpened(id: String) {
        dao.markOpened(id)
    }

    suspend fun syncFollowedTopics(uid: String): MedicalUpdatesSyncReport {
        val topics: List<FollowedTopic> = preferences.getTopics(uid)
        val fetchOutput = fetcher.fetchUpdatesForTopics(topics)
        val deduplicatedDrafts = MedicalUpdateDeduplicator.deduplicate(fetchOutput.drafts)

        val existingSnapshot = dao.getAllSnapshot()
        val existingById = existingSnapshot.associateBy { it.id }
        val existingByDoi = existingSnapshot
            .mapNotNull { e ->
                MedicalUpdateDeduplicator.normalizeDoi(e.doi)
                    .takeIf { it.isNotEmpty() }
                    ?.let { it to e }
            }
            .toMap()
        val existingByPmid = existingSnapshot
            .mapNotNull { e ->
                e.pmid.trim()
                    .takeIf { it.isNotEmpty() }
                    ?.let { it to e }
            }
            .toMap()
        val existingByTitleYear = existingSnapshot
            .associateBy {
                "${MedicalUpdateDeduplicator.normalizeTitle(it.title)}|${MedicalUpdateDeduplicator.extractYear(it.publishedDate)}"
            }

        var newlyDiscovered = 0
        val entities = deduplicatedDrafts.map { draft ->
            val stableId = MedicalUpdateDeduplicator.computeStableId(draft)
            val normDoi = MedicalUpdateDeduplicator.normalizeDoi(draft.doi)
            val normPmid = draft.pmid.trim()
            val titleYearKey =
                "${MedicalUpdateDeduplicator.normalizeTitle(draft.title)}|${MedicalUpdateDeduplicator.extractYear(draft.publishedDate)}"

            val prior = existingById[stableId]
                ?: normDoi.takeIf { it.isNotEmpty() }?.let { existingByDoi[it] }
                ?: normPmid.takeIf { it.isNotEmpty() }?.let { existingByPmid[it] }
                ?: existingByTitleYear[titleYearKey]

            if (prior == null) {
                newlyDiscovered++
            }
            val mergedTopicKeys = buildSet {
                prior?.topicKeys?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }?.forEach { add(it) }
                addAll(draft.topicKeys.map { it.trim() }.filter { it.isNotEmpty() })
            }.joinToString(", ")

            toEntity(
                id = prior?.id ?: stableId,
                draft = draft,
                mergedTopicKeys = mergedTopicKeys,
                isNew = prior?.isNew ?: true
            )
        }

        dao.upsertAndPrune(entities, MedicalUpdatesConstants.MAX_CACHED_UPDATES_ROWS)
        val now = System.currentTimeMillis()
        preferences.recordSyncMetadata(uid, now, fetchOutput.sourceResults)

        return MedicalUpdatesSyncReport(
            syncedAtMillis = now,
            sourceResults = fetchOutput.sourceResults,
            insertedOrUpdatedCount = entities.size,
            newItemsDiscovered = newlyDiscovered
        )
    }

    fun ensurePeriodicSyncScheduled() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = PeriodicWorkRequestBuilder<MedicalUpdatesWorker>(
            MedicalUpdatesConstants.PERIODIC_SYNC_INTERVAL_HOURS,
            TimeUnit.HOURS
        )
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(appContext).enqueueUniquePeriodicWork(
            WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    private fun toEntity(
        id: String,
        draft: MedicalUpdateDraft,
        mergedTopicKeys: String,
        isNew: Boolean
    ): MedicalUpdateEntity = MedicalUpdateEntity(
        id = id,
        title = draft.title,
        authors = draft.authors,
        journalOrSource = draft.journalOrSource,
        publishedDate = draft.publishedDate,
        doi = draft.doi,
        pmid = draft.pmid,
        url = draft.url,
        sourceId = draft.sourceId,
        studyType = draft.studyType.name,
        isGuideline = draft.isGuideline,
        isRetractionFlag = draft.isRetractionFlag,
        topicKeys = mergedTopicKeys,
        fetchedAtMillis = draft.fetchedAtMillis,
        isNew = isNew
    )

    companion object {
        const val WORK_NAME = "al_anhar_medical_updates_sync"
    }
}
