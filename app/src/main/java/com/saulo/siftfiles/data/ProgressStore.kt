package com.saulo.siftfiles.data

import android.content.Context
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private val Context.siftFilesDataStore by preferencesDataStore(
    name = "sift_files_progress",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }
)

data class StoredProgress(
    val reviewedIds: Set<String> = emptySet(),
    val totalBytesFreed: Long = 0L,
    val totalFilesDeleted: Long = 0L,
    val hideReviewed: Boolean = false,
    val isDarkAmoled: Boolean = true
)

class ProgressStore(context: Context) {
    private val appContext = context.applicationContext
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val pendingLock = Any()
    private val diskMutex = Mutex()

    private val pendingAdd = LinkedHashSet<String>()
    private val pendingRemove = LinkedHashSet<String>()
    private var generation: Long = 0L

    companion object {
        private val KEY_REVIEWED = stringSetPreferencesKey("reviewed_ids")
        private val KEY_BYTES_FREED = longPreferencesKey("total_bytes_freed")
        private val KEY_FILES_DELETED = longPreferencesKey("total_files_deleted")
        private val KEY_HIDE_REVIEWED = booleanPreferencesKey("hide_reviewed")
        private val KEY_DARK_AMOLED = booleanPreferencesKey("dark_amoled")
        private const val MAX_STORED_REVIEWED = 5_000
    }

    val progressFlow: Flow<StoredProgress> = appContext.siftFilesDataStore.data.map { prefs: Preferences ->
        StoredProgress(
            reviewedIds = prefs[KEY_REVIEWED] ?: emptySet(),
            totalBytesFreed = prefs[KEY_BYTES_FREED] ?: 0L,
            totalFilesDeleted = prefs[KEY_FILES_DELETED] ?: 0L,
            hideReviewed = prefs[KEY_HIDE_REVIEWED] ?: false,
            isDarkAmoled = prefs[KEY_DARK_AMOLED] ?: true
        )
    }

    fun applyPending(base: Set<String>): Set<String> = synchronized(pendingLock) {
        if (pendingAdd.isEmpty() && pendingRemove.isEmpty()) return base
        base.toMutableSet().apply {
            removeAll(pendingRemove)
            addAll(pendingAdd)
        }
    }

    fun queueMarkReviewed(id: String) {
        synchronized(pendingLock) {
            pendingRemove.remove(id)
            pendingAdd.add(id)
            generation++
        }
    }

    fun queueUnmarkReviewed(id: String) {
        synchronized(pendingLock) {
            pendingAdd.remove(id)
            pendingRemove.add(id)
            generation++
        }
    }

    fun flushAsync() {
        ioScope.launch { flushNow() }
    }

    suspend fun flushNow() {
        diskMutex.withLock {
            val toAdd: Set<String>
            val toRemove: Set<String>
            val gen: Long
            synchronized(pendingLock) {
                if (pendingAdd.isEmpty() && pendingRemove.isEmpty()) return@withLock
                toAdd = pendingAdd.toSet()
                toRemove = pendingRemove.toSet()
                gen = generation
                pendingAdd.clear()
                pendingRemove.clear()
            }

            try {
                appContext.siftFilesDataStore.edit { prefs ->
                    val current = (prefs[KEY_REVIEWED] ?: emptySet()).toMutableSet()
                    current.removeAll(toRemove)
                    current.addAll(toAdd)
                    prefs[KEY_REVIEWED] = capSet(current)
                }
            } catch (_: Exception) {
                synchronized(pendingLock) {
                    if (generation == gen) {
                        pendingAdd.addAll(toAdd)
                        pendingRemove.addAll(toRemove)
                    }
                }
            }
        }
    }

    suspend fun recordDeletion(deletedIds: Set<String>, freedBytes: Long) {
        diskMutex.withLock {
            val toAdd: Set<String>
            val toRemove: Set<String>
            synchronized(pendingLock) {
                pendingAdd.removeAll(deletedIds)
                pendingRemove.removeAll(deletedIds)
                toAdd = pendingAdd.toSet()
                toRemove = pendingRemove.toSet()
                pendingAdd.clear()
                pendingRemove.clear()
                generation++
            }
            appContext.siftFilesDataStore.edit { prefs ->
                val current = (prefs[KEY_REVIEWED] ?: emptySet()).toMutableSet()
                current.removeAll(toRemove)
                current.addAll(toAdd)
                current.removeAll(deletedIds)
                prefs[KEY_REVIEWED] = capSet(current)
                prefs[KEY_BYTES_FREED] = (prefs[KEY_BYTES_FREED] ?: 0L) + freedBytes
                prefs[KEY_FILES_DELETED] = (prefs[KEY_FILES_DELETED] ?: 0L) + deletedIds.size
            }
        }
    }

    suspend fun setHideReviewed(hide: Boolean) {
        appContext.siftFilesDataStore.edit { prefs ->
            prefs[KEY_HIDE_REVIEWED] = hide
        }
    }

    suspend fun setDarkAmoled(enabled: Boolean) {
        appContext.siftFilesDataStore.edit { prefs ->
            prefs[KEY_DARK_AMOLED] = enabled
        }
    }

    suspend fun resetReviewedProgress() {
        diskMutex.withLock {
            synchronized(pendingLock) {
                pendingAdd.clear()
                pendingRemove.clear()
                generation++
            }
            appContext.siftFilesDataStore.edit { prefs ->
                prefs[KEY_REVIEWED] = emptySet()
            }
        }
    }

    private fun capSet(set: MutableSet<String>): Set<String> {
        if (set.size <= MAX_STORED_REVIEWED) return set
        return set.toList().takeLast(MAX_STORED_REVIEWED).toSet()
    }
}
