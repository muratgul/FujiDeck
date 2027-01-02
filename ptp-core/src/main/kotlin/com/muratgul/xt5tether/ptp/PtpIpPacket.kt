package com.muratgul.xt5tether.ptp

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID

/**
 * ISO 15740 / CIPA DC-005 PTP/IP packet constants and codec.
 */
object PtpIpConstants {
    const val DEFAULT_PORT = 15740
    const val FUJI_PCSS_UDP_DISCOVERY_PORT = 51562
    const val FUJI_PCSS_TCP_NOTIFY_PORT = 51560
    const val PROTOCOL_VERSION = 0x00010000
    const val FUJI_PCSS_INIT_PACKET_SIZE = 0x52 // 82 bytes

    val FUJI_PCSS_CLIENT_GUID: ByteArray = byteArrayOf(
        0xF2.toByte(), 0xE4.toByte(), 0x53.toByte(), 0x8F.toByte(),
        0xAD.toByte(), 0xA5.toByte(), 0x48.toByte(), 0x5D.toByte(),
        0x87.toByte(), 0xB2.toByte(), 0x7F.toByte(), 0x0B.toByte(),
        0xD3.toByte(), 0xD5.toByte(), 0xDE.toByte(), 0xD0.toByte()
    )

    const val PKT_INIT_COMMAND_REQUEST = 0x0001
    const val PKT_INIT_COMMAND_ACK = 0x0002
    const val PKT_INIT_EVENT_REQUEST = 0x0003
    const val PKT_INIT_EVENT_ACK = 0x0004
    const val PKT_INIT_FAIL = 0x0005
    const val PKT_CMD_REQUEST = 0x0006
    const val PKT_CMD_RESPONSE = 0x0007
    const val PKT_EVENT = 0x0008
    const val PKT_START_DATA = 0x0009
    const val PKT_DATA = 0x000A
    const val PKT_CANCEL = 0x000B
    const val PKT_END_DATA = 0x000C
    const val PKT_PROBE_REQUEST = 0x000D
    const val PKT_PROBE_RESPONSE = 0x000E

    const val DATA_PHASE_NONE_OR_READ = 1
    const val DATA_PHASE_SEND = 2

    fun packetTypeName(type: Int): String = when (type) {
        PKT_INIT_COMMAND_REQUEST -> "INIT_COMMAND_REQUEST"
        PKT_INIT_COMMAND_ACK -> "INIT_COMMAND_ACK"
        PKT_INIT_EVENT_REQUEST -> "INIT_EVENT_REQUEST"
        PKT_INIT_EVENT_ACK -> "INIT_EVENT_ACK"
        PKT_INIT_FAIL -> "INIT_FAIL"
        PKT_CMD_REQUEST -> "CMD_REQUEST"
        PKT_CMD_RESPONSE -> "CMD_RESPONSE"
        PKT_EVENT -> "EVENT"
        PKT_START_DATA -> "START_DATA"
        PKT_DATA -> "DATA"
        PKT_CANCEL -> "CANCEL"
        PKT_END_DATA -> "END_DATA"
        PKT_PROBE_REQUEST -> "PROBE_REQUEST"
        PKT_PROBE_RESPONSE -> "PROBE_RESPONSE"
        else -> "UNKNOWN(0x${type.toString(16)})"
    }
}

data class PtpIpPacket(
    val type: Int,
    val payload: ByteArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PtpIpPacket) return false
        return type == other.type && payload.contentEquals(other.payload)
    }

    override fun hashCode(): Int = 31 * type + payload.contentHashCode()
}

data class PtpIpInitCommandAck(
    val connectionNumber: Long,
    val cameraGuidHex: String,
    val cameraName: String,
    val protocolVersion: Int
)

object PtpIpCodec {
    fun frame(type: Int, payload: ByteArray = ByteArray(0)): ByteArray {
        val totalLen = 8 + payload.size
        val buf = ByteBuffer.allocate(totalLen).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(totalLen)
        buf.putInt(type)
        buf.put(payload)
        return buf.array()
    }

    fun encodeInitCommandRequest(
        guid: UUID = UUID.randomUUID(),
        clientName: String = "FujiDeck",
        protocolVersion: Int = PtpIpConstants.PROTOCOL_VERSION
    ): ByteArray {
        val out = ByteArrayOutputStream()
        val guidBuf = ByteBuffer.allocate(16).order(ByteOrder.BIG_ENDIAN)
        guidBuf.putLong(guid.mostSignificantBits)
        guidBuf.putLong(guid.leastSignificantBits)
        out.write(guidBuf.array())

        // Null-terminated UTF-16LE friendly name
        out.write(clientName.toByteArray(Charsets.UTF_16LE))
        out.write(0)
        out.write(0)

        val verBuf = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
        verBuf.putInt(protocolVersion)
        out.write(verBuf.array())

        return frame(PtpIpConstants.PKT_INIT_COMMAND_REQUEST, out.toByteArray())
    }

    /**
     * Fujifilm PCSS (Wireless Tether Shooting Fixed) 82-byte (0x52) INIT_COMMAND_REQUEST:
     * [0x00..0x03] totalLen = 0x52 (LE)
     * [0x04..0x07] type = 0x01 (INIT_COMMAND_REQUEST, LE)
     * [0x08..0x17] 16-byte Fujifilm PCSS client GUID
     * [0x18..0x1B] 4-byte client local IPv4 address
     * [0x1C..0x51] UTF-16LE client name (max 26 chars, zero-padded to 54 bytes)
     */
    fun encodeFujiPcssInitCommandRequest(
        localIpv4: ByteArray,
        clientName: String = "FujiDeck"
    ): ByteArray {
        require(localIpv4.size == 4) { "localIpv4 must be 4 bytes" }
        val pkt = ByteArray(PtpIpConstants.FUJI_PCSS_INIT_PACKET_SIZE)
        val buf = ByteBuffer.wrap(pkt).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(PtpIpConstants.FUJI_PCSS_INIT_PACKET_SIZE)
        buf.putInt(PtpIpConstants.PKT_INIT_COMMAND_REQUEST)
        buf.put(PtpIpConstants.FUJI_PCSS_CLIENT_GUID)
        buf.put(localIpv4)
        val maxChars = clientName.length.coerceAtMost(26)
        for (i in 0 until maxChars) {
            val ch = clientName[i].code
            pkt[0x1C + i * 2] = (ch and 0xFF).toByte()
            pkt[0x1C + i * 2 + 1] = ((ch ushr 8) and 0xFF).toByte()
        }
        return pkt
    }

    fun decodeInitCommandAck(payload: ByteArray): PtpIpInitCommandAck {
        require(payload.size >= 20) { "INIT_COMMAND_ACK payload too short: ${payload.size}" }
        val buf = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN)
        val connNumber = buf.int.toLong() and 0xFFFFFFFFL
        val guidBytes = ByteArray(16)
        buf.get(guidBytes)
        val guidHex = guidBytes.joinToString("") { "%02X".format(it) }

        // Fujifilm PCSS ACK (60B body) has UTF-16LE camera name zero-padded to the end (no trailing version),
        // while standard ISO 15740 ACK has a trailing uint32 protocolVersion.
        val isFujiPcssAck = payload.size == 60 &&
            payload[payload.size - 1] == 0.toByte() &&
            payload[payload.size - 2] == 0.toByte() &&
            payload[payload.size - 3] == 0.toByte() &&
            payload[payload.size - 4] == 0.toByte()
        val nameEnd = if (isFujiPcssAck) payload.size else (payload.size - 4).coerceAtLeast(20)
        val rawName = if (nameEnd > 20) payload.copyOfRange(20, nameEnd) else ByteArray(0)
        val cameraName = decodeNullTerminatedUtf16Le(rawName)
        val version = if (!isFujiPcssAck && payload.size >= 24) {
            ByteBuffer.wrap(payload, payload.size - 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
        } else {
            0
        }
        return PtpIpInitCommandAck(
            connectionNumber = connNumber,
            cameraGuidHex = guidHex,
            cameraName = cameraName,
            protocolVersion = version
        )
    }

    fun encodeInitEventRequest(connectionNumber: Long): ByteArray {
        val buf = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(connectionNumber.toInt())
        return frame(PtpIpConstants.PKT_INIT_EVENT_REQUEST, buf.array())
    }

    fun encodeCmdRequest(
        opCode: Int,
        transactionId: Long,
        params: List<Long> = emptyList(),
        hasOutgoingData: Boolean = false
    ): ByteArray {
        require(params.size <= 5) { "PTP/IP supports at most 5 parameters" }
        val buf = ByteBuffer.allocate(10 + params.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(if (hasOutgoingData) PtpIpConstants.DATA_PHASE_SEND else PtpIpConstants.DATA_PHASE_NONE_OR_READ)
        buf.putShort((opCode and 0xFFFF).toShort())
        buf.putInt(transactionId.toInt())
        params.forEach { buf.putInt(it.toInt()) }
        return frame(PtpIpConstants.PKT_CMD_REQUEST, buf.array())
    }

    fun encodeStartData(transactionId: Long, totalBytes: Long): ByteArray {
        val buf = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(transactionId.toInt())
        buf.putLong(totalBytes)
        return frame(PtpIpConstants.PKT_START_DATA, buf.array())
    }

    fun encodeEndData(transactionId: Long, data: ByteArray = ByteArray(0)): ByteArray {
        val buf = ByteBuffer.allocate(4 + data.size).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(transactionId.toInt())
        buf.put(data)
        return frame(PtpIpConstants.PKT_END_DATA, buf.array())
    }

    fun decodeCmdResponse(payload: ByteArray, data: ByteArray?): PtpResponse {
        require(payload.size >= 6) { "CMD_RESPONSE payload too short: ${payload.size}" }
        val buf = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN)
        val code = buf.short.toInt() and 0xFFFF
        val txId = buf.int.toLong() and 0xFFFFFFFFL
        val params = mutableListOf<Long>()
        while (buf.remaining() >= 4) {
            params.add(buf.int.toLong() and 0xFFFFFFFFL)
        }
        return PtpResponse(code = code, transactionId = txId, params = params, data = data)
    }

    private fun decodeNullTerminatedUtf16Le(bytes: ByteArray): String {
        if (bytes.size < 2) return ""
        var end = bytes.size - (bytes.size % 2)
        var i = 0
        while (i + 1 < end) {
            if (bytes[i] == 0.toByte() && bytes[i + 1] == 0.toByte()) {
                end = i
                break
            }
            i += 2
        }
        return if (end <= 0) "" else String(bytes, 0, end, Charsets.UTF_16LE)
    }
}
