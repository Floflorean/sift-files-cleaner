package com.saulo.siftfiles.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.saulo.siftfiles.data.FileRepository
import com.saulo.siftfiles.data.ProgressStore
import com.saulo.siftfiles.data.StoredProgress
import com.saulo.siftfiles.model.FileBucket
import com.saulo.siftfiles.model.FileCategory
import com.saulo.siftfiles.model.FileItem
import com.saulo.siftfiles.model.GroupMode
import com.saulo.siftfiles.model.SortOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class HomeUiState(
    val isLoading: Boolean = true,
    val totalFiles: Int = 0,
    val filteredCount: Int = 0,
    val filteredSizeBytes: Long = 0L,
    val reviewedCount: Int = 0,
    val totalSizeBytes: Long = 0L,
    val stagedTrashCount: Int = 0,
    val stagedTrashBytes: Long = 0L,
    val lifetimeBytesFreed: Long = 0L,
    val selectedCategory: FileCategory? = null,
    val categoryCounts: Map<FileCategory, Int> = emptyMap(),
    val groupMode: GroupMode = GroupMode.MONTH,
    val sortOrder: SortOrder = SortOrder.NEWEST,
    val buckets: List<FileBucket> = emptyList(),
    val activeSourceLabel: String = "Device Storage",
    val isSafSource: Boolean = false,
    val hideReviewed: Boolean = false
)

data class DeckUiState(
    val sessionId: Long = 0L,
    val isOpen: Boolean = false,
    val bucketTitle: String = "",
    val queue: List<FileItem> = emptyList(),
    val cursor: Int = 0,
    val canUndo: Boolean = false
) {
    val currentItem: FileItem? get() = queue.getOrNull(cursor)
    val nextItem: FileItem? get() = queue.getOrNull(cursor + 1)
}

private data class SwipeRecord(
    val item: FileItem,
    val wasTrash: Boolean,
    val prevCursor: Int
)

class FilesViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = FileRepository(application)
    private val progressStore = ProgressStore(application)

    private val allFilesFlow = MutableStateFlow<List<FileItem>>(emptyList())
    private val isLoadingFlow = MutableStateFlow(true)
    private val sourceLabelFlow = MutableStateFlow("Device Storage")
    private val isSafSourceFlow = MutableStateFlow(false)
    private val selectedCategoryFlow = MutableStateFlow<FileCategory?>(null)
    private val groupModeFlow = MutableStateFlow(GroupMode.MONTH)
    private val sortOrderFlow = MutableStateFlow(SortOrder.NEWEST)
    private val trashedIdsFlow = MutableStateFlow<Set<String>>(emptySet())
    private val reviewedMemoryFlow = MutableStateFlow<Set<String>>(emptySet())
    private val lifetimeFreedFlow = MutableStateFlow(0L)
    private val hideReviewedFlow = MutableStateFlow(false)
    private val _isDarkAmoled = MutableStateFlow(true)
    val isDarkAmoledFlow: StateFlow<Boolean> = _isDarkAmoled.asStateFlow()

    private val _deckUiState = MutableStateFlow(DeckUiState())
    val deckUiState: StateFlow<DeckUiState> = _deckUiState.asStateFlow()

    private val _isDeleting = MutableStateFlow(false)
    val isDeleting: StateFlow<Boolean> = _isDeleting.asStateFlow()

    private val historyStack = ArrayDeque<SwipeRecord>()
    private var refreshJob: Job? = null
    private var deckBuildJob: Job? = null
    private var lastSafTreeUri: Uri? = null
    private var hasLoadedOnce: Boolean = false
    private var deckSessionCounter: Long = 0L

    val hasActiveSafSource: Boolean get() = lastSafTreeUri != null
    val isSafSource: StateFlow<Boolean> = isSafSourceFlow.asStateFlow()

    val stagedTrashFlow: StateFlow<List<FileItem>> = combine(allFilesFlow, trashedIdsFlow) { files, trashed ->
        if (trashed.isEmpty()) emptyList() else files.filter { it.id in trashed }
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val homeUiState: StateFlow<HomeUiState> = combine(
        combine(allFilesFlow, isLoadingFlow, sourceLabelFlow, isSafSourceFlow, lifetimeFreedFlow) { files, loading, src, isSaf, freed ->
            Penta(files, loading, src, isSaf, freed)
        },
        combine(selectedCategoryFlow, groupModeFlow, sortOrderFlow, hideReviewedFlow) { cat, group, sort, hideRev ->
            Quad(cat, group, sort, hideRev)
        },
        combine(reviewedMemoryFlow, trashedIdsFlow) { reviewed, trashed ->
            reviewed to trashed
        }
    ) { meta, controls, sets ->
        val (files, loading, src, isSaf, freed) = meta
        val (selectedCat, groupMode, sortOrder, hideReviewed) = controls
        val (reviewed, trashed) = sets

        val counts = HashMap<FileCategory, Int>()
        var totalBytes = 0L
        var stagedBytes = 0L
        var stagedCount = 0
        var reviewedCount = 0
        for (f in files) {
            counts[f.category] = (counts[f.category] ?: 0) + 1
            totalBytes += f.sizeBytes
            if (f.id in trashed) {
                stagedCount++
                stagedBytes += f.sizeBytes
                reviewedCount++
            } else if (f.id in reviewed) {
                reviewedCount++
            }
        }

        val filtered = if (selectedCat == null) files else files.filter { it.category == selectedCat }
        var filteredBytes = 0L
        for (f in filtered) filteredBytes += f.sizeBytes
        val buckets = buildBuckets(filtered, groupMode, sortOrder, selectedCat, reviewed, trashed, hideReviewed)

        HomeUiState(
            isLoading = loading,
            totalFiles = files.size,
            filteredCount = filtered.size,
            filteredSizeBytes = filteredBytes,
            reviewedCount = reviewedCount,
            totalSizeBytes = totalBytes,
            stagedTrashCount = stagedCount,
            stagedTrashBytes = stagedBytes,
            lifetimeBytesFreed = freed,
            selectedCategory = selectedCat,
            categoryCounts = counts,
            groupMode = groupMode,
            sortOrder = sortOrder,
            buckets = buckets,
            activeSourceLabel = src,
            isSafSource = isSaf,
            hideReviewed = hideReviewed
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HomeUiState())

    init {
        viewModelScope.launch {
            progressStore.progressFlow.collect { stored: StoredProgress ->
                reviewedMemoryFlow.value = progressStore.applyPending(stored.reviewedIds)
                lifetimeFreedFlow.value = stored.totalBytesFreed
                hideReviewedFlow.value = stored.hideReviewed
                _isDarkAmoled.value = stored.isDarkAmoled
            }
        }
    }

    fun toggleHideReviewed() {
        val next = !hideReviewedFlow.value
        hideReviewedFlow.value = next
        viewModelScope.launch {
            progressStore.setHideReviewed(next)
        }
    }

    fun toggleTheme(dark: Boolean) {
        _isDarkAmoled.value = dark
        viewModelScope.launch {
            progressStore.setDarkAmoled(dark)
        }
    }

    fun ensureInitialScan() {
        if (!hasLoadedOnce) refreshDeviceFiles()
    }

    fun rescanActiveSource() {
        val saf = lastSafTreeUri
        if (saf != null) {
            loadSafFolder(saf, sourceLabelFlow.value)
        } else {
            refreshDeviceFiles()
        }
    }

    fun refreshDeviceFiles() {
        hasLoadedOnce = true
        lastSafTreeUri = null
        isSafSourceFlow.value = false
        sourceLabelFlow.value = "Device Storage"
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            isLoadingFlow.value = true
            try {
                val scanned = repository.scanDeviceFiles()
                allFilesFlow.value = scanned
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Keep previous list on unexpected error instead of hanging spinner
            } finally {
                isLoadingFlow.value = false
            }
        }
    }

    fun loadSafFolder(treeUri: Uri, label: String) {
        hasLoadedOnce = true
        lastSafTreeUri = treeUri
        isSafSourceFlow.value = true
        sourceLabelFlow.value = label
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            isLoadingFlow.value = true
            try {
                val scanned = repository.scanSafTree(treeUri)
                allFilesFlow.value = scanned
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
            } finally {
                isLoadingFlow.value = false
            }
        }
    }

    fun selectCategory(category: FileCategory?) {
        selectedCategoryFlow.value = category
    }

    fun selectGroupMode(mode: GroupMode) {
        groupModeFlow.value = mode
    }

    fun selectSortOrder(order: SortOrder) {
        sortOrderFlow.value = order
    }

    fun openQuickClean() {
        deckBuildJob?.cancel()
        deckBuildJob = viewModelScope.launch {
            val queue = withContext(Dispatchers.Default) {
                val cat = selectedCategoryFlow.value
                val reviewed = reviewedMemoryFlow.value
                val trashed = trashedIdsFlow.value
                val base = allFilesFlow.value.let { list ->
                    if (cat == null) list else list.filter { it.category == cat }
                }
                val unreviewed = base.filter { it.id !in reviewed && it.id !in trashed }
                val pool = if (unreviewed.isNotEmpty()) unreviewed else base.filter { it.id !in trashed }
                sortFiles(pool, sortOrderFlow.value)
            }
            if (queue.isEmpty()) return@launch
            historyStack.clear()
            deckSessionCounter++
            _deckUiState.value = DeckUiState(
                sessionId = deckSessionCounter,
                isOpen = true,
                bucketTitle = "Quick Clean",
                queue = queue,
                cursor = 0,
                canUndo = false
            )
        }
    }

    fun openBucket(bucket: FileBucket) {
        deckBuildJob?.cancel()
        deckBuildJob = viewModelScope.launch {
            val queue = withContext(Dispatchers.Default) {
                val cat = selectedCategoryFlow.value
                val mode = groupModeFlow.value
                val reviewed = reviewedMemoryFlow.value
                val trashed = trashedIdsFlow.value
                val filtered = allFilesFlow.value.let { list ->
                    if (cat == null) list else list.filter { it.category == cat }
                }
                val matching = when {
                    bucket.isRandom -> filtered
                    mode == GroupMode.FOLDER -> filtered.filter { it.folderName == bucket.id }
                    mode == GroupMode.MONTH -> filtered.filter { it.yearMonthInt.toString() == bucket.id }
                    else -> filtered
                }
                val hideRev = hideReviewedFlow.value
                val unreviewed = matching.filter { it.id !in reviewed && it.id !in trashed }
                val pool = when {
                    unreviewed.isNotEmpty() -> unreviewed
                    hideRev -> emptyList()
                    else -> matching.filter { it.id !in trashed }
                }
                if (bucket.isRandom) {
                    pool.shuffled().take(25)
                } else {
                    sortFiles(pool, sortOrderFlow.value)
                }
            }
            if (queue.isEmpty()) return@launch
            historyStack.clear()
            deckSessionCounter++
            _deckUiState.value = DeckUiState(
                sessionId = deckSessionCounter,
                isOpen = true,
                bucketTitle = bucket.title,
                queue = queue,
                cursor = 0,
                canUndo = false
            )
        }
    }

    fun closeDeck() {
        historyStack.clear()
        _deckUiState.value = DeckUiState(isOpen = false)
        progressStore.flushAsync()
    }

    fun keepFile(item: FileItem): Boolean {
        if (!advanceCursorIfMatches(item.id)) return false
        reviewedMemoryFlow.update { it + item.id }
        trashedIdsFlow.update { it - item.id }
        progressStore.queueMarkReviewed(item.id)
        historyStack.addLast(SwipeRecord(item, wasTrash = false, prevCursor = _deckUiState.value.cursor - 1))
        _deckUiState.update { it.copy(canUndo = historyStack.isNotEmpty()) }
        return true
    }

    fun trashFile(item: FileItem): Boolean {
        if (!advanceCursorIfMatches(item.id)) return false
        trashedIdsFlow.update { it + item.id }
        reviewedMemoryFlow.update { it - item.id }
        progressStore.queueUnmarkReviewed(item.id)
        historyStack.addLast(SwipeRecord(item, wasTrash = true, prevCursor = _deckUiState.value.cursor - 1))
        _deckUiState.update { it.copy(canUndo = historyStack.isNotEmpty()) }
        return true
    }

    private fun advanceCursorIfMatches(expectedId: String): Boolean {
        val st = _deckUiState.value
        val cur = st.currentItem ?: return false
        if (cur.id != expectedId) return false
        _deckUiState.value = st.copy(cursor = st.cursor + 1)
        return true
    }

    fun undoLast() {
        val last = historyStack.removeLastOrNull() ?: return
        if (last.wasTrash) {
            trashedIdsFlow.update { it - last.item.id }
        } else {
            reviewedMemoryFlow.update { it - last.item.id }
            progressStore.queueUnmarkReviewed(last.item.id)
        }
        _deckUiState.update {
            it.copy(
                cursor = last.prevCursor.coerceIn(0, it.queue.size),
                canUndo = historyStack.isNotEmpty()
            )
        }
    }

    fun restoreFromTrash(fileId: String) {
        trashedIdsFlow.update { it - fileId }
        reviewedMemoryFlow.update { it - fileId }
        progressStore.queueUnmarkReviewed(fileId)
        historyStack.removeAll { it.item.id == fileId }
        _deckUiState.update { it.copy(canUndo = historyStack.isNotEmpty()) }
    }

    fun clearTrashTray() {
        val ids = trashedIdsFlow.value
        if (ids.isEmpty()) return
        trashedIdsFlow.value = emptySet()
        historyStack.removeAll { it.item.id in ids }
        _deckUiState.update { it.copy(canUndo = historyStack.isNotEmpty()) }
    }

    fun deleteStagedFiles(onComplete: (deletedCount: Int, freedBytes: Long) -> Unit) {
        if (_isDeleting.value) return
        val staged = stagedTrashFlow.value
        if (staged.isEmpty()) return

        viewModelScope.launch {
            _isDeleting.value = true
            try {
                val deletedIds = repository.deleteFiles(staged)
                val freedBytes = staged.filter { it.id in deletedIds }.sumOf { it.sizeBytes }
                if (deletedIds.isNotEmpty()) {
                    allFilesFlow.update { list -> list.filterNot { it.id in deletedIds } }
                    trashedIdsFlow.update { it - deletedIds }
                    reviewedMemoryFlow.update { it - deletedIds }

                    // Correctly shift cursor and surviving historyStack indices when deleted items precede cursor
                    val currentQueue = _deckUiState.value.queue
                    val deletedIndices = currentQueue.mapIndexedNotNull { idx, item ->
                        if (item.id in deletedIds) idx else null
                    }
                    val adjusted = ArrayDeque<SwipeRecord>()
                    for (rec in historyStack) {
                        if (rec.item.id in deletedIds) continue
                        val shift = deletedIndices.count { it < rec.prevCursor }
                        adjusted.addLast(rec.copy(prevCursor = (rec.prevCursor - shift).coerceAtLeast(0)))
                    }
                    historyStack.clear()
                    historyStack.addAll(adjusted)

                    _deckUiState.update { st ->
                        val removedBefore = st.queue.take(st.cursor).count { it.id in deletedIds }
                        val newQueue = st.queue.filterNot { it.id in deletedIds }
                        st.copy(
                            queue = newQueue,
                            cursor = (st.cursor - removedBefore).coerceIn(0, newQueue.size),
                            canUndo = historyStack.isNotEmpty()
                        )
                    }
                    progressStore.recordDeletion(deletedIds, freedBytes)
                }
                onComplete(deletedIds.size, freedBytes)
            } finally {
                _isDeleting.value = false
            }
        }
    }

    fun resetReviewedProgress() {
        viewModelScope.launch {
            reviewedMemoryFlow.value = emptySet()
            progressStore.resetReviewedProgress()
        }
    }

    fun flushPendingProgress() {
        progressStore.flushAsync()
    }

    override fun onCleared() {
        super.onCleared()
        progressStore.flushAsync()
    }

    private fun buildBuckets(
        files: List<FileItem>,
        mode: GroupMode,
        sortOrder: SortOrder,
        selectedCategory: FileCategory?,
        reviewed: Set<String>,
        trashed: Set<String>,
        hideReviewed: Boolean
    ): List<FileBucket> {
        if (files.isEmpty()) return emptyList()
        if (mode == GroupMode.RANDOM) {
            val unreviewedCount = files.count { it.id !in reviewed && it.id !in trashed }
            if (hideReviewed && unreviewedCount == 0) return emptyList()
            val totalBytes = files.sumOf { it.sizeBytes }
            val takeN = (if (hideReviewed) unreviewedCount else files.size).coerceAtMost(25)
            return listOf(
                FileBucket(
                    id = "random_25",
                    title = "Random $takeN Mix",
                    categoryIcon = selectedCategory ?: FileCategory.OTHER,
                    totalCount = files.size,
                    reviewedCount = files.size - unreviewedCount,
                    totalSizeBytes = totalBytes,
                    isRandom = true
                )
            )
        }

        val groups = LinkedHashMap<String, MutableList<FileItem>>()
        for (f in files) {
            val key = when (mode) {
                GroupMode.FOLDER -> f.folderName
                GroupMode.MONTH -> f.yearMonthInt.toString()
                GroupMode.RANDOM -> "random"
            }
            groups.getOrPut(key) { ArrayList() }.add(f)
        }

        val list = groups.map { (key, items) ->
            val first = items.first()
            val title = when (mode) {
                GroupMode.FOLDER -> first.folderName
                GroupMode.MONTH -> first.monthLabel
                GroupMode.RANDOM -> "Random"
            }
            val iconCat = selectedCategory ?: FileCategory.OTHER
            val revCount = items.count { it.id in reviewed || it.id in trashed }
            val bytes = items.sumOf { it.sizeBytes }
            FileBucket(
                id = key,
                title = title,
                categoryIcon = iconCat,
                totalCount = items.size,
                reviewedCount = revCount,
                totalSizeBytes = bytes,
                numericSortKey = if (mode == GroupMode.MONTH) first.yearMonthInt else 0
            )
        }.let { buckets ->
            if (hideReviewed) buckets.filter { it.remainingCount > 0 } else buckets
        }

        return when (mode) {
            GroupMode.MONTH -> when (sortOrder) {
                SortOrder.NEWEST -> list.sortedByDescending { it.numericSortKey }
                SortOrder.OLDEST -> list.sortedBy { it.numericSortKey }
                SortOrder.LARGEST -> list.sortedByDescending { it.totalSizeBytes }
                SortOrder.NAME -> list.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
            }
            GroupMode.FOLDER -> when (sortOrder) {
                SortOrder.LARGEST -> list.sortedByDescending { it.totalSizeBytes }
                SortOrder.NAME -> list.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
                else -> list.sortedByDescending { it.totalCount }
            }
            GroupMode.RANDOM -> list
        }
    }

    private fun sortFiles(files: List<FileItem>, order: SortOrder): List<FileItem> = when (order) {
        SortOrder.LARGEST -> files.sortedByDescending { it.sizeBytes }
        SortOrder.NEWEST -> files.sortedByDescending { it.lastModifiedMs }
        SortOrder.OLDEST -> files.sortedBy { it.lastModifiedMs }
        SortOrder.NAME -> files.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
    }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
    private data class Penta<A, B, C, D, E>(val a: A, val b: B, val c: C, val d: D, val e: E)
}
