package com.example.data.local

import android.content.SharedPreferences
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors

class GuidelinesFollowStoreTest {

    private class InMemorySharedPreferences : SharedPreferences {
        private val data = LinkedHashMap<String, Any?>()
        private val listeners = LinkedHashSet<SharedPreferences.OnSharedPreferenceChangeListener>()
        var applyCount: Int = 0
            private set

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

        @Synchronized
        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) {
            if (listener != null) listeners.add(listener)
        }

        @Synchronized
        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) {
            if (listener != null) listeners.remove(listener)
        }

        private inner class InMemoryEditor : SharedPreferences.Editor {
            private val pending = LinkedHashMap<String, Any?>()
            private val removals = LinkedHashSet<String>()
            private var clearRequested = false

            override fun putString(key: String?, value: String?): SharedPreferences.Editor = apply {
                if (key != null) {
                    removals.remove(key)
                    pending[key] = value
                }
            }

            override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor = apply {
                if (key != null) {
                    removals.remove(key)
                    pending[key] = values?.let { LinkedHashSet(it) }
                }
            }

            override fun putInt(key: String?, value: Int): SharedPreferences.Editor = apply {
                if (key != null) {
                    removals.remove(key)
                    pending[key] = value
                }
            }

            override fun putLong(key: String?, value: Long): SharedPreferences.Editor = apply {
                if (key != null) {
                    removals.remove(key)
                    pending[key] = value
                }
            }

            override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = apply {
                if (key != null) {
                    removals.remove(key)
                    pending[key] = value
                }
            }

            override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = apply {
                if (key != null) {
                    removals.remove(key)
                    pending[key] = value
                }
            }

            override fun remove(key: String?): SharedPreferences.Editor = apply {
                if (key != null) {
                    pending.remove(key)
                    removals.add(key)
                }
            }

            override fun clear(): SharedPreferences.Editor = apply {
                clearRequested = true
                pending.clear()
                removals.clear()
            }

            override fun commit(): Boolean {
                commitChanges()
                return true
            }

            override fun apply() {
                synchronized(this@InMemorySharedPreferences) {
                    applyCount++
                }
                commitChanges()
            }

            private fun commitChanges() {
                synchronized(this@InMemorySharedPreferences) {
                    if (clearRequested) {
                        data.clear()
                    }
                    removals.forEach { data.remove(it) }
                    pending.forEach { (k, v) ->
                        if (v == null) data.remove(k) else data[k] = v
                    }
                }
            }
        }
    }

    @Test
    fun followAndUnfollow_updateStateAndPersistImmediately() {
        val prefs = InMemorySharedPreferences()
        val store = GuidelinesFollowStore(prefs)

        assertEquals(0, store.getFollowedCount())
        assertFalse(store.isFollowed("ANH-0001"))

        store.follow("ANH-0001")
        assertTrue(store.isFollowed("ANH-0001"))
        assertEquals(1, store.getFollowedCount())
        assertEquals(1, prefs.applyCount)

        // Blank and duplicate follow calls do not alter count
        store.follow("   ")
        store.follow("ANH-0001")
        assertEquals(1, store.getFollowedCount())

        store.follow("ANH-0002")
        assertEquals(setOf("ANH-0001", "ANH-0002"), store.followedSourceIds.value)

        // New instance backed by same SharedPreferences loads persisted state
        val reloaded = GuidelinesFollowStore(prefs)
        assertEquals(setOf("ANH-0001", "ANH-0002"), reloaded.followedSourceIds.value)
        assertEquals(2, reloaded.getFollowedCount())

        reloaded.unfollow("ANH-0001")
        assertFalse(reloaded.isFollowed("ANH-0001"))
        assertTrue(reloaded.isFollowed("ANH-0002"))
        assertEquals(1, reloaded.getFollowedCount())
    }

    @Test
    fun toggleFollow_returnsExpectedBooleanAndClearsAll() {
        val prefs = InMemorySharedPreferences()
        val store = GuidelinesFollowStore(prefs)

        assertTrue(store.toggleFollow("ANH-0020"))
        assertTrue(store.isFollowed("ANH-0020"))
        assertEquals(1, store.getFollowedCount())

        assertFalse(store.toggleFollow("ANH-0020"))
        assertFalse(store.isFollowed("ANH-0020"))
        assertEquals(0, store.getFollowedCount())

        assertFalse(store.toggleFollow("   "))

        store.follow("ANH-0030")
        store.follow("ANH-0031")
        assertEquals(2, store.getFollowedCount())

        store.clearAll()
        assertEquals(0, store.getFollowedCount())
        assertTrue(store.followedSourceIds.value.isEmpty())

        val reloaded = GuidelinesFollowStore(prefs)
        assertEquals(0, reloaded.getFollowedCount())
    }

    @Test
    fun stateFlow_emitsEveryUpdateInOrder() = runTest {
        val prefs = InMemorySharedPreferences()
        val store = GuidelinesFollowStore(prefs)
        val emissions = mutableListOf<Set<String>>()

        val job = launch(UnconfinedTestDispatcher(testScheduler)) {
            store.followedSourceIds.take(4).toList(emissions)
        }

        store.follow("ANH-0001")
        store.toggleFollow("ANH-0002")
        store.unfollow("ANH-0001")
        job.join()

        assertEquals(
            listOf(
                emptySet(),
                setOf("ANH-0001"),
                setOf("ANH-0001", "ANH-0002"),
                setOf("ANH-0002")
            ),
            emissions
        )
    }

    @Test
    fun unlimitedStorage_persistsMoreThanTwentySources() {
        val prefs = InMemorySharedPreferences()
        val store = GuidelinesFollowStore(prefs)

        for (i in 1..35) {
            val id = "ANH-${i.toString().padStart(4, '0')}"
            assertTrue(store.toggleFollow(id))
        }

        assertEquals(35, store.getFollowedCount())
        val reloaded = GuidelinesFollowStore(prefs)
        assertEquals(35, reloaded.getFollowedCount())
    }

    @Test
    fun concurrentFollows_doNotDropUpdates() {
        val prefs = InMemorySharedPreferences()
        val store = GuidelinesFollowStore(prefs)
        val threads = 4
        val perThread = 15
        val executor = Executors.newFixedThreadPool(threads)
        val latch = CountDownLatch(threads)

        try {
            for (t in 0 until threads) {
                executor.submit {
                    try {
                        for (i in 0 until perThread) {
                            store.follow("SRC_${t}_$i")
                        }
                    } finally {
                        latch.countDown()
                    }
                }
            }
            latch.await()
        } finally {
            executor.shutdownNow()
        }

        assertEquals(threads * perThread, store.getFollowedCount())
        assertEquals(threads * perThread, GuidelinesFollowStore(prefs).getFollowedCount())
    }
}
