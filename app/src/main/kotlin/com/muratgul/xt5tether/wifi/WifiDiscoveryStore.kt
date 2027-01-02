package com.muratgul.xt5tether.wifi

import android.content.Context
import com.muratgul.xt5tether.data.TetherSettings
import com.muratgul.xt5tether.data.TetherSettingsStore
import com.muratgul.xt5tether.ui.WifiUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Process-scoped holder for Wi-Fi scan and Phase 1 discovery state so screen rotation
 * or Activity recreation does not cancel an in-flight network scan or handshake.
 */
object WifiDiscoveryStore {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _uiState = MutableStateFlow(WifiUiState())
    val uiState: StateFlow<WifiUiState> = _uiState.asStateFlow()

    fun scan(
        appContext: Context,
        settings: TetherSettings,
        onHostUpdated: (TetherSettings) -> Unit
    ) {
        val current = _uiState.value
        if (current.isScanning || current.isDiscovering) return
        _uiState.update { it.copy(isScanning = true, scanNotice = null) }

        scope.launch {
            val found = WifiCameraDiscovery.scanForPtpIpCameras(
                context = appContext,
                port = settings.wifiPort,
                preferredHost = settings.wifiHost
            )
            val wifiAvailable = AndroidPtpIpTransport.hasWifiOrHotspot(appContext)
            _uiState.update {
                it.copy(
                    isScanning = false,
                    discoveredEndpoints = found,
                    scanNotice = when {
                        !wifiAvailable ->
                            "Aktif Wi-Fi veya Hotspot ağı algılanmadı. Kamerayla aynı Wi-Fi ağına bağlanın veya telefon Hotspot'unu açın."
                        found.isEmpty() ->
                            "Açık PTP/IP (port ${settings.wifiPort}) kamerası bulunamadı. IP'yi elle girip deneyebilirsiniz."
                        else ->
                            "${found.size} aday bulundu."
                    }
                )
            }
            if (found.isNotEmpty() && settings.wifiHost != found.first().host) {
                val updated = settings.copy(wifiHost = found.first().host)
                TetherSettingsStore.save(appContext, updated)
                onHostUpdated(updated)
            }
        }
    }

    fun runDiscovery(
        appContext: Context,
        settings: TetherSettings,
        host: String,
        port: Int,
        onSettingsUpdated: (TetherSettings) -> Unit
    ) {
        if (_uiState.value.isDiscovering) return
        val updated = settings.copy(wifiHost = host, wifiPort = port)
        TetherSettingsStore.save(appContext, updated)
        onSettingsUpdated(updated)
        _uiState.update { it.copy(isDiscovering = true, outcome = null) }

        scope.launch {
            val outcome = WifiDiscoveryRunner.runDiscovery(
                context = appContext,
                host = host,
                port = port
            )
            _uiState.update {
                it.copy(
                    isDiscovering = false,
                    outcome = outcome
                )
            }
        }
    }
}
