package com.muratgul.xt5tether.ptp

import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

private class FakePtpIpTransport : PtpIpTransport {
    private val cmdIn = ByteArrayOutputStream()
    private val evtIn = ByteArrayOutputStream()
    private var cmdReadOffset = 0
    private var evtReadOffset = 0
    val writtenCommands = mutableListOf<ByteArray>()
    val writtenEvents = mutableListOf<ByteArray>()

    fun enqueueRawCommandBytes(bytes: ByteArray) {
        cmdIn.write(bytes)
    }

    fun enqueueCommandPacket(type: Int, payload: ByteArray = ByteArray(0)) {
        cmdIn.write(PtpIpCodec.frame(type, payload))
    }

    fun enqueueEventPacket(type: Int, payload: ByteArray = ByteArray(0)) {
        evtIn.write(PtpIpCodec.frame(type, payload))
    }

    override suspend fun connect(host: String, port: Int, timeoutMs: Int) = Unit

    override suspend fun writeCommand(bytes: ByteArray, timeoutMs: Int) {
        writtenCommands += bytes
    }

    override suspend fun readCommandExact(length: Int, timeoutMs: Int): ByteArray {
        val all = cmdIn.toByteArray()
        require(cmdReadOffset + length <= all.size) { "Not enough command bytes" }
        val slice = all.copyOfRange(cmdReadOffset, cmdReadOffset + length)
        cmdReadOffset += length
        return slice
    }

    override suspend fun writeEvent(bytes: ByteArray, timeoutMs: Int) {
        writtenEvents += bytes
    }

    override suspend fun readEventExact(length: Int, timeoutMs: Int): ByteArray {
        val all = evtIn.toByteArray()
        require(evtReadOffset + length <= all.size) { "Not enough event bytes" }
        val slice = all.copyOfRange(evtReadOffset, evtReadOffset + length)
        evtReadOffset += length
        return slice
    }

    override fun close() = Unit
}

class PtpIpSessionTest {
    @Test
    fun `connectAndInit performs command and event handshake`() = runTest {
        val transport = FakePtpIpTransport()
        val ackPayload = ByteArrayOutputStream().apply {
            write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(42).array())
            write(ByteArray(16) { it.toByte() }) // camera GUID
            write("FUJIFILM X-T5".toByteArray(Charsets.UTF_16LE))
            write(byteArrayOf(0, 0))
            write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(PtpIpConstants.PROTOCOL_VERSION).array())
        }.toByteArray()

        transport.enqueueCommandPacket(PtpIpConstants.PKT_INIT_COMMAND_ACK, ackPayload)
        transport.enqueueEventPacket(PtpIpConstants.PKT_INIT_EVENT_ACK)

        val session = PtpIpSession(transport)
        val result = session.connectAndInit("192.168.0.1")

        assertEquals(42L, result.connectionNumber)
        assertEquals("FUJIFILM X-T5", result.cameraName)
        assertEquals(1, transport.writtenCommands.size)
        assertEquals(1, transport.writtenEvents.size)
        assertTrue(result.trace.isNotEmpty())
    }

    @Test
    fun `transact reassembles START_DATA DATA END_DATA and CMD_RESPONSE`() = runTest {
        val transport = FakePtpIpTransport()
        val session = PtpIpSession(transport)

        val payload = byteArrayOf(1, 2, 3, 4, 5, 6)
        val startPayload = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(1)
            .putLong(payload.size.toLong())
            .array()
        val dataPayload = ByteBuffer.allocate(4 + 3).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(1)
            .put(payload, 0, 3)
            .array()
        val endPayload = ByteBuffer.allocate(4 + 3).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(1)
            .put(payload, 3, 3)
            .array()
        val respPayload = ByteBuffer.allocate(6).order(ByteOrder.LITTLE_ENDIAN)
            .putShort(PtpConstants.RESP_OK.toShort())
            .putInt(1)
            .array()

        transport.enqueueCommandPacket(PtpIpConstants.PKT_START_DATA, startPayload)
        transport.enqueueCommandPacket(PtpIpConstants.PKT_DATA, dataPayload)
        transport.enqueueCommandPacket(PtpIpConstants.PKT_END_DATA, endPayload)
        transport.enqueueCommandPacket(PtpIpConstants.PKT_CMD_RESPONSE, respPayload)

        val resp = session.transact(PtpConstants.OP_GET_DEVICE_INFO)
        assertTrue(resp.isOk)
        assertArrayEquals(payload, resp.data)
    }

    @Test
    fun `connectAndInit throws PtpIpException on INIT_FAIL`() = runTest {
        val transport = FakePtpIpTransport()
        val failPayload = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(1).array()
        transport.enqueueCommandPacket(PtpIpConstants.PKT_INIT_FAIL, failPayload)

        val session = PtpIpSession(transport)
        var threw = false
        try {
            session.connectAndInit("192.168.0.1")
        } catch (_: PtpIpException) {
            threw = true
        }
        assertTrue(threw)
    }

    @Test
    fun `oversized PTP-IP packet length is rejected without OOM`() = runTest {
        val transport = FakePtpIpTransport()
        // Raw header claiming > MAX_PACKET_BYTES
        val badHeader = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(PtpIpSession.MAX_PACKET_BYTES + 4096)
            .putInt(PtpIpConstants.PKT_DATA)
            .array()
        // Inject raw bytes directly via custom transport
        val raw = object : PtpIpTransport {
            override suspend fun connect(host: String, port: Int, timeoutMs: Int) = Unit
            override suspend fun writeCommand(bytes: ByteArray, timeoutMs: Int) = Unit
            override suspend fun readCommandExact(length: Int, timeoutMs: Int): ByteArray = badHeader.copyOf(length)
            override suspend fun writeEvent(bytes: ByteArray, timeoutMs: Int) = Unit
            override suspend fun readEventExact(length: Int, timeoutMs: Int): ByteArray = ByteArray(length)
            override fun close() = Unit
        }
        val session = PtpIpSession(raw)
        var threw = false
        try {
            session.transact(PtpConstants.OP_GET_DEVICE_INFO)
        } catch (_: IllegalArgumentException) {
            threw = true
        }
        assertTrue(threw)
    }

    @Test
    fun `mismatched transactionId in CMD_RESPONSE throws PtpIpException`() = runTest {
        val transport = FakePtpIpTransport()
        val respPayload = ByteBuffer.allocate(6).order(ByteOrder.LITTLE_ENDIAN)
            .putShort(PtpConstants.RESP_OK.toShort())
            .putInt(777) // expected 1
            .array()
        transport.enqueueCommandPacket(PtpIpConstants.PKT_CMD_RESPONSE, respPayload)

        val session = PtpIpSession(transport)
        var threw = false
        try {
            session.openSession()
        } catch (e: PtpIpException) {
            threw = e.message.orEmpty().contains("transaction ID")
        }
        assertTrue(threw)
    }

    @Test
    fun `START_DATA length mismatch throws PtpIpException`() = runTest {
        val transport = FakePtpIpTransport()
        val startPayload = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(1)
            .putLong(100L) // claims 100 bytes
            .array()
        val endPayload = ByteBuffer.allocate(4 + 3).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(1)
            .put(byteArrayOf(1, 2, 3)) // only 3 bytes
            .array()
        transport.enqueueCommandPacket(PtpIpConstants.PKT_START_DATA, startPayload)
        transport.enqueueCommandPacket(PtpIpConstants.PKT_END_DATA, endPayload)

        val session = PtpIpSession(transport)
        var threw = false
        try {
            session.transact(PtpConstants.OP_GET_DEVICE_INFO)
        } catch (e: PtpIpException) {
            threw = e.message.orEmpty().contains("boyutu uyuşmazlığı")
        }
        assertTrue(threw)
    }

    @Test
    fun `connectAndInitFujiPcss retries 0x2019 busy and uses USB-style PTP containers`() = runTest {
        val transport = FakePtpIpTransport()
        val busyPayload = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(PtpConstants.RESP_DEVICE_BUSY)
            .array()
        transport.enqueueCommandPacket(PtpIpConstants.PKT_INIT_FAIL, busyPayload)

        // 60-byte Fujifilm PCSS ACK body (connNum=0, 16B GUID, "X-T5" UTF-16LE zero-padded to 60B)
        val fujiAck = ByteArray(60)
        "X-T5".forEachIndexed { idx, ch ->
            fujiAck[20 + idx * 2] = ch.code.toByte()
        }
        transport.enqueueCommandPacket(PtpIpConstants.PKT_INIT_COMMAND_ACK, fujiAck)

        // Enqueue 12-byte USB-style PTP Data + Response containers for GetDeviceInfo
        val dataPayload = byteArrayOf(0x0A, 0x0B, 0x0C)
        transport.enqueueRawCommandBytes(
            PtpPacket.encodeData(PtpConstants.OP_GET_DEVICE_INFO, 1L, dataPayload)
        )
        val respContainer = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(12)
            .putShort(PtpConstants.CONTAINER_RESPONSE.toShort())
            .putShort(PtpConstants.RESP_OK.toShort())
            .putInt(1)
            .array()
        transport.enqueueRawCommandBytes(respContainer)

        val session = PtpIpSession(transport)
        val handshake = session.connectAndInitFujiPcss(
            host = "192.168.1.175",
            port = PtpIpConstants.DEFAULT_PORT,
            localIpv4 = byteArrayOf(192.toByte(), 168.toByte(), 1, 210.toByte()),
            clientName = "FujiDeck"
        )

        assertEquals("X-T5", handshake.cameraName)
        assertEquals(0L, handshake.connectionNumber)
        assertEquals(2, transport.writtenCommands.size)
        assertEquals(PtpIpConstants.FUJI_PCSS_INIT_PACKET_SIZE, transport.writtenCommands[0].size)
        assertEquals(0, transport.writtenEvents.size)

        val resp = session.transact(PtpConstants.OP_GET_DEVICE_INFO)
        assertTrue(resp.isOk)
        assertArrayEquals(dataPayload, resp.data)
    }
}
