package com.brothersmartprint.app.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import com.brothersmartprint.app.model.ColorModeOption
import com.brothersmartprint.app.model.PageOrientation
import com.brothersmartprint.app.model.PrintSettings
import com.brothersmartprint.app.model.PrinterCapabilities
import com.brothersmartprint.app.model.ScaleMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object PdfPrintEngine {

    private fun openParcelFileDescriptor(context: Context, uri: Uri): ParcelFileDescriptor {
        if (uri.scheme == "file") {
            val file = File(uri.path ?: throw IOException("Invalid file path."))
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        }
        return context.contentResolver.openFileDescriptor(uri, "r")
            ?: throw IOException("Unable to open selected PDF.")
    }

    suspend fun getPageCount(context: Context, uri: Uri): Int = withContext(Dispatchers.IO) {
        openParcelFileDescriptor(context, uri).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                renderer.pageCount
            }
        }
    }

    suspend fun renderPreviewPage(
        context: Context,
        uri: Uri,
        pageIndex: Int,
        maxWidthPx: Int = 1080,
        monochrome: Boolean = false
    ): Bitmap? = withContext(Dispatchers.IO) {
        openParcelFileDescriptor(context, uri).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                if (pageIndex < 0 || pageIndex >= renderer.pageCount) return@withContext null
                renderer.openPage(pageIndex).use { page ->
                    val scale = maxWidthPx.toFloat() / max(1, page.width).toFloat()
                    val width = max(1, (page.width * scale).roundToInt())
                    val height = max(1, (page.height * scale).roundToInt())
                    val raw = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(raw)
                    canvas.drawColor(Color.WHITE)
                    page.render(raw, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                    if (!monochrome) {
                        raw
                    } else {
                        val gray = applyMonochrome(raw)
                        raw.recycle()
                        gray
                    }
                }
            }
        }
    }

    /**
     * Re-renders selected pages into a clean, print-ready local PDF applying paper size,
     * orientation, margins, scaling, and true monochrome conversion.
     */
    suspend fun buildProcessedPdf(
        context: Context,
        sourceUri: Uri,
        settings: PrintSettings,
        selectedPageIndices: List<Int>,
        outputFile: File
    ): File = withContext(Dispatchers.IO) {
        val targetWidthPt = settings.pageWidthPoints()
        val targetHeightPt = settings.pageHeightPoints()
        val marginPt = settings.marginPreset.points.toFloat()
        val printableWidth = max(10f, targetWidthPt - 2f * marginPt)
        val printableHeight = max(10f, targetHeightPt - 2f * marginPt)

        val outDoc = PdfDocument()
        try {
            openParcelFileDescriptor(context, sourceUri).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    selectedPageIndices.forEachIndexed { outIndex, srcIndex ->
                        if (srcIndex !in 0 until renderer.pageCount) return@forEachIndexed
                        renderer.openPage(srcIndex).use { srcPage ->
                            // Render source page at ~200 DPI equivalent (scale 2.5x from 72pt)
                            val renderScale = 2.5f
                            val bmpW = max(1, (srcPage.width * renderScale).roundToInt())
                            val bmpH = max(1, (srcPage.height * renderScale).roundToInt())
                            val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                            Canvas(bmp).drawColor(Color.WHITE)
                            srcPage.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)

                            val pageInfo = PdfDocument.PageInfo.Builder(
                                targetWidthPt,
                                targetHeightPt,
                                outIndex + 1
                            ).create()
                            val pdfPage = outDoc.startPage(pageInfo)
                            val canvas = pdfPage.canvas
                            canvas.drawColor(Color.WHITE)

                            val destRect = computeDestinationRect(
                                srcWidth = srcPage.width.toFloat(),
                                srcHeight = srcPage.height.toFloat(),
                                left = marginPt,
                                top = marginPt,
                                availWidth = printableWidth,
                                availHeight = printableHeight,
                                scaleMode = settings.scaleMode
                            )

                            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                            if (settings.colorMode == ColorModeOption.MONOCHROME) {
                                paint.colorFilter = ColorMatrixColorFilter(
                                    ColorMatrix().apply { setSaturation(0f) }
                                )
                            }

                            canvas.save()
                            canvas.clipRect(
                                marginPt,
                                marginPt,
                                targetWidthPt - marginPt,
                                targetHeightPt - marginPt
                            )
                            canvas.drawBitmap(bmp, null, destRect, paint)
                            canvas.restore()

                            outDoc.finishPage(pdfPage)
                            bmp.recycle()
                        }
                    }
                }
            }
            FileOutputStream(outputFile).use { fos ->
                outDoc.writeTo(fos)
            }
            outputFile
        } finally {
            outDoc.close()
        }
    }

    /**
     * Generates a clean A4 diagnostic test page tailored for Brother DCP-T535 verification.
     */
    suspend fun generateTestPagePdf(
        printerName: String,
        host: String,
        capabilities: PrinterCapabilities?,
        outputFile: File
    ): File = withContext(Dispatchers.IO) {
        val widthPt = 595
        val heightPt = 842
        val doc = PdfDocument()
        try {
            val page = doc.startPage(PdfDocument.PageInfo.Builder(widthPt, heightPt, 1).create())
            val canvas = page.canvas
            canvas.drawColor(Color.WHITE)

            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(13, 71, 161)
                textSize = 20f
                isFakeBoldText = true
            }
            val headingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = 13f
                isFakeBoldText = true
            }
            val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.DKGRAY
                textSize = 10.5f
            }
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(180, 180, 180)
                style = Paint.Style.STROKE
                strokeWidth = 1f
            }

            // Outer A4 margin guide box (12mm = 36pt)
            canvas.drawRect(36f, 36f, widthPt - 36f, heightPt - 36f, borderPaint)

            var y = 76f
            canvas.drawText("BROTHER SMART PRINT — DIAGNOSTIC TEST PAGE", 54f, y, titlePaint)
            y += 22f
            canvas.drawText("Target Profile: Brother DCP-T535 · A4 (210 × 297 mm) · 100% Local Offline Print", 54f, y, bodyPaint)
            y += 26f

            canvas.drawText("Connection & Verified Capabilities", 54f, y, headingPaint)
            y += 18f
            val infoLines = listOf(
                "Printer Name: $printerName",
                "Network Host: ${host.ifBlank { "System Print Service (Mopria / Brother Plugin)" }}",
                "IPP Verified: ${if (capabilities?.verifiedViaIpp == true) "Yes (Live Get-Printer-Attributes)" else "Not verified over IPP"}",
                "Detected Model: ${capabilities?.makeAndModel ?: "Resolved via Android Print Service"}",
                "Color Support: ${if (capabilities?.colorSupported != false) "Color & Monochrome" else "Monochrome Only"}",
                "Supported MIME Formats: ${capabilities?.supportedDocumentFormats?.joinToString(", ")?.ifBlank { "Negotiated by Android Print Service" } ?: "Negotiated by Android Print Service"}"
            )
            for (line in infoLines) {
                canvas.drawText(line, 54f, y, bodyPaint)
                y += 16f
            }

            y += 20f
            canvas.drawText("Color Ink Nozzle Verification (CMYK + RGB Swatches)", 54f, y, headingPaint)
            y += 14f

            val swatches = listOf(
                "Cyan" to Color.CYAN,
                "Magenta" to Color.MAGENTA,
                "Yellow" to Color.YELLOW,
                "Black" to Color.BLACK,
                "Red" to Color.RED,
                "Green" to Color.rgb(0, 150, 0),
                "Blue" to Color.BLUE
            )
            val swatchW = 64f
            val swatchH = 38f
            swatches.forEachIndexed { idx, (label, colorInt) ->
                val x = 54f + idx * (swatchW + 7f)
                val fill = Paint().apply { color = colorInt }
                canvas.drawRect(x, y, x + swatchW, y + swatchH, fill)
                canvas.drawRect(x, y, x + swatchW, y + swatchH, borderPaint)
                canvas.drawText(label, x + 4f, y + swatchH + 14f, bodyPaint)
            }

            y += swatchH + 38f
            canvas.drawText("Grayscale Gradient Check", 54f, y, headingPaint)
            y += 14f
            val steps = 10
            val stepW = (widthPt - 108f) / steps
            for (i in 0 until steps) {
                val shade = (255 - (i * 255 / (steps - 1))).coerceIn(0, 255)
                val gp = Paint().apply { color = Color.rgb(shade, shade, shade) }
                val x = 54f + i * stepW
                canvas.drawRect(x, y, x + stepW, y + 28f, gp)
                canvas.drawRect(x, y, x + stepW, y + 28f, borderPaint)
            }

            y += 58f
            canvas.drawText("Sharpness & Alignment Check", 54f, y, headingPaint)
            y += 18f
            val linePaint = Paint().apply {
                color = Color.BLACK
                strokeWidth = 0.5f
            }
            for (i in 0..8) {
                val ly = y + i * 10f
                canvas.drawLine(54f, ly, widthPt - 54f, ly, linePaint)
            }

            y += 112f
            canvas.drawText(
                "0123456789 ABCDEFGHIJKLMNOPQRSTUVWXYZ abcdefghijklmnopqrstuvwxyz — Crisp Text Check",
                54f,
                y,
                bodyPaint
            )

            doc.finishPage(page)
            FileOutputStream(outputFile).use { fos -> doc.writeTo(fos) }
            outputFile
        } finally {
            doc.close()
        }
    }

    /**
     * Launches Android's native Print Framework (supports Mopria Default Print Service
     * and Brother Print Service Plugin automatically with PWG-Raster/URF conversion).
     */
    fun printViaAndroidPrintFramework(
        context: Context,
        pdfFile: File,
        jobName: String,
        settings: PrintSettings
    ) {
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as PrintManager
        val mediaSize = if (settings.orientation == PageOrientation.LANDSCAPE) {
            settings.paperSize.mediaSize.asLandscape()
        } else {
            settings.paperSize.mediaSize.asPortrait()
        }

        val attributes = PrintAttributes.Builder()
            .setMediaSize(mediaSize)
            .setColorMode(settings.colorMode.androidPrintColorMode)
            .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
            .build()

        val adapter = LocalPdfPrintDocumentAdapter(pdfFile, jobName)
        printManager.print(jobName, adapter, attributes)
    }

    private fun computeDestinationRect(
        srcWidth: Float,
        srcHeight: Float,
        left: Float,
        top: Float,
        availWidth: Float,
        availHeight: Float,
        scaleMode: ScaleMode
    ): RectF {
        val safeSrcW = max(1f, srcWidth)
        val safeSrcH = max(1f, srcHeight)
        val scale = when (scaleMode) {
            ScaleMode.FIT_TO_PAGE -> min(availWidth / safeSrcW, availHeight / safeSrcH)
            ScaleMode.FILL_PAGE -> max(availWidth / safeSrcW, availHeight / safeSrcH)
            ScaleMode.ACTUAL_SIZE -> 1f
        }
        val drawW = safeSrcW * scale
        val drawH = safeSrcH * scale
        val dx = left + (availWidth - drawW) / 2f
        val dy = top + (availHeight - drawH) / 2f
        return RectF(dx, dy, dx + drawW, dy + drawH)
    }

    private fun applyMonochrome(source: Bitmap): Bitmap {
        val output = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint().apply {
            colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
        }
        canvas.drawBitmap(source, 0f, 0f, paint)
        return output
    }
}

private class LocalPdfPrintDocumentAdapter(
    private val pdfFile: File,
    private val jobName: String
) : PrintDocumentAdapter() {

    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes,
        cancellationSignal: CancellationSignal?,
        callback: LayoutResultCallback,
        extras: Bundle?
    ) {
        if (cancellationSignal?.isCanceled == true) {
            callback.onLayoutCancelled()
            return
        }
        val info = PrintDocumentInfo.Builder("$jobName.pdf")
            .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
            .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
            .build()
        callback.onLayoutFinished(info, true)
    }

    override fun onWrite(
        pages: Array<out PageRange>,
        destination: ParcelFileDescriptor,
        cancellationSignal: CancellationSignal?,
        callback: WriteResultCallback
    ) {
        if (cancellationSignal?.isCanceled == true) {
            callback.onWriteCancelled()
            return
        }
        try {
            FileInputStream(pdfFile).use { input ->
                FileOutputStream(destination.fileDescriptor).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var read: Int
                    while (input.read(buffer).also { read = it } != -1) {
                        if (cancellationSignal?.isCanceled == true) {
                            callback.onWriteCancelled()
                            return
                        }
                        output.write(buffer, 0, read)
                    }
                    output.flush()
                }
            }
            callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
        } catch (e: Exception) {
            callback.onWriteFailed(e.message ?: "Failed writing PDF to print service.")
        }
    }
}
