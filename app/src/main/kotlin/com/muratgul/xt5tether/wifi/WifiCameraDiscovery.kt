package com.muratgul.xt5tether.wifi

import android.content.Context
import android.net.ConnectivityManager
import com.muratgul.xt5tether.ptp.PtpIpConstants
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import javax.net.SocketFactory

data class DiscoveredWifiEndpoint(
    val host: String,
    val port: Int,
    val source: String
)

data class PcssCameraAnnouncement(
    val host: String,
    val port: Int,
    val cameraName: String,
    val rawNotify: String
)

/**
 * Discovers Fujifilm Wireless Tether Shooting (PCSS) cameras via UDP 51562 DISCOVERY + TCP 51560 NOTIFY,
 * and falls back to scanning the active Wi-Fi subnet for an already-open PTP/IP port (15740).
 */
object WifiCameraDiscovery {
    /**
     * Runs Fujifilm's PCSS discovery handshake:
     * 1. Listens on TCP 51560
     * 2. Sends UDP 51562 "DISCOVERY * HTTP/1.1 / SERVICE: PCSS/1.0" (null-terminated)
     * 3. Accepts camera TCP callback on 51560, reads NOTIFY, replies "HTTP/1.1 200 OK\r\n"
     * This both discovers the camera's IP/model AND wakes up its TCP 15740 PTP/IP listener.
     */
    suspend fun discoverPcssCameras(
        context: Context,
        preferredHost: String? = null,
        listenTimeoutMs: Int = 3500,
        stopAfterFirst: Boolean = false
    ): List<PcssCameraAnnouncement> = withContext(Dispatchers.IO) {
        val wifiNet = AndroidPtpIpTransport.findWifiNetwork(context)
        val localAddr = AndroidPtpIpTransport.findLocalWifiIpv4(context) ?: return@withContext emptyList()
        val localIp = localAddr.hostAddress ?: return@withContext emptyList()

        val found = linkedMapOf<String, PcssCameraAnnouncement>()
        var server: ServerSocket? = null
        var udp: DatagramSocket? = null
        try {
            server = ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress(PtpIpConstants.FUJI_PCSS_TCP_NOTIFY_PORT))
            }
            udp = DatagramSocket(InetSocketAddress(localAddr, 0)).apply {
                broadcast = true
            }
            if (wifiNet != null) {
                runCatching { wifiNet.bindSocket(udp) }
            }

            val payload = "DISCOVERY * HTTP/1.1\r\nHOST: $localIp\r\nMX: 5\r\nSERVICE: PCSS/1.0\r\n\u0000"
                .toByteArray(Charsets.US_ASCII)

            val targets = linkedSetOf<String>()
            if (!preferredHost.isNullOrBlank()) {
                targets += preferredHost.trim()
            }
            val parts = localIp.split('.')
            if (parts.size == 4) {
                targets += "${parts[0]}.${parts[1]}.${parts[2]}.255"
            }
            targets += "255.255.255.255"

            for (dst in targets) {
                runCatching {
                    udp.send(
                        DatagramPacket(
                            payload,
                            payload.size,
                            InetAddress.getByName(dst),
                            PtpIpConstants.FUJI_PCSS_UDP_DISCOVERY_PORT
                        )
                    )
                }
            }

            val deadline = System.currentTimeMillis() + listenTimeoutMs
            while (System.currentTimeMillis() < deadline) {
                val remaining = (deadline - System.currentTimeMillis()).toInt().coerceAtLeast(100)
                server.soTimeout = remaining
                val camSock = try {
                    server.accept()
                } catch (_: SocketTimeoutException) {
                    break
                }
                camSock.use { sock ->
                    sock.soTimeout = 2000
                    val buf = ByteArray(4096)
                    val read = runCatching { sock.getInputStream().read(buf) }.getOrDefault(-1)
                    val raw = if (read > 0) String(buf, 0, read, Charsets.UTF_8) else ""
                    val ok = "HTTP/1.1 200 OK\r\n".toByteArray(Charsets.US_ASCII)
                    runCatching {
                        sock.getOutputStream().write(ok)
                        sock.getOutputStream().flush()
                    }
                    val remoteIp = sock.inetAddress?.hostAddress.orEmpty()
                    val parsed = parsePcssNotify(raw, fallbackHost = remoteIp)
                    if (parsed != null) {
                        found[parsed.host] = parsed
                        if (stopAfterFirst && (preferredHost.isNullOrBlank() || parsed.host == preferredHost.trim())) {
                            return@withContext found.values.toList()
                        }
                    }
                }
            }
        } catch (_: Exception) {
            // Best-effort discovery; caller can still fall back to direct TCP scan
        } finally {
            runCatching { udp?.close() }
            runCatching { server?.close() }
        }
        found.values.toList()
    }

    private fun parsePcssNotify(raw: String, fallbackHost: String): PcssCameraAnnouncement? {
        var dscHost = fallbackHost
        var dscPort = PtpIpConstants.DEFAULT_PORT
        var cameraName = "FUJIFILM"
        raw.lineSequence().forEach { line ->
            val trimmed = line.trim().trimEnd('\u0000')
            when {
                trimmed.startsWith("DSC:", ignoreCase = true) -> {
                    val v = trimmed.substringAfter(':').trim()
                    if (v.isNotEmpty()) dscHost = v
                }
                trimmed.startsWith("DSCPORT:", ignoreCase = true) -> {
                    trimmed.substringAfter(':').trim().toIntOrNull()?.takeIf { it in 1..65535 }?.let {
                        dscPort = it
                    }
                }
                trimmed.startsWith("CAMERANAME:", ignoreCase = true) -> {
                    val v = trimmed.substringAfter(':').trim()
                    if (v.isNotEmpty()) cameraName = v
                }
            }
        }
        if (dscHost.isBlank()) return null
        return PcssCameraAnnouncement(
            host = dscHost,
            port = dscPort,
            cameraName = cameraName,
            rawNotify = raw.trimEnd('\u0000').trim()
        )
    }

    suspend fun scanForPtpIpCameras(
        context: Context,
        port: Int = PtpIpConstants.DEFAULT_PORT,
        preferredHost: String? = null
    ): List<DiscoveredWifiEndpoint> = withContext(Dispatchers.IO) {
        val wifiNet = AndroidPtpIpTransport.findWifiNetwork(context)
        val localAddr = AndroidPtpIpTransport.findLocalWifiIpv4(context) ?: return@withContext emptyList()
        val factory: SocketFactory? = wifiNet?.socketFactory

        val results = linkedMapOf<String, DiscoveredWifiEndpoint>()

        // 1. Fujifilm PCSS discovery (UDP 51562 + TCP 51560) — wakes up X-T5 Wireless Tether Shooting Fixed!
        val pcssHits = discoverPcssCameras(
            context = context,
            preferredHost = preferredHost,
            listenTimeoutMs = 3000,
            stopAfterFirst = false
        )
        pcssHits.forEach { hit ->
            results["${hit.host}:${hit.port}"] = DiscoveredWifiEndpoint(
                host = hit.host,
                port = hit.port,
                source = if (wifiNet != null) {
                    "${hit.cameraName} (Fujifilm PCSS Wi-Fi)"
                } else {
                    "${hit.cameraName} (Fujifilm PCSS Hotspot)"
                }
            )
        }
        if (results.isNotEmpty()) {
            return@withContext results.values.toList()
        }

        // 2. Fallback: scan already-open PTP/IP ports on the local subnet.
        val candidates = linkedMapOf<String, String>()
        if (!preferredHost.isNullOrBlank()) {
            candidates[preferredHost.trim()] = "Kayıtlı IP"
        }
        candidates.putIfAbsent("192.168.0.1", "Fujifilm AP varsayılanı")
        candidates.putIfAbsent("192.168.1.1", "Alternatif AP varsayılanı")

        if (wifiNet != null) {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val linkProps = cm?.getLinkProperties(wifiNet)
            linkProps?.routes?.forEach { route ->
                val gw = route.gateway as? Inet4Address ?: return@forEach
                val hostAddr = gw.hostAddress ?: return@forEach
                if (!gw.isLoopbackAddress) {
                    candidates.putIfAbsent(hostAddr, "Wi-Fi Ağ Geçidi")
                }
            }
        }

        // Also scan the /24 subnet of the local Wi-Fi or Hotspot IPv4 address.
        val localIpv4 = localAddr.hostAddress
        if (localIpv4 != null) {
            val parts = localIpv4.split('.')
            if (parts.size == 4) {
                val prefix = "${parts[0]}.${parts[1]}.${parts[2]}"
                for (lastOctet in 1..254) {
                    val ip = "$prefix.$lastOctet"
                    if (ip != localIpv4) {
                        candidates.putIfAbsent(ip, if (wifiNet != null) "Yerel Wi-Fi alt ağı" else "Hotspot alt ağı")
                    }
                }
            }
        }

        val semaphore = Semaphore(32)
        val found = coroutineScope {
            candidates.entries.map { (ip, label) ->
                async {
                    semaphore.withPermit {
                        if (isPortOpen(factory, localAddr, ip, port, timeoutMs = 320)) {
                            DiscoveredWifiEndpoint(ip, port, label)
                        } else {
                            null
                        }
                    }
                }
            }.awaitAll().filterNotNull()
        }
        found
    }

    private fun isPortOpen(
        factory: SocketFactory?,
        localAddr: Inet4Address,
        host: String,
        port: Int,
        timeoutMs: Int
    ): Boolean {
        return try {
            val socket = factory?.createSocket() ?: Socket().apply {
                bind(InetSocketAddress(localAddr, 0))
            }
            socket.use { s ->
                s.connect(InetSocketAddress(host, port), timeoutMs)
                true
            }
        } catch (_: Exception) {
            false
        }
    }
}
