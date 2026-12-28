package com.saulo.siftfiles.data

import android.app.RecoverableSecurityException
import android.content.ContentUris
import android.content.Context
import android.content.IntentSender
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import com.saulo.siftfiles.model.FileCategory
import com.saulo.siftfiles.model.FileItem
import com.saulo.siftfiles.model.computeMonthLabel
import com.saulo.siftfiles.model.computeYearMonthInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files
import java.util.Locale

data class DeleteBatchResult(
    val deletedIds: Set<String>,
    val recoverableIntentSender: IntentSender? = null,
    val recoverableItem: FileItem? = null,
    val remainingItems: List<FileItem> = emptyList()
)

class FileRepository(private val context: Context) {
    private val appContext = context.applicationContext

    companion object {
        private const val SECONDS_THRESHOLD = 99_999_999_999L
        private const val MAX_SCAN_FILES = 15_000
        private val SUPPORTED_EXTS = setOf(
            "pdf",
            "xlsx", "xls", "csv", "tsv",
            "docx", "doc", "rtf",
            "mp3", "wav", "m4a", "ogg", "flac", "aac", "opus",
            "txt", "md", "json", "xml", "log", "kt", "java", "py", "js", "ts", "html", "css", "yml", "yaml",
            "png", "jpg", "jpeg", "webp"
        )
        private val IMAGE_EXTS = setOf("png", "jpg", "jpeg", "webp")
    }

    suspend fun scanDeviceFiles(): List<FileItem> = withContext(Dispatchers.IO) {
        val result = ArrayList<FileItem>(256)
        val seenPaths = HashSet<String>(512)
        val monthCache = HashMap<Int, String>(64)

        fun cachedMonthLabel(ym: Int, modMs: Long): String =
            monthCache.getOrPut(ym) { computeMonthLabel(modMs) }

        try {
            val collection = MediaStore.Files.getContentUri("external")
            val projection = arrayOf(
                MediaStore.Files.FileColumns._ID,
                MediaStore.Files.FileColumns.DISPLAY_NAME,
                MediaStore.Files.FileColumns.MIME_TYPE,
                MediaStore.Files.FileColumns.SIZE,
                MediaStore.Files.FileColumns.DATE_MODIFIED,
                MediaStore.Files.FileColumns.RELATIVE_PATH,
                MediaStore.Files.FileColumns.DATA
            )
            val selection = "${MediaStore.Files.FileColumns.SIZE} > 0"
            val sortOrder = "${MediaStore.Files.FileColumns.SIZE} DESC"

            appContext.contentResolver.query(collection, projection, selection, null, sortOrder)?.use { cursor ->
                val idCol = cursor.getColumnIndex(MediaStore.Files.FileColumns._ID)
                val nameCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DISPLAY_NAME)
                val mimeCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.MIME_TYPE)
                val sizeCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.SIZE)
                val modCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATE_MODIFIED)
                val relCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.RELATIVE_PATH)
                val dataCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATA)

                while (cursor.moveToNext() && result.size < MAX_SCAN_FILES) {
                    currentCoroutineContext().ensureActive()
                    if (idCol < 0 || nameCol < 0) continue
                    val name = cursor.getString(nameCol) ?: continue
                    if (name.startsWith(".")) continue
                    val dotIdx = name.lastIndexOf('.')
                    if (dotIdx <= 0 || dotIdx >= name.lastIndex) continue
                    val ext = name.substring(dotIdx + 1).lowercase(Locale.ROOT)
                    if (ext !in SUPPORTED_EXTS) continue

                    val size = if (sizeCol >= 0) cursor.getLong(sizeCol) else 0L
                    if (size <= 0L) continue

                    val relPath = (if (relCol >= 0) cursor.getString(relCol) else null)?.trimEnd('/') ?: ""
                    val absPath = if (dataCol >= 0) cursor.getString(dataCol)?.takeIf { it.isNotBlank() } else null

                    if (absPath != null) {
                        if (absPath.contains("/Android/data/") || absPath.contains("/Android/obb/") || absPath.contains("/.")) {
                            continue
                        }
                        // Keep camera rolls & gallery folders in Sift; only include loose images (e.g. Downloads/Documents)
                        if (ext in IMAGE_EXTS && isGalleryPath(relPath, absPath)) continue
                        val normPath = runCatching { File(absPath).canonicalPath }.getOrDefault(absPath).trimEnd('/')
                        if (!seenPaths.add(normPath)) continue
                    } else if (ext in IMAGE_EXTS && isGalleryPath(relPath, "")) {
                        continue
                    }

                    val id = cursor.getLong(idCol)
                    val rawMod = if (modCol >= 0) cursor.getLong(modCol) else 0L
                    val modMs = if (rawMod in 1..SECONDS_THRESHOLD) rawMod * 1000L else rawMod
                    val mime = (if (mimeCol >= 0) cursor.getString(mimeCol) else null) ?: guessMime(ext)
                    val folder = relPath.substringAfterLast('/').ifBlank {
                        absPath?.substringBeforeLast('/')?.substringAfterLast('/')?.ifBlank { "Storage" } ?: "Storage"
                    }
                    val ym = computeYearMonthInt(modMs)
                    val uri = ContentUris.withAppendedId(collection, id)

                    result.add(
                        FileItem(
                            id = "ms_$id",
                            uri = uri,
                            name = name,
                            extension = ext,
                            category = FileCategory.fromExtension(ext),
                            mimeType = mime,
                            sizeBytes = size,
                            lastModifiedMs = modMs,
                            folderName = folder,
                            absolutePath = absPath,
                            yearMonthInt = ym,
                            monthLabel = cachedMonthLabel(ym, modMs)
                        )
                    )
                }
            }
        } catch (_: SecurityException) {
        } catch (_: Exception) {
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            Environment.isExternalStorageManager() &&
            result.size < MAX_SCAN_FILES
        ) {
            val visitedDirs = HashSet<String>(64)
            val dirs = listOf(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
            )
            for (dir in dirs) {
                if (dir != null && dir.exists() && dir.isDirectory && result.size < MAX_SCAN_FILES) {
                    walkDirectFolder(dir, result, seenPaths, visitedDirs, monthCache, depth = 0)
                }
            }
        }

        result
    }

    private fun isGalleryPath(relPath: String, absPath: String): Boolean {
        val p = if (relPath.isNotEmpty()) relPath else absPath
        return p.startsWith("DCIM", ignoreCase = true) ||
            p.startsWith("Pictures", ignoreCase = true) ||
            p.startsWith("Movies", ignoreCase = true) ||
            p.contains("/DCIM/", ignoreCase = true) ||
            p.contains("/Pictures/", ignoreCase = true) ||
            p.contains("/WhatsApp Images", ignoreCase = true) ||
            p.contains("/WhatsApp Animated", ignoreCase = true) ||
            p.contains("/Telegram/Telegram Images", ignoreCase = true)
    }

    private suspend fun walkDirectFolder(
        dir: File,
        out: MutableList<FileItem>,
        seenPaths: MutableSet<String>,
        visitedDirs: MutableSet<String>,
        monthCache: MutableMap<Int, String>,
        depth: Int
    ) {
        if (depth > 4 || out.size >= MAX_SCAN_FILES) return
        currentCoroutineContext().ensureActive()
        val dirKey = runCatching { dir.canonicalPath }.getOrDefault(dir.absolutePath).trimEnd('/')
        if (!visitedDirs.add(dirKey)) return

        val children = dir.listFiles() ?: return
        val folderName = dir.name.ifBlank { "Storage" }
        for (child in children) {
            if (out.size >= MAX_SCAN_FILES) return
            currentCoroutineContext().ensureActive()
            val name = child.name
            if (name.startsWith(".")) continue
            if (runCatching { Files.isSymbolicLink(child.toPath()) }.getOrDefault(false)) continue
            if (child.isDirectory) {
                walkDirectFolder(child, out, seenPaths, visitedDirs, monthCache, depth + 1)
            } else if (child.isFile) {
                val absPath = child.absolutePath.trimEnd('/')
                val canonPath = runCatching { child.canonicalPath }.getOrDefault(absPath).trimEnd('/')
                val dotIdx = name.lastIndexOf('.')
                if (dotIdx <= 0 || dotIdx >= name.lastIndex) continue
                val ext = name.substring(dotIdx + 1).lowercase(Locale.ROOT)
                if (ext !in SUPPORTED_EXTS) continue
                if (ext in IMAGE_EXTS && isGalleryPath("", canonPath)) continue
                if (!seenPaths.add(canonPath)) continue
                val size = child.length()
                if (size <= 0L) continue
                val modMs = child.lastModified()
                val ym = computeYearMonthInt(modMs)
                val mLabel = monthCache.getOrPut(ym) { computeMonthLabel(modMs) }
                out.add(
                    FileItem(
                        id = "file_$absPath",
                        uri = Uri.fromFile(child),
                        name = name,
                        extension = ext,
                        category = FileCategory.fromExtension(ext),
                        mimeType = guessMime(ext),
                        sizeBytes = size,
                        lastModifiedMs = modMs,
                        folderName = folderName,
                        absolutePath = absPath,
                        yearMonthInt = ym,
                        monthLabel = mLabel
                    )
                )
            }
        }
    }

    suspend fun scanSafTree(treeUri: Uri): List<FileItem> = withContext(Dispatchers.IO) {
        val rootDocId = try {
            DocumentsContract.getTreeDocumentId(treeUri)
        } catch (_: Exception) {
            return@withContext emptyList()
        }
        val rootName = DocumentFile.fromTreeUri(appContext, treeUri)?.name ?: "Selected Folder"
        val out = ArrayList<FileItem>(128)
        val visited = HashSet<String>(64)
        val monthCache = HashMap<Int, String>(64)
        walkSafCursor(treeUri, rootDocId, rootName, out, visited, monthCache, depth = 0)
        out
    }

    private suspend fun walkSafCursor(
        treeUri: Uri,
        parentDocId: String,
        folderName: String,
        out: MutableList<FileItem>,
        visited: MutableSet<String>,
        monthCache: MutableMap<Int, String>,
        depth: Int
    ) {
        if (depth > 4 || out.size >= MAX_SCAN_FILES || !visited.add(parentDocId)) return
        currentCoroutineContext().ensureActive()

        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )

        val subDirs = ArrayList<Pair<String, String>>()
        try {
            appContext.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                val modCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                while (cursor.moveToNext() && out.size < MAX_SCAN_FILES) {
                    currentCoroutineContext().ensureActive()
                    if (idCol < 0 || nameCol < 0) continue
                    val docId = cursor.getString(idCol) ?: continue
                    val name = cursor.getString(nameCol) ?: continue
                    if (name.startsWith(".")) continue
                    val mime = if (mimeCol >= 0) cursor.getString(mimeCol) ?: "" else ""

                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        subDirs.add(docId to name)
                    } else {
                        val dotIdx = name.lastIndexOf('.')
                        if (dotIdx <= 0 || dotIdx >= name.lastIndex) continue
                        val ext = name.substring(dotIdx + 1).lowercase(Locale.ROOT)
                        if (ext !in SUPPORTED_EXTS) continue
                        val size = if (sizeCol >= 0) cursor.getLong(sizeCol) else 0L
                        if (size <= 0L) continue
                        val modMs = if (modCol >= 0) cursor.getLong(modCol) else 0L
                        val ym = computeYearMonthInt(modMs)
                        val mLabel = monthCache.getOrPut(ym) { computeMonthLabel(modMs) }
                        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                        out.add(
                            FileItem(
                                id = "saf_$docUri",
                                uri = docUri,
                                name = name,
                                extension = ext,
                                category = FileCategory.fromExtension(ext),
                                mimeType = mime.ifBlank { guessMime(ext) },
                                sizeBytes = size,
                                lastModifiedMs = modMs,
                                folderName = folderName,
                                absolutePath = null,
                                yearMonthInt = ym,
                                monthLabel = mLabel
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {}

        for ((subId, subName) in subDirs) {
            if (out.size >= MAX_SCAN_FILES) break
            walkSafCursor(treeUri, subId, subName, out, visited, monthCache, depth + 1)
        }
    }

    suspend fun deleteFiles(items: List<FileItem>): DeleteBatchResult = withContext(Dispatchers.IO) {
        val deletedIds = HashSet<String>()
        val pathsToScan = ArrayList<String>()

        for ((idx, item) in items.withIndex()) {
            var ok = false
            if (item.id.startsWith("saf_")) {
                ok = try {
                    DocumentsContract.deleteDocument(appContext.contentResolver, item.uri)
                } catch (_: Exception) {
                    try {
                        DocumentFile.fromSingleUri(appContext, item.uri)?.delete() == true
                    } catch (_: Exception) { false }
                }
            }

            if (!ok && item.uri.scheme == "content") {
                try {
                    if (appContext.contentResolver.delete(item.uri, null, null) > 0) ok = true
                } catch (e: RecoverableSecurityException) {
                    if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q) {
                        if (pathsToScan.isNotEmpty()) {
                            try {
                                MediaScannerConnection.scanFile(appContext, pathsToScan.toTypedArray(), null, null)
                            } catch (_: Exception) {}
                        }
                        return@withContext DeleteBatchResult(
                            deletedIds = deletedIds,
                            recoverableIntentSender = e.userAction.actionIntent.intentSender,
                            recoverableItem = item,
                            remainingItems = items.subList(idx + 1, items.size).toList()
                        )
                    }
                } catch (_: Exception) {}
            }

            if (!ok && !item.absolutePath.isNullOrBlank()) {
                try {
                    val f = File(item.absolutePath)
                    if (f.exists() && f.delete()) {
                        ok = true
                        pathsToScan.add(item.absolutePath)
                    }
                } catch (_: Exception) {}
            }

            if (ok) deletedIds.add(item.id)
        }

        if (pathsToScan.isNotEmpty()) {
            try {
                MediaScannerConnection.scanFile(appContext, pathsToScan.toTypedArray(), null, null)
            } catch (_: Exception) {}
        }

        DeleteBatchResult(deletedIds = deletedIds)
    }

    private fun guessMime(ext: String): String = when (ext) {
        "pdf" -> "application/pdf"
        "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        "xls" -> "application/vnd.ms-excel"
        "csv" -> "text/csv"
        "tsv" -> "text/tab-separated-values"
        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "doc" -> "application/msword"
        "rtf" -> "application/rtf"
        "mp3" -> "audio/mpeg"
        "wav" -> "audio/wav"
        "m4a" -> "audio/mp4"
        "ogg" -> "audio/ogg"
        "flac" -> "audio/flac"
        "aac" -> "audio/aac"
        "opus" -> "audio/opus"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        else -> "text/plain"
    }
}
