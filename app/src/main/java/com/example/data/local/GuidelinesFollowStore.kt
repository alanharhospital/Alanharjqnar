package com.example.data.local

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Persistent local store tracking user-followed guideline source IDs without an artificial item cap.
 */
class GuidelinesFollowStore internal constructor(
    private val prefs: SharedPreferences
) {
    constructor(context: Context) : this(
        (context.applicationContext ?: context).getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    )

    private val lock = Any()
    private val _followedSourceIds = MutableStateFlow(loadPersistedIds())
    val followedSourceIds: StateFlow<Set<String>> = _followedSourceIds.asStateFlow()

    fun isFollowed(sourceId: String): Boolean {
        val cleanId = sourceId.trim()
        if (cleanId.isEmpty()) return false
        return cleanId in _followedSourceIds.value
    }

    fun toggleFollow(sourceId: String): Boolean {
        val cleanId = sourceId.trim()
        if (cleanId.isEmpty()) return false
        synchronized(lock) {
            val updated = LinkedHashSet(_followedSourceIds.value)
            val nowFollowed = if (cleanId in updated) {
                updated.remove(cleanId)
                false
            } else {
                updated.add(cleanId)
                true
            }
            persistLocked(updated)
            return nowFollowed
        }
    }

    fun follow(sourceId: String) {
        val cleanId = sourceId.trim()
        if (cleanId.isEmpty()) return
        synchronized(lock) {
            val current = _followedSourceIds.value
            if (cleanId in current) return
            val updated = LinkedHashSet(current)
            updated.add(cleanId)
            persistLocked(updated)
        }
    }

    fun unfollow(sourceId: String) {
        val cleanId = sourceId.trim()
        if (cleanId.isEmpty()) return
        synchronized(lock) {
            val current = _followedSourceIds.value
            if (cleanId !in current) return
            val updated = LinkedHashSet(current)
            updated.remove(cleanId)
            persistLocked(updated)
        }
    }

    fun getFollowedCount(): Int {
        return _followedSourceIds.value.size
    }

    fun clearAll() {
        synchronized(lock) {
            if (_followedSourceIds.value.isEmpty() && !prefs.contains(KEY_FOLLOWED_SOURCE_IDS)) {
                return
            }
            prefs.edit().remove(KEY_FOLLOWED_SOURCE_IDS).apply()
            _followedSourceIds.value = emptySet()
        }
    }

    private fun loadPersistedIds(): Set<String> {
        val raw = prefs.getStringSet(KEY_FOLLOWED_SOURCE_IDS, null) ?: return emptySet()
        return raw.map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
    }

    private fun persistLocked(updated: Set<String>) {
        val snapshot = updated.toSet()
        prefs.edit()
            .putStringSet(KEY_FOLLOWED_SOURCE_IDS, LinkedHashSet(snapshot))
            .apply()
        _followedSourceIds.value = snapshot
    }

    companion object {
        internal const val PREFS_NAME = "alanhar_guidelines_follow_prefs"
        private const val KEY_FOLLOWED_SOURCE_IDS = "followed_source_ids"
    }
}
