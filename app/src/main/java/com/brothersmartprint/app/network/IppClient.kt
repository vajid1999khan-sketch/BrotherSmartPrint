package com.brothersmartprint.app.network

import com.brothersmartprint.app.model.ColorModeOption
import com.brothersmartprint.app.model.PrintQualityOption
import com.brothersmartprint.app.model.PrinterCapabilities
import com.brothersmartprint.app.model.PrinterState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.nio.charset.StandardCharsets

/**
 * Pure Kotlin RFC 8010 / RFC 8011 IPP (Internet Printing Protocol) client.
 * Queries live printer attributes before making any protocol assumptions.
 */
object IppClient {

    private const val IPP_VERSION_MAJOR = 1
    private const val IPP_VERSION_MINOR = 1

    // Operations
    private const val OP_PRINT_JOB = 0x0002
    private const val OP_GET_PRINTER_ATTRIBUTES = 0x000B

    // Delimiter tags
    private const val TAG_OPERATION_ATTRIBUTES = 0x01
    private const val TAG_JOB_ATTRIBUTES = 0x02
    private const val TAG_END_OF_ATTRIBUTES = 0x03
    private const val TAG_PRINTER_ATTRIBUTES = 0x04

    // Value tags
    private const val TAG_INTEGER = 0x21
    private const val TAG_BOOLEAN = 0x22
    private const val TAG_ENUM = 0x23
    private const val TAG_TEXT_WITHOUT_LANGUAGE = 0x41
    private const val TAG_NAME_WITHOUT_LANGUAGE = 0x42
    private const val TAG_KEYWORD = 0x44
    private const val TAG_URI = 0x45
    private const val TAG_CHARSET = 0x47
    private const val TAG_NATURAL_LANGUAGE = 0x48
    private const val TAG_MIME_MEDIA_TYPE = 0x49

    private val CANDIDATE_PATHS = listOf("/ipp/print", "/ipp", "/ipp/port1")

    suspend fun checkPortReachable(host: String, port: Int, timeoutMs: Int = 2500): Boolean =
        withContext(Dispatchers.IO) {
            try {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(host.trim(), port), timeoutMs)
                    true
                }
            } catch (_: Exception) {
                false
            }
        }

    /**
     * Queries the printer over IPP Get-Printer-Attributes to verify its actual model,
     * status, color support, media, qualities, and supported document MIME types.
     */
    suspend fun probePrinter(
        host: String,
        port: Int = 631,
        resourcePath: String = "/ipp/print"
    ): Result<Pair<String, PrinterCapabilities>> = withContext(Dispatchers.IO) {
        val cleanHost = host.trim()
        if (cleanHost.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Printer IP address is required."))
        }

        val pathsToTry = buildList {
            val normalized = if (resourcePath.startsWith("/")) resourcePath else "/$resourcePath"
            add(normalized)
            for (candidate in CANDIDATE_PATHS) {
                if (candidate != normalized) add(candidate)
            }
        }

        var lastError: Throwable? = null
        for (path in pathsToTry) {
            try {
                val printerUri = "ipp://$cleanHost:$port$path"
                val requestBytes = buildGetPrinterAttributesRequest(printerUri, requestId = 1)
                val responseBytes = postIppRequest(cleanHost, port, path, requestBytes)
                val parsed = parseIppResponse(responseBytes)
                if (parsed.statusCode in 0x0000..0x0002) {
                    val capabilities = buildCapabilitiesFromAttributes(parsed.attributes)
                    return@withContext Result.success(path to capabilities)
                } else {
                    lastError = IOException(
                        "IPP returned error status 0x${parsed.statusCode.toString(16)} on $path"
                    )
                }
            } catch (e: Exception) {
                lastError = e
            }
        }

        Result.failure(
            lastError ?: IOException("Unable to reach IPP service at $cleanHost:$port.")
        )
    }

    /**
     * Sends a PDF directly via IPP Print-Job ONLY when the printer's verified
     * document-format-supported includes application/pdf.
     */
    suspend fun sendDirectPdfJob(
        host: String,
        port: Int,
        resourcePath: String,
        pdfBytes: ByteArray,
        jobName: String,
        copies: Int,
        colorMode: ColorModeOption,
        quality: PrintQualityOption
    ): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val cleanHost = host.trim()
            val normalizedPath = if (resourcePath.startsWith("/")) resourcePath else "/$resourcePath"
            val printerUri = "ipp://$cleanHost:$port$normalizedPath"
            val header = buildPrintJobRequest(
                printerUri = printerUri,
                jobName = jobName,
                copies = copies.coerceIn(1, 99),
                colorMode = colorMode,
                quality = quality,
                requestId = 2
            )
            val payload = ByteArrayOutputStream(header.size + pdfBytes.size).apply {
                write(header)
                write(pdfBytes)
            }.toByteArray()

            val responseBytes = postIppRequest(cleanHost, port, normalizedPath, payload)
            val parsed = parseIppResponse(responseBytes)
            if (parsed.statusCode in 0x0000..0x0002) {
                val jobId = parsed.attributes["job-id"]?.firstOrNull()?.toIntOrNull() ?: 0
                Result.success(jobId)
            } else {
                val statusMsg = parsed.attributes["status-message"]?.firstOrNull()
                    ?: "IPP error 0x${parsed.statusCode.toString(16)}"
                Result.failure(IOException("Printer rejected direct IPP job: $statusMsg"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun buildGetPrinterAttributesRequest(printerUri: String, requestId: Int): ByteArray {
        val baos = ByteArrayOutputStream()
        val out = DataOutputStream(baos)

        out.writeByte(IPP_VERSION_MAJOR)
        out.writeByte(IPP_VERSION_MINOR)
        out.writeShort(OP_GET_PRINTER_ATTRIBUTES)
        out.writeInt(requestId)

        out.writeByte(TAG_OPERATION_ATTRIBUTES)
        writeStringAttr(out, TAG_CHARSET, "attributes-charset", "utf-8")
        writeStringAttr(out, TAG_NATURAL_LANGUAGE, "attributes-natural-language", "en-us")
        writeStringAttr(out, TAG_URI, "printer-uri", printerUri)

        val requested = listOf(
            "printer-make-and-model",
            "printer-state",
            "printer-state-reasons",
            "document-format-supported",
            "color-supported",
            "sides-supported",
            "media-supported",
            "print-quality-supported"
        )
        requested.forEachIndexed { idx, attr ->
            val name = if (idx == 0) "requested-attributes" else ""
            writeStringAttr(out, TAG_KEYWORD, name, attr)
        }

        out.writeByte(TAG_END_OF_ATTRIBUTES)
        out.flush()
        return baos.toByteArray()
    }

    fun buildPrintJobRequest(
        printerUri: String,
        jobName: String,
        copies: Int,
        colorMode: ColorModeOption,
        quality: PrintQualityOption,
        requestId: Int
    ): ByteArray {
        val baos = ByteArrayOutputStream()
        val out = DataOutputStream(baos)

        out.writeByte(IPP_VERSION_MAJOR)
        out.writeByte(IPP_VERSION_MINOR)
        out.writeShort(OP_PRINT_JOB)
        out.writeInt(requestId)

        out.writeByte(TAG_OPERATION_ATTRIBUTES)
        writeStringAttr(out, TAG_CHARSET, "attributes-charset", "utf-8")
        writeStringAttr(out, TAG_NATURAL_LANGUAGE, "attributes-natural-language", "en-us")
        writeStringAttr(out, TAG_URI, "printer-uri", printerUri)
        writeStringAttr(out, TAG_NAME_WITHOUT_LANGUAGE, "requesting-user-name", "AndroidUser")
        writeStringAttr(out, TAG_NAME_WITHOUT_LANGUAGE, "job-name", jobName.take(120))
        writeStringAttr(out, TAG_MIME_MEDIA_TYPE, "document-format", "application/pdf")

        out.writeByte(TAG_JOB_ATTRIBUTES)
        writeIntAttr(out, TAG_INTEGER, "copies", copies)
        writeIntAttr(out, TAG_ENUM, "print-quality", quality.ippEnumValue)
        val colorKeyword = if (colorMode == ColorModeOption.COLOR) "color" else "monochrome"
        writeStringAttr(out, TAG_KEYWORD, "print-color-mode", colorKeyword)

        out.writeByte(TAG_END_OF_ATTRIBUTES)
        out.flush()
        return baos.toByteArray()
    }

    data class ParsedIppResponse(
        val statusCode: Int,
        val requestId: Int,
        val attributes: Map<String, List<String>>
    )

    fun parseIppResponse(bytes: ByteArray): ParsedIppResponse {
        if (bytes.size < 8) {
            throw IOException("Incomplete IPP response (${bytes.size} bytes).")
        }
        val input = DataInputStream(bytes.inputStream())
        input.readUnsignedByte() // major version
        input.readUnsignedByte() // minor version
        val statusCode = input.readUnsignedShort()
        val requestId = input.readInt()

        val attributes = LinkedHashMap<String, MutableList<String>>()
        var currentAttrName: String? = null

        while (input.available() > 0) {
            val tag = input.readUnsignedByte()
            if (tag == TAG_END_OF_ATTRIBUTES) {
                break
            }
            if (tag in 0x00..0x0F) {
                // Delimiter tag (operation/job/printer/unsupported attributes)
                currentAttrName = null
                continue
            }

            if (input.available() < 2) break
            val nameLen = input.readUnsignedShort()
            val nameBytes = ByteArray(nameLen)
            input.readFully(nameBytes)
            val attrName = if (nameLen > 0) {
                String(nameBytes, StandardCharsets.UTF_8).also { currentAttrName = it }
            } else {
                currentAttrName ?: continue
            }

            if (input.available() < 2) break
            val valueLen = input.readUnsignedShort()
            val valueBytes = ByteArray(valueLen)
            input.readFully(valueBytes)

            val parsedValue: String? = when (tag) {
                TAG_INTEGER, TAG_ENUM -> {
                    if (valueLen == 4) {
                        val v = ((valueBytes[0].toInt() and 0xFF) shl 24) or
                            ((valueBytes[1].toInt() and 0xFF) shl 16) or
                            ((valueBytes[2].toInt() and 0xFF) shl 8) or
                            (valueBytes[3].toInt() and 0xFF)
                        v.toString()
                    } else null
                }
                TAG_BOOLEAN -> {
                    if (valueLen == 1) (valueBytes[0].toInt() != 0).toString() else null
                }
                in 0x41..0x49 -> {
                    String(valueBytes, StandardCharsets.UTF_8)
                }
                else -> {
                    // Unsupported/compound tags skipped cleanly without crashing
                    null
                }
            }

            if (parsedValue != null) {
                attributes.getOrPut(attrName) { mutableListOf() }.add(parsedValue)
            }
        }

        return ParsedIppResponse(statusCode, requestId, attributes)
    }

    fun buildCapabilitiesFromAttributes(attrs: Map<String, List<String>>): PrinterCapabilities {
        val model = attrs["printer-make-and-model"]?.firstOrNull()?.takeIf { it.isNotBlank() }
            ?: "Network IPP Printer"
        val stateCode = attrs["printer-state"]?.firstOrNull()?.toIntOrNull() ?: -1
        val reasons = attrs["printer-state-reasons"].orEmpty().filter { it != "none" }
        val formats = attrs["document-format-supported"].orEmpty().distinct()
        val colorSupported = attrs["color-supported"]?.firstOrNull()?.toBooleanStrictOrNull() ?: true
        val sides = attrs["sides-supported"].orEmpty()
        val duplexSupported = sides.any { it.contains("two-sided", ignoreCase = true) }
        val media = attrs["media-supported"].orEmpty().distinct()
        val qualityEnums = attrs["print-quality-supported"].orEmpty().mapNotNull { it.toIntOrNull() }
        val qualities = buildList {
            if (3 in qualityEnums) add(PrintQualityOption.DRAFT)
            if (4 in qualityEnums || qualityEnums.isEmpty()) add(PrintQualityOption.NORMAL)
            if (5 in qualityEnums) add(PrintQualityOption.HIGH)
        }

        return PrinterCapabilities(
            makeAndModel = model,
            printerState = PrinterState.fromIppCode(stateCode),
            stateReasons = reasons,
            supportedDocumentFormats = formats,
            colorSupported = colorSupported,
            duplexSupported = duplexSupported,
            supportedMedia = media,
            supportedQualities = qualities,
            verifiedViaIpp = true
        )
    }

    private fun postIppRequest(host: String, port: Int, path: String, body: ByteArray): ByteArray {
        val url = URL("http://$host:$port$path")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 5000
            readTimeout = 15000
            doOutput = true
            doInput = true
            setRequestProperty("Content-Type", "application/ipp")
            setRequestProperty("Accept", "application/ipp")
            setFixedLengthStreamingMode(body.size)
        }
        return try {
            conn.outputStream.use { it.write(body) }
            val httpCode = conn.responseCode
            val stream = if (httpCode in 200..299) conn.inputStream else conn.errorStream
            if (httpCode !in 200..299) {
                throw IOException("HTTP $httpCode from http://$host:$port$path")
            }
            stream?.use { it.readBytes() } ?: ByteArray(0)
        } finally {
            conn.disconnect()
        }
    }

    private fun writeStringAttr(out: DataOutputStream, tag: Int, name: String, value: String) {
        val nameBytes = name.toByteArray(StandardCharsets.UTF_8)
        val valueBytes = value.toByteArray(StandardCharsets.UTF_8)
        out.writeByte(tag)
        out.writeShort(nameBytes.size)
        out.write(nameBytes)
        out.writeShort(valueBytes.size)
        out.write(valueBytes)
    }

    private fun writeIntAttr(out: DataOutputStream, tag: Int, name: String, value: Int) {
        val nameBytes = name.toByteArray(StandardCharsets.UTF_8)
        out.writeByte(tag)
        out.writeShort(nameBytes.size)
        out.write(nameBytes)
        out.writeShort(4)
        out.writeInt(value)
    }
}
