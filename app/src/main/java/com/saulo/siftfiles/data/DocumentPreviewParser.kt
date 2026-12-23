package com.saulo.siftfiles.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Xml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.InputStreamReader
import java.math.BigDecimal
import java.nio.charset.StandardCharsets
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

data class PdfPageBitmap(
    val bitmap: Bitmap,
    val pageIndex: Int,
    val totalPages: Int
)

data class SheetData(
    val name: String,
    val rows: List<List<String>>
)

data class SpreadsheetPreview(
    val sheets: List<SheetData>
)

sealed interface DocBlock {
    data class Heading(val text: String, val level: Int) : DocBlock
    data class Paragraph(val text: String) : DocBlock
    data class Table(val rows: List<List<String>>) : DocBlock
}

data class WordPreview(
    val blocks: List<DocBlock>,
    val wordCount: Int
)

object DocumentPreviewParser {
    private val pdfMutex = Mutex()
    private const val MAX_ENTRY_BYTES = 4 * 1024 * 1024
    private const val MAX_SHEET_BYTES = 2 * 1024 * 1024
    private const val MAX_SHEETS = 12
    private const val MAX_DOCX_BYTES = 8 * 1024 * 1024
    private const val MAX_TOTAL_ZIP_BYTES = 16 * 1024 * 1024
    private const val REL_NS = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"

    suspend fun renderPdfPage(
        context: Context,
        uri: Uri,
        absolutePath: String?,
        pageIndex: Int,
        targetWidthPx: Int = 1080
    ): PdfPageBitmap? = withContext(Dispatchers.IO) {
        pdfMutex.withLock {
            var pfd: ParcelFileDescriptor? = null
            var renderer: PdfRenderer? = null
            try {
                pfd = openPfd(context, uri, absolutePath) ?: return@withLock null
                renderer = PdfRenderer(pfd)
                val total = renderer.pageCount
                if (total <= 0) return@withLock null
                val safeIdx = pageIndex.coerceIn(0, total - 1)
                renderer.openPage(safeIdx).use { page ->
                    if (page.width <= 0 || page.height <= 0) return@withLock null
                    val width = targetWidthPx.coerceIn(480, 1280)
                    val height = ((page.height.toFloat() / page.width) * width)
                        .toInt()
                        .coerceIn(480, 1920)
                    val bmp = try {
                        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    } catch (_: OutOfMemoryError) {
                        Bitmap.createBitmap(width / 2, height / 2, Bitmap.Config.ARGB_8888)
                    }
                    Canvas(bmp).drawColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    PdfPageBitmap(bmp, safeIdx, total)
                }
            } catch (_: SecurityException) {
                null
            } catch (_: Exception) {
                null
            } finally {
                try { renderer?.close() } catch (_: Exception) {}
                try { pfd?.close() } catch (_: Exception) {}
            }
        }
    }

    suspend fun parseSpreadsheet(
        context: Context,
        uri: Uri,
        absolutePath: String?,
        extension: String,
        maxRows: Int = 120
    ): SpreadsheetPreview = withContext(Dispatchers.IO) {
        if (extension == "csv" || extension == "tsv") {
            return@withContext parseDelimited(
                context, uri, absolutePath,
                if (extension == "tsv") '\t' else ',',
                maxRows
            )
        }
        if (extension == "xlsx") {
            return@withContext parseXlsx(context, uri, absolutePath, maxRows)
        }
        SpreadsheetPreview(
            sheets = listOf(
                SheetData(
                    name = "Preview",
                    rows = listOf(listOf("Legacy .$extension binary spreadsheet — tap Inspect → Share to open in Excel or Sheets."))
                )
            )
        )
    }

    private fun parseDelimited(
        context: Context,
        uri: Uri,
        absolutePath: String?,
        delimiter: Char,
        maxRows: Int
    ): SpreadsheetPreview {
        val rows = ArrayList<List<String>>()
        try {
            openStream(context, uri, absolutePath)?.use { input ->
                BufferedReader(InputStreamReader(input, StandardCharsets.UTF_8)).use { reader ->
                    var line = reader.readLine()
                    while (line != null && rows.size < maxRows) {
                        val cols = splitCsvLine(line, delimiter)
                        if (cols.any { it.isNotBlank() }) rows.add(cols)
                        line = reader.readLine()
                    }
                }
            }
        } catch (_: Exception) {}
        return SpreadsheetPreview(listOf(SheetData("Data", rows)))
    }

    private fun splitCsvLine(line: String, delimiter: Char): List<String> {
        val out = ArrayList<String>()
        val cur = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                ch == '"' -> {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                        cur.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                ch == delimiter && !inQuotes -> {
                    out.add(cur.toString().trim())
                    cur.clear()
                }
                else -> cur.append(ch)
            }
            i++
        }
        out.add(cur.toString().trim())
        return out
    }

    private fun parseXlsx(
        context: Context,
        uri: Uri,
        absolutePath: String?,
        maxRows: Int
    ): SpreadsheetPreview {
        val entries = HashMap<String, ByteArray>()
        var totalRead = 0
        var sheetCount = 0

        fun isSheetEntry(name: String): Boolean =
            name.startsWith("xl/worksheets/sheet") && name.endsWith(".xml")

        fun wantsEntry(name: String): Boolean =
            name == "xl/workbook.xml" ||
                name == "xl/_rels/workbook.xml.rels" ||
                name == "xl/sharedStrings.xml" ||
                (isSheetEntry(name) && sheetCount < MAX_SHEETS)

        val localFile = absolutePath?.let { File(it) }?.takeIf { it.exists() && it.canRead() }
        if (localFile != null) {
            try {
                ZipFile(localFile).use { zf ->
                    val en = zf.entries()
                    while (en.hasMoreElements() && totalRead < MAX_TOTAL_ZIP_BYTES) {
                        val ze = en.nextElement()
                        if (!ze.isDirectory && wantsEntry(ze.name)) {
                            val limit = if (isSheetEntry(ze.name)) MAX_SHEET_BYTES else MAX_ENTRY_BYTES
                            val bytes = zf.getInputStream(ze).use { readBytesBounded(it, limit) }
                            if (bytes != null) {
                                totalRead += bytes.size
                                entries[ze.name] = bytes
                                if (isSheetEntry(ze.name)) sheetCount++
                            }
                        }
                    }
                }
            } catch (_: Exception) {
                return SpreadsheetPreview(emptyList())
            }
        } else {
            try {
                openStream(context, uri, absolutePath)?.use { input ->
                    ZipInputStream(input).use { zis ->
                        var entry = zis.nextEntry
                        while (entry != null && totalRead < MAX_TOTAL_ZIP_BYTES) {
                            if (!entry.isDirectory && wantsEntry(entry.name)) {
                                val limit = if (isSheetEntry(entry.name)) MAX_SHEET_BYTES else MAX_ENTRY_BYTES
                                val bytes = readBytesBounded(zis, limit)
                                if (bytes != null) {
                                    totalRead += bytes.size
                                    entries[entry.name] = bytes
                                    if (isSheetEntry(entry.name)) sheetCount++
                                }
                            }
                            zis.closeEntry()
                            entry = zis.nextEntry
                        }
                    }
                }
            } catch (_: Exception) {
                return SpreadsheetPreview(emptyList())
            }
        }

        val sharedStrings = entries["xl/sharedStrings.xml"]?.let { parseSharedStrings(it) } ?: emptyList()
        val relMap = entries["xl/_rels/workbook.xml.rels"]?.let { parseWorkbookRels(it) } ?: emptyMap()
        val sheetDefs = entries["xl/workbook.xml"]?.let { parseWorkbookSheets(it, relMap) }
            ?.takeIf { it.isNotEmpty() }
            ?: entries.keys
                .filter { it.startsWith("xl/worksheets/sheet") }
                .sorted()
                .mapIndexed { i, path -> "Sheet ${i + 1}" to path }

        val sheets = sheetDefs.mapNotNull { (sheetName, targetPath) ->
            val normalized = normalizeZipPath(targetPath)
            val xmlBytes = entries[normalized] ?: return@mapNotNull null
            val rows = parseWorksheetXml(xmlBytes, sharedStrings, maxRows)
            SheetData(sheetName, rows)
        }
        return SpreadsheetPreview(sheets)
    }

    private fun normalizeZipPath(target: String): String {
        val clean = target.trimStart('/').replace('\\', '/')
        return if (clean.startsWith("xl/")) clean else "xl/$clean"
    }

    private fun parseSharedStrings(xmlBytes: ByteArray): List<String> {
        val list = ArrayList<String>()
        try {
            val parser = Xml.newPullParser()
            parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")
            var event = parser.eventType
            var insideSi = false
            val buf = StringBuilder()
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        if (parser.name == "si") {
                            insideSi = true
                            buf.clear()
                        } else if (insideSi && parser.name == "t") {
                            buf.append(readElementTextSafe(parser))
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        if (parser.name == "si") {
                            list.add(buf.toString())
                            insideSi = false
                        }
                    }
                }
                event = parser.next()
            }
        } catch (_: Exception) {}
        return list
    }

    private fun parseWorkbookRels(xmlBytes: ByteArray): Map<String, String> {
        val map = HashMap<String, String>()
        try {
            val parser = Xml.newPullParser()
            parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && parser.name == "Relationship") {
                    val id = parser.getAttributeValue(null, "Id")
                    val target = parser.getAttributeValue(null, "Target")
                    if (id != null && target != null) map[id] = target
                }
                event = parser.next()
            }
        } catch (_: Exception) {}
        return map
    }

    private fun parseWorkbookSheets(xmlBytes: ByteArray, relMap: Map<String, String>): List<Pair<String, String>> {
        val list = ArrayList<Pair<String, String>>()
        try {
            val parser = Xml.newPullParser()
            parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && parser.name == "sheet") {
                    val name = parser.getAttributeValue(null, "name") ?: "Sheet"
                    val rId = parser.getAttributeValue(REL_NS, "id")
                        ?: parser.getAttributeValue(null, "r:id")
                        ?: parser.getAttributeValue(null, "id")
                    val target = rId?.let { relMap[it] }
                    if (target != null) list.add(name to target)
                }
                event = parser.next()
            }
        } catch (_: Exception) {}
        return list
    }

    private fun parseWorksheetXml(
        xmlBytes: ByteArray,
        sharedStrings: List<String>,
        maxRows: Int
    ): List<List<String>> {
        val rows = ArrayList<List<String>>()
        try {
            val parser = Xml.newPullParser()
            parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")
            var event = parser.eventType
            var currentRow = ArrayList<String>()
            var cellType: String? = null
            var cellColIdx = 0

            while (event != XmlPullParser.END_DOCUMENT && rows.size < maxRows) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        when (parser.name) {
                            "row" -> currentRow = ArrayList()
                            "c" -> {
                                cellType = parser.getAttributeValue(null, "t")
                                val ref = parser.getAttributeValue(null, "r")
                                cellColIdx = ref?.let { cellRefToColIndex(it) } ?: currentRow.size
                            }
                            "v" -> {
                                val raw = readElementTextSafe(parser)
                                val value = when (cellType) {
                                    "s" -> raw.toIntOrNull()?.let { sharedStrings.getOrNull(it) } ?: raw
                                    "b" -> if (raw == "1") "TRUE" else "FALSE"
                                    "str", "e" -> raw
                                    else -> cleanNumericString(raw)
                                }
                                placeCell(currentRow, cellColIdx, value)
                            }
                            "t" -> {
                                if (cellType == "inlineStr") {
                                    placeCell(currentRow, cellColIdx, readElementTextSafe(parser))
                                }
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        if (parser.name == "row" && currentRow.any { it.isNotBlank() }) {
                            rows.add(currentRow)
                        }
                    }
                }
                event = parser.next()
            }
        } catch (_: Exception) {}
        return rows
    }

    private fun cleanNumericString(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.length > 64) return trimmed
        return try {
            val bd = BigDecimal(trimmed).stripTrailingZeros()
            val adjustedExp = bd.precision().toLong() - 1L - bd.scale().toLong()
            if (bd.scale() in -15..15 && adjustedExp in -15L..15L) {
                bd.toPlainString()
            } else {
                bd.toString()
            }
        } catch (_: Exception) {
            trimmed
        }
    }

    private fun placeCell(row: MutableList<String>, colIdx: Int, value: String) {
        val safeIdx = colIdx.coerceIn(0, 28)
        while (row.size <= safeIdx) row.add("")
        row[safeIdx] = value
    }

    private fun cellRefToColIndex(ref: String): Int {
        var col = 0
        for (ch in ref) {
            if (ch in 'A'..'Z') col = col * 26 + (ch - 'A' + 1)
            else if (ch in 'a'..'z') col = col * 26 + (ch - 'a' + 1)
            else break
        }
        return (col - 1).coerceAtLeast(0)
    }

    suspend fun parseWordDocument(
        context: Context,
        uri: Uri,
        absolutePath: String?,
        extension: String
    ): WordPreview = withContext(Dispatchers.IO) {
        if (extension != "docx") {
            // Guard against binary OLE2 .doc files producing garbage characters
            val sample = try {
                openStream(context, uri, absolutePath)?.use { input ->
                    val b = ByteArray(8)
                    val n = input.read(b)
                    if (n > 0) b.copyOf(n) else ByteArray(0)
                } ?: ByteArray(0)
            } catch (_: Exception) { ByteArray(0) }

            val isOle2 = sample.size >= 4 &&
                sample[0] == 0xD0.toByte() && sample[1] == 0xCF.toByte() &&
                sample[2] == 0x11.toByte() && sample[3] == 0xE0.toByte()

            if (isOle2 || extension == "doc") {
                return@withContext WordPreview(
                    blocks = listOf(
                        DocBlock.Heading("Legacy .doc Document", 2),
                        DocBlock.Paragraph("Older binary .doc format cannot be rendered inline offline. Tap Inspect → Share to open in Word or Docs.")
                    ),
                    wordCount = 0
                )
            }

            val txt = readTextPreview(context, uri, absolutePath, maxChars = 12_000)
            val blocks = txt.lines().filter { it.isNotBlank() }.take(80).map { DocBlock.Paragraph(it) }
            val wc = blocks.sumOf { it.text.split(Regex("\\s+")).count { w -> w.isNotBlank() } }
            return@withContext WordPreview(blocks, wc)
        }

        var docXml: ByteArray? = null
        val localFile = absolutePath?.let { File(it) }?.takeIf { it.exists() && it.canRead() }
        if (localFile != null) {
            try {
                ZipFile(localFile).use { zf ->
                    val ze = zf.getEntry("word/document.xml")
                    if (ze != null) {
                        docXml = zf.getInputStream(ze).use { readBytesBounded(it, MAX_DOCX_BYTES) }
                    }
                }
            } catch (_: Exception) {}
        } else {
            try {
                openStream(context, uri, absolutePath)?.use { input ->
                    ZipInputStream(input).use { zis ->
                        var entry = zis.nextEntry
                        while (entry != null) {
                            if (entry.name == "word/document.xml") {
                                docXml = readBytesBounded(zis, MAX_DOCX_BYTES)
                                break
                            }
                            zis.closeEntry()
                            entry = zis.nextEntry
                        }
                    }
                }
            } catch (_: Exception) {}
        }

        val bytes = docXml ?: return@withContext WordPreview(
            listOf(DocBlock.Paragraph("Could not read DOCX body (file may be too large or encrypted).")),
            0
        )

        val blocks = ArrayList<DocBlock>()
        var wordCount = 0
        try {
            val parser = Xml.newPullParser()
            parser.setInput(ByteArrayInputStream(bytes), "UTF-8")
            var event = parser.eventType
            val paraBuf = StringBuilder()
            var headingLevel = 0
            var isListItem = false
            var inTable = false
            var currentTableRows = ArrayList<List<String>>()
            var currentRowCells = ArrayList<String>()
            var currentCellBuf = StringBuilder()

            while (event != XmlPullParser.END_DOCUMENT && blocks.size < 200) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        val tag = parser.name
                        when {
                            tag == "tbl" || tag.endsWith(":tbl") -> {
                                inTable = true
                                currentTableRows = ArrayList()
                            }
                            inTable && (tag == "tr" || tag.endsWith(":tr")) -> {
                                currentRowCells = ArrayList()
                            }
                            inTable && (tag == "tc" || tag.endsWith(":tc")) -> {
                                currentCellBuf = StringBuilder()
                            }
                            !inTable && (tag == "p" || tag.endsWith(":p")) -> {
                                paraBuf.clear()
                                headingLevel = 0
                                isListItem = false
                            }
                            !inTable && (tag == "numPr" || tag.endsWith(":numPr")) -> {
                                isListItem = true
                            }
                            !inTable && (tag == "pStyle" || tag.endsWith(":pStyle")) -> {
                                val styleVal = parser.getAttributeValue(null, "val")
                                    ?: (0 until parser.attributeCount).firstOrNull { parser.getAttributeName(it).endsWith("val") }
                                        ?.let { parser.getAttributeValue(it) }
                                if (styleVal != null) {
                                    when {
                                        styleVal.contains("Heading1", true) || styleVal.equals("Title", true) -> headingLevel = 1
                                        styleVal.contains("Heading2", true) || styleVal.equals("Subtitle", true) -> headingLevel = 2
                                        styleVal.contains("Heading3", true) -> headingLevel = 3
                                    }
                                }
                            }
                            tag == "t" || tag.endsWith(":t") -> {
                                val txt = readElementTextSafe(parser)
                                if (inTable) {
                                    if (currentCellBuf.isNotEmpty() && !currentCellBuf.endsWith(" ")) currentCellBuf.append(" ")
                                    currentCellBuf.append(txt)
                                } else {
                                    paraBuf.append(txt)
                                }
                            }
                            tag == "tab" || tag.endsWith(":tab") -> {
                                if (!inTable) paraBuf.append("    ")
                            }
                            tag == "br" || tag.endsWith(":br") -> {
                                if (!inTable) paraBuf.append("\n")
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        val tag = parser.name
                        when {
                            inTable && (tag == "tc" || tag.endsWith(":tc")) -> {
                                currentRowCells.add(currentCellBuf.toString().trim())
                            }
                            inTable && (tag == "tr" || tag.endsWith(":tr")) -> {
                                if (currentRowCells.any { it.isNotBlank() }) {
                                    currentTableRows.add(currentRowCells)
                                }
                            }
                            inTable && (tag == "tbl" || tag.endsWith(":tbl")) -> {
                                if (currentTableRows.isNotEmpty()) {
                                    blocks.add(DocBlock.Table(currentTableRows))
                                }
                                inTable = false
                            }
                            !inTable && (tag == "p" || tag.endsWith(":p")) -> {
                                val rawText = paraBuf.toString().trim()
                                if (rawText.isNotEmpty()) {
                                    wordCount += rawText.split(Regex("\\s+")).count { it.isNotBlank() }
                                    if (headingLevel > 0) {
                                        blocks.add(DocBlock.Heading(rawText, headingLevel))
                                    } else {
                                        val finalText = if (isListItem) "• $rawText" else rawText
                                        blocks.add(DocBlock.Paragraph(finalText))
                                    }
                                }
                            }
                        }
                    }
                }
                event = parser.next()
            }
        } catch (_: Exception) {}

        WordPreview(blocks, wordCount)
    }

    suspend fun readTextPreview(
        context: Context,
        uri: Uri,
        absolutePath: String?,
        maxChars: Int = 24_000
    ): String = withContext(Dispatchers.IO) {
        try {
            openStream(context, uri, absolutePath)?.use { input ->
                val raw = readBytesBounded(input, maxChars * 2) ?: return@withContext ""
                // Binary NUL-byte sniff (ignore if UTF-16 BOM)
                val hasUtf16Bom = raw.size >= 2 &&
                    ((raw[0] == 0xFF.toByte() && raw[1] == 0xFE.toByte()) ||
                        (raw[0] == 0xFE.toByte() && raw[1] == 0xFF.toByte()))
                val sampleLen = raw.size.coerceAtMost(1024)
                if (!hasUtf16Bom && (0 until sampleLen).any { raw[it] == 0.toByte() }) {
                    return@withContext "Binary file — inline text preview unavailable."
                }
                val charset = if (hasUtf16Bom) StandardCharsets.UTF_16 else StandardCharsets.UTF_8
                String(raw, charset).take(maxChars)
            } ?: ""
        } catch (_: Exception) {
            ""
        }
    }

    private fun readElementTextSafe(parser: XmlPullParser): String {
        val sb = StringBuilder()
        val startDepth = parser.depth
        var event = parser.next()
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.TEXT) {
                sb.append(parser.text ?: "")
            } else if (event == XmlPullParser.END_TAG && parser.depth == startDepth) {
                break
            }
            event = parser.next()
        }
        return sb.toString()
    }

    private fun readBytesBounded(input: InputStream, maxBytes: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val n = input.read(buf)
            if (n <= 0) break
            total += n
            if (total > maxBytes) return null
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun openPfd(context: Context, uri: Uri, absolutePath: String?): ParcelFileDescriptor? {
        if (!absolutePath.isNullOrBlank()) {
            val f = File(absolutePath)
            if (f.exists() && f.canRead()) {
                return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
            }
        }
        return context.contentResolver.openFileDescriptor(uri, "r")
    }

    private fun openStream(context: Context, uri: Uri, absolutePath: String?): InputStream? =
        if (!absolutePath.isNullOrBlank() && File(absolutePath).let { it.exists() && it.canRead() }) {
            File(absolutePath).inputStream()
        } else {
            context.contentResolver.openInputStream(uri)
        }
}
