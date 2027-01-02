package com.muratgul.xt5tether

import android.Manifest
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import kotlinx.coroutines.launch
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.muratgul.xt5tether.data.TetherSettingsStore
import com.muratgul.xt5tether.discovery.DiscoveryLogger
import com.muratgul.xt5tether.service.TetherForegroundService
import com.muratgul.xt5tether.service.TetherSessionStore
import com.muratgul.xt5tether.service.TetherUiState
import com.muratgul.xt5tether.ui.TetherScreen
import com.muratgul.xt5tether.ui.WifiUiState
import com.muratgul.xt5tether.wifi.WifiCameraDiscovery
import com.muratgul.xt5tether.wifi.WifiDiscoveryRunner
import com.muratgul.xt5tether.ui.theme.Xt5TetherTheme
import com.muratgul.xt5tether.usb.UsbDeviceFinder

class MainActivity : ComponentActivity() {

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* best effort */ }

    private val usbPermissionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == ACTION_USB_PERMISSION) {
                val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                val device = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
                }
                if (granted && device != null) {
                    startDiscoveryService(device)
                } else {
                    TetherSessionStore.update(TetherUiState.Error("USB erişim izni reddedildi."))
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        val filter = IntentFilter(ACTION_USB_PERMISSION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(usbPermissionReceiver, filter, RECEIVER_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(usbPermissionReceiver, filter)
        }

        handleUsbIntent(intent)

        setContent {
            var settings by remember { mutableStateOf(TetherSettingsStore.load(this)) }
            var maxBrightness by remember { mutableStateOf(false) }
            var wifiUiState by remember { mutableStateOf(WifiUiState()) }
            val uiScope = rememberCoroutineScope()

            LaunchedEffect(maxBrightness) {
                val lp = window.attributes
                lp.screenBrightness = if (maxBrightness) 1.0f else -1.0f
                window.attributes = lp
            }

            Xt5TetherTheme(mode = settings.themeMode) {
                val state by TetherSessionStore.state.collectAsStateWithLifecycle()
                val view = LocalView.current
                val systemDark = isSystemInDarkTheme()
                val isDarkScreen = state is TetherUiState.Connected ||
                    settings.themeMode == com.muratgul.xt5tether.ui.theme.AppThemeMode.DARK ||
                    (settings.themeMode == com.muratgul.xt5tether.ui.theme.AppThemeMode.SYSTEM && systemDark)
                SideEffect {
                    val controller = WindowCompat.getInsetsController(window, view)
                    controller.isAppearanceLightStatusBars = !isDarkScreen
                    controller.isAppearanceLightNavigationBars = !isDarkScreen
                }
                val isDebuggable = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
                TetherScreen(
                    state = state,
                    settings = settings,
                    maxBrightness = maxBrightness,
                    isDebuggable = isDebuggable,
                    onSettingsChange = { updated ->
                        settings = updated
                        TetherSettingsStore.save(this, updated)
                    },
                    onToggleMaxBrightness = { maxBrightness = !maxBrightness },
                    onTogglePhotoStar = { baseName ->
                        uiScope.launch { TetherSessionStore.togglePhotoStar(baseName) }
                    },
                    onConnectClick = { requestConnect() },
                    onConnectSimulatedClick = { startSimulatedService() },
                    wifiUiState = wifiUiState,
                    onScanWifiClick = {
                        if (!wifiUiState.isScanning && !wifiUiState.isDiscovering) {
                            wifiUiState = wifiUiState.copy(isScanning = true, scanNotice = null)
                            uiScope.launch {
                                val found = WifiCameraDiscovery.scanForPtpIpCameras(
                                    context = this@MainActivity,
                                    port = settings.wifiPort,
                                    preferredHost = settings.wifiHost
                                )
                                wifiUiState = wifiUiState.copy(
                                    isScanning = false,
                                    discoveredEndpoints = found,
                                    scanNotice = if (found.isEmpty()) {
                                        "Açık PTP/IP (port ${settings.wifiPort}) kamerası bulunamadı. IP'yi elle girip deneyebilirsiniz."
                                    } else {
                                        "${found.size} aday bulundu."
                                    }
                                )
                                if (found.isNotEmpty() && settings.wifiHost != found.first().host) {
                                    val updated = settings.copy(wifiHost = found.first().host)
                                    settings = updated
                                    TetherSettingsStore.save(this@MainActivity, updated)
                                }
                            }
                        }
                    },
                    onRunWifiDiscoveryClick = { host, port ->
                        if (!wifiUiState.isDiscovering) {
                            val updated = settings.copy(wifiHost = host, wifiPort = port)
                            settings = updated
                            TetherSettingsStore.save(this@MainActivity, updated)
                            wifiUiState = wifiUiState.copy(isDiscovering = true, outcome = null)
                            uiScope.launch {
                                val outcome = WifiDiscoveryRunner.runDiscovery(
                                    context = this@MainActivity,
                                    host = host,
                                    port = port
                                )
                                wifiUiState = wifiUiState.copy(
                                    isDiscovering = false,
                                    outcome = outcome
                                )
                            }
                        }
                    },
                    onToggleLiveView = { enabled -> TetherSessionStore.setLiveViewEnabled(enabled) },
                    onSimulatedShot = { mode -> TetherSessionStore.triggerSimulatedShot(mode) },
                    onSharePhotoClick = { uri -> sharePhotoUri(uri) },
                    onShareLogClick = { file ->
                        val share = DiscoveryLogger.createShareIntent(this, file)
                        startActivity(Intent.createChooser(share, "Keşif Logunu Paylaş"))
                    },
                    onDisconnectClick = {
                        val stopIntent = Intent(this, TetherForegroundService::class.java).apply {
                            action = TetherForegroundService.ACTION_STOP
                        }
                        startService(stopIntent)
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleUsbIntent(intent)
    }

    private fun handleUsbIntent(intent: Intent?) {
        if (intent?.action == UsbManager.ACTION_USB_DEVICE_ATTACHED) {
            val device = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
            }
            if (device != null) {
                connectOrRequestPermission(device)
                return
            }
        }
        val usbManager = getSystemService(USB_SERVICE) as UsbManager
        val found = UsbDeviceFinder.findFujifilmDevice(usbManager)
        if (found != null && TetherSessionStore.state.value is TetherUiState.Disconnected) {
            connectOrRequestPermission(found)
        } else if (TetherSessionStore.state.value is TetherUiState.Disconnected) {
            TetherSessionStore.update(
                TetherUiState.Disconnected(UsbDeviceFinder.describeAttachedDevices(usbManager))
            )
        }
    }

    private fun requestConnect() {
        val usbManager = getSystemService(USB_SERVICE) as UsbManager
        val device = UsbDeviceFinder.findFujifilmDevice(usbManager)
        if (device == null) {
            val attached = UsbDeviceFinder.describeAttachedDevices(usbManager)
            val message = if (attached.isEmpty()) {
                "Hiçbir USB cihazı algılanmadı. Kabloyu (veri destekli USB-C), telefonun OTG ayarını ve makinenin USB TETHER SHOOTING AUTO modunu kontrol edin."
            } else {
                "Fujifilm X-T5 (VID 04CB) bulunamadı. Algılanan diğer USB cihazları aşağıda listelendi."
            }
            TetherSessionStore.update(
                TetherUiState.Disconnected(
                    attachedUsbSummary = attached,
                    scanMessage = message
                )
            )
            return
        }
        connectOrRequestPermission(device)
    }

    private fun connectOrRequestPermission(device: UsbDevice) {
        val usbManager = getSystemService(USB_SERVICE) as UsbManager
        if (usbManager.hasPermission(device)) {
            startDiscoveryService(device)
        } else {
            val permissionIntent = Intent(ACTION_USB_PERMISSION).apply {
                setPackage(packageName)
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
            val pi = PendingIntent.getBroadcast(this, 0, permissionIntent, flags)
            usbManager.requestPermission(device, pi)
        }
    }

    private fun startDiscoveryService(device: UsbDevice) {
        val svcIntent = Intent(this, TetherForegroundService::class.java).apply {
            action = TetherForegroundService.ACTION_CONNECT_AND_DISCOVER
            putExtra(TetherForegroundService.EXTRA_USB_DEVICE, device)
        }
        ContextCompat.startForegroundService(this, svcIntent)
    }

    private fun startSimulatedService() {
        val svcIntent = Intent(this, TetherForegroundService::class.java).apply {
            action = TetherForegroundService.ACTION_CONNECT_SIMULATED
        }
        ContextCompat.startForegroundService(this, svcIntent)
    }

    private fun sharePhotoUri(uri: Uri) {
        val share = Intent(Intent.ACTION_SEND).apply {
            type = "image/*"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(share, "Fotoğrafı Paylaş"))
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(usbPermissionReceiver) }
        super.onDestroy()
    }

    companion object {
        private const val ACTION_USB_PERMISSION = "com.muratgul.xt5tether.USB_PERMISSION"
    }
}
