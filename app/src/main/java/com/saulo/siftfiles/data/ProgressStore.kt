package com.saulo.siftfiles.data

import android.content.Context
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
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
    val totalFilesDeleted: Long = 0L
)

class ProgressStore(context: Context) {
    private val appContext = context.applicationContext
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val pendingLock = Any()
    private val diskMutex = Mutex()

    private val pendingAdd = LinkedHashSet<String>()
    private val pendingRemove = LinkedHashSet<String>()

    companion object {
        private val KEY_REVIEWED = stringSetPreferencesKey("reviewed_ids")
        private val KEY_BYTES_FREED = longPreferencesKey("total_bytes_freed")
        private val KEY_FILES_DELETED = longPreferencesKey("total_files_deleted")
    }

    val progressFlow: Flow<StoredProgress> = appContext.siftFilesDataStore.data.map { prefs: Preferences ->
        StoredProgress(
            reviewedIds = prefs[KEY_REVIEWED] ?: emptySet(),
            totalBytesFreed = prefs[KEY_BYTES_FREED] ?: 0L,
            totalFilesDeleted = prefs[KEY_FILES_DELETED] ?: 0L
        )
    }

    fun queueMarkReviewed(id: String) {
        synchronized(pendingLock) {
            pendingRemove.remove(id)
            pendingAdd.add(id)
        }
    }

    fun queueUnmarkReviewed(id: String) {
        synchronized(pendingLock) {
            pendingAdd.remove(id)
            pendingRemove.add(id)
        }
    }

    fun flushAsync() {
        ioScope.launch { flushNow() }
    }

    suspend fun flushNow() {
        val toAdd: Set<String>
        val toRemove: Set<String>
        synchronized(pendingLock) {
            if (pendingAdd.isEmpty() && pendingRemove.isEmpty()) return
            toAdd = pendingAdd.toSet()
            toRemove = pendingRemove.toSet()
            pendingAdd.clear()
            pendingRemove.clear()
        }

        diskMutex.withLock {
            try {
                appContext.siftFilesDataStore.edit { prefs ->
                    val current = (prefs[KEY_REVIEWED] ?: emptySet()).toMutableSet()
                    current.removeAll(toRemove)
                    current.addAll(toAdd)
                    prefs[KEY_REVIEWED] = current
                }
            } catch (_: Exception) {
                synchronized(pendingLock) {
                    pendingAdd.addAll(toAdd)
                    pendingRemove.addAll(toRemove)
                }
            }
        }
    }

    suspend fun recordDeletion(deletedIds: Set<String>, freedBytes: Long) {
        synchronized(pendingLock) {
            pendingAdd.removeAll(deletedIds)
            pendingRemove.removeAll(deletedIds)
        }
        diskMutex.withLock {
            appContext.siftFilesDataStore.edit { prefs ->
                val current = (prefs[KEY_REVIEWED] ?: emptySet()).toMutableSet()
                current.removeAll(deletedIds)
                prefs[KEY_REVIEWED] = current
                prefs[KEY_BYTES_FREED] = (prefs[KEY_BYTES_FREED] ?: 0L) + freedBytes
                prefs[KEY_FILES_DELETED] = (prefs[KEY_FILES_DELETED] ?: 0L) + deletedIds.size
            }
        }
    }

    suspend fun resetReviewedProgress() {
        synchronized(pendingLock) {
            pendingAdd.clear()
            pendingRemove.clear()
        }
        diskMutex.withLock {
            appContext.siftFilesDataStore.edit { prefs ->
                prefs[KEY_REVIEWED] = emptySet()
            }
        }
    }
}
