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
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStreamReader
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

    suspend fun renderPdfPage(
        context: Context,
        uri: Uri,
        absolutePath: String?,
        pageIndex: Int,
        targetWidthPx: Int = 1080
    ): PdfPageBitmap? = withContext(Dispatchers.IO) {
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        try {
            pfd = openPfd(context, uri, absolutePath) ?: return@withContext null
            renderer = PdfRenderer(pfd)
            val total = renderer.pageCount
            if (total <= 0) return@withContext null
            val safeIdx = pageIndex.coerceIn(0, total - 1)
            renderer.openPage(safeIdx).use { page ->
                val width = targetWidthPx.coerceIn(480, 1600)
                val height = ((page.height.toFloat() / page.width.coerceAtLeast(1)) * width)
                    .toInt()
                    .coerceIn(480, 2400)
                val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                // Always crisp 100% white A4 paper background even in Dark Mode
                Canvas(bmp).drawColor(Color.WHITE)
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                PdfPageBitmap(bmp, safeIdx, total)
            }
        } catch (_: Exception) {
            null
        } finally {
            try { renderer?.close() } catch (_: Exception) {}
            try { pfd?.close() } catch (_: Exception) {}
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
            return@withContext parseDelimited(context, uri, absolutePath, if (extension == "tsv") '\t' else ',', maxRows)
        }
        if (extension == "xlsx") {
            return@withContext parseXlsx(context, uri, absolutePath, maxRows)
        }
        SpreadsheetPreview(
            sheets = listOf(
                SheetData(
                    name = "Preview",
                    rows = listOf(listOf("Legacy .$extension format — tap Open Externally to view in Excel/Sheets."))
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
                BufferedReader(InputStreamReader(input)).use { reader ->
                    var line = reader.readLine()
                    while (line != null && rows.size < maxRows) {
                        rows.add(splitCsvLine(line, delimiter))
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
        try {
            openStream(context, uri, absolutePath)?.use { input ->
                ZipInputStream(input).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        val name = entry.name
                        if (!entry.isDirectory && (
                                name == "xl/workbook.xml" ||
                                name == "xl/_rels/workbook.xml.rels" ||
                                name == "xl/sharedStrings.xml" ||
                                (name.startsWith("xl/worksheets/sheet") && name.endsWith(".xml"))
                            )
                        ) {
                            entries[name] = zis.readBytes()
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            }
        } catch (_: Exception) {
            return SpreadsheetPreview(emptyList())
        }

        val sharedStrings = entries["xl/sharedStrings.xml"]?.let { parseSharedStrings(it) } ?: emptyList()
        val relMap = entries["xl/_rels/workbook.xml.rels"]?.let { parseWorkbookRels(it) } ?: emptyMap()
        val sheetDefs = entries["xl/workbook.xml"]?.let { parseWorkbookSheets(it, relMap) }
            ?: entries.keys
                .filter { it.startsWith("xl/worksheets/sheet") }
                .sorted()
                .mapIndexed { i, path -> "Sheet ${i + 1}" to path }

        val sheets = sheetDefs.mapNotNull { (sheetName, targetPath) ->
            val normalized = if (targetPath.startsWith("xl/")) targetPath else "xl/${targetPath.trimStart('/')}"
            val xmlBytes = entries[normalized] ?: return@mapNotNull null
            val rows = parseWorksheetXml(xmlBytes, sharedStrings, maxRows)
            SheetData(sheetName, rows)
        }
        return SpreadsheetPreview(sheets)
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
                            buf.append(parser.nextText())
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
                    var rId: String? = null
                    for (i in 0 until parser.attributeCount) {
                        if (parser.getAttributeName(i) == "id") {
                            rId = parser.getAttributeValue(i)
                            break
                        }
                    }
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
                            "row" -> {
                                currentRow = ArrayList()
                            }
                            "c" -> {
                                cellType = parser.getAttributeValue(null, "t")
                                val ref = parser.getAttributeValue(null, "r")
                                cellColIdx = ref?.let { cellRefToColIndex(it) } ?: currentRow.size
                            }
                            "v" -> {
                                val raw = parser.nextText()
                                val value = if (cellType == "s") {
                                    raw.toIntOrNull()?.let { sharedStrings.getOrNull(it) } ?: raw
                                } else {
                                    raw
                                }
                                placeCell(currentRow, cellColIdx, value)
                            }
                            "t" -> {
                                if (cellType == "inlineStr") {
                                    placeCell(currentRow, cellColIdx, parser.nextText())
                                }
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        if (parser.name == "row" && currentRow.isNotEmpty()) {
                            rows.add(currentRow)
                        }
                    }
                }
                event = parser.next()
            }
        } catch (_: Exception) {}
        return rows
    }

    private fun placeCell(row: MutableList<String>, colIdx: Int, value: String) {
        val safeIdx = colIdx.coerceIn(0, 32)
        while (row.size <= safeIdx) row.add("")
        row[safeIdx] = value
    }

    private fun cellRefToColIndex(ref: String): Int {
        var col = 0
        for (ch in ref) {
            if (ch in 'A'..'Z') {
                col = col * 26 + (ch - 'A' + 1)
            } else if (ch in 'a'..'z') {
                col = col * 26 + (ch - 'a' + 1)
            } else {
                break
            }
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
            val txt = readTextPreview(context, uri, absolutePath, maxChars = 12_000)
            val blocks = txt.lines().filter { it.isNotBlank() }.take(80).map { DocBlock.Paragraph(it) }
            val wc = blocks.sumOf { it.text.split(Regex("\\s+")).count { w -> w.isNotBlank() } }
            return@withContext WordPreview(blocks, wc)
        }

        var docXml: ByteArray? = null
        try {
            openStream(context, uri, absolutePath)?.use { input ->
                ZipInputStream(input).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        if (entry.name == "word/document.xml") {
                            docXml = zis.readBytes()
                            break
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            }
        } catch (_: Exception) {}

        val bytes = docXml ?: return@withContext WordPreview(
            listOf(DocBlock.Paragraph("Could not read DOCX body.")),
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
                                val txt = parser.nextText()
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
                                val text = paraBuf.toString().trim()
                                if (text.isNotEmpty()) {
                                    wordCount += text.split(Regex("\\s+")).count { it.isNotBlank() }
                                    if (headingLevel > 0) {
                                        blocks.add(DocBlock.Heading(text, headingLevel))
                                    } else {
                                        blocks.add(DocBlock.Paragraph(text))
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
                val buf = CharArray(maxChars)
                val read = InputStreamReader(input).read(buf)
                if (read > 0) String(buf, 0, read) else ""
            } ?: ""
        } catch (_: Exception) {
            ""
        }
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

    private fun openStream(context: Context, uri: Uri, absolutePath: String?) =
        if (!absolutePath.isNullOrBlank() && File(absolutePath).let { it.exists() && it.canRead() }) {
            File(absolutePath).inputStream()
        } else {
            context.contentResolver.openInputStream(uri)
        }
}
