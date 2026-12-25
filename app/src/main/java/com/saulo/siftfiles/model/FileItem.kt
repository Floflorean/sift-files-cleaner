package com.saulo.siftfiles.model

import android.net.Uri
import java.time.DateTimeException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class FileCategory(val label: String, val badge: String) {
    PDF("PDF", "PDF"),
    SPREADSHEET("Spreadsheets", "XLSX"),
    WORD("Word Docs", "DOCX"),
    AUDIO("Audio", "MP3"),
    TEXT("Text & Code", "TXT"),
    IMAGE("Images", "IMG"),
    OTHER("Other", "FILE");

    companion object {
        fun fromExtension(ext: String): FileCategory = when (ext.lowercase(Locale.ROOT)) {
            "pdf" -> PDF
            "xlsx", "xls", "csv", "tsv" -> SPREADSHEET
            "docx", "doc", "rtf" -> WORD
            "mp3", "wav", "m4a", "ogg", "flac", "aac", "opus" -> AUDIO
            "txt", "md", "json", "xml", "log", "kt", "java", "py", "js", "ts", "html", "css", "yml", "yaml", "ini", "sh" -> TEXT
            "png", "jpg", "jpeg", "webp", "gif", "bmp" -> IMAGE
            else -> OTHER
        }
    }
}

enum class GroupMode(val label: String) {
    MONTH("By Month"),
    FOLDER("By Folder"),
    RANDOM("Random")
}

enum class SortOrder(val label: String) {
    LARGEST("Largest First"),
    NEWEST("Newest First"),
    OLDEST("Oldest First"),
    NAME("Name A-Z")
}

data class FileItem(
    val id: String,
    val uri: Uri,
    val name: String,
    val extension: String,
    val category: FileCategory,
    val mimeType: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val folderName: String,
    val absolutePath: String? = null,
    val yearMonthInt: Int = computeYearMonthInt(lastModifiedMs),
    val monthLabel: String = computeMonthLabel(lastModifiedMs)
) {
    val formattedSize: String
        get() = formatByteSize(sizeBytes)

    val formattedDate: String
        get() = formatShortDate(lastModifiedMs)
}

data class FileBucket(
    val id: String,
    val title: String,
    val categoryIcon: FileCategory,
    val totalCount: Int,
    val reviewedCount: Int,
    val totalSizeBytes: Long,
    val numericSortKey: Int = 0,
    val isRandom: Boolean = false
) {
    val remainingCount: Int
        get() = (totalCount - reviewedCount).coerceAtLeast(0)

    val formattedSize: String
        get() = formatByteSize(totalSizeBytes)
}

private val SIZE_UNITS = arrayOf("B", "KB", "MB", "GB", "TB")
private val MONTH_FORMATTER = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault())
private val SHORT_DATE_FORMATTER = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.getDefault())

fun formatByteSize(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    var value = bytes.toDouble()
    var unitIdx = 0
    while (value >= 1024.0 && unitIdx < SIZE_UNITS.lastIndex) {
        value /= 1024.0
        unitIdx++
    }
    return if (unitIdx == 0) {
        "${bytes} B"
    } else if (value >= 100.0) {
        String.format(Locale.US, "%.0f %s", value, SIZE_UNITS[unitIdx])
    } else {
        String.format(Locale.US, "%.1f %s", value, SIZE_UNITS[unitIdx])
    }
}

fun formatDurationMs(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val totalSec = ms / 1000L
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return String.format(Locale.US, "%d:%02d", mins, secs)
}

fun computeYearMonthInt(tsMs: Long): Int {
    if (tsMs <= 0L) return 0
    return try {
        val zdt = Instant.ofEpochMilli(tsMs).atZone(ZoneId.systemDefault())
        zdt.year * 100 + zdt.monthValue
    } catch (_: DateTimeException) {
        0
    }
}

fun computeMonthLabel(tsMs: Long): String {
    if (tsMs <= 0L) return "Unknown Date"
    return try {
        Instant.ofEpochMilli(tsMs)
            .atZone(ZoneId.systemDefault())
            .format(MONTH_FORMATTER)
            .replaceFirstChar { it.titlecase(Locale.getDefault()) }
    } catch (_: DateTimeException) {
        "Unknown Date"
    }
}

fun formatShortDate(tsMs: Long): String {
    if (tsMs <= 0L) return "Unknown date"
    return try {
        Instant.ofEpochMilli(tsMs).atZone(ZoneId.systemDefault()).format(SHORT_DATE_FORMATTER)
    } catch (_: DateTimeException) {
        "Unknown date"
    }
}
