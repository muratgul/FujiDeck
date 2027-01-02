package com.muratgul.xt5tether.wifi

import android.content.Context
import android.net.ConnectivityManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.net.InetSocketAddress
import javax.net.SocketFactory

data class DiscoveredWifiEndpoint(
    val host: String,
    val port: Int,
    val source: String
)

/**
 * Scans the active Wi-Fi subnet and known Fujifilm AP addresses for an open PTP/IP port (15740).
 */
object WifiCameraDiscovery {
    suspend fun scanForPtpIpCameras(
        context: Context,
        port: Int = 15740,
        preferredHost: String? = null
    ): List<DiscoveredWifiEndpoint> = withContext(Dispatchers.IO) {
        val wifiNet = AndroidPtpIpTransport.findWifiNetwork(context) ?: return@withContext emptyList()
        val factory: SocketFactory = wifiNet.socketFactory

        val candidates = linkedMapOf<String, String>()
        if (!preferredHost.isNullOrBlank()) {
            candidates[preferredHost.trim()] = "Kayıtlı IP"
        }
        candidates.putIfAbsent("192.168.0.1", "Fujifilm AP varsayılanı")
        candidates.putIfAbsent("192.168.1.1", "Alternatif AP varsayılanı")

        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val linkProps = if (wifiNet != null && cm != null) cm.getLinkProperties(wifiNet) else null
        linkProps?.routes?.forEach { route ->
            val gw = route.gateway as? Inet4Address ?: return@forEach
            val hostAddr = gw.hostAddress ?: return@forEach
            if (!gw.isLoopbackAddress) {
                candidates.putIfAbsent(hostAddr, "Wi-Fi Ağ Geçidi")
            }
        }

        // Also scan the /24 subnet of the local Wi-Fi IPv4 address.
        val localIpv4 = linkProps?.linkAddresses
            ?.mapNotNull { it.address as? Inet4Address }
            ?.firstOrNull { !it.isLoopbackAddress }
            ?.hostAddress

        if (localIpv4 != null) {
            val parts = localIpv4.split('.')
            if (parts.size == 4) {
                val prefix = "${parts[0]}.${parts[1]}.${parts[2]}"
                for (lastOctet in 1..254) {
                    val ip = "$prefix.$lastOctet"
                    if (ip != localIpv4) {
                        candidates.putIfAbsent(ip, "Yerel Wi-Fi alt ağı")
                    }
                }
            }
        }

        val semaphore = Semaphore(32)
        val found = coroutineScope {
            candidates.entries.map { (ip, label) ->
                async {
                    semaphore.withPermit {
                        if (isPortOpen(factory, ip, port, timeoutMs = 320)) {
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

    private fun isPortOpen(factory: SocketFactory, host: String, port: Int, timeoutMs: Int): Boolean {
        return try {
            factory.createSocket().use { socket ->
                socket.connect(InetSocketAddress(host, port), timeoutMs)
                true
            }
        } catch (_: Exception) {
            false
        }
    }
}
