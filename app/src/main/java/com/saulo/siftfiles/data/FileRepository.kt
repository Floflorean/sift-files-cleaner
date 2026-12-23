package com.saulo.siftfiles.data

import android.content.ContentUris
import android.content.Context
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
import java.util.Locale

class FileRepository(private val context: Context) {
    private val appContext = context.applicationContext

    companion object {
        private const val SECONDS_THRESHOLD = 99_999_999_999L
        private val SUPPORTED_EXTS = setOf(
            "pdf",
            "xlsx", "xls", "csv", "tsv",
            "docx", "doc", "rtf",
            "mp3", "wav", "m4a", "ogg", "flac", "aac", "opus",
            "txt", "md", "json", "xml", "log", "kt", "java", "py", "js", "ts", "html", "css", "yml", "yaml",
            "png", "jpg", "jpeg", "webp"
        )
    }

    suspend fun scanDeviceFiles(): List<FileItem> = withContext(Dispatchers.IO) {
        val result = ArrayList<FileItem>(256)
        val seenPaths = HashSet<String>(256)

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
            val sortOrder = "${MediaStore.Files.FileColumns.SIZE} DESC"

            appContext.contentResolver.query(collection, projection, null, null, sortOrder)?.use { cursor ->
                val idCol = cursor.getColumnIndex(MediaStore.Files.FileColumns._ID)
                val nameCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DISPLAY_NAME)
                val mimeCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.MIME_TYPE)
                val sizeCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.SIZE)
                val modCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATE_MODIFIED)
                val relCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.RELATIVE_PATH)
                val dataCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATA)

                while (cursor.moveToNext()) {
                    currentCoroutineContext().ensureActive()
                    if (idCol < 0 || nameCol < 0) continue
                    val name = cursor.getString(nameCol) ?: continue
                    if (name.startsWith(".")) continue
                    val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
                    if (ext !in SUPPORTED_EXTS) continue

                    val size = if (sizeCol >= 0) cursor.getLong(sizeCol) else 0L
                    if (size <= 0L) continue

                    val id = cursor.getLong(idCol)
                    val rawMod = if (modCol >= 0) cursor.getLong(modCol) else 0L
                    val modMs = if (rawMod in 1..SECONDS_THRESHOLD) rawMod * 1000L else rawMod
                    val mime = (if (mimeCol >= 0) cursor.getString(mimeCol) else null) ?: guessMime(ext)
                    val relPath = (if (relCol >= 0) cursor.getString(relCol) else null)?.trimEnd('/') ?: ""
                    val absPath = if (dataCol >= 0) cursor.getString(dataCol)?.takeIf { it.isNotBlank() } else null
                    val folder = relPath.substringAfterLast('/').ifBlank {
                        absPath?.let { File(it).parentFile?.name } ?: "Storage"
                    }

                    if (absPath != null) {
                        if (absPath.contains("/Android/data/") || absPath.contains("/.")) continue
                        val canonical = runCatching { File(absPath).canonicalPath }.getOrDefault(absPath)
                        if (!seenPaths.add(canonical)) continue
                    }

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
                            yearMonthInt = computeYearMonthInt(modMs),
                            monthLabel = computeMonthLabel(modMs)
                        )
                    )
                }
            }
        } catch (_: SecurityException) {
        } catch (_: Exception) {
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && Environment.isExternalStorageManager()) {
            val visitedDirs = HashSet<String>()
            val dirs = listOf(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
            )
            for (dir in dirs) {
                if (dir != null && dir.exists() && dir.isDirectory) {
                    walkDirectFolder(dir, result, seenPaths, visitedDirs, depth = 0)
                }
            }
        }

        result
    }

    private suspend fun walkDirectFolder(
        dir: File,
        out: MutableList<FileItem>,
        seenPaths: MutableSet<String>,
        visitedDirs: MutableSet<String>,
        depth: Int
    ) {
        if (depth > 4) return
        currentCoroutineContext().ensureActive()
        val canonicalDir = runCatching { dir.canonicalPath }.getOrDefault(dir.absolutePath)
        if (!visitedDirs.add(canonicalDir)) return

        val children = dir.listFiles() ?: return
        for (child in children) {
            currentCoroutineContext().ensureActive()
            if (child.name.startsWith(".")) continue
            if (child.isDirectory) {
                walkDirectFolder(child, out, seenPaths, visitedDirs, depth + 1)
            } else if (child.isFile) {
                val canonical = runCatching { child.canonicalPath }.getOrDefault(child.absolutePath)
                if (!seenPaths.add(canonical)) continue
                val ext = child.extension.lowercase(Locale.ROOT)
                if (ext !in SUPPORTED_EXTS) continue
                val size = child.length()
                if (size <= 0L) continue
                val modMs = child.lastModified()
                out.add(
                    FileItem(
                        id = "file_$canonical",
                        uri = Uri.fromFile(child),
                        name = child.name,
                        extension = ext,
                        category = FileCategory.fromExtension(ext),
                        mimeType = guessMime(ext),
                        sizeBytes = size,
                        lastModifiedMs = modMs,
                        folderName = child.parentFile?.name ?: "Storage",
                        absolutePath = canonical,
                        yearMonthInt = computeYearMonthInt(modMs),
                        monthLabel = computeMonthLabel(modMs)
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
        val visited = HashSet<String>()
        walkSafCursor(treeUri, rootDocId, rootName, out, visited, depth = 0)
        out
    }

    private suspend fun walkSafCursor(
        treeUri: Uri,
        parentDocId: String,
        folderName: String,
        out: MutableList<FileItem>,
        visited: MutableSet<String>,
        depth: Int
    ) {
        if (depth > 4 || !visited.add(parentDocId)) return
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

                while (cursor.moveToNext()) {
                    currentCoroutineContext().ensureActive()
                    if (idCol < 0 || nameCol < 0) continue
                    val docId = cursor.getString(idCol) ?: continue
                    val name = cursor.getString(nameCol) ?: continue
                    if (name.startsWith(".")) continue
                    val mime = if (mimeCol >= 0) cursor.getString(mimeCol) ?: "" else ""

                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        subDirs.add(docId to name)
                    } else {
                        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
                        if (ext !in SUPPORTED_EXTS) continue
                        val size = if (sizeCol >= 0) cursor.getLong(sizeCol) else 0L
                        if (size <= 0L) continue
                        val modMs = if (modCol >= 0) cursor.getLong(modCol) else 0L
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
                                yearMonthInt = computeYearMonthInt(modMs),
                                monthLabel = computeMonthLabel(modMs)
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {}

        for ((subId, subName) in subDirs) {
            walkSafCursor(treeUri, subId, subName, out, visited, depth + 1)
        }
    }

    suspend fun deleteFiles(items: List<FileItem>): Set<String> = withContext(Dispatchers.IO) {
        val deletedIds = HashSet<String>()
        val pathsToScan = ArrayList<String>()

        for (item in items) {
            var ok = false
            // 1. SAF tree document delete
            if (item.id.startsWith("saf_")) {
                ok = try {
                    DocumentsContract.deleteDocument(appContext.contentResolver, item.uri)
                } catch (_: Exception) {
                    try {
                        DocumentFile.fromSingleUri(appContext, item.uri)?.delete() == true
                    } catch (_: Exception) { false }
                }
            }

            // 2. MediaStore content delete
            if (!ok && item.uri.scheme == "content") {
                try {
                    if (appContext.contentResolver.delete(item.uri, null, null) > 0) ok = true
                } catch (_: Exception) {}
            }

            // 3. Direct File.delete() + notify MediaScanner so MediaStore doesn't retain ghost rows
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

        deletedIds
    }

    private fun guessMime(ext: String): String = when (ext) {
        "pdf" -> "application/pdf"
        "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        "xls" -> "application/vnd.ms-excel"
        "csv" -> "text/csv"
        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "doc" -> "application/msword"
        "mp3" -> "audio/mpeg"
        "wav" -> "audio/wav"
        "m4a" -> "audio/mp4"
        "ogg" -> "audio/ogg"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        else -> "text/plain"
    }
}
