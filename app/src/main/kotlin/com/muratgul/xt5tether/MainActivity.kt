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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import kotlinx.coroutines.launch
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.muratgul.xt5tether.audio.AudioLevelMonitor
import com.muratgul.xt5tether.data.TetherSettingsStore
import com.muratgul.xt5tether.discovery.CrashLogger
import com.muratgul.xt5tether.discovery.DiscoveryLogger
import com.muratgul.xt5tether.ptp.PtpConstants
import com.muratgul.xt5tether.recipe.data.RecipeStudioStore
import com.muratgul.xt5tether.recipe.data.RecipeStudioTab
import com.muratgul.xt5tether.recipe.ui.RecipeStudioHost
import com.muratgul.xt5tether.recipe.ui.theme.DarkroomColors
import com.muratgul.xt5tether.service.TetherForegroundService
import com.muratgul.xt5tether.service.TetherSessionStore
import com.muratgul.xt5tether.service.TetherUiState
import com.muratgul.xt5tether.streaming.RtmpLiveStreamer
import com.muratgul.xt5tether.ui.Lut3D
import com.muratgul.xt5tether.ui.TetherScreen
import com.muratgul.xt5tether.ui.theme.Xt5TetherTheme
import com.muratgul.xt5tether.usb.UsbDeviceFinder
import com.muratgul.xt5tether.wifi.WifiDiscoveryStore

class MainActivity : ComponentActivity() {

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* best effort */ }

    private val blePermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            RecipeStudioStore.refreshBlePermissionState(applicationContext)
        }

    private fun requestBlePermissions() {
        val perms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT
            )
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        blePermissionLauncher.launch(perms)
    }

    private var onAudioPermissionResult: ((Boolean) -> Unit)? = null
    private val audioPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            onAudioPermissionResult?.invoke(granted)
        }

    private val audioLevelMonitor = AudioLevelMonitor()
    private val rtmpLiveStreamer = RtmpLiveStreamer()

    private var onLutPickedCallback: ((Lut3D?, String) -> Unit)? = null
    private val cubeLutPickerLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@registerForActivityResult
            val result = runCatching {
                contentResolver.openInputStream(uri)?.use { inp ->
                    Lut3D.parseCube(inp, fallbackName = "Özel .cube LUT")
                } ?: error("Dosya açılamadı")
            }
            result.onSuccess { lut ->
                onLutPickedCallback?.invoke(lut, "Yüklendi: ${lut.name} (${lut.size}³)")
            }.onFailure { err ->
                onLutPickedCallback?.invoke(null, "LUT yüklenemedi: ${err.message}")
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        CrashLogger.install(applicationContext)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        ensureAppUsbPermissionReceiver(applicationContext)

        if (savedInstanceState == null) {
            handleUsbIntent(intent)
        }

        setContent {
            var settings by remember { mutableStateOf(TetherSettingsStore.load(this)) }
            var maxBrightness by remember { mutableStateOf(false) }
            var crashLogFile by remember { mutableStateOf(CrashLogger.getLatestCrashLog(this)) }
            val wifiUiState by WifiDiscoveryStore.uiState.collectAsStateWithLifecycle()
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
                DarkroomColors.applyDarkTheme(isDarkScreen)
                SideEffect {
                    val controller = WindowCompat.getInsetsController(window, view)
                    controller.isAppearanceLightStatusBars = !isDarkScreen
                    controller.isAppearanceLightNavigationBars = !isDarkScreen
                }
                val isDebuggable = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
                var activeMainTab by remember { mutableStateOf(0) } // 0=Tether, 1=BLE Slot, 2=Tariflerim, 3=Kütüphane, 4=Editör
                val showFullScreenTether = state is TetherUiState.Connected || state is TetherUiState.Connecting

                val renderTetherScreen: @Composable () -> Unit = {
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
                            WifiDiscoveryStore.scan(
                                appContext = applicationContext,
                                settings = settings,
                                onHostUpdated = { settings = it }
                            )
                        },
                        onRunWifiDiscoveryClick = { host, port ->
                            WifiDiscoveryStore.runDiscovery(
                                appContext = applicationContext,
                                settings = settings,
                                host = host,
                                port = port,
                                onSettingsUpdated = { settings = it }
                            )
                        },
                        onConnectWifiTetherClick = { host, port ->
                            val updated = settings.copy(wifiHost = host, wifiPort = port)
                            settings = updated
                            TetherSettingsStore.save(this, updated)
                            startWifiTetherService(host, port)
                        },
                        crashLogFile = crashLogFile,
                        onShareCrashLogClick = { file ->
                            val share = CrashLogger.createShareIntent(this, file)
                            startActivity(Intent.createChooser(share, "Hata Logunu Paylaş"))
                        },
                        onDismissCrashLogClick = {
                            CrashLogger.clearCrashLog(this)
                            crashLogFile = null
                        },
                        onImportCubeLut = { callback ->
                            onLutPickedCallback = callback
                            cubeLutPickerLauncher.launch(arrayOf("*/*"))
                        },
                        audioReading = audioLevelMonitor.reading.collectAsStateWithLifecycle().value,
                        rtmpState = rtmpLiveStreamer.state.collectAsStateWithLifecycle().value,
                        onSetAudioMeterEnabled = { enabled, onResult ->
                            if (!enabled) {
                                audioLevelMonitor.stop()
                                onResult(false)
                            } else if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                                audioLevelMonitor.start()
                                onResult(true)
                            } else {
                                onAudioPermissionResult = { granted ->
                                    if (granted) audioLevelMonitor.start()
                                    onResult(granted)
                                }
                                audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        },
                        onSubmitRtmpFrame = { bmp -> rtmpLiveStreamer.submitFrame(bmp) },
                        onStartRtmpStream = { url, key, fps -> rtmpLiveStreamer.start(serverUrl = url, streamKey = key, fps = fps) },
                        onStopRtmpStream = { rtmpLiveStreamer.stop() },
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

                if (showFullScreenTether) {
                    renderTetherScreen()
                } else {
                    Scaffold(
                        containerColor = DarkroomColors.Background,
                        bottomBar = {
                            Column {
                                HorizontalDivider(color = DarkroomColors.Border, thickness = 1.dp)
                                NavigationBar(
                                    containerColor = DarkroomColors.Surface,
                                    tonalElevation = 0.dp
                                ) {
                                    val tabs = listOf(
                                        Triple(0, "Tether", Icons.Rounded.CameraAlt),
                                        Triple(1, "BLE Slot", Icons.Rounded.Bluetooth),
                                        Triple(2, "Tariflerim", Icons.Rounded.CollectionsBookmark),
                                        Triple(3, "Kütüphane", Icons.Rounded.AutoAwesome),
                                        Triple(4, "Editör", Icons.Rounded.Tune)
                                    )
                                    tabs.forEach { (idx, label, icon) ->
                                        NavigationBarItem(
                                            selected = activeMainTab == idx,
                                            onClick = { activeMainTab = idx },
                                            icon = { Icon(imageVector = icon, contentDescription = label) },
                                            label = { Text(text = label, maxLines = 1) },
                                            colors = NavigationBarItemDefaults.colors(
                                                selectedIconColor = DarkroomColors.FujiGreen,
                                                selectedTextColor = DarkroomColors.FujiGreen,
                                                unselectedIconColor = DarkroomColors.TextMuted,
                                                unselectedTextColor = DarkroomColors.TextMuted,
                                                indicatorColor = DarkroomColors.FujiGreenContainer
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    ) { navPadding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(bottom = navPadding.calculateBottomPadding())
                        ) {
                            val mapRecipeTab: (RecipeStudioTab) -> Unit = { tab ->
                                activeMainTab = when (tab) {
                                    RecipeStudioTab.CAMERA -> 1
                                    RecipeStudioTab.MY_RECIPES -> 2
                                    RecipeStudioTab.LIBRARY -> 3
                                    RecipeStudioTab.EDITOR -> 4
                                }
                            }
                            when (activeMainTab) {
                                0 -> renderTetherScreen()
                                1 -> RecipeStudioHost(
                                    activeTab = RecipeStudioTab.CAMERA,
                                    onSelectTab = mapRecipeTab,
                                    onRequestBlePermissions = { requestBlePermissions() }
                                )
                                2 -> RecipeStudioHost(
                                    activeTab = RecipeStudioTab.MY_RECIPES,
                                    onSelectTab = mapRecipeTab,
                                    onRequestBlePermissions = { requestBlePermissions() }
                                )
                                3 -> RecipeStudioHost(
                                    activeTab = RecipeStudioTab.LIBRARY,
                                    onSelectTab = mapRecipeTab,
                                    onRequestBlePermissions = { requestBlePermissions() }
                                )
                                4 -> RecipeStudioHost(
                                    activeTab = RecipeStudioTab.EDITOR,
                                    onSelectTab = mapRecipeTab,
                                    onRequestBlePermissions = { requestBlePermissions() }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleUsbIntent(intent)
    }

    private fun handleUsbIntent(intent: Intent?) {
        if (TetherSessionStore.state.value !is TetherUiState.Disconnected) {
            return
        }
        val usbManager = getSystemService(USB_SERVICE) as UsbManager
        if (intent?.action == UsbManager.ACTION_USB_DEVICE_ATTACHED) {
            val device = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
            }
            if (device != null && device.vendorId == PtpConstants.FUJI_VENDOR_ID) {
                connectOrRequestPermission(device)
                return
            }
        }
        val found = UsbDeviceFinder.findFujifilmDevice(usbManager)
        if (found != null) {
            connectOrRequestPermission(found)
        } else {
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
        startDiscoveryService(applicationContext, device)
    }

    private fun startSimulatedService() {
        val svcIntent = Intent(this, TetherForegroundService::class.java).apply {
            action = TetherForegroundService.ACTION_CONNECT_SIMULATED
        }
        ContextCompat.startForegroundService(this, svcIntent)
    }

    private fun startWifiTetherService(host: String, port: Int) {
        val svcIntent = Intent(this, TetherForegroundService::class.java).apply {
            action = TetherForegroundService.ACTION_CONNECT_WIFI
            putExtra(TetherForegroundService.EXTRA_WIFI_HOST, host)
            putExtra(TetherForegroundService.EXTRA_WIFI_PORT, port)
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
        audioLevelMonitor.stop()
        rtmpLiveStreamer.stop()
        super.onDestroy()
    }

    companion object {
        private const val ACTION_USB_PERMISSION = "com.muratgul.xt5tether.USB_PERMISSION"

        @Volatile
        private var receiverRegistered = false

        private val appUsbPermissionReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (context == null || intent?.action != ACTION_USB_PERMISSION) return
                val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                val device = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
                }
                if (granted && device != null && device.vendorId == PtpConstants.FUJI_VENDOR_ID) {
                    startDiscoveryService(context.applicationContext, device)
                } else {
                    TetherSessionStore.update(TetherUiState.Error("USB erişim izni reddedildi."))
                }
            }
        }

        @Synchronized
        private fun ensureAppUsbPermissionReceiver(appContext: Context) {
            if (receiverRegistered) return
            val filter = IntentFilter(ACTION_USB_PERMISSION)
            ContextCompat.registerReceiver(
                appContext,
                appUsbPermissionReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            receiverRegistered = true
        }

        private fun startDiscoveryService(appContext: Context, device: UsbDevice) {
            val svcIntent = Intent(appContext, TetherForegroundService::class.java).apply {
                action = TetherForegroundService.ACTION_CONNECT_AND_DISCOVER
                putExtra(TetherForegroundService.EXTRA_USB_DEVICE, device)
            }
            ContextCompat.startForegroundService(appContext, svcIntent)
        }
    }
}
