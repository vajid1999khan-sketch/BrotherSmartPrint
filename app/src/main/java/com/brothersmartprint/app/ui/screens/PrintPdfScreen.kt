package com.brothersmartprint.app.ui.screens

import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Print
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.brothersmartprint.app.engine.PageRangeParser
import com.brothersmartprint.app.engine.PageRangeResult
import com.brothersmartprint.app.engine.PdfPrintEngine
import com.brothersmartprint.app.model.ColorModeOption
import com.brothersmartprint.app.model.PrintSettings
import com.brothersmartprint.app.model.PrinterCapabilities
import com.brothersmartprint.app.ui.components.PrintSettingsPanel
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrintPdfScreen(
    defaultSettings: PrintSettings,
    capabilities: PrinterCapabilities?,
    onDispatchPrint: (pdfFile: File, title: String, pagesSummary: String, settings: PrintSettings, directIpp: Boolean) -> Unit,
    onError: (String) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedUri by remember { mutableStateOf<Uri?>(null) }
    var fileName by remember { mutableStateOf("") }
    var totalPages by remember { mutableIntStateOf(0) }
    var currentPage by remember { mutableIntStateOf(0) }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isLoadingPreview by remember { mutableStateOf(false) }
    var isBuildingPrintPdf by remember { mutableStateOf(false) }
    var settings by remember(defaultSettings) { mutableStateOf(defaultSettings) }

    val pdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            selectedUri = uri
            fileName = queryDisplayName(context, uri) ?: "document.pdf"
            currentPage = 0
            scope.launch {
                try {
                    totalPages = PdfPrintEngine.getPageCount(context, uri)
                } catch (e: Exception) {
                    totalPages = 0
                    onError("Unable to open PDF: ${e.message}")
                }
            }
        }
    }

    LaunchedEffect(selectedUri, currentPage, settings.colorMode) {
        val uri = selectedUri ?: return@LaunchedEffect
        if (totalPages <= 0) return@LaunchedEffect
        isLoadingPreview = true
        try {
            previewBitmap = PdfPrintEngine.renderPreviewPage(
                context = context,
                uri = uri,
                pageIndex = currentPage,
                monochrome = settings.colorMode == ColorModeOption.MONOCHROME
            )
        } catch (e: Exception) {
            onError("Preview failed: ${e.message}")
        } finally {
            isLoadingPreview = false
        }
    }

    val rangeValidation = remember(settings.pageRangeInput, totalPages) {
        if (totalPages > 0) PageRangeParser.parse(settings.pageRangeInput, totalPages) else null
    }
    val rangeError = (rangeValidation as? PageRangeResult.Invalid)?.errorMessage

    fun executePrint(directIpp: Boolean) {
        val uri = selectedUri ?: return
        val validIndices = (rangeValidation as? PageRangeResult.Valid)?.zeroBasedIndices ?: return
        scope.launch {
            isBuildingPrintPdf = true
            try {
                val outFile = File(context.cacheDir, "processed_print_${System.currentTimeMillis()}.pdf")
                PdfPrintEngine.buildProcessedPdf(
                    context = context,
                    sourceUri = uri,
                    settings = settings,
                    selectedPageIndices = validIndices,
                    outputFile = outFile
                )
                val summary = "${validIndices.size} of $totalPages page(s) · ${settings.paperSize.name}"
                onDispatchPrint(outFile, fileName, summary, settings, directIpp)
            } catch (e: Exception) {
                onError("Failed preparing PDF: ${e.message}")
            } finally {
                isBuildingPrintPdf = false
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Print PDF") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Button(
                onClick = { pdfPicker.launch(arrayOf("application/pdf")) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.FolderOpen, contentDescription = null)
                Spacer(Modifier.padding(4.dp))
                Text(if (selectedUri == null) "Select PDF from Phone Storage" else "Change PDF ($fileName)")
            }

            if (selectedUri != null && totalPages > 0) {
                // Interactive page preview card
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(0.75f)
                                .background(Color(0xFFEAECEF)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isLoadingPreview) {
                                CircularProgressIndicator()
                            } else {
                                previewBitmap?.let { bmp ->
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = "PDF Page Preview",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                enabled = currentPage > 0,
                                onClick = { currentPage-- }
                            ) {
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous page")
                            }
                            Text(
                                "Page ${currentPage + 1} of $totalPages",
                                fontWeight = FontWeight.SemiBold
                            )
                            IconButton(
                                enabled = currentPage < totalPages - 1,
                                onClick = { currentPage++ }
                            ) {
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next page")
                            }
                        }
                    }
                }

                PrintSettingsPanel(
                    settings = settings,
                    capabilities = capabilities,
                    showPageRange = true,
                    showScaleMode = true,
                    pageRangeError = rangeError,
                    onSettingsChanged = { settings = it }
                )

                if (isBuildingPrintPdf) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator()
                        Spacer(Modifier.padding(6.dp))
                        Text("Preparing print-ready PDF…")
                    }
                } else {
                    Button(
                        enabled = rangeError == null,
                        onClick = { executePrint(directIpp = false) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Print, contentDescription = null)
                        Spacer(Modifier.padding(4.dp))
                        Text("Print via Android Print Framework")
                    }

                    if (capabilities?.supportsDirectPdfIpp == true) {
                        OutlinedButton(
                            enabled = rangeError == null,
                            onClick = { executePrint(directIpp = true) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Send Directly via Verified IPP (PDF)")
                        }
                    }
                }
            }
        }
    }
}

internal fun queryDisplayName(context: android.content.Context, uri: Uri): String? {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) return cursor.getString(idx)
            }
        }
    return uri.lastPathSegment
}
