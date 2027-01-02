package com.muratgul.xt5tether.ptp

/**
 * Common PTP client operations shared across USB ([PtpSession]) and Wi-Fi PTP/IP ([PtpIpSession]).
 */
interface PtpClient {
    suspend fun openSession(): PtpResponse
    suspend fun closeSession()
    suspend fun getDeviceInfo(): DeviceInfo
    suspend fun getStorageIds(): List<Long>
    suspend fun getStorageInfo(storageId: Long): StorageInfo
    suspend fun getDevicePropDesc(propCode: Int): DevicePropDesc
    suspend fun getDevicePropValueRaw(propCode: Int): ByteArray
    suspend fun setDevicePropValueRaw(propCode: Int, payload: ByteArray)
    suspend fun setDevicePropValueUint16(propCode: Int, value: Int)
    suspend fun initiateCapture(storageId: Long = 0L, objectFormat: Long = 0L)
    suspend fun getObjectHandles(
        storageId: Long,
        objectFormat: Long = 0L,
        parentHandle: Long = 0L
    ): List<Long>
    suspend fun getObjectInfo(objectHandle: Long): ObjectInfo
    suspend fun getObject(objectHandle: Long, timeoutMs: Int = 15000): ByteArray
    suspend fun deleteObject(objectHandle: Long)
    suspend fun initiateOpenCapture(storageId: Long = 0L, objectFormat: Long = 0L): Long
    suspend fun terminateOpenCapture(captureTxId: Long)
    suspend fun transactWithBusyRetry(
        opCode: Int,
        params: List<Long> = emptyList(),
        outgoingData: ByteArray? = null,
        timeoutMs: Int = 5000,
        maxRetries: Int = 5
    ): PtpResponse
    suspend fun transact(
        opCode: Int,
        params: List<Long> = emptyList(),
        outgoingData: ByteArray? = null,
        timeoutMs: Int = 5000
    ): PtpResponse
    suspend fun transactRaw(
        opCode: Int,
        params: List<Long> = emptyList(),
        outgoingData: ByteArray? = null,
        timeoutMs: Int = 5000
    ): PtpResponse
}
