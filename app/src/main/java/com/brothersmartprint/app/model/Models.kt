package com.brothersmartprint.app.model

import android.print.PrintAttributes

enum class ThemeMode(val label: String) {
    SYSTEM("System Default"),
    LIGHT("Light Mode"),
    DARK("Dark Mode")
}

enum class PaperSize(
    val label: String,
    val widthPoints: Int,
    val heightPoints: Int,
    val mediaSize: PrintAttributes.MediaSize
) {
    A4("A4 (210 × 297 mm)", 595, 842, PrintAttributes.MediaSize.ISO_A4),
    LETTER("Letter (8.5 × 11 in)", 612, 792, PrintAttributes.MediaSize.NA_LETTER),
    LEGAL("Legal (8.5 × 14 in)", 612, 1008, PrintAttributes.MediaSize.NA_LEGAL)
}

enum class PageOrientation(val label: String) {
    PORTRAIT("Portrait"),
    LANDSCAPE("Landscape")
}

enum class ColorModeOption(val label: String, val androidPrintColorMode: Int) {
    COLOR("Color", PrintAttributes.COLOR_MODE_COLOR),
    MONOCHROME("Black & White", PrintAttributes.COLOR_MODE_MONOCHROME)
}

enum class PrintQualityOption(val label: String, val ippEnumValue: Int) {
    DRAFT("Draft", 3),
    NORMAL("Normal", 4),
    HIGH("High", 5)
}

enum class MarginPreset(val label: String, val points: Int) {
    NONE("Borderless (0 mm)", 0),
    NARROW("Narrow (6 mm)", 18),
    NORMAL("Normal (12 mm)", 36),
    WIDE("Wide (20 mm)", 57)
}

enum class ScaleMode(val label: String) {
    FIT_TO_PAGE("Fit to Page"),
    FILL_PAGE("Fill Page"),
    ACTUAL_SIZE("Actual Size")
}

enum class PhotoGridLayout(val label: String, val columns: Int, val rows: Int) {
    ONE_PER_PAGE("1 per A4", 1, 1),
    TWO_PER_PAGE("2 per A4", 1, 2),
    FOUR_PER_PAGE("4 per A4", 2, 2),
    SIX_PER_PAGE("6 per A4", 2, 3);

    val perPage: Int get() = columns * rows
}

enum class CropAspect(val label: String, val ratio: Float?) {
    ORIGINAL("Original", null),
    SQUARE_1_1("1:1 Square", 1f),
    RATIO_4_3("4:3 Photo", 4f / 3f),
    RATIO_16_9("16:9 Wide", 16f / 9f),
    A4_PORTRAIT("A4 Fit", 210f / 297f)
}

enum class PrinterState(val label: String) {
    IDLE("Ready / Idle"),
    PROCESSING("Printing / Busy"),
    STOPPED("Stopped / Attention Needed"),
    UNKNOWN("Status Unknown");

    companion object {
        fun fromIppCode(code: Int): PrinterState = when (code) {
            3 -> IDLE
            4 -> PROCESSING
            5 -> STOPPED
            else -> UNKNOWN
        }
    }
}

data class PrintSettings(
    val paperSize: PaperSize = PaperSize.A4,
    val orientation: PageOrientation = PageOrientation.PORTRAIT,
    val copies: Int = 1,
    val pageRangeInput: String = "",
    val colorMode: ColorModeOption = ColorModeOption.COLOR,
    val quality: PrintQualityOption = PrintQualityOption.NORMAL,
    val marginPreset: MarginPreset = MarginPreset.NORMAL,
    val scaleMode: ScaleMode = ScaleMode.FIT_TO_PAGE
) {
    fun pageWidthPoints(): Int =
        if (orientation == PageOrientation.PORTRAIT) paperSize.widthPoints else paperSize.heightPoints

    fun pageHeightPoints(): Int =
        if (orientation == PageOrientation.PORTRAIT) paperSize.heightPoints else paperSize.widthPoints
}

data class PrinterCapabilities(
    val makeAndModel: String = "Unknown Network Printer",
    val printerState: PrinterState = PrinterState.UNKNOWN,
    val stateReasons: List<String> = emptyList(),
    val supportedDocumentFormats: List<String> = emptyList(),
    val colorSupported: Boolean = true,
    val duplexSupported: Boolean = false,
    val supportedMedia: List<String> = emptyList(),
    val supportedQualities: List<PrintQualityOption> = listOf(PrintQualityOption.NORMAL),
    val verifiedViaIpp: Boolean = false
) {
    val supportsDirectPdfIpp: Boolean
        get() = supportedDocumentFormats.any { it.equals("application/pdf", ignoreCase = true) }

    val supportsRasterIpp: Boolean
        get() = supportedDocumentFormats.any {
            it.equals("image/pwg-raster", ignoreCase = true) ||
                it.equals("image/urf", ignoreCase = true)
        }
}

data class DiscoveredPrinter(
    val name: String,
    val host: String,
    val port: Int,
    val resourcePath: String = "/ipp/print",
    val serviceType: String = "_ipp._tcp.",
    val isBrotherMatch: Boolean = false
)

data class SavedPrinterConfig(
    val name: String,
    val host: String,
    val port: Int = 631,
    val resourcePath: String = "/ipp/print",
    val autoReconnect: Boolean = true,
    val lastVerifiedEpochMs: Long = 0L,
    val capabilities: PrinterCapabilities? = null
)

sealed class PrinterConnectionStatus {
    data object Disconnected : PrinterConnectionStatus()
    data class Connecting(val host: String) : PrinterConnectionStatus()
    data class Connected(
        val config: SavedPrinterConfig,
        val capabilities: PrinterCapabilities
    ) : PrinterConnectionStatus()
    data class Error(val message: String) : PrinterConnectionStatus()
}

data class PhotoItem(
    val id: String,
    val uriString: String,
    val displayName: String,
    val rotationDegrees: Int = 0,
    val cropAspect: CropAspect = CropAspect.ORIGINAL,
    val scalePercent: Int = 100
)

data class ConversionWarning(
    val title: String,
    val detail: String
)

data class ConvertedDocumentResult(
    val pdfFilePath: String,
    val sourceName: String,
    val pageCount: Int,
    val warnings: List<ConversionWarning>
)

data class RecentPrintJob(
    val id: String,
    val title: String,
    val jobType: String,
    val timestampMs: Long,
    val pagesSummary: String,
    val copies: Int,
    val printerName: String,
    val method: String,
    val status: String
)
