package com.brothersmartprint.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.brothersmartprint.app.model.ColorModeOption
import com.brothersmartprint.app.model.MarginPreset
import com.brothersmartprint.app.model.PageOrientation
import com.brothersmartprint.app.model.PaperSize
import com.brothersmartprint.app.model.PrintQualityOption
import com.brothersmartprint.app.model.PrintSettings
import com.brothersmartprint.app.model.PrinterCapabilities
import com.brothersmartprint.app.model.ScaleMode

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PrintSettingsPanel(
    settings: PrintSettings,
    capabilities: PrinterCapabilities?,
    showPageRange: Boolean,
    showScaleMode: Boolean,
    pageRangeError: String?,
    onSettingsChanged: (PrintSettings) -> Unit
) {
    // Only display color option if printer is unknown (Android Print Service) or verified color-capable
    val allowColor = capabilities == null || capabilities.colorSupported
    val allowedQualities = capabilities?.supportedQualities?.takeIf { it.isNotEmpty() }
        ?: PrintQualityOption.entries

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = "Print Settings",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )

            // Copies stepper
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Copies", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            if (settings.copies > 1) {
                                onSettingsChanged(settings.copy(copies = settings.copies - 1))
                            }
                        }
                    ) {
                        Icon(Icons.Default.Remove, contentDescription = "Decrease copies")
                    }
                    Text(
                        text = "${settings.copies}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(
                        onClick = {
                            if (settings.copies < 99) {
                                onSettingsChanged(settings.copy(copies = settings.copies + 1))
                            }
                        }
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Increase copies")
                    }
                }
            }

            if (showPageRange) {
                OutlinedTextField(
                    value = settings.pageRangeInput,
                    onValueChange = { onSettingsChanged(settings.copy(pageRangeInput = it)) },
                    label = { Text("Page Range (blank = All, e.g. 1-3, 5)") },
                    isError = pageRangeError != null,
                    supportingText = pageRangeError?.let { err -> { Text(err) } },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Text("Paper Size", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PaperSize.entries.forEach { size ->
                    FilterChip(
                        selected = settings.paperSize == size,
                        onClick = { onSettingsChanged(settings.copy(paperSize = size)) },
                        label = { Text(size.label) }
                    )
                }
            }

            Text("Orientation", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PageOrientation.entries.forEach { orient ->
                    FilterChip(
                        selected = settings.orientation == orient,
                        onClick = { onSettingsChanged(settings.copy(orientation = orient)) },
                        label = { Text(orient.label) }
                    )
                }
            }

            Text("Color Mode", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ColorModeOption.entries.forEach { mode ->
                    if (mode == ColorModeOption.COLOR && !allowColor) return@forEach
                    FilterChip(
                        selected = settings.colorMode == mode,
                        onClick = { onSettingsChanged(settings.copy(colorMode = mode)) },
                        label = { Text(mode.label) }
                    )
                }
            }

            if (allowedQualities.size > 1) {
                Text("Print Quality", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    allowedQualities.forEach { q ->
                        FilterChip(
                            selected = settings.quality == q,
                            onClick = { onSettingsChanged(settings.copy(quality = q)) },
                            label = { Text(q.label) }
                        )
                    }
                }
            }

            Text("Margins", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MarginPreset.entries.forEach { m ->
                    FilterChip(
                        selected = settings.marginPreset == m,
                        onClick = { onSettingsChanged(settings.copy(marginPreset = m)) },
                        label = { Text(m.label) }
                    )
                }
            }

            if (showScaleMode) {
                Text("Scaling", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ScaleMode.entries.forEach { s ->
                        FilterChip(
                            selected = settings.scaleMode == s,
                            onClick = { onSettingsChanged(settings.copy(scaleMode = s)) },
                            label = { Text(s.label) }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(2.dp))
        }
    }
}
