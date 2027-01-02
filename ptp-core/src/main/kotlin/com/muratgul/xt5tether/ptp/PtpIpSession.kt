package com.muratgul.xt5tether.ptp

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID

/**
 * Platform-independent TCP transport abstraction for PTP/IP (two sockets: command & event).
 */
interface PtpIpTransport {
    suspend fun connect(host: String, port: Int = PtpIpConstants.DEFAULT_PORT, timeoutMs: Int = 5000)
    suspend fun connectCommandOnly(host: String, port: Int = PtpIpConstants.DEFAULT_PORT, timeoutMs: Int = 5000) {
        connect(host, port, timeoutMs)
    }
    suspend fun writeCommand(bytes: ByteArray, timeoutMs: Int = 5000)
    suspend fun readCommandExact(length: Int, timeoutMs: Int = 5000): ByteArray
    suspend fun writeEvent(bytes: ByteArray, timeoutMs: Int = 5000)
    suspend fun readEventExact(length: Int, timeoutMs: Int = 5000): ByteArray
    fun close()
}

data class PtpIpHandshakeResult(
    val host: String,
    val port: Int,
    val connectionNumber: Long,
    val cameraName: String,
    val cameraGuidHex: String,
    val protocolVersion: Int,
    val trace: List<String>
)

class PtpIpException(
    message: String,
    val failReason: Long? = null
) : Exception(message)

/**
 * PTP/IP session implementing [PtpClient] over a dual-channel [PtpIpTransport].
 */
class PtpIpSession(
    private val transport: PtpIpTransport,
    private val sessionId: Long = 1L
) : PtpClient {
    private val mutex = Mutex()
    private var nextTransactionId: Long = 1L
    @Volatile private var useFujiUsbContainers: Boolean = false

    private fun allocateTxId(): Long {
        val id = nextTransactionId
        nextTransactionId = if (id >= 0xFFFFFFFEL) 1L else id + 1L
        return id
    }

    /**
     * Connects using Fujifilm's Wireless Tether Shooting (PCSS) single-socket protocol:
     * 1. Single TCP socket to [host]:[port] (default 15740)
     * 2. Fixed 82-byte INIT_COMMAND_REQUEST with Fujifilm PCSS GUID + local IPv4
     * 3. Retries automatically on INIT_FAIL(0x2019 = Device Busy)
     * 4. Subsequent PTP transactions use standard 12-byte USB-style PTP containers over TCP.
     */
    suspend fun connectAndInitFujiPcss(
        host: String,
        port: Int = PtpIpConstants.DEFAULT_PORT,
        localIpv4: ByteArray,
        clientName: String = "FujiDeck",
        timeoutMs: Int = 6000,
        maxBusyRetries: Int = 8
    ): PtpIpHandshakeResult {
        val trace = mutableListOf<String>()
        trace += "Fujifilm PCSS TCP bağlanıyor: $host:$port"
        transport.connectCommandOnly(host, port, timeoutMs)
        trace += "Tekil Command soketi açıldı"

        val initCmd = PtpIpCodec.encodeFujiPcssInitCommandRequest(
            localIpv4 = localIpv4,
            clientName = clientName
        )

        var ackPkt: PtpIpPacket? = null
        for (attempt in 1..maxBusyRetries) {
            transport.writeCommand(initCmd, timeoutMs)
            trace += "-> FUJI_PCSS INIT_COMMAND_REQUEST #${attempt} (${initCmd.size} B, name=$clientName)"
            val pkt = readCommandPacket(timeoutMs)
            trace += "<- ${PtpIpConstants.packetTypeName(pkt.type)} (${pkt.payload.size} B)"
            if (pkt.type == PtpIpConstants.PKT_INIT_COMMAND_ACK) {
                ackPkt = pkt
                break
            }
            if (pkt.type == PtpIpConstants.PKT_INIT_FAIL) {
                val reason = if (pkt.payload.size >= 4) {
                    ByteBuffer.wrap(pkt.payload).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
                } else -1L
                if (reason == PtpConstants.RESP_DEVICE_BUSY.toLong() && attempt < maxBusyRetries) {
                    trace += "   Kamera meşgul (0x2019), 400 ms sonra yeniden deneniyor..."
                    delay(400L)
                    continue
                }
                throw PtpIpException(
                    "Fujifilm PCSS INIT_FAIL (reason=${PtpConstants.hex32(reason)})",
                    failReason = reason
                )
            }
            throw PtpIpException("Beklenmeyen Fujifilm PCSS yanıtı: ${PtpIpConstants.packetTypeName(pkt.type)}")
        }

        val finalAck = ackPkt ?: throw PtpIpException("Fujifilm PCSS INIT_COMMAND_ACK alınamadı")
        val ack = PtpIpCodec.decodeInitCommandAck(finalAck.payload)
        useFujiUsbContainers = true
        trace += "   conn=${ack.connectionNumber}, cam='${ack.cameraName}', mode=FUJI_PCSS_SINGLE_SOCKET"

        return PtpIpHandshakeResult(
            host = host,
            port = port,
            connectionNumber = ack.connectionNumber,
            cameraName = ack.cameraName,
            cameraGuidHex = ack.cameraGuidHex,
            protocolVersion = ack.protocolVersion,
            trace = trace
        )
    }

    suspend fun connectAndInit(
        host: String,
        port: Int = PtpIpConstants.DEFAULT_PORT,
        clientName: String = "FujiDeck",
        clientGuid: UUID = UUID.randomUUID(),
        timeoutMs: Int = 5000
    ): PtpIpHandshakeResult {
        val trace = mutableListOf<String>()
        trace += "TCP bağlanıyor: $host:$port"
        transport.connect(host, port, timeoutMs)
        trace += "Command & Event soketleri açıldı"

        val initCmd = PtpIpCodec.encodeInitCommandRequest(guid = clientGuid, clientName = clientName)
        transport.writeCommand(initCmd, timeoutMs)
        trace += "-> INIT_COMMAND_REQUEST (${initCmd.size} B, name=$clientName)"

        val cmdAckPkt = readCommandPacket(timeoutMs)
        trace += "<- ${PtpIpConstants.packetTypeName(cmdAckPkt.type)} (${cmdAckPkt.payload.size} B)"
        if (cmdAckPkt.type == PtpIpConstants.PKT_INIT_FAIL) {
            val reason = if (cmdAckPkt.payload.size >= 4) {
                ByteBuffer.wrap(cmdAckPkt.payload).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
            } else -1L
            throw PtpIpException("PTP/IP INIT_FAIL (reason=${PtpConstants.hex32(reason)})", failReason = reason)
        }
        if (cmdAckPkt.type != PtpIpConstants.PKT_INIT_COMMAND_ACK) {
            throw PtpIpException("Beklenmeyen PTP/IP yanıtı: ${PtpIpConstants.packetTypeName(cmdAckPkt.type)}")
        }

        val ack = PtpIpCodec.decodeInitCommandAck(cmdAckPkt.payload)
        trace += "   conn=${ack.connectionNumber}, cam='${ack.cameraName}', ver=${PtpConstants.hex32(ack.protocolVersion.toLong())}"

        val initEvt = PtpIpCodec.encodeInitEventRequest(ack.connectionNumber)
        transport.writeEvent(initEvt, timeoutMs)
        trace += "-> INIT_EVENT_REQUEST (conn=${ack.connectionNumber})"

        val evtAckPkt = readEventPacket(timeoutMs)
        trace += "<- ${PtpIpConstants.packetTypeName(evtAckPkt.type)} (${evtAckPkt.payload.size} B)"
        if (evtAckPkt.type == PtpIpConstants.PKT_INIT_FAIL) {
            val reason = if (evtAckPkt.payload.size >= 4) {
                ByteBuffer.wrap(evtAckPkt.payload).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
            } else -1L
            throw PtpIpException("PTP/IP Event INIT_FAIL (reason=${PtpConstants.hex32(reason)})", failReason = reason)
        }
        if (evtAckPkt.type != PtpIpConstants.PKT_INIT_EVENT_ACK) {
            throw PtpIpException("Beklenmeyen Event yanıtı: ${PtpIpConstants.packetTypeName(evtAckPkt.type)}")
        }

        return PtpIpHandshakeResult(
            host = host,
            port = port,
            connectionNumber = ack.connectionNumber,
            cameraName = ack.cameraName,
            cameraGuidHex = ack.cameraGuidHex,
            protocolVersion = ack.protocolVersion,
            trace = trace
        )
    }

    override suspend fun openSession(): PtpResponse {
        val resp = transactRaw(PtpConstants.OP_OPEN_SESSION, listOf(sessionId))
        if (resp.isOk) return resp
        if (resp.code == PtpConstants.RESP_SESSION_ALREADY_OPEN) {
            runCatching { transactRaw(PtpConstants.OP_CLOSE_SESSION) }
            val retry = transactRaw(PtpConstants.OP_OPEN_SESSION, listOf(sessionId))
            if (retry.isOk || retry.code == PtpConstants.RESP_SESSION_ALREADY_OPEN) {
                return retry
            }
            throw PtpException(retry.code, PtpConstants.OP_OPEN_SESSION)
        }
        throw PtpException(resp.code, PtpConstants.OP_OPEN_SESSION)
    }

    override suspend fun closeSession() {
        runCatching { transact(PtpConstants.OP_CLOSE_SESSION) }
    }

    override suspend fun getDeviceInfo(): DeviceInfo {
        val resp = transact(PtpConstants.OP_GET_DEVICE_INFO)
        val data = resp.data ?: throw PtpException(
            PtpConstants.RESP_GENERAL_ERROR,
            PtpConstants.OP_GET_DEVICE_INFO,
            "Missing DeviceInfo payload"
        )
        return DeviceInfo.parse(data)
    }

    override suspend fun getStorageIds(): List<Long> {
        val resp = transact(PtpConstants.OP_GET_STORAGE_IDS)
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
    ): PtpResponse = mutex.withLock {
        if (useFujiUsbContainers) {
            return@withLock transactFujiUsbContainer(opCode, params, outgoingData, timeoutMs)
        }
        val txId = allocateTxId()
        val cmdBytes = PtpIpCodec.encodeCmdRequest(
            opCode = opCode,
            transactionId = txId,
            params = params,
            hasOutgoingData = outgoingData != null
        )
        transport.writeCommand(cmdBytes, timeoutMs)

        if (outgoingData != null) {
            transport.writeCommand(PtpIpCodec.encodeStartData(txId, outgoingData.size.toLong()), timeoutMs)
            transport.writeCommand(PtpIpCodec.encodeEndData(txId, outgoingData), timeoutMs)
        }

        val dataStream = ByteArrayOutputStream()
        var hasData = false
        var expectedDataLen: Long? = null
        while (true) {
            val pkt = readCommandPacket(timeoutMs)
            when (pkt.type) {
                PtpIpConstants.PKT_START_DATA -> {
                    require(pkt.payload.size >= 12) { "START_DATA paketi çok kısa: ${pkt.payload.size}" }
                    val buf = ByteBuffer.wrap(pkt.payload).order(ByteOrder.LITTLE_ENDIAN)
                    val pktTxId = buf.int.toLong() and 0xFFFFFFFFL
                    if (pktTxId != txId) {
                        throw PtpIpException("PTP/IP START_DATA transaction ID uyuşmazlığı: beklenen=$txId, gelen=$pktTxId")
                    }
                    val totalLen = buf.long
                    if (totalLen < 0L || totalLen > MAX_PACKET_BYTES.toLong()) {
                        throw PtpIpException("Geçersiz PTP/IP START_DATA boyutu: $totalLen")
                    }
                    expectedDataLen = totalLen
                    hasData = true
                }
                PtpIpConstants.PKT_DATA -> {
                    require(pkt.payload.size >= 4) { "DATA paketi çok kısa: ${pkt.payload.size}" }
                    val pktTxId = ByteBuffer.wrap(pkt.payload, 0, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
                    if (pktTxId != txId) {
                        throw PtpIpException("PTP/IP DATA transaction ID uyuşmazlığı: beklenen=$txId, gelen=$pktTxId")
                    }
                    val chunkLen = pkt.payload.size - 4
                    if (dataStream.size().toLong() + chunkLen > MAX_PACKET_BYTES.toLong()) {
                        throw PtpIpException("PTP/IP veri akışı üst sınırı aşıldı (>$MAX_PACKET_BYTES B)")
                    }
                    if (chunkLen > 0) {
                        dataStream.write(pkt.payload, 4, chunkLen)
                    }
                    hasData = true
                }
                PtpIpConstants.PKT_END_DATA -> {
                    require(pkt.payload.size >= 4) { "END_DATA paketi çok kısa: ${pkt.payload.size}" }
                    val pktTxId = ByteBuffer.wrap(pkt.payload, 0, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
                    if (pktTxId != txId) {
                        throw PtpIpException("PTP/IP END_DATA transaction ID uyuşmazlığı: beklenen=$txId, gelen=$pktTxId")
                    }
                    val chunkLen = pkt.payload.size - 4
                    if (dataStream.size().toLong() + chunkLen > MAX_PACKET_BYTES.toLong()) {
                        throw PtpIpException("PTP/IP veri akışı üst sınırı aşıldı (>$MAX_PACKET_BYTES B)")
                    }
                    if (chunkLen > 0) {
                        dataStream.write(pkt.payload, 4, chunkLen)
                    }
                    val expected = expectedDataLen
                    if (expected != null && expected > 0L && dataStream.size().toLong() != expected) {
                        throw PtpIpException("PTP/IP veri boyutu uyuşmazlığı: beklenen=$expected, gelen=${dataStream.size()}")
                    }
                    hasData = true
                }
                PtpIpConstants.PKT_CMD_RESPONSE -> {
                    val data = if (hasData) dataStream.toByteArray() else null
                    val resp = PtpIpCodec.decodeCmdResponse(pkt.payload, data)
                    if (resp.transactionId != txId) {
                        throw PtpIpException("PTP/IP CMD_RESPONSE transaction ID uyuşmazlığı: beklenen=$txId, gelen=${resp.transactionId}")
                    }
                    return@withLock resp
                }
                else -> {
                    throw PtpIpException(
                        "Beklenmeyen PTP/IP paketi: ${PtpIpConstants.packetTypeName(pkt.type)} (tx=$txId)"
                    )
                }
            }
        }
        @Suppress("UNREACHABLE_CODE")
        error("Unreachable")
    }

    private suspend fun transactFujiUsbContainer(
        opCode: Int,
        params: List<Long>,
        outgoingData: ByteArray?,
        timeoutMs: Int
    ): PtpResponse {
        val txId = allocateTxId()
        val cmdBytes = PtpPacket.encodeCommand(opCode, txId, params)
        transport.writeCommand(cmdBytes, timeoutMs)

        if (outgoingData != null) {
            val dataBytes = PtpPacket.encodeData(opCode, txId, outgoingData)
            transport.writeCommand(dataBytes, timeoutMs)
        }

        var responseData: ByteArray? = null
        while (true) {
            val header = transport.readCommandExact(PtpConstants.HEADER_SIZE, timeoutMs)
            val buf = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
            val totalLen = buf.int
            val type = buf.short.toInt() and 0xFFFF
            val code = buf.short.toInt() and 0xFFFF
            val respTxId = buf.int.toLong() and 0xFFFFFFFFL
            require(totalLen in PtpConstants.HEADER_SIZE..MAX_PACKET_BYTES) {
                "Geçersiz PTP/IP konteyner uzunluğu: $totalLen (max=$MAX_PACKET_BYTES)"
            }
            val payloadLen = totalLen - PtpConstants.HEADER_SIZE
            val payload = if (payloadLen > 0) transport.readCommandExact(payloadLen, timeoutMs) else ByteArray(0)
            when (type) {
                PtpConstants.CONTAINER_DATA -> {
                    if (respTxId != txId) {
                        throw PtpIpException("PTP/IP DATA transaction ID uyuşmazlığı: beklenen=$txId, gelen=$respTxId")
                    }
                    responseData = payload
                }
                PtpConstants.CONTAINER_RESPONSE -> {
                    if (respTxId != txId) {
                        throw PtpIpException("PTP/IP RESPONSE transaction ID uyuşmazlığı: beklenen=$txId, gelen=$respTxId")
                    }
                    val respParams = PtpPacket.decodeUint32Params(payload)
                    return PtpResponse(
                        code = code,
                        transactionId = respTxId,
                        params = respParams,
                        data = responseData
                    )
                }
                else -> {
                    throw PtpIpException("Beklenmeyen PTP/IP konteyner tipi: $type (code=${PtpConstants.hex16(code)})")
                }
            }
        }
    }

    private suspend fun readCommandPacket(timeoutMs: Int): PtpIpPacket {
        val header = transport.readCommandExact(8, timeoutMs)
        return decodePacketHeaderAndReadBody(header) { len ->
            transport.readCommandExact(len, timeoutMs)
        }
    }

    private suspend fun readEventPacket(timeoutMs: Int): PtpIpPacket {
        val header = transport.readEventExact(8, timeoutMs)
        return decodePacketHeaderAndReadBody(header) { len ->
            transport.readEventExact(len, timeoutMs)
        }
    }

    private suspend inline fun decodePacketHeaderAndReadBody(
        header: ByteArray,
        readBody: suspend (Int) -> ByteArray
    ): PtpIpPacket {
        val buf = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        val totalLen = buf.int
        val type = buf.int
        require(totalLen in 8..MAX_PACKET_BYTES) {
            "Geçersiz PTP/IP paket uzunluğu: $totalLen (max=$MAX_PACKET_BYTES)"
        }
        val bodyLen = totalLen - 8
        val payload = if (bodyLen > 0) readBody(bodyLen) else ByteArray(0)
        return PtpIpPacket(type = type, payload = payload)
    }

    companion object {
        const val MAX_PACKET_BYTES = 160 * 1024 * 1024
    }
}
