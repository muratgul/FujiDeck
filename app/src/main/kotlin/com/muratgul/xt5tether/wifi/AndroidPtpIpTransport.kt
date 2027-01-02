package com.muratgul.xt5tether.wifi

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.muratgul.xt5tether.ptp.PtpIpTransport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import javax.net.SocketFactory

/**
 * Android TCP socket transport for PTP/IP.
 * Binds sockets to the active Wi-Fi [Network] when available so Android does not route
 * camera AP traffic over cellular data.
 */
class AndroidPtpIpTransport(
    private val context: Context
) : PtpIpTransport {
    private var cmdSocket: Socket? = null
    private var evtSocket: Socket? = null
    private var cmdIn: InputStream? = null
    private var cmdOut: OutputStream? = null
    private var evtIn: InputStream? = null
    private var evtOut: OutputStream? = null

    var boundWifiSummary: String = "Varsayılan soket"
        private set

    override suspend fun connect(host: String, port: Int, timeoutMs: Int) = withContext(Dispatchers.IO) {
        close()
        val wifiNetwork = findWifiNetwork(context)
        val factory: SocketFactory = wifiNetwork?.socketFactory ?: SocketFactory.getDefault()
        boundWifiSummary = if (wifiNetwork != null) {
            "Wi-Fi ağına bağlı soket ($wifiNetwork)"
        } else {
            "Varsayılan ağ soketi (Wi-Fi ağı tespit edilemedi)"
        }

        val cmd = factory.createSocket()
        val evt = factory.createSocket()
        try {
            cmd.tcpNoDelay = true
            cmd.soTimeout = timeoutMs
            cmd.connect(InetSocketAddress(host, port), timeoutMs)

            evt.tcpNoDelay = true
            evt.soTimeout = timeoutMs
            evt.connect(InetSocketAddress(host, port), timeoutMs)

            cmdSocket = cmd
            evtSocket = evt
            cmdIn = cmd.getInputStream()
            cmdOut = cmd.getOutputStream()
            evtIn = evt.getInputStream()
            evtOut = evt.getOutputStream()
        } catch (e: Exception) {
            runCatching { cmd.close() }
            runCatching { evt.close() }
            throw e
        }
    }

    override suspend fun writeCommand(bytes: ByteArray, timeoutMs: Int) = withContext(Dispatchers.IO) {
        val sock = cmdSocket ?: error("Command socket not connected")
        val out = cmdOut ?: error("Command output stream not available")
        sock.soTimeout = timeoutMs
        out.write(bytes)
        out.flush()
    }

    override suspend fun readCommandExact(length: Int, timeoutMs: Int): ByteArray = withContext(Dispatchers.IO) {
        val sock = cmdSocket ?: error("Command socket not connected")
        val inp = cmdIn ?: error("Command input stream not available")
        sock.soTimeout = timeoutMs
        readExact(inp, length)
    }

    override suspend fun writeEvent(bytes: ByteArray, timeoutMs: Int) = withContext(Dispatchers.IO) {
        val sock = evtSocket ?: error("Event socket not connected")
        val out = evtOut ?: error("Event output stream not available")
        sock.soTimeout = timeoutMs
        out.write(bytes)
        out.flush()
    }

    override suspend fun readEventExact(length: Int, timeoutMs: Int): ByteArray = withContext(Dispatchers.IO) {
        val sock = evtSocket ?: error("Event socket not connected")
        val inp = evtIn ?: error("Event input stream not available")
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
            @Suppress("DEPRECATION")
            return cm.allNetworks.firstOrNull { net ->
                val caps = cm.getNetworkCapabilities(net) ?: return@firstOrNull false
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
            }
        }
    }
}
