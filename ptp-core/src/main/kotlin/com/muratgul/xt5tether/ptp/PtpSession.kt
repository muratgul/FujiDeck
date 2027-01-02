package com.muratgul.xt5tether.ptp

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.ByteArrayOutputStream

class PtpException(
    val responseCode: Int,
    val opCode: Int,
    message: String = "PTP error ${PtpConstants.hex16(responseCode)} (${PtpConstants.responseName(responseCode)}) for ${PtpConstants.operationName(opCode)} (${PtpConstants.hex16(opCode)})"
) : Exception(message)

data class PtpResponse(
    val code: Int,
    val transactionId: Long,
    val params: List<Long>,
    val data: ByteArray?
) {
    val isOk: Boolean get() = code == PtpConstants.RESP_OK

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PtpResponse) return false
        return code == other.code &&
            transactionId == other.transactionId &&
            params == other.params &&
            (data?.contentEquals(other.data) ?: (other.data == null))
    }

    override fun hashCode(): Int {
        var result = code
        result = 31 * result + transactionId.hashCode()
        result = 31 * result + params.hashCode()
        result = 31 * result + (data?.contentHashCode() ?: 0)
        return result
    }
}

/**
 * Single-queue PTP session over a [PtpTransport].
 * All PTP transactions are serialized by [mutex] so commands never interleave.
 */
class PtpSession(
    private val transport: PtpTransport,
    private val sessionId: Long = 1L
) : PtpClient {
    private val mutex = Mutex()
    private var nextTransactionId: Long = 1L
    private var rxRemainder: ByteArray = ByteArray(0)

    private fun allocateTxId(): Long {
        val id = nextTransactionId
        nextTransactionId = if (id >= 0xFFFFFFFEL) 1L else id + 1L
        return id
    }

    override suspend fun openSession(): PtpResponse {
        var lastResp: PtpResponse? = null
        repeat(3) { attempt ->
            // PIMA 15740 §9.3.2: OpenSession must use TransactionID = 0x00000000 before a session is open.
            val resp = transactRawWithTxId(PtpConstants.OP_OPEN_SESSION, listOf(sessionId), txId = 0L)
            if (resp.isOk) {
                nextTransactionId = 1L
                return resp
            }
            lastResp = resp
            when (resp.code) {
                PtpConstants.RESP_SESSION_ALREADY_OPEN,
                PtpConstants.RESP_PARAMETER_NOT_SUPPORTED -> {
                    runCatching { transactRaw(PtpConstants.OP_CLOSE_SESSION) }
                    delay(150)
                    val retry = transactRawWithTxId(PtpConstants.OP_OPEN_SESSION, listOf(sessionId), txId = 0L)
                    if (retry.isOk || retry.code == PtpConstants.RESP_SESSION_ALREADY_OPEN) {
                        nextTransactionId = 1L
                        return retry
                    }
                    lastResp = retry
                }
                PtpConstants.RESP_DEVICE_BUSY,
                PtpConstants.RESP_FUJI_INVALID_STATE -> {
                    if (attempt < 2) delay(200L * (attempt + 1))
                }
                else -> throw PtpException(resp.code, PtpConstants.OP_OPEN_SESSION)
            }
        }
        throw PtpException(lastResp?.code ?: PtpConstants.RESP_GENERAL_ERROR, PtpConstants.OP_OPEN_SESSION)
    }

    override suspend fun closeSession() {
        runCatching { transact(PtpConstants.OP_CLOSE_SESSION) }
    }

    override suspend fun getDeviceInfo(): DeviceInfo {
        val resp = transactWithBusyRetry(PtpConstants.OP_GET_DEVICE_INFO)
        val data = resp.data ?: throw PtpException(PtpConstants.RESP_GENERAL_ERROR, PtpConstants.OP_GET_DEVICE_INFO, "Missing DeviceInfo payload")
        return DeviceInfo.parse(data)
    }

    override suspend fun getStorageIds(): List<Long> {
        val resp = transactWithBusyRetry(PtpConstants.OP_GET_STORAGE_IDS)
        val data = resp.data ?: return emptyList()
        return PtpByteReader(data).readUint32Array()
    }

    override suspend fun getStorageInfo(storageId: Long): StorageInfo {
        val resp = transactWithBusyRetry(PtpConstants.OP_GET_STORAGE_INFO, listOf(storageId))
        val data = resp.data ?: throw PtpException(
            PtpConstants.RESP_GENERAL_ERROR,
            PtpConstants.OP_GET_STORAGE_INFO,
            "Missing StorageInfo payload"
        )
        return StorageInfo.parse(data)
    }

    override suspend fun getDevicePropDesc(propCode: Int): DevicePropDesc {
        val resp = transactWithBusyRetry(PtpConstants.OP_GET_DEVICE_PROP_DESC, listOf(propCode.toLong() and 0xFFFFL))
        val data = resp.data ?: throw PtpException(
            PtpConstants.RESP_GENERAL_ERROR,
            PtpConstants.OP_GET_DEVICE_PROP_DESC,
            "Missing DevicePropDesc payload for ${PtpConstants.hex16(propCode)}"
        )
        return DevicePropDesc.parse(data)
    }

    override suspend fun getDevicePropValueRaw(propCode: Int): ByteArray {
        val resp = transact(PtpConstants.OP_GET_DEVICE_PROP_VALUE, listOf(propCode.toLong() and 0xFFFFL))
        return resp.data ?: ByteArray(0)
    }

    override suspend fun setDevicePropValueRaw(propCode: Int, payload: ByteArray) {
        transactWithBusyRetry(
            PtpConstants.OP_SET_DEVICE_PROP_VALUE,
            listOf(propCode.toLong() and 0xFFFFL),
            outgoingData = payload
        )
    }

    override suspend fun setDevicePropValueUint16(propCode: Int, value: Int) {
        val payload = byteArrayOf((value and 0xFF).toByte(), ((value ushr 8) and 0xFF).toByte())
        setDevicePropValueRaw(propCode, payload)
    }

    override suspend fun initiateCapture(storageId: Long, objectFormat: Long) {
        transactWithBusyRetry(PtpConstants.OP_INITIATE_CAPTURE, listOf(storageId, objectFormat))
    }

    override suspend fun getObjectHandles(
        storageId: Long,
        objectFormat: Long,
        parentHandle: Long
    ): List<Long> {
        val resp = transactWithBusyRetry(PtpConstants.OP_GET_OBJECT_HANDLES, listOf(storageId, objectFormat, parentHandle))
        val data = resp.data ?: return emptyList()
        return PtpByteReader(data).readUint32Array()
    }

    override suspend fun getObjectInfo(objectHandle: Long): ObjectInfo {
        val resp = transactWithBusyRetry(PtpConstants.OP_GET_OBJECT_INFO, listOf(objectHandle))
        val data = resp.data ?: throw PtpException(
            PtpConstants.RESP_GENERAL_ERROR,
            PtpConstants.OP_GET_OBJECT_INFO,
            "Missing ObjectInfo payload for handle=${PtpConstants.hex32(objectHandle)}"
        )
        return ObjectInfo.parse(data)
    }

    override suspend fun getObject(objectHandle: Long, timeoutMs: Int): ByteArray {
        val resp = transactWithBusyRetry(PtpConstants.OP_GET_OBJECT, listOf(objectHandle), timeoutMs = timeoutMs)
        return resp.data ?: ByteArray(0)
    }

    override suspend fun deleteObject(objectHandle: Long) {
        transactWithBusyRetry(PtpConstants.OP_DELETE_OBJECT, listOf(objectHandle))
    }

    override suspend fun initiateOpenCapture(storageId: Long, objectFormat: Long): Long {
        val resp = transactWithBusyRetry(PtpConstants.OP_INITIATE_OPEN_CAPTURE, listOf(storageId, objectFormat))
        return resp.transactionId
    }

    override suspend fun terminateOpenCapture(captureTxId: Long) {
        transactWithBusyRetry(PtpConstants.OP_TERMINATE_OPEN_CAPTURE, listOf(captureTxId))
    }

    override suspend fun transactWithBusyRetry(
        opCode: Int,
        params: List<Long>,
        outgoingData: ByteArray?,
        timeoutMs: Int,
        maxRetries: Int
    ): PtpResponse {
        var attempt = 0
        while (true) {
            val resp = transactRaw(opCode, params, outgoingData, timeoutMs)
            if (resp.isOk) return resp
            if (resp.code == PtpConstants.RESP_DEVICE_BUSY && attempt < maxRetries) {
                attempt++
                delay(80L * attempt)
                continue
            }
            throw PtpException(resp.code, opCode)
        }
    }

    override suspend fun transact(
        opCode: Int,
        params: List<Long>,
        outgoingData: ByteArray?,
        timeoutMs: Int
    ): PtpResponse {
        val resp = transactRaw(opCode, params, outgoingData, timeoutMs)
        if (!resp.isOk) {
            throw PtpException(resp.code, opCode)
        }
        return resp
    }

    override suspend fun transactRaw(
        opCode: Int,
        params: List<Long>,
        outgoingData: ByteArray?,
        timeoutMs: Int
    ): PtpResponse = transactRawWithTxId(opCode, params, outgoingData, timeoutMs, txId = null)

    private suspend fun transactRawWithTxId(
        opCode: Int,
        params: List<Long> = emptyList(),
        outgoingData: ByteArray? = null,
        timeoutMs: Int = 5000,
        txId: Long? = null
    ): PtpResponse = mutex.withLock {
        try {
            val effectiveTxId = txId ?: allocateTxId()
            val cmdBytes = PtpPacket.encodeCommand(opCode, effectiveTxId, params)
            transport.writeBulk(cmdBytes, timeoutMs)

            if (outgoingData != null) {
                val dataBytes = PtpPacket.encodeData(opCode, effectiveTxId, outgoingData)
                transport.writeBulk(dataBytes, timeoutMs)
            }

            var receivedData: ByteArray? = null
            var response: PtpResponse? = null
            while (response == null) {
                val containerBytes = readNextContainer(timeoutMs)
                val container = PtpPacket.decode(containerBytes)
                if (container.transactionId != effectiveTxId) {
                    throw PtpException(
                        PtpConstants.RESP_GENERAL_ERROR,
                        opCode,
                        "PTP transaction ID uyuşmazlığı: beklenen=$effectiveTxId, gelen=${container.transactionId}"
                    )
                }
                when (container.type) {
                    PtpConstants.CONTAINER_DATA -> {
                        receivedData = container.payload
                    }
                    PtpConstants.CONTAINER_RESPONSE -> {
                        response = PtpResponse(
                            code = container.code,
                            transactionId = container.transactionId,
                            params = PtpPacket.decodeUint32Params(container.payload),
                            data = receivedData
                        )
                    }
                    else -> {
                        throw PtpException(
                            PtpConstants.RESP_GENERAL_ERROR,
                            opCode,
                            "Unexpected PTP container type=${container.type} for tx=$effectiveTxId"
                        )
                    }
                }
            }
            response
        } catch (t: Throwable) {
            rxRemainder = ByteArray(0)
            throw t
        }
    }

    private suspend fun readNextContainer(timeoutMs: Int): ByteArray {
        val headerBuf = ByteArrayOutputStream()
        if (rxRemainder.isNotEmpty()) {
            headerBuf.write(rxRemainder)
            rxRemainder = ByteArray(0)
        }

        var emptyReads = 0
        while (headerBuf.size() < 4) {
            val chunk = transport.readBulk(65536, timeoutMs)
            if (chunk.isEmpty()) {
                // USB 2.0 Bulk endpoints send a 0-byte Zero-Length Packet (ZLP) after transfers
                // whose size is an exact multiple of 512 bytes; skip a single ZLP before failing.
                emptyReads++
                if (emptyReads >= 2) {
                    throw IllegalStateException("USB bulk read returned 0 bytes before PTP header")
                }
                continue
            }
            emptyReads = 0
            headerBuf.write(chunk)
        }

        val initial = headerBuf.toByteArray()
        val totalLen = PtpPacket.decodeHeaderLength(initial)
        require(totalLen in PtpConstants.HEADER_SIZE..MAX_CONTAINER_BYTES) {
            "Invalid PTP container length: $totalLen (max=$MAX_CONTAINER_BYTES)"
        }

        // Single exact-sized allocation avoids ByteArrayOutputStream doubling for large RAF transfers.
        val out = ByteArray(totalLen)
        var offset = minOf(initial.size, totalLen)
        System.arraycopy(initial, 0, out, 0, offset)
        if (initial.size > totalLen) {
            rxRemainder = initial.copyOfRange(totalLen, initial.size)
            return out
        }

        while (offset < totalLen) {
            val chunk = transport.readBulk(65536, timeoutMs)
            if (chunk.isEmpty()) throw IllegalStateException("USB bulk read returned 0 bytes mid-container ($offset/$totalLen)")
            val toCopy = minOf(chunk.size, totalLen - offset)
            System.arraycopy(chunk, 0, out, offset, toCopy)
            offset += toCopy
            if (chunk.size > toCopy) {
                rxRemainder = chunk.copyOfRange(toCopy, chunk.size)
            }
        }
        return out
    }

    companion object {
        const val MAX_CONTAINER_BYTES = 160 * 1024 * 1024
    }
}
