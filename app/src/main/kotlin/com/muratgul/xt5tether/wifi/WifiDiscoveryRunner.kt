package com.muratgul.xt5tether.wifi

import android.content.Context
import com.muratgul.xt5tether.discovery.DiscoveryLogger
import com.muratgul.xt5tether.ptp.FujiSession
import com.muratgul.xt5tether.ptp.PtpConstants
import com.muratgul.xt5tether.ptp.PtpIpHandshakeResult
import com.muratgul.xt5tether.ptp.PtpIpSession
import kotlinx.coroutines.delay
import java.io.File
import java.time.Instant

data class WifiDiscoveryOutcome(
    val success: Boolean,
    val summary: String,
    val reportText: String,
    val logFile: File
)

/**
 * Phase 1 Wi-Fi PTP/IP discovery runner:
 * Connects to [host]:[port], records the PTP/IP handshake trace, and runs [FujiSession.discover].
 * Saves a shareable report even if handshake or PTP discovery fails partway through.
 */
object WifiDiscoveryRunner {
    suspend fun runDiscovery(
        context: Context,
        host: String,
        port: Int
    ): WifiDiscoveryOutcome {
        val transport = AndroidPtpIpTransport(context)
        val session = PtpIpSession(transport)
        var handshake: PtpIpHandshakeResult? = null
        val timestamp = Instant.now().toString()

        return try {
            val localIpv4 = AndroidPtpIpTransport.findLocalWifiIpv4(context)?.address
                ?: throw IllegalStateException("Aktif Wi-Fi ağı bulunamadı. Önce telefonunuzu kamerayla aynı Wi-Fi ağına bağlayın.")
            val pcssHits = WifiCameraDiscovery.discoverPcssCameras(
                context = context,
                preferredHost = host,
                listenTimeoutMs = 2500,
                stopAfterFirst = true
            )
            val resolvedHost = pcssHits.firstOrNull()?.host ?: host
            val resolvedPort = pcssHits.firstOrNull()?.port ?: port
            if (pcssHits.isNotEmpty()) {
                delay(250L)
            }

            handshake = session.connectAndInitFujiPcss(
                host = resolvedHost,
                port = resolvedPort,
                localIpv4 = localIpv4,
                timeoutMs = 6000
            )
            val fuji = FujiSession(session)
            val discovery = fuji.discover(
                usbVendorId = PtpConstants.FUJI_VENDOR_ID,
                usbProductId = PtpConstants.FUJI_XT5_PRODUCT_ID,
                usbDeviceName = "ptpip://$resolvedHost:$resolvedPort",
                timestampIso = timestamp
            )
            runCatching { fuji.close() }

            val isFujifilm = discovery.deviceInfo.manufacturer.contains("FUJI", ignoreCase = true) ||
                discovery.deviceInfo.vendorExtensionDesc.contains("Fuji", ignoreCase = true)

            val report = buildString {
                appendLine("=== X-T5 Wi-Fi PTP/IP Keşif Raporu ===")
                appendLine("Zaman: $timestamp")
                appendLine("Hedef: $host:$port")
                appendLine("Ağ: ${transport.boundWifiSummary}")
                appendLine("Üretici Doğrulaması: ${if (isFujifilm) "FUJIFILM doğrulandı" else "UYARI: Fujifilm değil (${discovery.deviceInfo.manufacturer})"}")
                appendLine("Kamera Adı (ACK): ${handshake.cameraName.ifBlank { "(boş)" }}")
                appendLine("Bağlantı No: ${handshake.connectionNumber}")
                appendLine("Kamera GUID: ${handshake.cameraGuidHex}")
                appendLine()
                appendLine("--- PTP/IP El Sıkışma İzi ---")
                handshake.trace.forEach { appendLine("  $it") }
                appendLine()
                appendLine(discovery.formatReport())
            }
            val file = DiscoveryLogger.saveLog(context, report)
            WifiDiscoveryOutcome(
                success = isFujifilm,
                summary = if (isFujifilm) {
                    "Wi-Fi keşfi başarılı: ${discovery.deviceInfo.model} (${discovery.deviceInfo.deviceVersion})"
                } else {
                    "UYARI: Bağlanılan cihaz Fujifilm değil (${discovery.deviceInfo.manufacturer} ${discovery.deviceInfo.model})."
                },
                reportText = report,
                logFile = file
            )
        } catch (e: Exception) {
            val report = buildString {
                appendLine("=== X-T5 Wi-Fi PTP/IP Keşif Raporu (HATA) ===")
                appendLine("Zaman: $timestamp")
                appendLine("Hedef: $host:$port")
                appendLine("Ağ: ${transport.boundWifiSummary}")
                if (handshake != null) {
                    appendLine("Kamera Adı (ACK): ${handshake.cameraName}")
                    appendLine("Bağlantı No: ${handshake.connectionNumber}")
                    appendLine("--- PTP/IP El Sıkışma İzi ---")
                    handshake.trace.forEach { appendLine("  $it") }
                }
                appendLine()
                appendLine("Hata: ${e::class.simpleName}: ${e.message}")
                appendLine()
                appendLine(e.stackTraceToString())
            }
            val file = DiscoveryLogger.saveLog(context, report)
            WifiDiscoveryOutcome(
                success = false,
                summary = "Wi-Fi keşif hatası: ${e.message ?: e::class.simpleName}",
                reportText = report,
                logFile = file
            )
        } finally {
            transport.close()
        }
    }
}
