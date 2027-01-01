package com.brothersmartprint.app.ui.screens

import android.graphics.Bitmap
import android.net.Uri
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
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import com.brothersmartprint.app.engine.DocumentConverter
import com.brothersmartprint.app.engine.PageRangeParser
import com.brothersmartprint.app.engine.PageRangeResult
import com.brothersmartprint.app.engine.PdfPrintEngine
import com.brothersmartprint.app.model.ColorModeOption
import com.brothersmartprint.app.model.ConvertedDocumentResult
import com.brothersmartprint.app.model.PrintSettings
import com.brothersmartprint.app.model.PrinterCapabilities
import com.brothersmartprint.app.ui.components.PrintSettingsPanel
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrintDocumentScreen(
    defaultSettings: PrintSettings,
    capabilities: PrinterCapabilities?,
    onDispatchPrint: (pdfFile: File, title: String, pagesSummary: String, settings: PrintSettings, directIpp: Boolean) -> Unit,
    onError: (String) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var sourceUri by remember { mutableStateOf<Uri?>(null) }
    var sourceName by remember { mutableStateOf("") }
    var settings by remember(defaultSettings) { mutableStateOf(defaultSettings) }
    var converted by remember { mutableStateOf<ConvertedDocumentResult?>(null) }
    var isConverting by remember { mutableStateOf(false) }
    var currentPage by remember { mutableIntStateOf(0) }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }

    val docPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            sourceUri = uri
            sourceName = queryDisplayName(context, uri) ?: "document.txt"
            currentPage = 0
        }
    }

    // Re-convert locally when source file or paper/orientation/margin changes
    LaunchedEffect(sourceUri, settings.paperSize, settings.orientation, settings.marginPreset) {
        val uri = sourceUri ?: return@LaunchedEffect
        isConverting = true
        try {
            val outFile = File(context.cacheDir, "converted_doc_${System.currentTimeMillis()}.pdf")
            converted = DocumentConverter.convertToPdf(
                context = context,
                uri = uri,
                fileName = sourceName,
                settings = settings,
                outputFile = outFile
            )
            currentPage = 0
        } catch (e: Exception) {
            converted = null
            onError(e.message ?: "Document conversion failed.")
        } finally {
            isConverting = false
        }
    }

    LaunchedEffect(converted, currentPage, settings.colorMode) {
        val result = converted ?: return@LaunchedEffect
        if (result.pageCount <= 0) return@LaunchedEffect
        previewBitmap = PdfPrintEngine.renderPreviewPage(
            context = context,
            uri = Uri.fromFile(File(result.pdfFilePath)),
            pageIndex = currentPage.coerceIn(0, result.pageCount - 1),
            monochrome = settings.colorMode == ColorModeOption.MONOCHROME
        )
    }

    val totalPages = converted?.pageCount ?: 0
    val rangeValidation = remember(settings.pageRangeInput, totalPages) {
        if (totalPages > 0) PageRangeParser.parse(settings.pageRangeInput, totalPages) else null
    }
    val rangeError = (rangeValidation as? PageRangeResult.Invalid)?.errorMessage

    fun executeDocPrint(directIpp: Boolean) {
        val res = converted ?: return
        val validIndices = (rangeValidation as? PageRangeResult.Valid)?.zeroBasedIndices ?: return
        scope.launch {
            try {
                val finalFile = File(context.cacheDir, "doc_print_ready_${System.currentTimeMillis()}.pdf")
                PdfPrintEngine.buildProcessedPdf(
                    context = context,
                    sourceUri = Uri.fromFile(File(res.pdfFilePath)),
                    settings = settings,
                    selectedPageIndices = validIndices,
                    outputFile = finalFile
                )
                onDispatchPrint(
                    finalFile,
                    res.sourceName,
                    "${validIndices.size} of ${res.pageCount} page(s)",
                    settings,
                    directIpp
                )
            } catch (e: Exception) {
                onError("Print preparation failed: ${e.message}")
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Print Document") },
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
                onClick = {
                    docPicker.launch(
                        arrayOf(
                            "text/plain",
                            "text/csv",
                            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                        )
                    )
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Description, contentDescription = null)
                Spacer(Modifier.padding(4.dp))
                Text(if (sourceUri == null) "Select DOCX, XLSX, or TXT" else "Change File ($sourceName)")
            }

            if (isConverting) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator()
                    Spacer(Modifier.padding(6.dp))
                    Text("Converting locally to printable PDF…")
                }
            }

            converted?.let { result ->
                // Explicit formatting warnings — NEVER silently print broken layouts
                if (result.warnings.isNotEmpty()) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.Warning, contentDescription = null)
                                Text("Layout Notice — Please Review Preview", fontWeight = FontWeight.Bold)
                            }
                            result.warnings.forEach { w ->
                                Text("• ${w.title}: ${w.detail}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }

                // Converted PDF Preview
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
                            previewBitmap?.let { bmp ->
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Converted Document Preview",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize()
                                )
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
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous")
                            }
                            Text(
                                "Page ${currentPage + 1} of ${result.pageCount}",
                                fontWeight = FontWeight.SemiBold
                            )
                            IconButton(
                                enabled = currentPage < result.pageCount - 1,
                                onClick = { currentPage++ }
                            ) {
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next")
                            }
                        }
                    }
                }

                PrintSettingsPanel(
                    settings = settings,
                    capabilities = capabilities,
                    showPageRange = true,
                    showScaleMode = false,
                    pageRangeError = rangeError,
                    onSettingsChanged = { settings = it }
                )

                Button(
                    enabled = rangeError == null,
                    onClick = { executeDocPrint(directIpp = false) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Print, contentDescription = null)
                    Spacer(Modifier.padding(4.dp))
                    Text("Print Document via Android Print Framework")
                }

                if (capabilities?.supportsDirectPdfIpp == true) {
                    OutlinedButton(
                        enabled = rangeError == null,
                        onClick = { executeDocPrint(directIpp = true) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Send Directly via Verified IPP")
                    }
                }
            }
        }
    }
}
