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
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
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
        connectSockets(host = host, port = port, timeoutMs = timeoutMs, openEventSocket = true)
    }

    override suspend fun connectCommandOnly(host: String, port: Int, timeoutMs: Int) {
        connectSockets(host = host, port = port, timeoutMs = timeoutMs, openEventSocket = false)
    }

    private suspend fun connectSockets(
        host: String,
        port: Int,
        timeoutMs: Int,
        openEventSocket: Boolean
    ) {
        runCancellableIo {
            close()
            val wifiNetwork = findWifiNetwork(context)
            val hotspotAddr = if (wifiNetwork == null) findHotspotIpv4() else null
            if (wifiNetwork == null && hotspotAddr == null) {
                throw IOException("Aktif Wi-Fi veya Hotspot ağı bulunamadı. Önce kamerayla aynı Wi-Fi ağına bağlanın veya telefon Hotspot'unu açın.")
            }

            boundWifiSummary = if (wifiNetwork != null) {
                "Wi-Fi ağına bağlı soket ($wifiNetwork)"
            } else {
                "Telefon Hotspot soketi (${hotspotAddr?.hostAddress})"
            }

            fun createBoundSocket(): Socket {
                return if (wifiNetwork != null) {
                    wifiNetwork.socketFactory.createSocket()
                } else {
                    Socket().apply {
                        bind(InetSocketAddress(hotspotAddr, 0))
                    }
                }
            }

            val cmd = createBoundSocket()
            cmdSocket = cmd
            try {
                cmd.tcpNoDelay = true
                cmd.soTimeout = timeoutMs
                cmd.connect(InetSocketAddress(host, port), timeoutMs)
                cmdIn = cmd.getInputStream()
                cmdOut = cmd.getOutputStream()

                if (openEventSocket) {
                    val evt = createBoundSocket()
                    evtSocket = evt
                    evt.tcpNoDelay = true
                    evt.soTimeout = timeoutMs
                    evt.connect(InetSocketAddress(host, port), timeoutMs)
                    evtIn = evt.getInputStream()
                    evtOut = evt.getOutputStream()
                }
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

        fun findLocalWifiIpv4(context: Context): Inet4Address? {
            val wifiNet = findWifiNetwork(context)
            if (wifiNet != null) {
                val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                val linkProps = cm?.getLinkProperties(wifiNet)
                val wifiAddr = linkProps?.linkAddresses
                    ?.mapNotNull { it.address as? Inet4Address }
                    ?.firstOrNull { !it.isLoopbackAddress }
                if (wifiAddr != null) return wifiAddr
            }
            return findHotspotIpv4()
        }

        /**
         * Fallback for Android Personal Hotspot (AP) mode when no client TRANSPORT_WIFI exists.
         * Looks for an active local Wi-Fi AP interface (ap0, swlan0, wlan1, softap0, etc.) with a private IPv4.
         */
        fun findHotspotIpv4(): Inet4Address? {
            val ifaces = runCatching { NetworkInterface.getNetworkInterfaces()?.toList().orEmpty() }
                .getOrDefault(emptyList())
            val preferred = ifaces.filter { nif ->
                runCatching { nif.isUp && !nif.isLoopback }.getOrDefault(false) &&
                    isWifiOrApInterfaceName(nif.name.orEmpty())
            }
            for (nif in preferred) {
                val addr = nif.inetAddresses.toList()
                    .filterIsInstance<Inet4Address>()
                    .firstOrNull { !it.isLoopbackAddress && it.isSiteLocalAddress }
                if (addr != null) return addr
            }
            return null
        }

        fun hasWifiOrHotspot(context: Context): Boolean {
            return findWifiNetwork(context) != null || findHotspotIpv4() != null
        }

        private fun isWifiOrApInterfaceName(rawName: String): Boolean {
            val name = rawName.lowercase()
            if (name.startsWith("rmnet") || name.startsWith("ccmni") ||
                name.startsWith("tun") || name.startsWith("ppp") ||
                name.startsWith("dummy") || name.startsWith("lo")
            ) {
                return false
            }
            return name.startsWith("ap") ||
                name.startsWith("swlan") ||
                name.startsWith("softap") ||
                name.startsWith("wlan") ||
                name.startsWith("wifi")
        }

        private fun isNonVpnWifi(cm: ConnectivityManager, network: Network): Boolean {
            val caps = cm.getNetworkCapabilities(network) ?: return false
            return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
        }
    }
}
