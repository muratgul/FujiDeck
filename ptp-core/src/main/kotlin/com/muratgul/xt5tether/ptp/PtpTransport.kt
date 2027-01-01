package com.muratgul.xt5tether.ptp

/**
 * Platform-independent USB/PTP transport abstraction.
 * Android implementation wraps UsbDeviceConnection; unit tests use FakePtpTransport.
 */
interface PtpTransport {
    suspend fun writeBulk(data: ByteArray, timeoutMs: Int = 5000)
    suspend fun readBulk(maxBytes: Int = 65536, timeoutMs: Int = 5000): ByteArray
    suspend fun readInterrupt(maxBytes: Int = 64, timeoutMs: Int = 500): ByteArray?
    fun close()
}
