package com.brothersmartprint.app.viewmodel

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.brothersmartprint.app.data.AppPreferencesRepository
import com.brothersmartprint.app.engine.PdfPrintEngine
import com.brothersmartprint.app.model.ColorModeOption
import com.brothersmartprint.app.model.DiscoveredPrinter
import com.brothersmartprint.app.model.MarginPreset
import com.brothersmartprint.app.model.PaperSize
import com.brothersmartprint.app.model.PrintSettings
import com.brothersmartprint.app.model.PrinterCapabilities
import com.brothersmartprint.app.model.PrinterConnectionStatus
import com.brothersmartprint.app.model.RecentPrintJob
import com.brothersmartprint.app.model.SavedPrinterConfig
import com.brothersmartprint.app.model.ThemeMode
import com.brothersmartprint.app.network.IppClient
import com.brothersmartprint.app.network.NsdPrinterDiscovery
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

class PrintAppViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = AppPreferencesRepository(application)
    private val nsdDiscovery = NsdPrinterDiscovery(application)

    val themeMode: StateFlow<ThemeMode> = repository.themeModeFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, ThemeMode.SYSTEM)

    val savedPrinter: StateFlow<SavedPrinterConfig?> = repository.savedPrinterFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val defaultSettings: StateFlow<PrintSettings> = repository.defaultPrintSettingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, PrintSettings())

    val recentPrints: StateFlow<List<RecentPrintJob>> = repository.recentPrintsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _connectionStatus =
        MutableStateFlow<PrinterConnectionStatus>(PrinterConnectionStatus.Disconnected)
    val connectionStatus: StateFlow<PrinterConnectionStatus> = _connectionStatus.asStateFlow()

    private val _discoveredPrinters = MutableStateFlow<List<DiscoveredPrinter>>(emptyList())
    val discoveredPrinters: StateFlow<List<DiscoveredPrinter>> = _discoveredPrinters.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private var scanJob: Job? = null

    init {
        attemptAutoReconnect()
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun postStatusMessage(msg: String) {
        _statusMessage.value = msg
    }

    fun isOnLocalNetwork(): Boolean {
        val cm = getApplication<Application>()
            .getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    private fun attemptAutoReconnect() {
        viewModelScope.launch {
            val saved = repository.savedPrinterFlow.first()
            if (saved != null && saved.autoReconnect && isOnLocalNetwork()) {
                connectAndVerifyPrinter(
                    name = saved.name,
                    host = saved.host,
                    port = saved.port,
                    resourcePath = saved.resourcePath,
                    autoReconnect = saved.autoReconnect
                )
            }
        }
    }

    fun startDiscovery() {
        if (!isOnLocalNetwork()) {
            _statusMessage.value = "Connect your phone to the same Wi-Fi network as the Brother DCP-T535."
            return
        }
        scanJob?.cancel()
        _isScanning.value = true
        _discoveredPrinters.value = emptyList()
        scanJob = viewModelScope.launch {
            nsdDiscovery.discoverPrinters().collect { list ->
                _discoveredPrinters.value = list
            }
        }
    }

    fun stopDiscovery() {
        scanJob?.cancel()
        scanJob = null
        _isScanning.value = false
    }

    fun connectAndVerifyPrinter(
        name: String,
        host: String,
        port: Int = 631,
        resourcePath: String = "/ipp/print",
        autoReconnect: Boolean = true
    ) {
        val cleanHost = host.trim()
        if (cleanHost.isEmpty()) {
            _connectionStatus.value = PrinterConnectionStatus.Error("Enter a valid printer IP address.")
            return
        }
        viewModelScope.launch {
            _connectionStatus.value = PrinterConnectionStatus.Connecting(cleanHost)
            val probeResult = IppClient.probePrinter(cleanHost, port, resourcePath)
            probeResult.onSuccess { (verifiedPath, capabilities) ->
                val resolvedName = name.ifBlank { capabilities.makeAndModel }
                val config = SavedPrinterConfig(
                    name = resolvedName,
                    host = cleanHost,
                    port = port,
                    resourcePath = verifiedPath,
                    autoReconnect = autoReconnect,
                    lastVerifiedEpochMs = System.currentTimeMillis(),
                    capabilities = capabilities
                )
                repository.savePrinter(config)
                _connectionStatus.value = PrinterConnectionStatus.Connected(config, capabilities)
                _statusMessage.value = "Connected and verified: ${capabilities.makeAndModel}"
            }.onFailure { err ->
                _connectionStatus.value = PrinterConnectionStatus.Error(
                    err.message ?: "Could not query IPP printer at $cleanHost:$port."
                )
            }
        }
    }

    fun toggleAutoReconnect(enabled: Boolean) {
        viewModelScope.launch {
            val current = savedPrinter.value ?: return@launch
            val updated = current.copy(autoReconnect = enabled)
            repository.savePrinter(updated)
            val status = _connectionStatus.value
            if (status is PrinterConnectionStatus.Connected) {
                _connectionStatus.value = status.copy(config = updated)
            }
        }
    }

    fun forgetSavedPrinter() {
        viewModelScope.launch {
            repository.clearSavedPrinter()
            _connectionStatus.value = PrinterConnectionStatus.Disconnected
            _statusMessage.value = "Saved printer removed."
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { repository.setThemeMode(mode) }
    }

    fun updateDefaultSettings(
        paperSize: PaperSize,
        colorMode: ColorModeOption,
        marginPreset: MarginPreset
    ) {
        viewModelScope.launch {
            repository.updateDefaultSettings(paperSize, colorMode, marginPreset)
            _statusMessage.value = "Default print settings saved."
        }
    }

    fun currentVerifiedCapabilities(): PrinterCapabilities? {
        val status = _connectionStatus.value
        return (status as? PrinterConnectionStatus.Connected)?.capabilities
    }

    fun printTestPage(activityContext: Context, preferDirectIpp: Boolean) {
        viewModelScope.launch {
            try {
                val status = _connectionStatus.value
                val connected = status as? PrinterConnectionStatus.Connected
                val printerName = connected?.config?.name ?: "Brother DCP-T535 (System Print)"
                val host = connected?.config?.host.orEmpty()
                val caps = connected?.capabilities
                val outFile = File(getApplication<Application>().cacheDir, "brother_test_page.pdf")

                PdfPrintEngine.generateTestPagePdf(
                    printerName = printerName,
                    host = host,
                    capabilities = caps,
                    outputFile = outFile
                )

                val settings = defaultSettings.value
                if (preferDirectIpp && connected != null && caps?.supportsDirectPdfIpp == true) {
                    val result = IppClient.sendDirectPdfJob(
                        host = connected.config.host,
                        port = connected.config.port,
                        resourcePath = connected.config.resourcePath,
                        pdfBytes = withContext(Dispatchers.IO) { outFile.readBytes() },
                        jobName = "Brother Smart Print Test Page",
                        copies = 1,
                        colorMode = if (caps.colorSupported) ColorModeOption.COLOR else ColorModeOption.MONOCHROME,
                        quality = settings.quality
                    )
                    result.onSuccess { jobId ->
                        recordRecentJob(
                            title = "Diagnostic Test Page",
                            jobType = "Test Page",
                            pagesSummary = "1 page (A4)",
                            copies = 1,
                            printerName = printerName,
                            method = "Direct IPP (Job #$jobId)",
                            status = "Sent to Printer"
                        )
                        _statusMessage.value = "Test page sent directly via IPP (Job #$jobId)."
                    }.onFailure { err ->
                        _statusMessage.value = "Direct IPP failed: ${err.message}"
                    }
                } else {
                    PdfPrintEngine.printViaAndroidPrintFramework(
                        context = activityContext,
                        pdfFile = outFile,
                        jobName = "Brother_Test_Page",
                        settings = settings
                    )
                    recordRecentJob(
                        title = "Diagnostic Test Page",
                        jobType = "Test Page",
                        pagesSummary = "1 page (A4)",
                        copies = 1,
                        printerName = printerName,
                        method = "Android Print Framework",
                        status = "Opened Print Dialog"
                    )
                }
            } catch (e: Exception) {
                _statusMessage.value = "Failed to generate test page: ${e.message}"
            }
        }
    }

    fun dispatchPdfPrint(
        activityContext: Context,
        pdfFile: File,
        title: String,
        jobType: String,
        pagesSummary: String,
        settings: PrintSettings,
        useDirectIpp: Boolean
    ) {
        viewModelScope.launch {
            val connected = _connectionStatus.value as? PrinterConnectionStatus.Connected
            val printerName = connected?.config?.name ?: "Android Print Service"
            if (useDirectIpp && connected != null && connected.capabilities.supportsDirectPdfIpp) {
                val res = IppClient.sendDirectPdfJob(
                    host = connected.config.host,
                    port = connected.config.port,
                    resourcePath = connected.config.resourcePath,
                    pdfBytes = withContext(Dispatchers.IO) { pdfFile.readBytes() },
                    jobName = title,
                    copies = settings.copies,
                    colorMode = settings.colorMode,
                    quality = settings.quality
                )
                res.onSuccess { jobId ->
                    recordRecentJob(
                        title = title,
                        jobType = jobType,
                        pagesSummary = pagesSummary,
                        copies = settings.copies,
                        printerName = printerName,
                        method = "Direct IPP (Job #$jobId)",
                        status = "Sent to Printer"
                    )
                    _statusMessage.value = "Sent '$title' via Direct IPP (Job #$jobId)."
                }.onFailure { err ->
                    _statusMessage.value = "Direct IPP failed: ${err.message}"
                }
            } else {
                PdfPrintEngine.printViaAndroidPrintFramework(
                    context = activityContext,
                    pdfFile = pdfFile,
                    jobName = title.replace(Regex("[^A-Za-z0-9_ -]"), "_").take(60),
                    settings = settings
                )
                recordRecentJob(
                    title = title,
                    jobType = jobType,
                    pagesSummary = pagesSummary,
                    copies = settings.copies,
                    printerName = printerName,
                    method = "Android Print Framework",
                    status = "Opened Print Dialog"
                )
            }
        }
    }

    fun recordRecentJob(
        title: String,
        jobType: String,
        pagesSummary: String,
        copies: Int,
        printerName: String,
        method: String,
        status: String
    ) {
        viewModelScope.launch {
            repository.addRecentPrint(
                RecentPrintJob(
                    id = UUID.randomUUID().toString(),
                    title = title,
                    jobType = jobType,
                    timestampMs = System.currentTimeMillis(),
                    pagesSummary = pagesSummary,
                    copies = copies,
                    printerName = printerName,
                    method = method,
                    status = status
                )
            )
        }
    }

    fun clearRecentPrints() {
        viewModelScope.launch {
            repository.clearRecentPrints()
            _statusMessage.value = "Recent print history cleared."
        }
    }

    override fun onCleared() {
        super.onCleared()
        stopDiscovery()
    }
}
