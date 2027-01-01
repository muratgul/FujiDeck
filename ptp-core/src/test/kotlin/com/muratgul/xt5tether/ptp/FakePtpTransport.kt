package com.muratgul.xt5tether.ptp

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.ArrayDeque

/**
 * In-memory fake PTP camera transport for unit testing [PtpSession] and [FujiSession].
 */
class FakePtpTransport(
    private val maxReadChunkSize: Int = 65536
) : PtpTransport {

    val recordedCommands = mutableListOf<PtpContainer>()
    private val responseQueue = ArrayDeque<ByteArray>()

    var deviceInfoPayload: ByteArray = buildSampleDeviceInfo()
    var storageIdsPayload: ByteArray = encodeUint32Array(listOf(PtpConstants.FUJI_STILL_STORE, PtpConstants.FUJI_LIVE_STORE))
    var propValues: MutableMap<Int, ByteArray> = mutableMapOf(
        PtpConstants.PROP_PRIORITY_MODE to byteArrayOf(0x01, 0x00),
        PtpConstants.PROP_CURRENT_STATE to byteArrayOf(0x00, 0x00),
        PtpConstants.PROP_MEDIA_RECORD to byteArrayOf(0x01, 0x00)
    )
    var overrideResponseCode: Int? = null

    override suspend fun writeBulk(data: ByteArray, timeoutMs: Int) {
        val cmd = PtpPacket.decode(data)
        if (cmd.type == PtpConstants.CONTAINER_COMMAND) {
            recordedCommands.add(cmd)
            handleCommand(cmd)
        }
    }

    override suspend fun readBulk(maxBytes: Int, timeoutMs: Int): ByteArray {
        val next = responseQueue.pollFirst() ?: return ByteArray(0)
        val limit = minOf(maxBytes, maxReadChunkSize)
        if (next.size <= limit) return next
        val head = next.copyOfRange(0, limit)
        val tail = next.copyOfRange(limit, next.size)
        responseQueue.addFirst(tail)
        return head
    }

    override suspend fun readInterrupt(maxBytes: Int, timeoutMs: Int): ByteArray? = null

    override fun close() {
        responseQueue.clear()
    }

    private fun handleCommand(cmd: PtpContainer) {
        val forced = overrideResponseCode
        if (forced != null) {
            enqueueResponse(forced, cmd.transactionId)
            return
        }
        when (cmd.code) {
            PtpConstants.OP_OPEN_SESSION -> enqueueResponse(PtpConstants.RESP_OK, cmd.transactionId)
            PtpConstants.OP_CLOSE_SESSION -> enqueueResponse(PtpConstants.RESP_OK, cmd.transactionId)
            PtpConstants.OP_GET_DEVICE_INFO -> {
                enqueueData(cmd.code, cmd.transactionId, deviceInfoPayload)
                enqueueResponse(PtpConstants.RESP_OK, cmd.transactionId)
            }
            PtpConstants.OP_GET_STORAGE_IDS -> {
                enqueueData(cmd.code, cmd.transactionId, storageIdsPayload)
                enqueueResponse(PtpConstants.RESP_OK, cmd.transactionId)
            }
            PtpConstants.OP_GET_DEVICE_PROP_VALUE -> {
                val params = PtpPacket.decodeUint32Params(cmd.payload)
                val propCode = params.firstOrNull()?.toInt() ?: 0
                val payload = propValues[propCode]
                if (payload != null) {
                    enqueueData(cmd.code, cmd.transactionId, payload)
                    enqueueResponse(PtpConstants.RESP_OK, cmd.transactionId)
                } else {
                    enqueueResponse(PtpConstants.RESP_DEVICE_PROP_NOT_SUPPORTED, cmd.transactionId)
                }
            }
            else -> enqueueResponse(PtpConstants.RESP_OPERATION_NOT_SUPPORTED, cmd.transactionId)
        }
    }

    private fun enqueueData(opCode: Int, txId: Long, data: ByteArray) {
        responseQueue.addLast(PtpPacket.encodeData(opCode, txId, data))
    }

    private fun enqueueResponse(respCode: Int, txId: Long, params: List<Long> = emptyList()) {
        val totalLen = PtpConstants.HEADER_SIZE + params.size * 4
        val buf = ByteBuffer.allocate(totalLen).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(totalLen)
        buf.putShort(PtpConstants.CONTAINER_RESPONSE.toShort())
        buf.putShort(respCode.toShort())
        buf.putInt(txId.toInt())
        params.forEach { buf.putInt(it.toInt()) }
        responseQueue.addLast(buf.array())
    }

    companion object {
        fun encodeUint32Array(values: List<Long>): ByteArray {
            val buf = ByteBuffer.allocate(4 + values.size * 4).order(ByteOrder.LITTLE_ENDIAN)
            buf.putInt(values.size)
            values.forEach { buf.putInt(it.toInt()) }
            return buf.array()
        }

        fun buildSampleDeviceInfo(): ByteArray {
            val out = mutableListOf<Byte>()
            fun putU16(v: Int) {
                out.add((v and 0xFF).toByte())
                out.add(((v ushr 8) and 0xFF).toByte())
            }
            fun putU32(v: Long) {
                out.add((v and 0xFF).toByte())
                out.add(((v ushr 8) and 0xFF).toByte())
                out.add(((v ushr 16) and 0xFF).toByte())
                out.add(((v ushr 24) and 0xFF).toByte())
            }
            fun putU16Array(arr: List<Int>) {
                putU32(arr.size.toLong())
                arr.forEach { putU16(it) }
            }
            fun putString(s: String) {
                if (s.isEmpty()) {
                    out.add(0)
                    return
                }
                out.add((s.length + 1).toByte())
                s.forEach { putU16(it.code) }
                putU16(0)
            }

            putU16(100) // StandardVersion 1.00
            putU32(0x00000006L) // VendorExtensionId
            putU16(100)
            putString("FujiPTP")
            putU16(0)
            putU16Array(listOf(
                PtpConstants.OP_GET_DEVICE_INFO,
                PtpConstants.OP_OPEN_SESSION,
                PtpConstants.OP_GET_STORAGE_IDS,
                PtpConstants.OP_GET_OBJECT_HANDLES,
                PtpConstants.OP_GET_OBJECT_INFO,
                PtpConstants.OP_GET_OBJECT,
                PtpConstants.OP_DELETE_OBJECT,
                PtpConstants.OP_TERMINATE_OPEN_CAPTURE,
                PtpConstants.OP_INITIATE_OPEN_CAPTURE
            ))
            putU16Array(listOf(PtpConstants.EVENT_OBJECT_ADDED, PtpConstants.EVENT_CAPTURE_COMPLETE))
            putU16Array(listOf(PtpConstants.PROP_PRIORITY_MODE, PtpConstants.PROP_CURRENT_STATE))
            putU16Array(listOf(0x3801))
            putU16Array(listOf(0x3801, 0xB101))
            putString("FUJIFILM")
            putString("X-T5")
            putString("4.00")
            putString("XT5-FAKE-001")
            return out.toByteArray()
        }
    }
}
