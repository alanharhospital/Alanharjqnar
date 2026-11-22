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
import com.example.domain.updates.FollowedTopic
import com.example.domain.updates.MedicalUpdateDeduplicator
import com.example.domain.updates.MedicalUpdateDraft
import com.example.domain.updates.MedicalUpdatesConstants
import com.example.domain.updates.MedicalUpdatesSyncReport
import com.example.domain.updates.SourceSyncResult
import com.example.worker.MedicalUpdatesWorker
import kotlinx.coroutines.flow.Flow
import java.util.concurrent.TimeUnit

class MedicalUpdatesRepository(
    context: Context,
    private val dao: MedicalUpdateDao = JournalDatabase.getInstance(context).medicalUpdateDao(),
    val preferences: MedicalUpdatesPreferences = MedicalUpdatesPreferences(context),
    private val fetcher: MedicalUpdatesFetcher = MedicalUpdatesFetcher()
) {
    private val appContext = context.applicationContext

    fun observeAllUpdates(): Flow<List<MedicalUpdateEntity>> = dao.observeAll()

    fun observeGuidelines(): Flow<List<MedicalUpdateEntity>> = dao.observeGuidelines()

    fun observeEvidence(): Flow<List<MedicalUpdateEntity>> = dao.observeEvidence()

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
