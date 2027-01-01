package com.brothersmartprint.app

import com.brothersmartprint.app.model.PrinterState
import com.brothersmartprint.app.network.IppClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.charset.StandardCharsets

class IppClientTest {

    @Test
    fun encodesGetPrinterAttributesHeaderCorrectly() {
        val bytes = IppClient.buildGetPrinterAttributesRequest("ipp://192.168.1.50:631/ipp/print", 42)
        assertEquals(1, bytes[0].toInt())
        assertEquals(1, bytes[1].toInt())
        assertEquals(0x00, bytes[2].toInt())
        assertEquals(0x0B, bytes[3].toInt())
        assertEquals(0x03, bytes.last().toInt())
    }

    @Test
    fun parsesBrotherRasterOnlyIppCapabilitiesWithoutAssumingPdfSupport() {
        val response = buildMockIppResponse(
            model = "Brother DCP-T535",
            state = 3,
            color = true,
            formats = listOf("image/pwg-raster", "image/urf")
        )
        val parsed = IppClient.parseIppResponse(response)
        assertEquals(0, parsed.statusCode)

        val caps = IppClient.buildCapabilitiesFromAttributes(parsed.attributes)
        assertEquals("Brother DCP-T535", caps.makeAndModel)
        assertEquals(PrinterState.IDLE, caps.printerState)
        assertTrue(caps.colorSupported)
        assertTrue(caps.supportsRasterIpp)
        assertFalse(caps.supportsDirectPdfIpp)
        assertTrue(caps.verifiedViaIpp)
    }

    @Test
    fun detectsDirectPdfCapabilityWhenPrinterAdvertisesIt() {
        val response = buildMockIppResponse(
            model = "Brother DCP-T535",
            state = 3,
            color = true,
            formats = listOf("application/pdf", "image/urf")
        )
        val parsed = IppClient.parseIppResponse(response)
        val caps = IppClient.buildCapabilitiesFromAttributes(parsed.attributes)
        assertTrue(caps.supportsDirectPdfIpp)
    }

    private fun buildMockIppResponse(
        model: String,
        state: Int,
        color: Boolean,
        formats: List<String>
    ): ByteArray {
        val baos = ByteArrayOutputStream()
        val out = DataOutputStream(baos)
        out.writeByte(1)
        out.writeByte(1)
        out.writeShort(0x0000) // successful-ok
        out.writeInt(1)

        out.writeByte(0x04) // printer-attributes-tag
        writeStr(out, 0x41, "printer-make-and-model", model)

        out.writeByte(0x23) // enum
        val stateName = "printer-state".toByteArray(StandardCharsets.UTF_8)
        out.writeShort(stateName.size)
        out.write(stateName)
        out.writeShort(4)
        out.writeInt(state)

        out.writeByte(0x22) // boolean
        val colorName = "color-supported".toByteArray(StandardCharsets.UTF_8)
        out.writeShort(colorName.size)
        out.write(colorName)
        out.writeShort(1)
        out.writeByte(if (color) 1 else 0)

        formats.forEachIndexed { idx, fmt ->
            writeStr(out, 0x49, if (idx == 0) "document-format-supported" else "", fmt)
        }

        out.writeByte(0x03) // end-of-attributes
        out.flush()
        return baos.toByteArray()
    }

    private fun writeStr(out: DataOutputStream, tag: Int, name: String, value: String) {
        val n = name.toByteArray(StandardCharsets.UTF_8)
        val v = value.toByteArray(StandardCharsets.UTF_8)
        out.writeByte(tag)
        out.writeShort(n.size)
        out.write(n)
        out.writeShort(v.size)
        out.write(v)
    }
}
