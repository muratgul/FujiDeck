package com.muratgul.xt5tether.ptp

import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class FujiCameraControllerTest {

    private fun buildUint16EnumPropDesc(
        propCode: Int,
        current: Int,
        allowed: List<Int>,
        writable: Boolean = true
    ): ByteArray {
        val out = ByteArrayOutputStream()
        fun u16(v: Int) = out.write(ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN).putShort(v.toShort()).array())
        u16(propCode)
        u16(DevicePropDesc.TYPE_UINT16)
        out.write(if (writable) 1 else 0)
        u16(allowed.first())
        u16(current)
        out.write(DevicePropDesc.FORM_ENUM)
        u16(allowed.size)
        allowed.forEach { u16(it) }
        return out.toByteArray()
    }

    @Test
    fun `DevicePropDesc parses UINT16 enum form and encodes values`() {
        val raw = buildUint16EnumPropDesc(
            propCode = PtpConstants.PROP_FILM_SIMULATION,
            current = 0x000B,
            allowed = listOf(0x0001, 0x000B, 0x000E, 0x0011)
        )
        val desc = DevicePropDesc.parse(raw)
        assertEquals(PtpConstants.PROP_FILM_SIMULATION, desc.propCode)
        assertEquals(DevicePropDesc.TYPE_UINT16, desc.dataType)
        assertTrue(desc.isWritable)
        assertEquals(0x000BL, desc.currentValue)
        assertEquals(listOf(1L, 11L, 14L, 17L), desc.allowedValues)

        val encoded = DevicePropDesc.encodeValue(DevicePropDesc.TYPE_UINT16, 0x0011L)
        assertEquals(2, encoded.size)
        assertEquals(0x11, encoded[0].toInt() and 0xFF)
    }

    @Test
    fun `formatters produce expected photography labels`() {
        assertEquals("f/2.8", FujiCameraController.formatAperture(280L))
        assertEquals("1/500s", FujiCameraController.formatShutter(20L, PtpConstants.PROP_EXPOSURE_TIME))
        assertEquals("1/500s", FujiCameraController.formatShutter(2000L, PtpConstants.PROP_FUJI_EXPOSURE_TIME))
        assertEquals("2.0s", FujiCameraController.formatShutter(20_000L, PtpConstants.PROP_EXPOSURE_TIME))
        assertEquals("+0.7 EV", FujiCameraController.formatEv(667L))
        assertEquals("-0.3 EV", FujiCameraController.formatEv(-333L))
        assertEquals("CLASSIC CHROME", FujiCameraController.formatFilmSimulation(0x000BL))
        assertEquals("REALA ACE", FujiCameraController.formatFilmSimulation(0x0011L))
        assertEquals("AUTO (1600)", FujiCameraController.formatIso(0x80000000L or 1600L))
    }

    @Test
    fun `StorageInfo parses free space and remaining shots`() {
        val buf = ByteBuffer.allocate(26).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(3) // removable RAM
        buf.putShort(2) // DCF
        buf.putShort(0) // RW
        buf.putLong(64L * 1024L * 1024L * 1024L)
        buf.putLong(32L * 1024L * 1024L * 1024L)
        buf.putInt(1420)
        val info = StorageInfo.parse(buf.array())
        assertEquals(1420L, info.freeSpaceInImages)
        assertEquals(32L * 1024L * 1024L * 1024L, info.freeSpaceBytes)
    }
}
