package com.example.data.local

import android.content.Context
import android.content.SharedPreferences
import com.example.domain.taxonomy.MedicalTaxonomy
import com.example.domain.updates.FollowedTopic
import com.example.domain.updates.MedicalUpdatesConstants
import com.example.domain.updates.SourceFetchStatus
import com.example.domain.updates.SourceSyncResult
import com.example.domain.updates.TopicQueryValidator
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

interface KeyValueStorage {
    fun getString(key: String): String?
    fun putString(key: String, value: String)
    fun getLong(key: String, default: Long): Long
    fun putLong(key: String, value: Long)
}

class SharedPreferencesStorage(
    private val prefs: SharedPreferences
) : KeyValueStorage {
    override fun getString(key: String): String? = prefs.getString(key, null)
    override fun putString(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
    }

    override fun getLong(key: String, default: Long): Long = prefs.getLong(key, default)
    override fun putLong(key: String, value: Long) {
        prefs.edit().putLong(key, value).apply()
    }
}

class FollowedTopicsStore(
    private val storage: KeyValueStorage
) {
    private val moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val topicsListType = Types.newParameterizedType(List::class.java, FollowedTopic::class.java)
    private val topicsAdapter = moshi.adapter<List<FollowedTopic>>(topicsListType)

    private val statusesListType = Types.newParameterizedType(List::class.java, SourceSyncResult::class.java)
    private val statusesAdapter = moshi.adapter<List<SourceSyncResult>>(statusesListType)

    fun getTopics(uid: String): List<FollowedTopic> {
        val raw = storage.getString(topicsKey(uid)).orEmpty()
        if (raw.isBlank()) return emptyList()
        return try {
            topicsAdapter.fromJson(raw).orEmpty()
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun addTopic(
        uid: String,
        label: String,
        rawQuery: String,
        guidelinesOnly: Boolean = false,
        isFromTaxonomy: Boolean = false
    ): Result<List<FollowedTopic>> {
        val sanitizedQuery = TopicQueryValidator.sanitizeQuery(rawQuery)
        if (sanitizedQuery.isEmpty()) {
            return Result.failure(IllegalArgumentException("Topic query cannot be empty"))
        }
        val current = getTopics(uid).toMutableList()
        if (current.size >= MedicalUpdatesConstants.MAX_FOLLOWED_TOPICS) {
            return Result.failure(
                IllegalStateException("Maximum ${MedicalUpdatesConstants.MAX_FOLLOWED_TOPICS} followed topics reached")
            )
        }
        val cleanLabel = label.trim().ifBlank { sanitizedQuery }.take(MedicalUpdatesConstants.MAX_TOPIC_QUERY_LENGTH)
        val alreadyExists = current.any {
            it.query.equals(sanitizedQuery, ignoreCase = true) ||
                it.label.equals(cleanLabel, ignoreCase = true)
        }
        if (alreadyExists) {
            return Result.failure(IllegalArgumentException("Topic is already followed"))
        }
        current.add(
            FollowedTopic(
                id = UUID.randomUUID().toString(),
                label = cleanLabel,
                query = sanitizedQuery,
                enabled = true,
                guidelinesOnly = guidelinesOnly,
                isFromTaxonomy = isFromTaxonomy
            )
        )
        saveTopics(uid, current)
        return Result.success(current)
    }

    fun toggleTopicEnabled(uid: String, topicId: String): List<FollowedTopic> {
        val updated = getTopics(uid).map { topic ->
            if (topic.id == topicId) topic.copy(enabled = !topic.enabled) else topic
        }
        saveTopics(uid, updated)
        return updated
    }

    fun toggleTopicGuidelinesOnly(uid: String, topicId: String): List<FollowedTopic> {
        val updated = getTopics(uid).map { topic ->
            if (topic.id == topicId) topic.copy(guidelinesOnly = !topic.guidelinesOnly) else topic
        }
        saveTopics(uid, updated)
        return updated
    }

    fun removeTopic(uid: String, topicId: String): List<FollowedTopic> {
        val updated = getTopics(uid).filterNot { it.id == topicId }
        saveTopics(uid, updated)
        return updated
    }

    fun getLastSyncMillis(uid: String): Long = storage.getLong(lastSyncKey(uid), 0L)

    fun setLastSyncMillis(uid: String, millis: Long) {
        storage.putLong(lastSyncKey(uid), millis)
    }

    fun getLastSourceStatuses(uid: String): List<SourceSyncResult> {
        val raw = storage.getString(sourceStatusKey(uid)).orEmpty()
        if (raw.isBlank()) return emptyList()
        return try {
            statusesAdapter.fromJson(raw).orEmpty()
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun setLastSourceStatuses(uid: String, statuses: List<SourceSyncResult>) {
        val sanitized = statuses.map {
            SourceSyncResult(
                sourceId = it.sourceId,
                displayName = it.displayName,
                status = SourceFetchStatus.valueOf(it.status.name),
                reason = it.reason,
                itemCount = it.itemCount
            )
        }
        storage.putString(sourceStatusKey(uid), statusesAdapter.toJson(sanitized))
    }

    private fun saveTopics(uid: String, topics: List<FollowedTopic>) {
        storage.putString(topicsKey(uid), topicsAdapter.toJson(topics))
    }

    private fun topicsKey(uid: String) = "topics_v1_${uid.ifBlank { "local" }}"
    private fun lastSyncKey(uid: String) = "last_sync_v1_${uid.ifBlank { "local" }}"
    private fun sourceStatusKey(uid: String) = "source_status_v1_${uid.ifBlank { "local" }}"
}

class MedicalUpdatesPreferences(
    private val store: FollowedTopicsStore
) {
    constructor(context: Context) : this(
        FollowedTopicsStore(
            SharedPreferencesStorage(
                context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            )
        )
    )

    private val _topicsState = MutableStateFlow<List<FollowedTopic>>(emptyList())
    val topicsState: StateFlow<List<FollowedTopic>> = _topicsState.asStateFlow()

    private val _lastSyncMillis = MutableStateFlow(0L)
    val lastSyncMillis: StateFlow<Long> = _lastSyncMillis.asStateFlow()

    private val _sourceStatuses = MutableStateFlow<List<SourceSyncResult>>(emptyList())
    val sourceStatuses: StateFlow<List<SourceSyncResult>> = _sourceStatuses.asStateFlow()

    fun refreshForUser(uid: String) {
        _topicsState.value = store.getTopics(uid)
        _lastSyncMillis.value = store.getLastSyncMillis(uid)
        _sourceStatuses.value = store.getLastSourceStatuses(uid)
    }

    fun getTopics(uid: String): List<FollowedTopic> = store.getTopics(uid)

    fun getLastSyncMillis(uid: String): Long = store.getLastSyncMillis(uid)

    fun addTopic(
        uid: String,
        label: String,
        rawQuery: String,
        guidelinesOnly: Boolean = false,
        isFromTaxonomy: Boolean = false
    ): Result<List<FollowedTopic>> {
        val result = store.addTopic(uid, label, rawQuery, guidelinesOnly, isFromTaxonomy)
        result.onSuccess { _topicsState.value = it }
        return result
    }

    fun toggleTopicEnabled(uid: String, topicId: String) {
        _topicsState.value = store.toggleTopicEnabled(uid, topicId)
    }

    fun toggleTopicGuidelinesOnly(uid: String, topicId: String) {
        _topicsState.value = store.toggleTopicGuidelinesOnly(uid, topicId)
    }

    fun removeTopic(uid: String, topicId: String) {
        _topicsState.value = store.removeTopic(uid, topicId)
    }

    fun recordSyncMetadata(uid: String, syncedAtMillis: Long, statuses: List<SourceSyncResult>) {
        store.setLastSyncMillis(uid, syncedAtMillis)
        store.setLastSourceStatuses(uid, statuses)
        _lastSyncMillis.value = syncedAtMillis
        _sourceStatuses.value = statuses
    }

    fun quickAddSuggestions(): List<Triple<String, String, String>> {
        return MedicalTaxonomy.allDefaultCategories.map { cat ->
            Triple(
                cat.nameEn,
                cat.nameAr,
                TopicQueryValidator.sanitizeQuery(cat.searchQueryTerms)
            )
        }
    }

    companion object {
        private const val PREFS_NAME = "alanhar_medical_updates_prefs"
    }
}
