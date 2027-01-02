package com.muratgul.xt5tether.ptp

import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.ArrayDeque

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

    @Test
    fun `mismatched transactionId throws PtpException`() = runTest {
        val rawTransport = object : PtpTransport {
            private val q = ArrayDeque<ByteArray>()
            override suspend fun writeBulk(data: ByteArray, timeoutMs: Int) {
                val buf = ByteBuffer.allocate(PtpConstants.HEADER_SIZE).order(ByteOrder.LITTLE_ENDIAN)
                buf.putInt(PtpConstants.HEADER_SIZE)
                buf.putShort(PtpConstants.CONTAINER_RESPONSE.toShort())
                buf.putShort(PtpConstants.RESP_OK.toShort())
                buf.putInt(999) // wrong txId (expected 1)
                q.addLast(buf.array())
            }
            override suspend fun readBulk(maxBytes: Int, timeoutMs: Int): ByteArray = q.pollFirst() ?: ByteArray(0)
            override suspend fun readInterrupt(maxBytes: Int, timeoutMs: Int): ByteArray? = null
            override fun close() {}
        }

        val session = PtpSession(rawTransport)
        var thrown: PtpException? = null
        try {
            session.openSession()
        } catch (e: PtpException) {
            thrown = e
        }
        assertTrue(thrown != null && thrown.message.orEmpty().contains("transaction ID"))
    }

    @Test
    fun `oversized container length is rejected without OOM`() = runTest {
        val rawTransport = object : PtpTransport {
            private var sent = false
            override suspend fun writeBulk(data: ByteArray, timeoutMs: Int) {}
            override suspend fun readBulk(maxBytes: Int, timeoutMs: Int): ByteArray {
                if (sent) return ByteArray(0)
                sent = true
                return ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
                    .putInt(PtpSession.MAX_CONTAINER_BYTES + 1024)
                    .array()
            }
            override suspend fun readInterrupt(maxBytes: Int, timeoutMs: Int): ByteArray? = null
            override fun close() {}
        }

        val session = PtpSession(rawTransport)
        var threw = false
        try {
            session.openSession()
        } catch (_: IllegalArgumentException) {
            threw = true
        }
        assertTrue(threw)
    }

    @Test
    fun `truncated read mid-container throws IllegalStateException and clears remainder`() = runTest {
        val rawTransport = object : PtpTransport {
            private var reads = 0
            override suspend fun writeBulk(data: ByteArray, timeoutMs: Int) {}
            override suspend fun readBulk(maxBytes: Int, timeoutMs: Int): ByteArray {
                reads++
                if (reads == 1) {
                    // Header claims 64 bytes, but stream ends after 12 bytes
                    val buf = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
                    buf.putInt(64)
                    buf.putShort(PtpConstants.CONTAINER_DATA.toShort())
                    buf.putShort(PtpConstants.OP_GET_DEVICE_INFO.toShort())
                    buf.putInt(1)
                    return buf.array()
                }
                return ByteArray(0)
            }
            override suspend fun readInterrupt(maxBytes: Int, timeoutMs: Int): ByteArray? = null
            override fun close() {}
        }

        val session = PtpSession(rawTransport)
        var threw = false
        try {
            session.getDeviceInfo()
        } catch (_: IllegalStateException) {
            threw = true
        }
        assertTrue(threw)
    }
}
