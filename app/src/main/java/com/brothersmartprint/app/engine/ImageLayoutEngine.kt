package com.brothersmartprint.app.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.net.Uri
import com.brothersmartprint.app.model.ColorModeOption
import com.brothersmartprint.app.model.CropAspect
import com.brothersmartprint.app.model.PhotoGridLayout
import com.brothersmartprint.app.model.PhotoItem
import com.brothersmartprint.app.model.PrintSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object ImageLayoutEngine {

    /**
     * Loads a memory-safe downsampled bitmap and applies rotation + crop aspect ratio.
     */
    suspend fun loadProcessedBitmap(
        context: Context,
        item: PhotoItem,
        maxDimensionPx: Int = 1800
    ): Bitmap? = withContext(Dispatchers.IO) {
        val uri = Uri.parse(item.uriString)
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        }
        if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return@withContext null

        var sampleSize = 1
        while (
            (boundsOpts.outWidth / sampleSize) > maxDimensionPx * 2 ||
            (boundsOpts.outHeight / sampleSize) > maxDimensionPx * 2
        ) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: return@withContext null

        val rotated = if (item.rotationDegrees % 360 != 0) {
            val matrix = Matrix().apply { postRotate(item.rotationDegrees.toFloat()) }
            val r = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            if (r != decoded) decoded.recycle()
            r
        } else {
            decoded
        }

        cropToAspect(rotated, item.cropAspect)
    }

    private fun cropToAspect(source: Bitmap, aspect: CropAspect): Bitmap {
        val targetRatio = aspect.ratio ?: return source
        val srcW = source.width.toFloat()
        val srcH = source.height.toFloat()
        val srcRatio = srcW / srcH

        val (cropW, cropH) = if (srcRatio > targetRatio) {
            val w = (srcH * targetRatio).roundToInt().coerceIn(1, source.width)
            w to source.height
        } else {
            val h = (srcW / targetRatio).roundToInt().coerceIn(1, source.height)
            source.width to h
        }

        val x = ((source.width - cropW) / 2).coerceAtLeast(0)
        val y = ((source.height - cropH) / 2).coerceAtLeast(0)
        val cropped = Bitmap.createBitmap(source, x, y, cropW, cropH)
        if (cropped != source) source.recycle()
        return cropped
    }

    /**
     * Renders a single preview sheet (0-based sheetIndex) showing exact A4 multi-photo placement.
     */
    suspend fun renderPreviewSheet(
        context: Context,
        photos: List<PhotoItem>,
        layout: PhotoGridLayout,
        settings: PrintSettings,
        sheetIndex: Int = 0
    ): Bitmap? = withContext(Dispatchers.IO) {
        if (photos.isEmpty()) return@withContext null
        val pageW = settings.pageWidthPoints()
        val pageH = settings.pageHeightPoints()
        val previewScale = 1.5f
        val bmpW = (pageW * previewScale).roundToInt()
        val bmpH = (pageH * previewScale).roundToInt()

        val sheetBmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheetBmp)
        canvas.drawColor(Color.WHITE)
        canvas.scale(previewScale, previewScale)

        val chunks = photos.chunked(layout.perPage)
        val sheetItems = chunks.getOrNull(sheetIndex) ?: return@withContext sheetBmp
        drawSheet(context, canvas, sheetItems, layout, settings, maxPhotoDimPx = 900)
        sheetBmp
    }

    /**
     * Generates a print-ready multi-page PDF containing all selected photos arranged on A4/selected paper.
     */
    suspend fun buildPhotosPdf(
        context: Context,
        photos: List<PhotoItem>,
        layout: PhotoGridLayout,
        settings: PrintSettings,
        outputFile: File
    ): File = withContext(Dispatchers.IO) {
        val pageW = settings.pageWidthPoints()
        val pageH = settings.pageHeightPoints()
        val doc = PdfDocument()
        try {
            val chunks = photos.chunked(layout.perPage)
            chunks.forEachIndexed { sheetIdx, sheetItems ->
                val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, sheetIdx + 1).create()
                val page = doc.startPage(pageInfo)
                page.canvas.drawColor(Color.WHITE)
                drawSheet(context, page.canvas, sheetItems, layout, settings, maxPhotoDimPx = 2200)
                doc.finishPage(page)
            }
            FileOutputStream(outputFile).use { fos -> doc.writeTo(fos) }
            outputFile
        } finally {
            doc.close()
        }
    }

    private suspend fun drawSheet(
        context: Context,
        canvas: Canvas,
        items: List<PhotoItem>,
        layout: PhotoGridLayout,
        settings: PrintSettings,
        maxPhotoDimPx: Int
    ) {
        val pageW = settings.pageWidthPoints().toFloat()
        val pageH = settings.pageHeightPoints().toFloat()
        val margin = settings.marginPreset.points.toFloat()
        val gap = if (layout.perPage > 1) 12f else 0f

        val cols = layout.columns
        val rows = layout.rows
        val availW = max(20f, pageW - 2f * margin - gap * (cols - 1))
        val availH = max(20f, pageH - 2f * margin - gap * (rows - 1))
        val cellW = availW / cols
        val cellH = availH / rows

        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        if (settings.colorMode == ColorModeOption.MONOCHROME) {
            paint.colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
        }

        items.forEachIndexed { idx, item ->
            val col = idx % cols
            val row = idx / cols
            val cellLeft = margin + col * (cellW + gap)
            val cellTop = margin + row * (cellH + gap)

            val bitmap = loadProcessedBitmap(context, item, maxPhotoDimPx) ?: return@forEachIndexed
            try {
                val userScale = (item.scalePercent.coerceIn(25, 100)) / 100f
                val targetBoxW = cellW * userScale
                val targetBoxH = cellH * userScale

                val fitScale = min(
                    targetBoxW / max(1, bitmap.width).toFloat(),
                    targetBoxH / max(1, bitmap.height).toFloat()
                )
                val drawW = bitmap.width * fitScale
                val drawH = bitmap.height * fitScale
                val dx = cellLeft + (cellW - drawW) / 2f
                val dy = cellTop + (cellH - drawH) / 2f

                canvas.drawBitmap(bitmap, null, RectF(dx, dy, dx + drawW, dy + drawH), paint)
            } finally {
                bitmap.recycle()
            }
        }
    }
}
