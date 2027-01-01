package com.brothersmartprint.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.brothersmartprint.app.model.ColorModeOption
import com.brothersmartprint.app.model.MarginPreset
import com.brothersmartprint.app.model.PaperSize
import com.brothersmartprint.app.model.PrintQualityOption
import com.brothersmartprint.app.model.PrintSettings
import com.brothersmartprint.app.model.PrinterCapabilities
import com.brothersmartprint.app.model.PrinterState
import com.brothersmartprint.app.model.RecentPrintJob
import com.brothersmartprint.app.model.SavedPrinterConfig
import com.brothersmartprint.app.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(
    name = "brother_smart_print_prefs"
)

class AppPreferencesRepository(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val SAVED_PRINTER = stringPreferencesKey("saved_printer_json")
        val DEFAULT_PAPER = stringPreferencesKey("default_paper")
        val DEFAULT_COLOR = stringPreferencesKey("default_color")
        val DEFAULT_MARGIN = stringPreferencesKey("default_margin")
        val RECENT_PRINTS = stringPreferencesKey("recent_prints_json")
    }

    val themeModeFlow: Flow<ThemeMode> = context.dataStore.data.map { prefs ->
        prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
            ?: ThemeMode.SYSTEM
    }

    val savedPrinterFlow: Flow<SavedPrinterConfig?> = context.dataStore.data.map { prefs ->
        prefs[Keys.SAVED_PRINTER]?.let { deserializePrinter(it) }
    }

    val defaultPrintSettingsFlow: Flow<PrintSettings> = context.dataStore.data.map { prefs ->
        val paper = prefs[Keys.DEFAULT_PAPER]?.let { runCatching { PaperSize.valueOf(it) }.getOrNull() }
            ?: PaperSize.A4
        val color = prefs[Keys.DEFAULT_COLOR]?.let { runCatching { ColorModeOption.valueOf(it) }.getOrNull() }
            ?: ColorModeOption.COLOR
        val margin = prefs[Keys.DEFAULT_MARGIN]?.let { runCatching { MarginPreset.valueOf(it) }.getOrNull() }
            ?: MarginPreset.NORMAL
        PrintSettings(paperSize = paper, colorMode = color, marginPreset = margin)
    }

    val recentPrintsFlow: Flow<List<RecentPrintJob>> = context.dataStore.data.map { prefs ->
        prefs[Keys.RECENT_PRINTS]?.let { deserializeRecentPrints(it) }.orEmpty()
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun savePrinter(config: SavedPrinterConfig) {
        context.dataStore.edit { it[Keys.SAVED_PRINTER] = serializePrinter(config) }
    }

    suspend fun clearSavedPrinter() {
        context.dataStore.edit { it.remove(Keys.SAVED_PRINTER) }
    }

    suspend fun updateDefaultSettings(
        paperSize: PaperSize,
        colorMode: ColorModeOption,
        marginPreset: MarginPreset
    ) {
        context.dataStore.edit {
            it[Keys.DEFAULT_PAPER] = paperSize.name
            it[Keys.DEFAULT_COLOR] = colorMode.name
            it[Keys.DEFAULT_MARGIN] = marginPreset.name
        }
    }

    suspend fun addRecentPrint(job: RecentPrintJob) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.RECENT_PRINTS]?.let { deserializeRecentPrints(it) }.orEmpty()
            val updated = (listOf(job) + current).take(30)
            prefs[Keys.RECENT_PRINTS] = serializeRecentPrints(updated)
        }
    }

    suspend fun clearRecentPrints() {
        context.dataStore.edit { it.remove(Keys.RECENT_PRINTS) }
    }

    private fun serializePrinter(config: SavedPrinterConfig): String {
        val obj = JSONObject().apply {
            put("name", config.name)
            put("host", config.host)
            put("port", config.port)
            put("resourcePath", config.resourcePath)
            put("autoReconnect", config.autoReconnect)
            put("lastVerifiedEpochMs", config.lastVerifiedEpochMs)
            config.capabilities?.let { cap ->
                put("capabilities", JSONObject().apply {
                    put("makeAndModel", cap.makeAndModel)
                    put("printerState", cap.printerState.name)
                    put("stateReasons", JSONArray(cap.stateReasons))
                    put("supportedDocumentFormats", JSONArray(cap.supportedDocumentFormats))
                    put("colorSupported", cap.colorSupported)
                    put("duplexSupported", cap.duplexSupported)
                    put("supportedMedia", JSONArray(cap.supportedMedia))
                    put("supportedQualities", JSONArray(cap.supportedQualities.map { it.name }))
                    put("verifiedViaIpp", cap.verifiedViaIpp)
                })
            }
        }
        return obj.toString()
    }

    private fun deserializePrinter(raw: String): SavedPrinterConfig? = runCatching {
        val obj = JSONObject(raw)
        val capObj = obj.optJSONObject("capabilities")
        val capabilities = capObj?.let { c ->
            PrinterCapabilities(
                makeAndModel = c.optString("makeAndModel", "Network Printer"),
                printerState = runCatching {
                    PrinterState.valueOf(c.optString("printerState", PrinterState.UNKNOWN.name))
                }.getOrDefault(PrinterState.UNKNOWN),
                stateReasons = c.optJSONArray("stateReasons").toStringList(),
                supportedDocumentFormats = c.optJSONArray("supportedDocumentFormats").toStringList(),
                colorSupported = c.optBoolean("colorSupported", true),
                duplexSupported = c.optBoolean("duplexSupported", false),
                supportedMedia = c.optJSONArray("supportedMedia").toStringList(),
                supportedQualities = c.optJSONArray("supportedQualities").toStringList().mapNotNull {
                    runCatching { PrintQualityOption.valueOf(it) }.getOrNull()
                }.ifEmpty { listOf(PrintQualityOption.NORMAL) },
                verifiedViaIpp = c.optBoolean("verifiedViaIpp", false)
            )
        }
        SavedPrinterConfig(
            name = obj.optString("name", "Brother DCP-T535"),
            host = obj.getString("host"),
            port = obj.optInt("port", 631),
            resourcePath = obj.optString("resourcePath", "/ipp/print"),
            autoReconnect = obj.optBoolean("autoReconnect", true),
            lastVerifiedEpochMs = obj.optLong("lastVerifiedEpochMs", 0L),
            capabilities = capabilities
        )
    }.getOrNull()

    private fun serializeRecentPrints(list: List<RecentPrintJob>): String {
        val arr = JSONArray()
        list.forEach { job ->
            arr.put(JSONObject().apply {
                put("id", job.id)
                put("title", job.title)
                put("jobType", job.jobType)
                put("timestampMs", job.timestampMs)
                put("pagesSummary", job.pagesSummary)
                put("copies", job.copies)
                put("printerName", job.printerName)
                put("method", job.method)
                put("status", job.status)
            })
        }
        return arr.toString()
    }

    private fun deserializeRecentPrints(raw: String): List<RecentPrintJob> = runCatching {
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                add(
                    RecentPrintJob(
                        id = o.optString("id"),
                        title = o.optString("title"),
                        jobType = o.optString("jobType"),
                        timestampMs = o.optLong("timestampMs"),
                        pagesSummary = o.optString("pagesSummary"),
                        copies = o.optInt("copies", 1),
                        printerName = o.optString("printerName"),
                        method = o.optString("method"),
                        status = o.optString("status")
                    )
                )
            }
        }
    }.getOrDefault(emptyList())

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        return buildList {
            for (i in 0 until length()) {
                add(optString(i))
            }
        }
    }
}
