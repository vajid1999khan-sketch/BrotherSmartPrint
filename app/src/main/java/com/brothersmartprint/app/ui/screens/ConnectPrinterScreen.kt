package com.brothersmartprint.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.brothersmartprint.app.model.DiscoveredPrinter
import com.brothersmartprint.app.model.PrinterConnectionStatus
import com.brothersmartprint.app.model.SavedPrinterConfig

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectPrinterScreen(
    connectionStatus: PrinterConnectionStatus,
    savedPrinter: SavedPrinterConfig?,
    discoveredPrinters: List<DiscoveredPrinter>,
    isScanning: Boolean,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit,
    onConnect: (name: String, host: String, port: Int, path: String, autoReconnect: Boolean) -> Unit,
    onToggleAutoReconnect: (Boolean) -> Unit,
    onPrintTestPage: (preferDirectIpp: Boolean) -> Unit,
    onForgetPrinter: () -> Unit,
    onBack: () -> Unit
) {
    var manualName by remember(savedPrinter) { mutableStateOf(savedPrinter?.name ?: "Brother DCP-T535") }
    var manualIp by remember(savedPrinter) { mutableStateOf(savedPrinter?.host ?: "") }
    var manualPort by remember(savedPrinter) { mutableStateOf((savedPrinter?.port ?: 631).toString()) }
    var manualPath by remember(savedPrinter) { mutableStateOf(savedPrinter?.resourcePath ?: "/ipp/print") }
    var autoReconnect by remember(savedPrinter) { mutableStateOf(savedPrinter?.autoReconnect ?: true) }

    DisposableEffect(Unit) {
        onDispose { onStopScan() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Connect Printer") },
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
            // Wi-Fi NSD / mDNS Discovery
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Wi-Fi Network Discovery (mDNS / IPP)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        if (isScanning) {
                            OutlinedButton(onClick = onStopScan) { Text("Stop") }
                        } else {
                            Button(onClick = onStartScan) {
                                Icon(Icons.Default.Refresh, contentDescription = null)
                                Spacer(Modifier.padding(3.dp))
                                Text("Scan")
                            }
                        }
                    }

                    if (isScanning && discoveredPrinters.isEmpty()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.padding(4.dp))
                            Text(
                                "Searching local Wi-Fi for Brother DCP-T535 and IPP printers…",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    } else if (discoveredPrinters.isEmpty()) {
                        Text(
                            "Tap Scan while connected to the same Wi-Fi router as your Brother DCP-T535.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        discoveredPrinters.forEach { printer ->
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        manualName = printer.name
                                        manualIp = printer.host
                                        manualPort = printer.port.toString()
                                        manualPath = printer.resourcePath
                                        onConnect(
                                            printer.name,
                                            printer.host,
                                            printer.port,
                                            printer.resourcePath,
                                            autoReconnect
                                        )
                                    },
                                colors = CardDefaults.cardColors(
                                    containerColor = if (printer.isBrotherMatch) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    }
                                )
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(Icons.Default.Wifi, contentDescription = null)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(printer.name, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            "${printer.host}:${printer.port}${printer.resourcePath}" +
                                                if (printer.isBrotherMatch) " · Brother Match" else "",
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Manual IP Configuration
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Manual IP Configuration",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    OutlinedTextField(
                        value = manualName,
                        onValueChange = { manualName = it },
                        label = { Text("Printer Label") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = manualIp,
                        onValueChange = { manualIp = it },
                        label = { Text("Printer IP Address (e.g. 192.168.1.50)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = manualPort,
                            onValueChange = { manualPort = it.filter { ch -> ch.isDigit() } },
                            label = { Text("IPP Port") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = manualPath,
                            onValueChange = { manualPath = it },
                            label = { Text("IPP Path") },
                            singleLine = true,
                            modifier = Modifier.weight(2f)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Auto-reconnect on startup", style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = autoReconnect,
                            onCheckedChange = {
                                autoReconnect = it
                                onToggleAutoReconnect(it)
                            }
                        )
                    }

                    Button(
                        onClick = {
                            onConnect(
                                manualName,
                                manualIp,
                                manualPort.toIntOrNull() ?: 631,
                                manualPath.ifBlank { "/ipp/print" },
                                autoReconnect
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Connect & Verify IPP Capabilities")
                    }
                }
            }

            // Live Verified Capabilities & Test Page
            when (connectionStatus) {
                is PrinterConnectionStatus.Connecting -> {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator()
                            Text("Querying IPP Get-Printer-Attributes on ${connectionStatus.host}…")
                        }
                    }
                }
                is PrinterConnectionStatus.Error -> {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text("Verification Failed", fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(4.dp))
                            Text(connectionStatus.message, style = MaterialTheme.typography.bodySmall)
                            Spacer(Modifier.height(8.dp))
                            OutlinedButton(onClick = { onPrintTestPage(false) }) {
                                Text("Print Test Page via Android Print Service")
                            }
                        }
                    }
                }
                is PrinterConnectionStatus.Connected -> {
                    val caps = connectionStatus.capabilities
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                "Verified Printer Capabilities",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text("Model: ${caps.makeAndModel}", style = MaterialTheme.typography.bodyMedium)
                            Text("Status: ${caps.printerState.label}", style = MaterialTheme.typography.bodyMedium)
                            if (caps.stateReasons.isNotEmpty()) {
                                Text(
                                    "Alerts: ${caps.stateReasons.joinToString(", ")}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Text(
                                "Color Support: ${if (caps.colorSupported) "Yes" else "Monochrome Only"}",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                "Duplex: ${if (caps.duplexSupported) "Supported" else "Single-sided"}",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                "Formats: ${caps.supportedDocumentFormats.joinToString(", ").ifBlank { "None reported" }}",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                text = if (caps.supportsDirectPdfIpp) {
                                    "Protocol Mode: Printer natively accepts application/pdf over Direct IPP AND works with Android Print Framework."
                                } else {
                                    "Protocol Mode: Printer uses raster IPP (${caps.supportedDocumentFormats.joinToString()}). Printing routes safely through Android Print Framework (Mopria / Brother Print Service) to prevent corrupted pages."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium
                            )

                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = { onPrintTestPage(caps.supportsDirectPdfIpp) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.Print, contentDescription = null)
                                    Spacer(Modifier.padding(3.dp))
                                    Text("Print Test Page")
                                }
                                OutlinedButton(onClick = onForgetPrinter) {
                                    Text("Forget")
                                }
                            }
                        }
                    }
                }
                PrinterConnectionStatus.Disconnected -> {
                    OutlinedButton(
                        onClick = { onPrintTestPage(false) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Print Test Page via Android Print Service")
                    }
                }
            }
        }
    }
}
