package com.saulo.siftfiles.data

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import com.saulo.siftfiles.model.FileCategory
import com.saulo.siftfiles.model.FileItem
import com.saulo.siftfiles.model.computeMonthLabel
import com.saulo.siftfiles.model.computeYearMonthInt
import kotlinx.coroutines.Dispatchers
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

        // Primary: MediaStore.Files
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
                    val mime = (if (mimeCol >= 0) cursor.getString(mimeCol) else null) ?: "application/octet-stream"
                    val relPath = (if (relCol >= 0) cursor.getString(relCol) else null)?.trimEnd('/') ?: ""
                    val absPath = if (dataCol >= 0) cursor.getString(dataCol) else null
                    val folder = relPath.substringAfterLast('/').ifBlank {
                        absPath?.let { File(it).parentFile?.name } ?: "Storage"
                    }

                    // Skip Android/data or hidden cache directories
                    if (absPath != null && (absPath.contains("/Android/data/") || absPath.contains("/."))) continue
                    if (absPath != null && !seenPaths.add(absPath)) continue

                    val uri = ContentUris.withAppendedId(collection, id)
                    val category = FileCategory.fromExtension(ext)
                    result.add(
                        FileItem(
                            id = "ms_$id",
                            uri = uri,
                            name = name,
                            extension = ext,
                            category = category,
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
            // Permission not granted yet; caller can fall back to SAF folder picker
        } catch (_: Exception) {
        }

        // Fallback direct walk of Downloads & Documents if MANAGE_EXTERNAL_STORAGE is granted and MediaStore missed non-indexed files
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R && Environment.isExternalStorageManager()) {
            val dirs = listOf(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
            )
            for (dir in dirs) {
                if (dir != null && dir.exists() && dir.isDirectory) {
                    walkDirectFolder(dir, result, seenPaths, depth = 0)
                }
            }
        }

        result
    }

    private fun walkDirectFolder(
        dir: File,
        out: MutableList<FileItem>,
        seenPaths: MutableSet<String>,
        depth: Int
    ) {
        if (depth > 4) return
        val children = dir.listFiles() ?: return
        for (child in children) {
            if (child.name.startsWith(".")) continue
            if (child.isDirectory) {
                walkDirectFolder(child, out, seenPaths, depth + 1)
            } else if (child.isFile) {
                val path = child.absolutePath
                if (path in seenPaths) continue
                val ext = child.extension.lowercase(Locale.ROOT)
                if (ext !in SUPPORTED_EXTS) continue
                val size = child.length()
                if (size <= 0L) continue
                seenPaths.add(path)
                val modMs = child.lastModified()
                out.add(
                    FileItem(
                        id = "file_${path.hashCode()}",
                        uri = Uri.fromFile(child),
                        name = child.name,
                        extension = ext,
                        category = FileCategory.fromExtension(ext),
                        mimeType = guessMime(ext),
                        sizeBytes = size,
                        lastModifiedMs = modMs,
                        folderName = child.parentFile?.name ?: "Storage",
                        absolutePath = path,
                        yearMonthInt = computeYearMonthInt(modMs),
                        monthLabel = computeMonthLabel(modMs)
                    )
                )
            }
        }
    }

    suspend fun scanSafTree(treeUri: Uri): List<FileItem> = withContext(Dispatchers.IO) {
        val root = DocumentFile.fromTreeUri(appContext, treeUri) ?: return@withContext emptyList()
        val out = ArrayList<FileItem>(128)
        walkSafFolder(root, root.name ?: "Selected Folder", out, depth = 0)
        out
    }

    private fun walkSafFolder(
        dir: DocumentFile,
        folderName: String,
        out: MutableList<FileItem>,
        depth: Int
    ) {
        if (depth > 4) return
        for (child in dir.listFiles()) {
            val name = child.name ?: continue
            if (name.startsWith(".")) continue
            if (child.isDirectory) {
                walkSafFolder(child, name, out, depth + 1)
            } else if (child.isFile) {
                val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
                if (ext !in SUPPORTED_EXTS) continue
                val size = child.length()
                if (size <= 0L) continue
                val modMs = child.lastModified()
                out.add(
                    FileItem(
                        id = "saf_${child.uri}",
                        uri = child.uri,
                        name = name,
                        extension = ext,
                        category = FileCategory.fromExtension(ext),
                        mimeType = child.type ?: guessMime(ext),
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

    suspend fun deleteFiles(items: List<FileItem>): Set<String> = withContext(Dispatchers.IO) {
        val deletedIds = HashSet<String>()
        for (item in items) {
            var ok = false
            // 1. Direct file path delete (works immediately when All Files Access is granted)
            if (!item.absolutePath.isNullOrBlank()) {
                try {
                    val f = File(item.absolutePath)
                    if (f.exists() && f.delete()) {
                        ok = true
                    }
                } catch (_: Exception) {}
            }
            // 2. DocumentFile delete (SAF tree)
            if (!ok && item.id.startsWith("saf_")) {
                try {
                    val doc = DocumentFile.fromSingleUri(appContext, item.uri)
                    if (doc != null && doc.delete()) ok = true
                } catch (_: Exception) {}
            }
            // 3. ContentResolver delete fallback
            if (!ok) {
                try {
                    if (appContext.contentResolver.delete(item.uri, null, null) > 0) ok = true
                } catch (_: Exception) {}
            }
            if (ok) deletedIds.add(item.id)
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
