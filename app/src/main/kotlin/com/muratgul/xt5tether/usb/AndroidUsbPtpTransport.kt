package com.muratgul.xt5tether.usb

import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.util.Log
import com.muratgul.xt5tether.ptp.PtpConstants
import com.muratgul.xt5tether.ptp.PtpTransport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * Android USB Host API implementation of [PtpTransport].
 */
class AndroidUsbPtpTransport private constructor(
    private val connection: UsbDeviceConnection,
    private val usbInterface: UsbInterface,
    private val bulkIn: UsbEndpoint,
    private val bulkOut: UsbEndpoint,
    private val interruptIn: UsbEndpoint?,
    val interfaceSummary: String
) : PtpTransport {

    override suspend fun writeBulk(data: ByteArray, timeoutMs: Int) = withContext(Dispatchers.IO) {
        var offset = 0
        while (offset < data.size) {
            val chunkLen = minOf(data.size - offset, 16384)
            val chunk = if (offset == 0 && chunkLen == data.size) {
                data
            } else {
                data.copyOfRange(offset, offset + chunkLen)
            }
            val written = connection.bulkTransfer(bulkOut, chunk, chunk.size, timeoutMs)
            Log.d("AndroidUsbPtp", "writeBulk(${chunk.size}) -> $written")
            if (written < 0) {
                throw IOException("USB bulkTransfer (OUT) failed: $written")
            }
            offset += written
        }
    }

    override suspend fun readBulk(maxBytes: Int, timeoutMs: Int): ByteArray = withContext(Dispatchers.IO) {
        val reqLen = minOf(maxBytes, 16384)
        val buf = ByteArray(reqLen)
        val read = connection.bulkTransfer(bulkIn, buf, buf.size, timeoutMs)
        Log.d("AndroidUsbPtp", "readBulk($reqLen, timeout=$timeoutMs) -> $read")
        if (read < 0) {
            throw IOException("USB bulkTransfer (IN) failed: $read")
        }
        buf.copyOf(read)
    }

    override suspend fun readInterrupt(maxBytes: Int, timeoutMs: Int): ByteArray? = withContext(Dispatchers.IO) {
        val ep = interruptIn ?: return@withContext null
        val buf = ByteArray(maxBytes)
        val read = connection.bulkTransfer(ep, buf, buf.size, timeoutMs)
        if (read <= 0) null else buf.copyOf(read)
    }

    override fun close() {
        runCatching { connection.releaseInterface(usbInterface) }
        runCatching { connection.close() }
    }

    companion object {
        fun open(usbManager: UsbManager, device: UsbDevice): AndroidUsbPtpTransport {
            val selectedInterface = findPtpInterface(device)
                ?: throw IOException("USB cihazında PTP/Bulk arayüzü bulunamadı (interfaceCount=${device.interfaceCount})")

            var bulkIn: UsbEndpoint? = null
            var bulkOut: UsbEndpoint? = null
            var interruptIn: UsbEndpoint? = null

            for (i in 0 until selectedInterface.endpointCount) {
                val ep = selectedInterface.getEndpoint(i)
                when (ep.type) {
                    UsbConstants.USB_ENDPOINT_XFER_BULK -> {
                        if (ep.direction == UsbConstants.USB_DIR_IN) bulkIn = ep
                        else if (ep.direction == UsbConstants.USB_DIR_OUT) bulkOut = ep
                    }
                    UsbConstants.USB_ENDPOINT_XFER_INT -> {
                        if (ep.direction == UsbConstants.USB_DIR_IN) interruptIn = ep
                    }
                }
            }

            if (bulkIn == null || bulkOut == null) {
                throw IOException("Bulk IN/OUT uç noktaları eksik (in=$bulkIn, out=$bulkOut)")
            }

            val connection = usbManager.openDevice(device)
                ?: throw IOException("UsbManager.openDevice null döndü (izin veya bağlantı hatası)")

            Log.d(
                "AndroidUsbPtp",
                "openDevice ok: fd=${connection.fileDescriptor} cfgCount=${device.configurationCount} ifaceCount=${device.interfaceCount} " +
                    "targetIface=${selectedInterface.id} alt=${selectedInterface.alternateSetting} " +
                    "class=${selectedInterface.interfaceClass}/${selectedInterface.interfaceSubclass}/${selectedInterface.interfaceProtocol}"
            )

            var claimed = false
            for (attempt in 1..5) {
                val forceTrue = connection.claimInterface(selectedInterface, true)
                Log.d("AndroidUsbPtp", "claimInterface(id=${selectedInterface.id}, force=true) attempt=$attempt -> $forceTrue")
                if (forceTrue) {
                    claimed = true
                    break
                }
                if (attempt < 5) {
                    Thread.sleep(300)
                }
            }
            if (!claimed) {
                connection.close()
                throw IOException(
                    "USB arayüzü kilitlenemedi (claimInterface=false, " +
                        "iface=${selectedInterface.id}, class=${selectedInterface.interfaceClass}/${selectedInterface.interfaceSubclass}/${selectedInterface.interfaceProtocol}). " +
                        "Başka bir uygulama (Galeri, Dosya Yöneticisi, Fujifilm XApp vb.) USB/PTP bağlantısını kullanıyor olabilir."
                )
            }

            // Allow freshly claimed USB-C / PTP interface on Fujifilm bodies to settle before first command.
            Thread.sleep(150)

            val drained = drainStale(connection, bulkIn)
            if (drained > 0) {
                Log.d("AndroidUsbPtp", "drainStale() -> $drained bytes")
            }

            val summary = "iface=${selectedInterface.id} class=${selectedInterface.interfaceClass}/${selectedInterface.interfaceSubclass}/${selectedInterface.interfaceProtocol} " +
                "bulkIn=${bulkIn.maxPacketSize}B bulkOut=${bulkOut.maxPacketSize}B intIn=${interruptIn?.maxPacketSize ?: 0}B"

            return AndroidUsbPtpTransport(
                connection = connection,
                usbInterface = selectedInterface,
                bulkIn = bulkIn,
                bulkOut = bulkOut,
                interruptIn = interruptIn,
                interfaceSummary = summary
            )
        }

        private fun drainStale(connection: UsbDeviceConnection, bulkIn: UsbEndpoint): Int {
            val scratch = ByteArray(16384)
            val deadline = android.os.SystemClock.elapsedRealtime() + 2_500L
            var total = 0
            var zeroPacket = false
            while (total < 256 * 1024 * 1024 && android.os.SystemClock.elapsedRealtime() < deadline) {
                val n = connection.bulkTransfer(bulkIn, scratch, scratch.size, 40)
                if (n < 0 || (n == 0 && zeroPacket)) return total
                zeroPacket = n == 0
                total += n
            }
            return total
        }

        private fun findPtpInterface(device: UsbDevice): UsbInterface? {
            for (i in 0 until device.interfaceCount) {
                val iface = device.getInterface(i)
                if (iface.interfaceClass == PtpConstants.USB_CLASS_IMAGE &&
                    iface.interfaceSubclass == PtpConstants.USB_SUBCLASS_STILL_IMAGE &&
                    iface.interfaceProtocol == PtpConstants.USB_PROTOCOL_PTP
                ) {
                    return iface
                }
            }
            for (i in 0 until device.interfaceCount) {
                val iface = device.getInterface(i)
                var hasIn = false
                var hasOut = false
                for (e in 0 until iface.endpointCount) {
                    val ep = iface.getEndpoint(e)
                    if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK) {
                        if (ep.direction == UsbConstants.USB_DIR_IN) hasIn = true
                        if (ep.direction == UsbConstants.USB_DIR_OUT) hasOut = true
                    }
                }
                if (hasIn && hasOut) return iface
            }
            return null
        }
    }
}
