package com.muratgul.xt5tether.wifi

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.muratgul.xt5tether.ptp.PtpIpTransport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Android TCP socket transport for PTP/IP.
 * Binds sockets strictly to an active non-VPN Wi-Fi [Network] so camera AP traffic never leaks
 * over cellular data, and closes sockets immediately if the calling coroutine is cancelled.
 */
class AndroidPtpIpTransport(
    private val context: Context
) : PtpIpTransport {
    @Volatile private var cmdSocket: Socket? = null
    @Volatile private var evtSocket: Socket? = null
    @Volatile private var cmdIn: InputStream? = null
    @Volatile private var cmdOut: OutputStream? = null
    @Volatile private var evtIn: InputStream? = null
    @Volatile private var evtOut: OutputStream? = null

    var boundWifiSummary: String = "Henüz bağlanmadı"
        private set

    override suspend fun connect(host: String, port: Int, timeoutMs: Int) {
        runCancellableIo {
            close()
            val wifiNetwork = findWifiNetwork(context)
                ?: throw IOException("Aktif Wi-Fi ağı bulunamadı. Önce telefonunuzu kameranın Wi-Fi ağına (veya ortak ağa) bağlayın.")
            boundWifiSummary = "Wi-Fi ağına bağlı soket ($wifiNetwork)"
            val factory = wifiNetwork.socketFactory

            val cmd = factory.createSocket()
            val evt = factory.createSocket()
            cmdSocket = cmd
            evtSocket = evt
            try {
                cmd.tcpNoDelay = true
                cmd.soTimeout = timeoutMs
                cmd.connect(InetSocketAddress(host, port), timeoutMs)

                evt.tcpNoDelay = true
                evt.soTimeout = timeoutMs
                evt.connect(InetSocketAddress(host, port), timeoutMs)

                cmdIn = cmd.getInputStream()
                cmdOut = cmd.getOutputStream()
                evtIn = evt.getInputStream()
                evtOut = evt.getOutputStream()
            } catch (e: Exception) {
                close()
                throw e
            }
        }
    }

    override suspend fun writeCommand(bytes: ByteArray, timeoutMs: Int) {
        runCancellableIo {
            val sock = cmdSocket ?: throw IOException("Command socket not connected")
            val out = cmdOut ?: throw IOException("Command output stream not available")
            sock.soTimeout = timeoutMs
            out.write(bytes)
            out.flush()
        }
    }

    override suspend fun readCommandExact(length: Int, timeoutMs: Int): ByteArray = runCancellableIo {
        val sock = cmdSocket ?: throw IOException("Command socket not connected")
        val inp = cmdIn ?: throw IOException("Command input stream not available")
        sock.soTimeout = timeoutMs
        readExact(inp, length)
    }

    override suspend fun writeEvent(bytes: ByteArray, timeoutMs: Int) {
        runCancellableIo {
            val sock = evtSocket ?: throw IOException("Event socket not connected")
            val out = evtOut ?: throw IOException("Event output stream not available")
            sock.soTimeout = timeoutMs
            out.write(bytes)
            out.flush()
        }
    }

    override suspend fun readEventExact(length: Int, timeoutMs: Int): ByteArray = runCancellableIo {
        val sock = evtSocket ?: throw IOException("Event socket not connected")
        val inp = evtIn ?: throw IOException("Event input stream not available")
        sock.soTimeout = timeoutMs
        readExact(inp, length)
    }

    override fun close() {
        runCatching { cmdSocket?.close() }
        runCatching { evtSocket?.close() }
        cmdSocket = null
        evtSocket = null
        cmdIn = null
        cmdOut = null
        evtIn = null
        evtOut = null
    }

    private suspend fun <T> runCancellableIo(block: () -> T): T = withContext(Dispatchers.IO) {
        suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { close() }
            try {
                val result = block()
                if (cont.isActive) cont.resume(result)
            } catch (t: Throwable) {
                if (cont.isActive) cont.resumeWithException(t)
            }
        }
    }

    private fun readExact(inp: InputStream, length: Int): ByteArray {
        val buf = ByteArray(length)
        var offset = 0
        while (offset < length) {
            val read = inp.read(buf, offset, length - offset)
            if (read < 0) throw EOFException("PTP/IP soketi kapandı ($offset/$length bayt okundu)")
            offset += read
        }
        return buf
    }

    companion object {
        fun findWifiNetwork(context: Context): Network? {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return null
            val active = cm.activeNetwork
            if (active != null && isNonVpnWifi(cm, active)) {
                return active
            }
            @Suppress("DEPRECATION")
            return cm.allNetworks.firstOrNull { net -> isNonVpnWifi(cm, net) }
        }

        private fun isNonVpnWifi(cm: ConnectivityManager, network: Network): Boolean {
            val caps = cm.getNetworkCapabilities(network) ?: return false
            return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
        }
    }
}
