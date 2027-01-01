package com.brothersmartprint.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.brothersmartprint.app.model.ColorModeOption
import com.brothersmartprint.app.model.MarginPreset
import com.brothersmartprint.app.model.PaperSize
import com.brothersmartprint.app.model.PrintSettings
import com.brothersmartprint.app.model.SavedPrinterConfig
import com.brothersmartprint.app.model.ThemeMode

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PrinterSettingsScreen(
    themeMode: ThemeMode,
    savedPrinter: SavedPrinterConfig?,
    defaultSettings: PrintSettings,
    onSetThemeMode: (ThemeMode) -> Unit,
    onToggleAutoReconnect: (Boolean) -> Unit,
    onUpdateDefaults: (PaperSize, ColorModeOption, MarginPreset) -> Unit,
    onForgetPrinter: () -> Unit,
    onBack: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Printer Settings") },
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
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Theme Selector
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Appearance", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = themeMode == mode,
                                onClick = { onSetThemeMode(mode) },
                                label = { Text(mode.label) }
                            )
                        }
                    }
                }
            }

            // Saved Printer Configuration
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Saved Printer", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    if (savedPrinter == null) {
                        Text(
                            "No printer saved yet. Use Connect Printer to discover or enter your Brother DCP-T535 IP.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Text(savedPrinter.name, fontWeight = FontWeight.SemiBold)
                        Text(
                            "ipp://${savedPrinter.host}:${savedPrinter.port}${savedPrinter.resourcePath}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Automatic Reconnection", style = MaterialTheme.typography.bodyMedium)
                            Switch(
                                checked = savedPrinter.autoReconnect,
                                onCheckedChange = onToggleAutoReconnect
                            )
                        }
                        OutlinedButton(onClick = onForgetPrinter) {
                            Text("Remove Saved Printer")
                        }
                    }
                }
            }

            // Default Print Preferences
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Default Print Preferences", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

                    Text("Default Paper Size", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PaperSize.entries.forEach { paper ->
                            FilterChip(
                                selected = defaultSettings.paperSize == paper,
                                onClick = {
                                    onUpdateDefaults(paper, defaultSettings.colorMode, defaultSettings.marginPreset)
                                },
                                label = { Text(paper.label) }
                            )
                        }
                    }

                    Text("Default Color Mode", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ColorModeOption.entries.forEach { color ->
                            FilterChip(
                                selected = defaultSettings.colorMode == color,
                                onClick = {
                                    onUpdateDefaults(defaultSettings.paperSize, color, defaultSettings.marginPreset)
                                },
                                label = { Text(color.label) }
                            )
                        }
                    }

                    Text("Default Margins", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MarginPreset.entries.forEach { margin ->
                            FilterChip(
                                selected = defaultSettings.marginPreset == margin,
                                onClick = {
                                    onUpdateDefaults(defaultSettings.paperSize, defaultSettings.colorMode, margin)
                                },
                                label = { Text(margin.label) }
                            )
                        }
                    }
                }
            }

            // Privacy Statement
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Privacy & Permissions", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "• 100% Free & Ad-Free — zero ad SDKs, zero subscriptions.\n" +
                            "• Zero analytics, telemetry, crash uploaders, or account login.\n" +
                            "• All PDF, photo, DOCX, XLSX, and TXT processing runs locally on your phone.\n" +
                            "• Permissions used: INTERNET (local LAN IPP), ACCESS_NETWORK_STATE, CHANGE_WIFI_MULTICAST_STATE (mDNS discovery). Storage access uses Android's Storage Access Framework with zero broad storage permissions.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}
