package com.brothersmartprint.app.engine

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.Xml
import com.brothersmartprint.app.model.ConversionWarning
import com.brothersmartprint.app.model.ConvertedDocumentResult
import com.brothersmartprint.app.model.PageOrientation
import com.brothersmartprint.app.model.PrintSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.zip.ZipInputStream
import kotlin.math.max

object DocumentConverter {

    private data class DocxParagraph(
        val text: String,
        val isHeading: Boolean = false,
        val isBold: Boolean = false,
        val isItalic: Boolean = false
    )

    private data class DocxBlock(
        val paragraph: DocxParagraph? = null,
        val tableRows: List<List<String>>? = null
    )

    private data class XlsxSheet(
        val name: String,
        val rows: List<List<String>>
    )

    suspend fun convertToPdf(
        context: Context,
        uri: Uri,
        fileName: String,
        settings: PrintSettings,
        outputFile: File
    ): ConvertedDocumentResult = withContext(Dispatchers.IO) {
        val lower = fileName.lowercase()
        when {
            lower.endsWith(".txt") || lower.endsWith(".log") || lower.endsWith(".csv") ->
                convertTxtToPdf(context, uri, fileName, settings, outputFile)
            lower.endsWith(".docx") ->
                convertDocxToPdf(context, uri, fileName, settings, outputFile)
            lower.endsWith(".xlsx") ->
                convertXlsxToPdf(context, uri, fileName, settings, outputFile)
            else -> throw IllegalArgumentException(
                "Unsupported document type '$fileName'. Supported formats: DOCX, XLSX, TXT."
            )
        }
    }

    private fun convertTxtToPdf(
        context: Context,
        uri: Uri,
        fileName: String,
        settings: PrintSettings,
        outputFile: File
    ): ConvertedDocumentResult {
        val rawText = context.contentResolver.openInputStream(uri)?.use { stream ->
            stream.readBytes().toString(StandardCharsets.UTF_8)
        } ?: throw IOException("Could not read text file.")

        val warnings = mutableListOf<ConversionWarning>()
        if (rawText.isBlank()) {
            warnings.add(
                ConversionWarning("Empty File", "The selected text file contains no printable text.")
            )
        }

        val pageW = settings.pageWidthPoints()
        val pageH = settings.pageHeightPoints()
        val margin = max(24, settings.marginPreset.points)
        val contentWidth = max(100, pageW - 2 * margin)

        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 10.5f
            typeface = Typeface.MONOSPACE
        }

        val lines = rawText.replace("\r\n", "\n").split("\n")
        val doc = PdfDocument()
        var pageCount = 0
        try {
            var pageNum = 1
            var page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNum).create())
            var canvas = page.canvas
            canvas.drawColor(Color.WHITE)
            var y = margin.toFloat()
            val maxY = (pageH - margin - 18).toFloat()

            for (line in lines) {
                val safeLine = if (line.isEmpty()) " " else line
                val layout = StaticLayout.Builder
                    .obtain(safeLine, 0, safeLine.length, textPaint, contentWidth)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setLineSpacing(2f, 1.15f)
                    .build()

                if (y + layout.height > maxY && y > margin) {
                    drawPageFooter(canvas, pageW, pageH, margin, pageNum)
                    doc.finishPage(page)
                    pageNum++
                    page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNum).create())
                    canvas = page.canvas
                    canvas.drawColor(Color.WHITE)
                    y = margin.toFloat()
                }
                canvas.save()
                canvas.translate(margin.toFloat(), y)
                layout.draw(canvas)
                canvas.restore()
                y += layout.height
            }

            drawPageFooter(canvas, pageW, pageH, margin, pageNum)
            doc.finishPage(page)
            pageCount = pageNum
            FileOutputStream(outputFile).use { doc.writeTo(it) }
        } finally {
            doc.close()
        }

        return ConvertedDocumentResult(
            pdfFilePath = outputFile.absolutePath,
            sourceName = fileName,
            pageCount = pageCount,
            warnings = warnings
        )
    }

    private fun convertDocxToPdf(
        context: Context,
        uri: Uri,
        fileName: String,
        settings: PrintSettings,
        outputFile: File
    ): ConvertedDocumentResult {
        val entries = readZipEntries(context, uri)
        val documentXml = entries["word/document.xml"]
            ?: throw IOException(
                "Invalid or password-protected DOCX file: missing word/document.xml."
            )

        val warnings = mutableListOf<ConversionWarning>()
        val blocks = parseDocxXml(documentXml, warnings)

        if (entries.keys.any { it.startsWith("word/charts/") }) {
            warnings.add(
                ConversionWarning(
                    "Embedded Charts Detected",
                    "Charts in this DOCX are not rendered locally. Export as PDF from Word/Docs if exact chart visuals are required."
                )
            )
        }
        if (entries.keys.any { it.startsWith("word/media/") }) {
            warnings.add(
                ConversionWarning(
                    "Embedded Images Detected",
                    "Inline DOCX images are omitted in local text/table layout conversion. Review the preview before printing."
                )
            )
        }

        val pageW = settings.pageWidthPoints()
        val pageH = settings.pageHeightPoints()
        val margin = max(24, settings.marginPreset.points)
        val contentWidth = max(120, pageW - 2 * margin)

        val doc = PdfDocument()
        var pageCount = 0
        try {
            var pageNum = 1
            var page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNum).create())
            var canvas = page.canvas
            canvas.drawColor(Color.WHITE)
            var y = margin.toFloat()
            val maxY = (pageH - margin - 20).toFloat()

            fun startNewPage() {
                drawPageFooter(canvas, pageW, pageH, margin, pageNum)
                doc.finishPage(page)
                pageNum++
                page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNum).create())
                canvas = page.canvas
                canvas.drawColor(Color.WHITE)
                y = margin.toFloat()
            }

            for (block in blocks) {
                block.paragraph?.let { p ->
                    val style = when {
                        p.isHeading -> Typeface.BOLD
                        p.isBold && p.isItalic -> Typeface.BOLD_ITALIC
                        p.isBold -> Typeface.BOLD
                        p.isItalic -> Typeface.ITALIC
                        else -> Typeface.NORMAL
                    }
                    val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.BLACK
                        textSize = if (p.isHeading) 14f else 11f
                        typeface = Typeface.create(Typeface.SERIF, style)
                    }
                    val safeText = p.text.ifEmpty { " " }
                    val layout = StaticLayout.Builder
                        .obtain(safeText, 0, safeText.length, paint, contentWidth)
                        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                        .setLineSpacing(2f, 1.2f)
                        .build()

                    if (y + layout.height > maxY && y > margin) {
                        startNewPage()
                    }
                    canvas.save()
                    canvas.translate(margin.toFloat(), y)
                    layout.draw(canvas)
                    canvas.restore()
                    y += layout.height + if (p.isHeading) 8f else 5f
                }

                block.tableRows?.let { rows ->
                    if (rows.isEmpty()) return@let
                    val maxCols = rows.maxOf { it.size }.coerceAtLeast(1)
                    val colW = contentWidth.toFloat() / maxCols
                    val cellPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.BLACK
                        textSize = 9.5f
                    }
                    val borderPaint = Paint().apply {
                        color = Color.rgb(120, 120, 120)
                        style = Paint.Style.STROKE
                        strokeWidth = 0.7f
                    }

                    for (row in rows) {
                        val cellLayouts = (0 until maxCols).map { c ->
                            val cellText = row.getOrNull(c).orEmpty()
                            StaticLayout.Builder
                                .obtain(
                                    cellText.ifEmpty { " " },
                                    0,
                                    cellText.ifEmpty { " " }.length,
                                    cellPaint,
                                    max(20, (colW - 8).toInt())
                                )
                                .build()
                        }
                        val rowHeight = (cellLayouts.maxOfOrNull { it.height } ?: 14) + 8f
                        if (y + rowHeight > maxY && y > margin) {
                            startNewPage()
                        }
                        for (c in 0 until maxCols) {
                            val cx = margin + c * colW
                            canvas.drawRect(cx, y, cx + colW, y + rowHeight, borderPaint)
                            canvas.save()
                            canvas.translate(cx + 4f, y + 4f)
                            cellLayouts[c].draw(canvas)
                            canvas.restore()
                        }
                        y += rowHeight
                    }
                    y += 8f
                }
            }

            drawPageFooter(canvas, pageW, pageH, margin, pageNum)
            doc.finishPage(page)
            pageCount = pageNum
            FileOutputStream(outputFile).use { doc.writeTo(it) }
        } finally {
            doc.close()
        }

        return ConvertedDocumentResult(
            pdfFilePath = outputFile.absolutePath,
            sourceName = fileName,
            pageCount = pageCount,
            warnings = warnings.distinctBy { it.title }
        )
    }

    private fun parseDocxXml(xmlBytes: ByteArray, warnings: MutableList<ConversionWarning>): List<DocxBlock> {
        val blocks = mutableListOf<DocxBlock>()
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")

        var inTable = false
        var currentTableRows = mutableListOf<List<String>>()
        var currentRow = mutableListOf<String>()
        var inTableCell = false
        val cellTextBuilder = StringBuilder()

        var inParagraph = false
        val paraTextBuilder = StringBuilder()
        var paraIsHeading = false
        var paraIsBold = false
        var paraIsItalic = false
        var inTextTag = false

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            val tagName = parser.name?.substringAfter(":")
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (tagName) {
                        "tbl" -> {
                            inTable = true
                            currentTableRows = mutableListOf()
                        }
                        "tr" -> if (inTable) currentRow = mutableListOf()
                        "tc" -> if (inTable) {
                            inTableCell = true
                            cellTextBuilder.clear()
                        }
                        "p" -> if (!inTableCell) {
                            inParagraph = true
                            paraTextBuilder.clear()
                            paraIsHeading = false
                            paraIsBold = false
                            paraIsItalic = false
                        }
                        "pStyle" -> {
                            val styleVal = parser.getAttributeValue(null, "w:val")
                                ?: parser.getAttributeValue(null, "val")
                                ?: ""
                            if (styleVal.contains("Heading", ignoreCase = true) ||
                                styleVal.contains("Title", ignoreCase = true)
                            ) {
                                paraIsHeading = true
                            }
                        }
                        "b" -> paraIsBold = true
                        "i" -> paraIsItalic = true
                        "t" -> inTextTag = true
                        "br" -> if (inTableCell) cellTextBuilder.append("\n") else paraTextBuilder.append("\n")
                        "tab" -> if (inTableCell) cellTextBuilder.append("    ") else paraTextBuilder.append("    ")
                        "txbxContent" -> warnings.add(
                            ConversionWarning(
                                "Floating Text Boxes Detected",
                                "This DOCX uses floating text boxes whose absolute positioning may shift in local conversion."
                            )
                        )
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inTextTag) {
                        val txt = parser.text.orEmpty()
                        if (inTableCell) cellTextBuilder.append(txt)
                        else if (inParagraph) paraTextBuilder.append(txt)
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (tagName) {
                        "t" -> inTextTag = false
                        "p" -> {
                            if (inTableCell) {
                                if (cellTextBuilder.isNotEmpty()) cellTextBuilder.append(" ")
                            } else if (inParagraph) {
                                blocks.add(
                                    DocxBlock(
                                        paragraph = DocxParagraph(
                                            text = paraTextBuilder.toString().trimEnd(),
                                            isHeading = paraIsHeading,
                                            isBold = paraIsBold,
                                            isItalic = paraIsItalic
                                        )
                                    )
                                )
                                inParagraph = false
                            }
                        }
                        "tc" -> if (inTableCell) {
                            currentRow.add(cellTextBuilder.toString().trim())
                            inTableCell = false
                        }
                        "tr" -> if (inTable) {
                            currentTableRows.add(currentRow.toList())
                        }
                        "tbl" -> if (inTable) {
                            blocks.add(DocxBlock(tableRows = currentTableRows.toList()))
                            inTable = false
                        }
                    }
                }
            }
            event = parser.next()
        }
        return blocks
    }

    private fun convertXlsxToPdf(
        context: Context,
        uri: Uri,
        fileName: String,
        settings: PrintSettings,
        outputFile: File
    ): ConvertedDocumentResult {
        val entries = readZipEntries(context, uri)
        val sharedStrings = entries["xl/sharedStrings.xml"]?.let { parseSharedStrings(it) }.orEmpty()
        val sheetPaths = entries.keys
            .filter { it.startsWith("xl/worksheets/sheet") && it.endsWith(".xml") }
            .sorted()

        if (sheetPaths.isEmpty()) {
            throw IOException("Invalid or encrypted XLSX workbook: no worksheet XML entries found.")
        }

        val warnings = mutableListOf<ConversionWarning>()
        if (entries.keys.any { it.startsWith("xl/charts/") }) {
            warnings.add(
                ConversionWarning(
                    "Spreadsheet Charts Detected",
                    "Charts in this XLSX workbook are not rendered locally; only cell tables are printed."
                )
            )
        }

        val sheets = sheetPaths.mapIndexed { idx, path ->
            parseXlsxSheet(
                name = "Sheet ${idx + 1}",
                xmlBytes = entries.getValue(path),
                sharedStrings = sharedStrings,
                warnings = warnings
            )
        }

        val maxColsOverall = sheets.maxOfOrNull { s -> s.rows.maxOfOrNull { it.size } ?: 0 } ?: 0
        if (maxColsOverall > 7 && settings.orientation == PageOrientation.PORTRAIT) {
            warnings.add(
                ConversionWarning(
                    "Wide Table (${maxColsOverall} Columns)",
                    "Switch orientation to Landscape for better column readability."
                )
            )
        }

        val pageW = settings.pageWidthPoints()
        val pageH = settings.pageHeightPoints()
        val margin = max(20, settings.marginPreset.points)
        val contentWidth = max(120, pageW - 2 * margin)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(13, 71, 161)
            textSize = 12f
            isFakeBoldText = true
        }
        val cellPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = if (maxColsOverall > 8) 7.5f else 9f
        }
        val borderPaint = Paint().apply {
            color = Color.rgb(160, 160, 160)
            style = Paint.Style.STROKE
            strokeWidth = 0.6f
        }
        val headerBgPaint = Paint().apply {
            color = Color.rgb(235, 241, 250)
            style = Paint.Style.FILL
        }

        val doc = PdfDocument()
        var pageCount = 0
        try {
            var pageNum = 1
            var page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNum).create())
            var canvas = page.canvas
            canvas.drawColor(Color.WHITE)
            var y = margin.toFloat()
            val maxY = (pageH - margin - 20).toFloat()

            fun startNewPage() {
                drawPageFooter(canvas, pageW, pageH, margin, pageNum)
                doc.finishPage(page)
                pageNum++
                page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNum).create())
                canvas = page.canvas
                canvas.drawColor(Color.WHITE)
                y = margin.toFloat()
            }

            sheets.forEachIndexed { sheetIdx, sheet ->
                if (sheetIdx > 0 && y > margin + 20) {
                    startNewPage()
                }
                canvas.drawText(sheet.name, margin.toFloat(), y + 12f, titlePaint)
                y += 22f

                val colCount = (sheet.rows.maxOfOrNull { it.size } ?: 1).coerceAtLeast(1)
                val colW = contentWidth.toFloat() / colCount

                sheet.rows.forEachIndexed { rowIdx, row ->
                    val layouts = (0 until colCount).map { c ->
                        val text = row.getOrNull(c).orEmpty()
                        StaticLayout.Builder
                            .obtain(
                                text.ifEmpty { " " },
                                0,
                                text.ifEmpty { " " }.length,
                                cellPaint,
                                max(14, (colW - 6).toInt())
                            )
                            .build()
                    }
                    val rowH = (layouts.maxOfOrNull { it.height } ?: 12) + 6f
                    if (y + rowH > maxY && y > margin + 22f) {
                        startNewPage()
                    }
                    for (c in 0 until colCount) {
                        val cx = margin + c * colW
                        if (rowIdx == 0) {
                            canvas.drawRect(cx, y, cx + colW, y + rowH, headerBgPaint)
                        }
                        canvas.drawRect(cx, y, cx + colW, y + rowH, borderPaint)
                        canvas.save()
                        canvas.translate(cx + 3f, y + 3f)
                        layouts[c].draw(canvas)
                        canvas.restore()
                    }
                    y += rowH
                }
            }

            drawPageFooter(canvas, pageW, pageH, margin, pageNum)
            doc.finishPage(page)
            pageCount = pageNum
            FileOutputStream(outputFile).use { doc.writeTo(it) }
        } finally {
            doc.close()
        }

        return ConvertedDocumentResult(
            pdfFilePath = outputFile.absolutePath,
            sourceName = fileName,
            pageCount = pageCount,
            warnings = warnings.distinctBy { it.title }
        )
    }

    private fun parseSharedStrings(xmlBytes: ByteArray): List<String> {
        val list = mutableListOf<String>()
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")

        var inSi = false
        var inT = false
        val current = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            val tag = parser.name?.substringAfter(":")
            when (event) {
                XmlPullParser.START_TAG -> {
                    if (tag == "si") {
                        inSi = true
                        current.clear()
                    } else if (tag == "t" && inSi) {
                        inT = true
                    }
                }
                XmlPullParser.TEXT -> if (inT) current.append(parser.text.orEmpty())
                XmlPullParser.END_TAG -> {
                    if (tag == "t") inT = false
                    else if (tag == "si") {
                        list.add(current.toString())
                        inSi = false
                    }
                }
            }
            event = parser.next()
        }
        return list
    }

    private fun parseXlsxSheet(
        name: String,
        xmlBytes: ByteArray,
        sharedStrings: List<String>,
        warnings: MutableList<ConversionWarning>
    ): XlsxSheet {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")

        val rows = mutableListOf<List<String>>()
        var currentRowMap = LinkedHashMap<Int, String>()
        var currentColIdx = 0
        var currentCellType = ""
        var cellHasFormula = false
        var cellHasValue = false
        var inValueTag = false
        var inInlineTextTag = false
        val valueBuilder = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            val tag = parser.name?.substringAfter(":")
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (tag) {
                        "row" -> currentRowMap = LinkedHashMap()
                        "c" -> {
                            val ref = parser.getAttributeValue(null, "r").orEmpty()
                            currentColIdx = columnIndexFromCellRef(ref)
                            currentCellType = parser.getAttributeValue(null, "t").orEmpty()
                            cellHasFormula = false
                            cellHasValue = false
                            valueBuilder.clear()
                        }
                        "f" -> cellHasFormula = true
                        "v" -> {
                            inValueTag = true
                            valueBuilder.clear()
                        }
                        "t" -> {
                            inInlineTextTag = true
                            valueBuilder.clear()
                        }
                        "mergeCells" -> warnings.add(
                            ConversionWarning(
                                "Merged Cells Detected",
                                "This worksheet contains merged cells which are expanded into standard grid cells."
                            )
                        )
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inValueTag || inInlineTextTag) {
                        valueBuilder.append(parser.text.orEmpty())
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (tag) {
                        "v" -> {
                            inValueTag = false
                            cellHasValue = true
                        }
                        "t" -> {
                            inInlineTextTag = false
                            cellHasValue = true
                        }
                        "c" -> {
                            val raw = valueBuilder.toString()
                            if (cellHasFormula && !cellHasValue) {
                                warnings.add(
                                    ConversionWarning(
                                        "Uncached Formula Values",
                                        "Some spreadsheet formulas have no saved cached value; re-save the file in Excel/Sheets to compute them."
                                    )
                                )
                            }
                            val resolved = when (currentCellType) {
                                "s" -> raw.toIntOrNull()?.let { sharedStrings.getOrNull(it) } ?: raw
                                "b" -> if (raw == "1") "TRUE" else "FALSE"
                                else -> raw
                            }
                            if (currentColIdx >= 0) {
                                currentRowMap[currentColIdx] = resolved
                            }
                        }
                        "row" -> {
                            if (currentRowMap.isNotEmpty()) {
                                val maxCol = currentRowMap.keys.maxOrNull() ?: 0
                                val denseRow = (0..maxCol).map { currentRowMap[it].orEmpty() }
                                rows.add(denseRow)
                            }
                        }
                    }
                }
            }
            event = parser.next()
        }
        return XlsxSheet(name = name, rows = rows)
    }

    /**
     * Converts Excel cell reference like "A1", "C12", "AA4" into a 0-based column index.
     */
    fun columnIndexFromCellRef(cellRef: String): Int {
        val letters = cellRef.takeWhile { it.isLetter() }.uppercase()
        if (letters.isEmpty()) return 0
        var result = 0
        for (ch in letters) {
            result = result * 26 + (ch - 'A' + 1)
        }
        return (result - 1).coerceAtLeast(0)
    }

    private fun readZipEntries(context: Context, uri: Uri): Map<String, ByteArray> {
        val result = LinkedHashMap<String, ByteArray>()
        context.contentResolver.openInputStream(uri)?.use { stream ->
            ZipInputStream(stream).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        result[entry.name] = zis.readBytes()
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        } ?: throw IOException("Unable to open document archive.")
        return result
    }

    private fun drawPageFooter(
        canvas: android.graphics.Canvas,
        pageW: Int,
        pageH: Int,
        margin: Int,
        pageNum: Int
    ) {
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.GRAY
            textSize = 8.5f
            textAlign = Paint.Align.RIGHT
        }
        canvas.drawText(
            "Page $pageNum",
            (pageW - margin).toFloat(),
            (pageH - margin / 2f).coerceAtMost(pageH - 10f),
            footerPaint
        )
    }
}
