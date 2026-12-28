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
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.math.BigDecimal
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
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
    private const val MAX_ZIP_ENTRIES = 256
    private const val MAX_CSV_LINE_BYTES = 16 * 1024
    private const val MAX_CSV_TOTAL_BYTES = 256 * 1024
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
            currentCoroutineContext().ensureActive()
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
                    val maxW = targetWidthPx.coerceIn(480, 1280)
                    val maxH = 1920
                    val scale = minOf(maxW.toFloat() / page.width, maxH.toFloat() / page.height)
                    val width = (page.width * scale).toInt().coerceAtLeast(1)
                    val height = (page.height * scale).toInt().coerceAtLeast(1)
                    val bmp = try {
                        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    } catch (_: OutOfMemoryError) {
                        try {
                            Bitmap.createBitmap((width / 2).coerceAtLeast(1), (height / 2).coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                        } catch (_: OutOfMemoryError) {
                            return@withLock null
                        }
                    } ?: return@withLock null
                    Canvas(bmp).drawColor(Color.WHITE)
                    currentCoroutineContext().ensureActive()
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    PdfPageBitmap(bmp, safeIdx, total)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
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

    private suspend fun parseDelimited(
        context: Context,
        uri: Uri,
        absolutePath: String?,
        delimiter: Char,
        maxRows: Int
    ): SpreadsheetPreview {
        val rows = ArrayList<List<String>>()
        val ctx = currentCoroutineContext()
        try {
            openStream(context, uri, absolutePath)?.use { input ->
                val raw = readPrefixBytes(input, MAX_CSV_TOTAL_BYTES, ctx)
                val text = decodeBytesSafe(raw)
                var pos = 0
                val len = text.length
                while (pos < len && rows.size < maxRows) {
                    ctx.ensureActive()
                    val lineEnd = findLineEnd(text, pos)
                    val boundedEnd = minOf(lineEnd, pos + MAX_CSV_LINE_BYTES)
                    val line = text.substring(pos, boundedEnd)
                    val cols = splitCsvLine(line, delimiter)
                    if (cols.any { it.isNotBlank() }) rows.add(cols)
                    pos = if (lineEnd < len) {
                        if (text[lineEnd] == '\r' && lineEnd + 1 < len && text[lineEnd + 1] == '\n') {
                            lineEnd + 2
                        } else {
                            lineEnd + 1
                        }
                    } else {
                        len
                    }
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {}
        return SpreadsheetPreview(listOf(SheetData("Data", rows)))
    }

    private fun findLineEnd(text: String, start: Int): Int {
        var i = start
        while (i < text.length) {
            val ch = text[i]
            if (ch == '\n' || ch == '\r') return i
            i++
        }
        return text.length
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

    private suspend fun parseXlsx(
        context: Context,
        uri: Uri,
        absolutePath: String?,
        maxRows: Int
    ): SpreadsheetPreview {
        val ctx = currentCoroutineContext()
        val entries = HashMap<String, ByteArray>()
        var totalRead = 0
        var sheetCount = 0
        var seenEntries = 0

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
                    while (en.hasMoreElements() && totalRead < MAX_TOTAL_ZIP_BYTES && seenEntries < MAX_ZIP_ENTRIES) {
                        ctx.ensureActive()
                        val ze = en.nextElement()
                        seenEntries++
                        if (!ze.isDirectory && wantsEntry(ze.name)) {
                            val limit = if (isSheetEntry(ze.name)) MAX_SHEET_BYTES else MAX_ENTRY_BYTES
                            val bytes = zf.getInputStream(ze).use { readBytesBounded(it, limit, ctx) }
                            if (bytes != null) {
                                totalRead += bytes.size
                                entries[ze.name] = bytes
                                if (isSheetEntry(ze.name)) sheetCount++
                            }
                        }
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                return SpreadsheetPreview(emptyList())
            }
        } else {
            try {
                openStream(context, uri, absolutePath)?.use { input ->
                    ZipInputStream(input).use { zis ->
                        var entry = zis.nextEntry
                        while (entry != null && totalRead < MAX_TOTAL_ZIP_BYTES && seenEntries < MAX_ZIP_ENTRIES) {
                            ctx.ensureActive()
                            seenEntries++
                            if (!entry.isDirectory && wantsEntry(entry.name)) {
                                val limit = if (isSheetEntry(entry.name)) MAX_SHEET_BYTES else MAX_ENTRY_BYTES
                                val bytes = readBytesBounded(zis, limit, ctx)
                                if (bytes == null) {
                                    // Abort without calling closeEntry() so ZipInputStream doesn't drain a giant entry
                                    break
                                }
                                totalRead += bytes.size
                                if (totalRead > MAX_TOTAL_ZIP_BYTES) break
                                entries[entry.name] = bytes
                                if (isSheetEntry(entry.name)) sheetCount++
                            }
                            zis.closeEntry()
                            if (seenEntries >= MAX_ZIP_ENTRIES) break
                            entry = zis.nextEntry
                        }
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                return SpreadsheetPreview(emptyList())
            }
        }

        val sharedStrings = entries["xl/sharedStrings.xml"]?.let { parseSharedStrings(it, ctx) } ?: emptyList()
        val relMap = entries["xl/_rels/workbook.xml.rels"]?.let { parseWorkbookRels(it, ctx) } ?: emptyMap()
        val sheetDefs = entries["xl/workbook.xml"]?.let { parseWorkbookSheets(it, relMap, ctx) }
            ?.takeIf { it.isNotEmpty() }
            ?: entries.keys
                .filter { it.startsWith("xl/worksheets/sheet") }
                .sorted()
                .mapIndexed { i, path -> "Sheet ${i + 1}" to path }

        val sheets = sheetDefs.mapNotNull { (sheetName, targetPath) ->
            ctx.ensureActive()
            val normalized = normalizeZipPath(targetPath)
            val xmlBytes = entries[normalized] ?: return@mapNotNull null
            val rows = parseWorksheetXml(xmlBytes, sharedStrings, maxRows, ctx)
            SheetData(sheetName, rows)
        }
        return SpreadsheetPreview(sheets)
    }

    private fun normalizeZipPath(target: String): String {
        val clean = target.trimStart('/').replace('\\', '/')
        return if (clean.startsWith("xl/")) clean else "xl/$clean"
    }

    private fun parseSharedStrings(xmlBytes: ByteArray, ctx: kotlin.coroutines.CoroutineContext): List<String> {
        val list = ArrayList<String>()
        try {
            val parser = Xml.newPullParser()
            parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")
            var event = parser.eventType
            var insideSi = false
            val buf = StringBuilder()
            while (event != XmlPullParser.END_DOCUMENT) {
                ctx.ensureActive()
                when (event) {
                    XmlPullParser.START_TAG -> {
                        if (parser.name == "si") {
                            insideSi = true
                            buf.clear()
                        } else if (insideSi && parser.name == "t") {
                            buf.append(readElementTextSafe(parser, ctx))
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
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {}
        return list
    }

    private fun parseWorkbookRels(xmlBytes: ByteArray, ctx: kotlin.coroutines.CoroutineContext): Map<String, String> {
        val map = HashMap<String, String>()
        try {
            val parser = Xml.newPullParser()
            parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                ctx.ensureActive()
                if (event == XmlPullParser.START_TAG && parser.name == "Relationship") {
                    val id = parser.getAttributeValue(null, "Id")
                    val target = parser.getAttributeValue(null, "Target")
                    if (id != null && target != null) map[id] = target
                }
                event = parser.next()
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {}
        return map
    }

    private fun parseWorkbookSheets(
        xmlBytes: ByteArray,
        relMap: Map<String, String>,
        ctx: kotlin.coroutines.CoroutineContext
    ): List<Pair<String, String>> {
        val list = ArrayList<Pair<String, String>>()
        try {
            val parser = Xml.newPullParser()
            parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                ctx.ensureActive()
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
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {}
        return list
    }

    private fun parseWorksheetXml(
        xmlBytes: ByteArray,
        sharedStrings: List<String>,
        maxRows: Int,
        ctx: kotlin.coroutines.CoroutineContext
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
                ctx.ensureActive()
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
                                val raw = readElementTextSafe(parser, ctx)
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
                                    placeCell(currentRow, cellColIdx, readElementTextSafe(parser, ctx))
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
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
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
        if (colIdx !in 0..28) return
        while (row.size <= colIdx) row.add("")
        row[colIdx] = value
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

        val ctx = currentCoroutineContext()
        var docXml: ByteArray? = null
        val localFile = absolutePath?.let { File(it) }?.takeIf { it.exists() && it.canRead() }
        if (localFile != null) {
            try {
                ZipFile(localFile).use { zf ->
                    val ze = zf.getEntry("word/document.xml")
                    if (ze != null) {
                        docXml = zf.getInputStream(ze).use { readBytesBounded(it, MAX_DOCX_BYTES, ctx) }
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {}
        } else {
            try {
                openStream(context, uri, absolutePath)?.use { input ->
                    ZipInputStream(input).use { zis ->
                        var entry = zis.nextEntry
                        var seen = 0
                        while (entry != null && seen < MAX_ZIP_ENTRIES) {
                            ctx.ensureActive()
                            seen++
                            if (entry.name == "word/document.xml") {
                                docXml = readBytesBounded(zis, MAX_DOCX_BYTES, ctx)
                                break
                            }
                            zis.closeEntry()
                            entry = zis.nextEntry
                        }
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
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
            var tableDepth = 0
            var currentTableRows = ArrayList<List<String>>()
            var currentRowCells = ArrayList<String>()
            var currentCellBuf = StringBuilder()

            while (event != XmlPullParser.END_DOCUMENT && blocks.size < 200) {
                ctx.ensureActive()
                when (event) {
                    XmlPullParser.START_TAG -> {
                        val tag = parser.name
                        when {
                            tag == "tbl" || tag.endsWith(":tbl") -> {
                                tableDepth++
                                if (tableDepth == 1) {
                                    currentTableRows = ArrayList()
                                }
                            }
                            tableDepth == 1 && (tag == "tr" || tag.endsWith(":tr")) -> {
                                currentRowCells = ArrayList()
                            }
                            tableDepth == 1 && (tag == "tc" || tag.endsWith(":tc")) -> {
                                currentCellBuf = StringBuilder()
                            }
                            tableDepth == 0 && (tag == "p" || tag.endsWith(":p")) -> {
                                paraBuf.clear()
                                headingLevel = 0
                                isListItem = false
                            }
                            tableDepth == 0 && (tag == "numPr" || tag.endsWith(":numPr")) -> {
                                isListItem = true
                            }
                            tableDepth == 0 && (tag == "pStyle" || tag.endsWith(":pStyle")) -> {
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
                                val txt = readElementTextSafe(parser, ctx)
                                if (tableDepth > 0) {
                                    if (currentCellBuf.isNotEmpty() && !currentCellBuf.endsWith(" ")) currentCellBuf.append(" ")
                                    currentCellBuf.append(txt)
                                } else {
                                    paraBuf.append(txt)
                                }
                            }
                            tag == "tab" || tag.endsWith(":tab") -> {
                                if (tableDepth == 0) paraBuf.append("    ")
                            }
                            tag == "br" || tag.endsWith(":br") -> {
                                if (tableDepth == 0) paraBuf.append("\n")
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        val tag = parser.name
                        when {
                            tableDepth == 1 && (tag == "tc" || tag.endsWith(":tc")) -> {
                                currentRowCells.add(currentCellBuf.toString().trim())
                            }
                            tableDepth == 1 && (tag == "tr" || tag.endsWith(":tr")) -> {
                                if (currentRowCells.any { it.isNotBlank() }) {
                                    currentTableRows.add(currentRowCells)
                                }
                            }
                            tableDepth > 0 && (tag == "tbl" || tag.endsWith(":tbl")) -> {
                                tableDepth--
                                if (tableDepth == 0 && currentTableRows.isNotEmpty()) {
                                    blocks.add(DocBlock.Table(currentTableRows))
                                }
                            }
                            tableDepth == 0 && (tag == "p" || tag.endsWith(":p")) -> {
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
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {}

        WordPreview(blocks, wordCount)
    }

    suspend fun readTextPreview(
        context: Context,
        uri: Uri,
        absolutePath: String?,
        maxChars: Int = 24_000
    ): String = withContext(Dispatchers.IO) {
        val ctx = currentCoroutineContext()
        try {
            openStream(context, uri, absolutePath)?.use { input ->
                val maxBytes = (maxChars.coerceAtLeast(1)) * 2
                val raw = readPrefixBytes(input, maxBytes, ctx)
                // Binary NUL-byte sniff (ignore if UTF-16 BOM)
                val hasUtf16Bom = raw.size >= 2 &&
                    ((raw[0] == 0xFF.toByte() && raw[1] == 0xFE.toByte()) ||
                        (raw[0] == 0xFE.toByte() && raw[1] == 0xFF.toByte()))
                val sampleLen = raw.size.coerceAtMost(1024)
                if (!hasUtf16Bom && (0 until sampleLen).any { raw[it] == 0.toByte() }) {
                    return@withContext "Binary file — inline text preview unavailable."
                }
                decodeBytesSafe(raw, hasUtf16Bom).take(maxChars)
            } ?: ""
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            ""
        }
    }

    private fun decodeBytesSafe(raw: ByteArray, isUtf16: Boolean = false): String {
        val charset = if (isUtf16) StandardCharsets.UTF_16 else StandardCharsets.UTF_8
        val decoder = charset.newDecoder()
            .onMalformedInput(CodingErrorAction.REPLACE)
            .onUnmappableCharacter(CodingErrorAction.REPLACE)
        return try {
            decoder.decode(ByteBuffer.wrap(raw)).toString()
        } catch (_: Exception) {
            String(raw, charset)
        }
    }

    private fun readElementTextSafe(parser: XmlPullParser, ctx: kotlin.coroutines.CoroutineContext): String {
        val sb = StringBuilder()
        val startDepth = parser.depth
        var event = parser.next()
        while (event != XmlPullParser.END_DOCUMENT) {
            ctx.ensureActive()
            if (event == XmlPullParser.TEXT) {
                sb.append(parser.text ?: "")
            } else if (event == XmlPullParser.END_TAG && parser.depth == startDepth) {
                break
            }
            event = parser.next()
        }
        return sb.toString()
    }

    private fun readPrefixBytes(
        input: InputStream,
        maxBytes: Int,
        ctx: kotlin.coroutines.CoroutineContext
    ): ByteArray {
        val out = ByteArrayOutputStream(minOf(maxBytes, 16 * 1024))
        val buf = ByteArray(8192)
        var remaining = maxBytes
        while (remaining > 0) {
            ctx.ensureActive()
            val toRead = minOf(buf.size, remaining)
            val n = input.read(buf, 0, toRead)
            if (n <= 0) break
            out.write(buf, 0, n)
            remaining -= n
        }
        return out.toByteArray()
    }

    private fun readBytesBounded(
        input: InputStream,
        maxBytes: Int,
        ctx: kotlin.coroutines.CoroutineContext
    ): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            ctx.ensureActive()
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
