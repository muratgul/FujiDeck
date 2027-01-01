package com.muratgul.xt5tether.ptp

import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PtpSessionTest {

    @Test
    fun `discovery succeeds even with small chunked USB reads`() = runTest {
        val transport = FakePtpTransport(maxReadChunkSize = 16)
        val session = PtpSession(transport)
        val fuji = FujiSession(session)

        val result = fuji.discover(
            usbVendorId = PtpConstants.FUJI_VENDOR_ID,
            usbProductId = PtpConstants.FUJI_XT5_PRODUCT_ID,
            usbDeviceName = "/dev/bus/usb/001/002",
            timestampIso = "2026-12-30T12:00:00Z"
        )

        assertEquals("FUJIFILM", result.deviceInfo.manufacturer)
        assertEquals("X-T5", result.deviceInfo.model)
        assertEquals("XT5-FAKE-001", result.deviceInfo.serialNumber)
        assertTrue(result.deviceInfo.supportsOperation(PtpConstants.OP_INITIATE_OPEN_CAPTURE))
        assertEquals(listOf(PtpConstants.FUJI_STILL_STORE, PtpConstants.FUJI_LIVE_STORE), result.storageIds)

        val report = result.formatReport()
        assertTrue(report.contains("0x04CB"))
        assertTrue(report.contains("0x02FC"))
        assertTrue(report.contains("0xD207"))
        assertTrue(report.contains("0xD212"))
    }

    @Test
    fun `non-OK response throws PtpException with code`() = runTest {
        val transport = FakePtpTransport()
        transport.overrideResponseCode = PtpConstants.RESP_DEVICE_BUSY
        val session = PtpSession(transport)

        var thrown: PtpException? = null
        try {
            session.openSession()
        } catch (e: PtpException) {
            thrown = e
        }
        assertEquals(PtpConstants.RESP_DEVICE_BUSY, thrown?.responseCode)
    }
}
