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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.brothersmartprint.app.model.PrinterConnectionStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    connectionStatus: PrinterConnectionStatus,
    onNavigateConnect: () -> Unit,
    onNavigatePdf: () -> Unit,
    onNavigatePhoto: () -> Unit,
    onNavigateDocument: () -> Unit,
    onNavigateRecent: () -> Unit,
    onNavigateSettings: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Brother Smart Print", fontWeight = FontWeight.Bold)
                        Text(
                            "Optimized for Brother DCP-T535 · 100% Ad-Free",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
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
            PrinterStatusBanner(
                connectionStatus = connectionStatus,
                onClick = onNavigateConnect
            )

            // 6 Main Home Actions in clean 2-column grid
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                HomeActionTile(
                    title = "Connect Printer",
                    subtitle = "Wi-Fi scan & IPP",
                    icon = Icons.Default.Wifi,
                    modifier = Modifier.weight(1f),
                    onClick = onNavigateConnect
                )
                HomeActionTile(
                    title = "Print PDF",
                    subtitle = "Preview & pages",
                    icon = Icons.Default.PictureAsPdf,
                    modifier = Modifier.weight(1f),
                    onClick = onNavigatePdf
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                HomeActionTile(
                    title = "Print Photo",
                    subtitle = "Crop, grid & A4",
                    icon = Icons.Default.PhotoLibrary,
                    modifier = Modifier.weight(1f),
                    onClick = onNavigatePhoto
                )
                HomeActionTile(
                    title = "Print Document",
                    subtitle = "DOCX, XLSX, TXT",
                    icon = Icons.Default.Description,
                    modifier = Modifier.weight(1f),
                    onClick = onNavigateDocument
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                HomeActionTile(
                    title = "Recent Prints",
                    subtitle = "Local job log",
                    icon = Icons.Default.History,
                    modifier = Modifier.weight(1f),
                    onClick = onNavigateRecent
                )
                HomeActionTile(
                    title = "Printer Settings",
                    subtitle = "Theme & defaults",
                    icon = Icons.Default.Settings,
                    modifier = Modifier.weight(1f),
                    onClick = onNavigateSettings
                )
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                )
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Shield,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary
                    )
                    Column {
                        Text(
                            "Private & Offline Processing",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "No ads, no trackers, no accounts, and zero cloud uploads. All files stay on your phone.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PrinterStatusBanner(
    connectionStatus: PrinterConnectionStatus,
    onClick: () -> Unit
) {
    val (title, subtitle, icon, containerColor) = when (connectionStatus) {
        is PrinterConnectionStatus.Connected -> Quad(
            connectionStatus.config.name,
            "${connectionStatus.config.host}:${connectionStatus.config.port} · ${connectionStatus.capabilities.printerState.label}",
            Icons.Default.CheckCircle,
            MaterialTheme.colorScheme.primaryContainer
        )
        is PrinterConnectionStatus.Connecting -> Quad(
            "Connecting to Printer…",
            "Verifying IPP capabilities at ${connectionStatus.host}",
            Icons.Default.Print,
            MaterialTheme.colorScheme.surfaceVariant
        )
        is PrinterConnectionStatus.Error -> Quad(
            "Printer Connection Issue",
            connectionStatus.message,
            Icons.Default.WifiOff,
            MaterialTheme.colorScheme.errorContainer
        )
        PrinterConnectionStatus.Disconnected -> Quad(
            "No Network Printer Linked",
            "Tap to discover Brother DCP-T535 over Wi-Fi, or print anytime via Android Print Service.",
            Icons.Default.Print,
            MaterialTheme.colorScheme.surfaceVariant
        )
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = containerColor)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(30.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(2.dp))
                Text(subtitle, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun HomeActionTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        modifier = modifier
            .height(126.dp)
            .clickable(onClick = onClick),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(30.dp)
            )
            Column {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
