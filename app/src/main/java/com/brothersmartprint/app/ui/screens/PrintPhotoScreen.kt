package com.brothersmartprint.app.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Print
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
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
import com.brothersmartprint.app.engine.ImageLayoutEngine
import com.brothersmartprint.app.model.CropAspect
import com.brothersmartprint.app.model.PhotoGridLayout
import com.brothersmartprint.app.model.PhotoItem
import com.brothersmartprint.app.model.PrintSettings
import com.brothersmartprint.app.model.PrinterCapabilities
import com.brothersmartprint.app.ui.components.PrintSettingsPanel
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID
import kotlin.math.ceil
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PrintPhotoScreen(
    defaultSettings: PrintSettings,
    capabilities: PrinterCapabilities?,
    onDispatchPrint: (pdfFile: File, title: String, pagesSummary: String, settings: PrintSettings, directIpp: Boolean) -> Unit,
    onError: (String) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var photos by remember { mutableStateOf<List<PhotoItem>>(emptyList()) }
    var selectedPhotoIndex by remember { mutableIntStateOf(0) }
    var gridLayout by remember { mutableStateOf(PhotoGridLayout.ONE_PER_PAGE) }
    var settings by remember(defaultSettings) { mutableStateOf(defaultSettings) }
    var previewSheetBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isRenderingPreview by remember { mutableStateOf(false) }
    var isBuildingPdf by remember { mutableStateOf(false) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 24)
    ) { uris ->
        if (uris.isNotEmpty()) {
            val added = uris.mapIndexed { idx, uri ->
                PhotoItem(
                    id = UUID.randomUUID().toString(),
                    uriString = uri.toString(),
                    displayName = queryDisplayName(context, uri) ?: "Photo ${photos.size + idx + 1}"
                )
            }
            photos = photos + added
            selectedPhotoIndex = photos.lastIndex.coerceAtLeast(0)
        }
    }

    LaunchedEffect(photos, gridLayout, settings) {
        if (photos.isEmpty()) {
            previewSheetBitmap = null
            return@LaunchedEffect
        }
        isRenderingPreview = true
        try {
            val sheetIdx = (selectedPhotoIndex / gridLayout.perPage).coerceAtLeast(0)
            previewSheetBitmap = ImageLayoutEngine.renderPreviewSheet(
                context = context,
                photos = photos,
                layout = gridLayout,
                settings = settings,
                sheetIndex = sheetIdx
            )
        } catch (e: Exception) {
            onError("Unable to render photo preview: ${e.message}")
        } finally {
            isRenderingPreview = false
        }
    }

    fun executePhotoPrint(directIpp: Boolean) {
        if (photos.isEmpty()) return
        scope.launch {
            isBuildingPdf = true
            try {
                val outFile = File(context.cacheDir, "photo_sheet_${System.currentTimeMillis()}.pdf")
                ImageLayoutEngine.buildPhotosPdf(
                    context = context,
                    photos = photos,
                    layout = gridLayout,
                    settings = settings,
                    outputFile = outFile
                )
                val sheets = ceil(photos.size.toDouble() / gridLayout.perPage).toInt()
                val title = if (photos.size == 1) photos.first().displayName else "${photos.size} Photos (${gridLayout.label})"
                onDispatchPrint(outFile, title, "$sheets sheet(s) · ${photos.size} photo(s)", settings, directIpp)
            } catch (e: Exception) {
                onError("Photo print build failed: ${e.message}")
            } finally {
                isBuildingPdf = false
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Print Photo") },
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
                    photoPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.AddPhotoAlternate, contentDescription = null)
                Spacer(Modifier.padding(4.dp))
                Text(if (photos.isEmpty()) "Select Photos from Gallery" else "Add More Photos (${photos.size} selected)")
            }

            if (photos.isNotEmpty()) {
                val safeIndex = selectedPhotoIndex.coerceIn(0, photos.lastIndex)
                val activePhoto = photos[safeIndex]

                // Live A4 Sheet Preview
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            "Live ${settings.paperSize.name} Sheet Preview",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(8.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(0.74f)
                                .background(Color(0xFFEAECEF)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isRenderingPreview) {
                                CircularProgressIndicator()
                            } else {
                                previewSheetBitmap?.let { bmp ->
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = "A4 Sheet Preview",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                        }
                    }
                }

                // Multi-image layout selector
                Text("Photos per A4 Page", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PhotoGridLayout.entries.forEach { layout ->
                        FilterChip(
                            selected = gridLayout == layout,
                            onClick = { gridLayout = layout },
                            label = { Text(layout.label) }
                        )
                    }
                }

                // Active photo editor (Rotate, Crop, Scale, Remove)
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Edit Photo ${safeIndex + 1}/${photos.size}: ${activePhoto.displayName}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = {
                                    photos = photos.toMutableList().apply { removeAt(safeIndex) }
                                    selectedPhotoIndex = (safeIndex - 1).coerceAtLeast(0)
                                }
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = "Remove photo")
                            }
                        }

                        if (photos.size > 1) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                photos.forEachIndexed { idx, _ ->
                                    FilterChip(
                                        selected = idx == safeIndex,
                                        onClick = { selectedPhotoIndex = idx },
                                        label = { Text("#${idx + 1}") }
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val updated = activePhoto.copy(
                                        rotationDegrees = (activePhoto.rotationDegrees + 90) % 360
                                    )
                                    photos = photos.toMutableList().also { it[safeIndex] = updated }
                                }
                            ) {
                                Icon(Icons.Default.RotateRight, contentDescription = null)
                                Spacer(Modifier.padding(3.dp))
                                Text("Rotate 90° (${activePhoto.rotationDegrees}°)")
                            }
                        }

                        Text("Crop Ratio", style = MaterialTheme.typography.labelMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            CropAspect.entries.forEach { aspect ->
                                FilterChip(
                                    selected = activePhoto.cropAspect == aspect,
                                    onClick = {
                                        val updated = activePhoto.copy(cropAspect = aspect)
                                        photos = photos.toMutableList().also { it[safeIndex] = updated }
                                    },
                                    label = { Text(aspect.label) }
                                )
                            }
                        }

                        Text(
                            "Image Size: ${activePhoto.scalePercent}%",
                            style = MaterialTheme.typography.labelMedium
                        )
                        Slider(
                            value = activePhoto.scalePercent.toFloat(),
                            onValueChange = { value ->
                                val updated = activePhoto.copy(scalePercent = value.roundToInt())
                                photos = photos.toMutableList().also { it[safeIndex] = updated }
                            },
                            valueRange = 40f..100f
                        )
                    }
                }

                PrintSettingsPanel(
                    settings = settings,
                    capabilities = capabilities,
                    showPageRange = false,
                    showScaleMode = false,
                    pageRangeError = null,
                    onSettingsChanged = { settings = it }
                )

                if (isBuildingPdf) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator()
                    }
                } else {
                    Button(
                        onClick = { executePhotoPrint(directIpp = false) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Print, contentDescription = null)
                        Spacer(Modifier.padding(4.dp))
                        Text("Print Photos via Android Print Framework")
                    }
                    if (capabilities?.supportsDirectPdfIpp == true) {
                        OutlinedButton(
                            onClick = { executePhotoPrint(directIpp = true) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Send Directly via Verified IPP")
                        }
                    }
                }
            }
        }
    }
}
