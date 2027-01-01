package com.muratgul.xt5tether.ptp

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Low-level little-endian PTP container encoder and decoder.
 */
data class PtpContainer(
    val type: Int,
    val code: Int,
    val transactionId: Long,
    val payload: ByteArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PtpContainer) return false
        return type == other.type &&
            code == other.code &&
            transactionId == other.transactionId &&
            payload.contentEquals(other.payload)
    }

    override fun hashCode(): Int {
        var result = type
        result = 31 * result + code
        result = 31 * result + transactionId.hashCode()
        result = 31 * result + payload.contentHashCode()
        return result
    }
}

object PtpPacket {
    fun encodeCommand(
        opCode: Int,
        transactionId: Long,
        params: List<Long> = emptyList()
    ): ByteArray {
        val totalLen = PtpConstants.HEADER_SIZE + params.size * 4
        val buf = ByteBuffer.allocate(totalLen).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(totalLen)
        buf.putShort(PtpConstants.CONTAINER_COMMAND.toShort())
        buf.putShort(opCode.toShort())
        buf.putInt(transactionId.toInt())
        for (p in params) {
            buf.putInt(p.toInt())
        }
        return buf.array()
    }

    fun encodeData(
        opCode: Int,
        transactionId: Long,
        data: ByteArray
    ): ByteArray {
        val totalLen = PtpConstants.HEADER_SIZE + data.size
        val buf = ByteBuffer.allocate(totalLen).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(totalLen)
        buf.putShort(PtpConstants.CONTAINER_DATA.toShort())
        buf.putShort(opCode.toShort())
        buf.putInt(transactionId.toInt())
        buf.put(data)
        return buf.array()
    }

    fun decodeHeaderLength(bytes: ByteArray): Int {
        require(bytes.size >= 4) { "Need at least 4 bytes to read PTP container length" }
        val buf = ByteBuffer.wrap(bytes, 0, 4).order(ByteOrder.LITTLE_ENDIAN)
        return buf.int
    }

    fun decode(bytes: ByteArray): PtpContainer {
        require(bytes.size >= PtpConstants.HEADER_SIZE) {
            "PTP container too short: ${bytes.size} bytes"
        }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val totalLen = buf.int
        val type = buf.short.toInt() and 0xFFFF
        val code = buf.short.toInt() and 0xFFFF
        val txId = buf.int.toLong() and 0xFFFFFFFFL

        require(totalLen >= PtpConstants.HEADER_SIZE && totalLen <= bytes.size) {
            "Invalid PTP container length $totalLen for buffer size ${bytes.size}"
        }
        val payloadLen = totalLen - PtpConstants.HEADER_SIZE
        val payload = ByteArray(payloadLen)
        buf.get(payload)
        return PtpContainer(type = type, code = code, transactionId = txId, payload = payload)
    }

    fun decodeUint32Params(payload: ByteArray): List<Long> {
        val count = payload.size / 4
        val buf = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN)
        return List(count) { buf.int.toLong() and 0xFFFFFFFFL }
    }
}

/**
 * Sequential little-endian reader for PTP datasets (DeviceInfo, ObjectInfo, etc.).
 */
class PtpByteReader(private val data: ByteArray) {
    private var offset = 0

    val remaining: Int get() = data.size - offset

    fun readUint8(): Int {
        checkRemaining(1)
        return data[offset++].toInt() and 0xFF
    }

    fun readUint16(): Int {
        checkRemaining(2)
        val v = ((data[offset].toInt() and 0xFF)) or ((data[offset + 1].toInt() and 0xFF) shl 8)
        offset += 2
        return v
    }

    fun readUint32(): Long {
        checkRemaining(4)
        val b0 = data[offset].toLong() and 0xFFL
        val b1 = (data[offset + 1].toLong() and 0xFFL) shl 8
        val b2 = (data[offset + 2].toLong() and 0xFFL) shl 16
        val b3 = (data[offset + 3].toLong() and 0xFFL) shl 24
        offset += 4
        return b0 or b1 or b2 or b3
    }

    fun readUint16Array(): List<Int> {
        val count = readUint32().toInt()
        require(count >= 0 && remaining >= count * 2) {
            "Invalid uint16 array count=$count, remaining=$remaining"
        }
        return List(count) { readUint16() }
    }

    fun readUint32Array(): List<Long> {
        val count = readUint32().toInt()
        require(count >= 0 && remaining >= count * 4) {
            "Invalid uint32 array count=$count, remaining=$remaining"
        }
        return List(count) { readUint32() }
    }

    fun readPtpString(): String {
        val numChars = readUint8()
        if (numChars == 0) return ""
        checkRemaining(numChars * 2)
        val sb = StringBuilder(numChars)
        for (i in 0 until numChars) {
            val ch = readUint16()
            if (ch != 0) sb.append(ch.toChar())
        }
        return sb.toString()
    }

    private fun checkRemaining(needed: Int) {
        require(remaining >= needed) {
            "Unexpected end of PTP dataset: needed $needed bytes, remaining $remaining at offset $offset"
        }
    }
}
