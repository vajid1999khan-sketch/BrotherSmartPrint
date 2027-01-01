package com.brothersmartprint.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.brothersmartprint.app.ui.screens.ConnectPrinterScreen
import com.brothersmartprint.app.ui.screens.HomeScreen
import com.brothersmartprint.app.ui.screens.PrintDocumentScreen
import com.brothersmartprint.app.ui.screens.PrintPdfScreen
import com.brothersmartprint.app.ui.screens.PrintPhotoScreen
import com.brothersmartprint.app.ui.screens.PrinterSettingsScreen
import com.brothersmartprint.app.ui.screens.RecentPrintsScreen
import com.brothersmartprint.app.ui.theme.BrotherSmartPrintTheme
import com.brothersmartprint.app.viewmodel.PrintAppViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            BrotherSmartPrintApp()
        }
    }
}

private object Routes {
    const val HOME = "home"
    const val CONNECT = "connect"
    const val PDF = "pdf"
    const val PHOTO = "photo"
    const val DOCUMENT = "document"
    const val RECENT = "recent"
    const val SETTINGS = "settings"
}

@Composable
fun BrotherSmartPrintApp(vm: PrintAppViewModel = viewModel()) {
    val themeMode by vm.themeMode.collectAsState()
    val connectionStatus by vm.connectionStatus.collectAsState()
    val savedPrinter by vm.savedPrinter.collectAsState()
    val discoveredPrinters by vm.discoveredPrinters.collectAsState()
    val isScanning by vm.isScanning.collectAsState()
    val defaultSettings by vm.defaultSettings.collectAsState()
    val recentPrints by vm.recentPrints.collectAsState()
    val statusMessage by vm.statusMessage.collectAsState()

    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val activityContext = LocalContext.current

    LaunchedEffect(statusMessage) {
        statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            vm.clearStatusMessage()
        }
    }

    BrotherSmartPrintTheme(themeMode = themeMode) {
        Scaffold(
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
        ) { outerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(outerPadding)
            ) {
                NavHost(navController = navController, startDestination = Routes.HOME) {
                    composable(Routes.HOME) {
                        HomeScreen(
                            connectionStatus = connectionStatus,
                            onNavigateConnect = { navController.navigate(Routes.CONNECT) },
                            onNavigatePdf = { navController.navigate(Routes.PDF) },
                            onNavigatePhoto = { navController.navigate(Routes.PHOTO) },
                            onNavigateDocument = { navController.navigate(Routes.DOCUMENT) },
                            onNavigateRecent = { navController.navigate(Routes.RECENT) },
                            onNavigateSettings = { navController.navigate(Routes.SETTINGS) }
                        )
                    }
                    composable(Routes.CONNECT) {
                        ConnectPrinterScreen(
                            connectionStatus = connectionStatus,
                            savedPrinter = savedPrinter,
                            discoveredPrinters = discoveredPrinters,
                            isScanning = isScanning,
                            onStartScan = { vm.startDiscovery() },
                            onStopScan = { vm.stopDiscovery() },
                            onConnect = { name, host, port, path, auto ->
                                vm.connectAndVerifyPrinter(name, host, port, path, auto)
                            },
                            onToggleAutoReconnect = { vm.toggleAutoReconnect(it) },
                            onPrintTestPage = { directIpp ->
                                vm.printTestPage(activityContext, directIpp)
                            },
                            onForgetPrinter = { vm.forgetSavedPrinter() },
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(Routes.PDF) {
                        PrintPdfScreen(
                            defaultSettings = defaultSettings,
                            capabilities = vm.currentVerifiedCapabilities(),
                            onDispatchPrint = { file, title, summary, settings, directIpp ->
                                vm.dispatchPdfPrint(
                                    activityContext = activityContext,
                                    pdfFile = file,
                                    title = title,
                                    jobType = "PDF",
                                    pagesSummary = summary,
                                    settings = settings,
                                    useDirectIpp = directIpp
                                )
                            },
                            onError = { vm.postStatusMessage(it) },
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(Routes.PHOTO) {
                        PrintPhotoScreen(
                            defaultSettings = defaultSettings,
                            capabilities = vm.currentVerifiedCapabilities(),
                            onDispatchPrint = { file, title, summary, settings, directIpp ->
                                vm.dispatchPdfPrint(
                                    activityContext = activityContext,
                                    pdfFile = file,
                                    title = title,
                                    jobType = "Photo",
                                    pagesSummary = summary,
                                    settings = settings,
                                    useDirectIpp = directIpp
                                )
                            },
                            onError = { vm.postStatusMessage(it) },
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(Routes.DOCUMENT) {
                        PrintDocumentScreen(
                            defaultSettings = defaultSettings,
                            capabilities = vm.currentVerifiedCapabilities(),
                            onDispatchPrint = { file, title, summary, settings, directIpp ->
                                vm.dispatchPdfPrint(
                                    activityContext = activityContext,
                                    pdfFile = file,
                                    title = title,
                                    jobType = "Document",
                                    pagesSummary = summary,
                                    settings = settings,
                                    useDirectIpp = directIpp
                                )
                            },
                            onError = { vm.postStatusMessage(it) },
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(Routes.RECENT) {
                        RecentPrintsScreen(
                            recentPrints = recentPrints,
                            onClearHistory = { vm.clearRecentPrints() },
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(Routes.SETTINGS) {
                        PrinterSettingsScreen(
                            themeMode = themeMode,
                            savedPrinter = savedPrinter,
                            defaultSettings = defaultSettings,
                            onSetThemeMode = { vm.setThemeMode(it) },
                            onToggleAutoReconnect = { vm.toggleAutoReconnect(it) },
                            onUpdateDefaults = { paper, color, margin ->
                                vm.updateDefaultSettings(paper, color, margin)
                            },
                            onForgetPrinter = { vm.forgetSavedPrinter() },
                            onBack = { navController.popBackStack() }
                        )
                    }
                }
            }
        }
    }
}
