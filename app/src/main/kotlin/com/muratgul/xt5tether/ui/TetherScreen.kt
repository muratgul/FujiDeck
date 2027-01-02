package com.muratgul.xt5tether.ui

import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.Uri
import com.muratgul.xt5tether.wifi.DiscoveredWifiEndpoint
import com.muratgul.xt5tether.wifi.WifiDiscoveryOutcome
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.BrightnessHigh
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FilterBAndW
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.GridOff
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.conflate
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.muratgul.xt5tether.audio.AudioMeterReading
import com.muratgul.xt5tether.data.CapturedPhoto
import com.muratgul.xt5tether.data.TetherSettings
import com.muratgul.xt5tether.service.CameraRemoteCommand
import com.muratgul.xt5tether.service.TetherSessionStore
import com.muratgul.xt5tether.service.TetherUiState
import com.muratgul.xt5tether.streaming.RtmpStreamState
import com.muratgul.xt5tether.ui.theme.AppThemeMode
import com.muratgul.xt5tether.usb.SimCaptureMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

enum class FrameGuideAspect(val label: String, val ratio: Float?) {
    NONE("", null),
    RATIO_16_9("16:9", 16f / 9f),
    RATIO_9_16("9:16", 9f / 16f),
    RATIO_4_5("4:5", 4f / 5f),
    RATIO_1_1("1:1", 1f),
    RATIO_185_1("1.85:1", 1.85f),
    RATIO_235_1("2.35:1", 2.35f),
    RATIO_239_1("2.39:1", 2.39f);

    fun next(): FrameGuideAspect {
        val all = entries
        return all[(ordinal + 1) % all.size]
    }
}

private data class HudPalette(
    val bg: Color,
    val border: Color,
    val text: Color,
    val subText: Color,
    val chipBg: Color
)

@Composable
private fun rememberHudPalette(themeMode: AppThemeMode): HudPalette {
    val isDark = when (themeMode) {
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    return if (isDark) {
        HudPalette(
            bg = Color(0xCC111419),
            border = Color(0x2EFFFFFF),
            text = Color(0xFFF8FAFC),
            subText = Color(0xFF38BDF8),
            chipBg = Color(0x26FFFFFF)
        )
    } else {
        HudPalette(
            bg = Color(0xE6FFFFFF),
            border = Color(0x220F172A),
            text = Color(0xFF0F172A),
            subText = Color(0xFF0284C7),
            chipBg = Color(0x140F172A)
        )
    }
}

data class WifiUiState(
    val isScanning: Boolean = false,
    val isDiscovering: Boolean = false,
    val discoveredEndpoints: List<DiscoveredWifiEndpoint> = emptyList(),
    val scanNotice: String? = null,
    val outcome: WifiDiscoveryOutcome? = null
)

@Composable
fun TetherScreen(
    state: TetherUiState,
    settings: TetherSettings,
    maxBrightness: Boolean,
    isDebuggable: Boolean,
    onSettingsChange: (TetherSettings) -> Unit,
    onToggleMaxBrightness: () -> Unit,
    onTogglePhotoStar: (String) -> Unit,
    onConnectClick: () -> Unit,
    onConnectSimulatedClick: () -> Unit,
    wifiUiState: WifiUiState,
    onScanWifiClick: () -> Unit,
    onRunWifiDiscoveryClick: (host: String, port: Int) -> Unit,
    onConnectWifiTetherClick: (host: String, port: Int) -> Unit,
    crashLogFile: File?,
    onShareCrashLogClick: (File) -> Unit,
    onDismissCrashLogClick: () -> Unit,
    onImportCubeLut: ((Lut3D?, String) -> Unit) -> Unit,
    audioReading: AudioMeterReading,
    rtmpState: RtmpStreamState,
    onSetAudioMeterEnabled: (Boolean, (Boolean) -> Unit) -> Unit,
    onSubmitRtmpFrame: (Bitmap?) -> Unit,
    onStartRtmpStream: (serverUrl: String, streamKey: String, fps: Int) -> Unit,
    onStopRtmpStream: () -> Unit,
    onToggleLiveView: (Boolean) -> Unit,
    onSimulatedShot: (SimCaptureMode) -> Unit,
    onSharePhotoClick: (Uri) -> Unit,
    onShareLogClick: (File) -> Unit,
    onDisconnectClick: () -> Unit
) {
    when (state) {
        is TetherUiState.Disconnected -> DisconnectedView(
            attachedUsbSummary = state.attachedUsbSummary,
            scanMessage = state.scanMessage,
            settings = settings,
            isDebuggable = isDebuggable,
            onSettingsChange = onSettingsChange,
            onConnectClick = onConnectClick,
            onConnectSimulatedClick = onConnectSimulatedClick,
            wifiUiState = wifiUiState,
            onScanWifiClick = onScanWifiClick,
            onRunWifiDiscoveryClick = onRunWifiDiscoveryClick,
            onConnectWifiTetherClick = onConnectWifiTetherClick,
            crashLogFile = crashLogFile,
            onShareCrashLogClick = onShareCrashLogClick,
            onDismissCrashLogClick = onDismissCrashLogClick,
            onShareLogClick = onShareLogClick
        )

        is TetherUiState.Connecting -> ConnectingView(deviceName = state.deviceName)

        is TetherUiState.Connected -> ConnectedTetherView(
            state = state,
            settings = settings,
            maxBrightness = maxBrightness,
            onSettingsChange = onSettingsChange,
            onToggleMaxBrightness = onToggleMaxBrightness,
            onTogglePhotoStar = onTogglePhotoStar,
            onToggleLiveView = onToggleLiveView,
            onSimulatedShot = onSimulatedShot,
            onSharePhotoClick = onSharePhotoClick,
            onShareLogClick = onShareLogClick,
            onImportCubeLut = onImportCubeLut,
            audioReading = audioReading,
            rtmpState = rtmpState,
            onSetAudioMeterEnabled = onSetAudioMeterEnabled,
            onSubmitRtmpFrame = onSubmitRtmpFrame,
            onStartRtmpStream = onStartRtmpStream,
            onStopRtmpStream = onStopRtmpStream,
            onDisconnectClick = onDisconnectClick
        )

        is TetherUiState.Error -> ErrorView(
            message = state.message,
            detail = state.detail,
            settings = settings,
            onSettingsChange = onSettingsChange,
            onRetryClick = onConnectClick
        )
    }
}

@Composable
private fun ThemeSegmentedSelector(
    current: AppThemeMode,
    onSelect: (AppThemeMode) -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp))
    ) {
        Row(modifier = Modifier.padding(3.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            listOf(AppThemeMode.DARK, AppThemeMode.LIGHT).forEach { mode ->
                val selected = current == mode || (current == AppThemeMode.SYSTEM && mode == AppThemeMode.DARK)
                Surface(
                    color = if (selected) MaterialTheme.colorScheme.surface else Color.Transparent,
                    shape = RoundedCornerShape(8.dp),
                    shadowElevation = if (selected) 1.dp else 0.dp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onSelect(mode) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (mode == AppThemeMode.DARK) Icons.Default.DarkMode else Icons.Default.LightMode,
                            contentDescription = mode.label,
                            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = mode.label,
                            fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DisconnectedView(
    attachedUsbSummary: List<String>,
    scanMessage: String?,
    settings: TetherSettings,
    isDebuggable: Boolean,
    onSettingsChange: (TetherSettings) -> Unit,
    onConnectClick: () -> Unit,
    onConnectSimulatedClick: () -> Unit,
    wifiUiState: WifiUiState,
    onScanWifiClick: () -> Unit,
    onRunWifiDiscoveryClick: (host: String, port: Int) -> Unit,
    onConnectWifiTetherClick: (host: String, port: Int) -> Unit,
    crashLogFile: File?,
    onShareCrashLogClick: (File) -> Unit,
    onDismissCrashLogClick: () -> Unit,
    onShareLogClick: (File) -> Unit
) {
    var useWifiMode by remember { mutableStateOf(false) }
    var hostInput by remember(settings.wifiHost) { mutableStateOf(settings.wifiHost) }
    var portInput by remember(settings.wifiPort) { mutableStateOf(settings.wifiPort.toString()) }
    Scaffold(containerColor = MaterialTheme.colorScheme.background) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 20.dp, vertical = 16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "FUJIFILM",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 2.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "FujiDeck",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
                ThemeSegmentedSelector(
                    current = settings.themeMode,
                    onSelect = { onSettingsChange(settings.copy(themeMode = it)) }
                )
            }

            if (crashLogFile != null) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.error.copy(alpha = 0.45f),
                            RoundedCornerShape(12.dp)
                        )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Önceki oturumda yerel hata logu kaydedildi.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { onShareCrashLogClick(crashLogFile) }) {
                            Text("Paylaş", fontSize = 12.sp)
                        }
                        TextButton(onClick = onDismissCrashLogClick) {
                            Text("Sil", fontSize = 12.sp)
                        }
                    }
                }
            }

            // Hero Connection Card
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val usbSelected = !useWifiMode
                        Surface(
                            color = if (usbSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                            shape = RoundedCornerShape(9.dp),
                            modifier = Modifier
                                .weight(1f)
                                .clickable { useWifiMode = false }
                        ) {
                            Row(
                                modifier = Modifier.padding(vertical = 9.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Usb,
                                    contentDescription = null,
                                    tint = if (usbSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "USB-C",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (usbSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Surface(
                            color = if (useWifiMode) MaterialTheme.colorScheme.primary else Color.Transparent,
                            shape = RoundedCornerShape(9.dp),
                            modifier = Modifier
                                .weight(1f)
                                .clickable { useWifiMode = true }
                        ) {
                            Row(
                                modifier = Modifier.padding(vertical = 9.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Wifi,
                                    contentDescription = null,
                                    tint = if (useWifiMode) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Wi-Fi (Beta)",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (useWifiMode) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    if (!useWifiMode) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Usb,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "USB-C Bağlantısı Bekleniyor",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Kayıt klasörü: ${settings.relativePicturesDir()}",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        OutlinedTextField(
                            value = settings.sessionName,
                            onValueChange = { onSettingsChange(settings.copy(sessionName = it)) },
                            label = { Text("Seans / Proje Klasörü (İsteğe Bağlı)") },
                            placeholder = { Text("Örn: Stüdyo_Portre") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Button(
                            onClick = onConnectClick,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(vertical = 13.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("USB Cihazını Tara ve Bağlan", fontWeight = FontWeight.SemiBold)
                        }

                        if (!scanMessage.isNullOrBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(
                                        1.dp,
                                        MaterialTheme.colorScheme.error.copy(alpha = 0.4f),
                                        RoundedCornerShape(10.dp)
                                    )
                            ) {
                                Text(
                                    text = scanMessage,
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                )
                            }
                        }

                        if (isDebuggable) {
                            OutlinedButton(
                                onClick = onConnectSimulatedClick,
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(vertical = 12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CameraAlt,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Emülatör Demo (Sahte X-T5)")
                            }
                        }
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Wifi,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Wi-Fi PTP/IP Tether",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Önce kameranın Wi-Fi ağına (veya ortak ağa/hotspota) bağlanın.",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = hostInput,
                                onValueChange = { hostInput = it },
                                label = { Text("Kamera IP") },
                                placeholder = { Text("192.168.0.1") },
                                singleLine = true,
                                modifier = Modifier.weight(2f)
                            )
                            OutlinedTextField(
                                value = portInput,
                                onValueChange = { portInput = it.filter { ch -> ch.isDigit() } },
                                label = { Text("Port") },
                                placeholder = { Text("15740") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Wi-Fi'da yalnızca JPEG indir",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Büyük .RAF dosyaları kartta kalır, aktarım hızlanır.",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = settings.wifiJpegOnly,
                                onCheckedChange = { checked ->
                                    onSettingsChange(settings.copy(wifiJpegOnly = checked))
                                }
                            )
                        }

                        Button(
                            onClick = {
                                val parsedPort = portInput.toIntOrNull()?.takeIf { it in 1..65535 } ?: 15740
                                onConnectWifiTetherClick(hostInput.trim().ifEmpty { "192.168.0.1" }, parsedPort)
                            },
                            enabled = !wifiUiState.isDiscovering,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(vertical = 13.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Wi-Fi Tether Başlat", fontWeight = FontWeight.SemiBold)
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = onScanWifiClick,
                                enabled = !wifiUiState.isScanning && !wifiUiState.isDiscovering,
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(vertical = 11.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                if (wifiUiState.isScanning) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp
                                    )
                                    Spacer(Modifier.width(8.dp))
                                }
                                Text("Ağda Tara")
                            }
                            OutlinedButton(
                                onClick = {
                                    val parsedPort = portInput.toIntOrNull()?.takeIf { it in 1..65535 } ?: 15740
                                    onRunWifiDiscoveryClick(hostInput.trim().ifEmpty { "192.168.0.1" }, parsedPort)
                                },
                                enabled = !wifiUiState.isDiscovering,
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(vertical = 11.dp),
                                modifier = Modifier.weight(1.2f)
                            ) {
                                if (wifiUiState.isDiscovering) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp
                                    )
                                    Spacer(Modifier.width(8.dp))
                                }
                                Text("Keşif Testi (Log)")
                            }
                        }

                        if (!wifiUiState.scanNotice.isNullOrBlank()) {
                            Text(
                                text = wifiUiState.scanNotice,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        if (wifiUiState.discoveredEndpoints.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                wifiUiState.discoveredEndpoints.forEach { ep ->
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                hostInput = ep.host
                                                portInput = ep.port.toString()
                                            }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "${ep.host}:${ep.port}",
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = ep.source,
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        wifiUiState.outcome?.let { outcome ->
                            Surface(
                                color = if (outcome.success) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                                } else {
                                    MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(
                                        1.dp,
                                        if (outcome.success) {
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                                        } else {
                                            MaterialTheme.colorScheme.error.copy(alpha = 0.4f)
                                        },
                                        RoundedCornerShape(12.dp)
                                    )
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = outcome.summary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = outcome.reportText.lines().take(12).joinToString("\n"),
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    OutlinedButton(
                                        onClick = { onShareLogClick(outcome.logFile) },
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Share,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text("Keşif Raporunu Paylaş")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Setup Checklist Card
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Text(
                        text = "MAKİNE HAZIRLIK KONTROL LİSTESİ",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    SetupStepRow("1", "USB Bağlantı Modu", "AĞ/USB AYARI > USB TETHER SHOOTING AUTO")
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 10.dp),
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
                    )
                    SetupStepRow("2", "USB Güç / İletişim", "Güç Kapalı • İletişim Açık (veya Otomatik)")
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 10.dp),
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
                    )
                    SetupStepRow("3", "Otomatik Kapanma", "Güç Yönetimi altından KAPALI olarak ayarlayın")
                }
            }

            if (attachedUsbSummary.isNotEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "ALGILANAN USB CİHAZLARI",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        attachedUsbSummary.forEach {
                            Text(it, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SetupStepRow(num: String, title: String, subtitle: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = num,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Column {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ConnectingView(deviceName: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            Text(
                text = "$deviceName bağlanıyor...",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
        }
    }
}

@Composable
private fun ErrorView(
    message: String,
    detail: String?,
    settings: TetherSettings,
    onSettingsChange: (TetherSettings) -> Unit,
    onRetryClick: () -> Unit
) {
    Scaffold(containerColor = MaterialTheme.colorScheme.background) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(20.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Bağlantı Hatası", style = MaterialTheme.typography.headlineSmall)
                ThemeSegmentedSelector(
                    current = settings.themeMode,
                    onSelect = { onSettingsChange(settings.copy(themeMode = it)) }
                )
            }

            var showDetail by remember { mutableStateOf(false) }
            Surface(
                color = MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(message, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.error)
                    if (!detail.isNullOrBlank()) {
                        TextButton(
                            onClick = { showDetail = !showDetail },
                            contentPadding = PaddingValues(0.dp)
                        ) {
                            Text(
                                if (showDetail) "Teknik Detayları Gizle" else "Teknik Detayları Göster",
                                fontSize = 12.sp
                            )
                        }
                        if (showDetail) {
                            Text(
                                detail.take(800),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            Button(
                onClick = onRetryClick,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Tekrar Dene")
            }
        }
    }
}

@Composable
private fun ConnectedTetherView(
    state: TetherUiState.Connected,
    settings: TetherSettings,
    maxBrightness: Boolean,
    onSettingsChange: (TetherSettings) -> Unit,
    onToggleMaxBrightness: () -> Unit,
    onTogglePhotoStar: (String) -> Unit,
    onToggleLiveView: (Boolean) -> Unit,
    onSimulatedShot: (SimCaptureMode) -> Unit,
    onSharePhotoClick: (Uri) -> Unit,
    onShareLogClick: (File) -> Unit,
    onImportCubeLut: ((Lut3D?, String) -> Unit) -> Unit,
    audioReading: AudioMeterReading,
    rtmpState: RtmpStreamState,
    onSetAudioMeterEnabled: (Boolean, (Boolean) -> Unit) -> Unit,
    onSubmitRtmpFrame: (Bitmap?) -> Unit,
    onStartRtmpStream: (serverUrl: String, streamKey: String, fps: Int) -> Unit,
    onStopRtmpStream: () -> Unit,
    onDisconnectClick: () -> Unit
) {
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val hud = rememberHudPalette(settings.themeMode)
    val haptic = LocalHapticFeedback.current
    val currentView = LocalView.current

    DisposableEffect(settings.keepScreenOn) {
        currentView.keepScreenOn = settings.keepScreenOn
        onDispose { currentView.keepScreenOn = false }
    }

    var selectedPhotoBaseName by remember { mutableStateOf<String?>(null) }
    var isAutoReview by remember { mutableStateOf(false) }
    var isCompareMode by remember { mutableStateOf(false) }
    var filterStarredOnly by remember { mutableStateOf(false) }

    var photoContentScale by remember { mutableStateOf(ContentScale.Fit) }
    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var photoViewportSize by remember { mutableStateOf(IntSize.Zero) }

    var lvZoomScale by remember { mutableFloatStateOf(1f) }
    var lvPanOffset by remember { mutableStateOf(Offset.Zero) }

    var showHud by remember { mutableStateOf(true) }
    var showGrid by remember { mutableStateOf(false) }
    var touchFocusMode by remember { mutableStateOf(true) }
    var cinemaConfig by remember { mutableStateOf(CinemaMonitorConfig()) }
    var showCinemaToolsDialog by remember { mutableStateOf(false) }
    var showRtmpDialog by remember { mutableStateOf(false) }
    var lutImportNotice by remember { mutableStateOf<String?>(null) }
    var availableLuts by remember { mutableStateOf(Lut3D.builtInPresets()) }
    var gradedLiveViewBmp by remember { mutableStateOf<Bitmap?>(null) }
    var frameGuide by remember { mutableStateOf(FrameGuideAspect.NONE) }
    var showHistogram by remember { mutableStateOf(false) }
    var showZebra by remember { mutableStateOf(false) }
    var showFalseColor by remember { mutableStateOf(false) }
    var showPeaking by remember { mutableStateOf(false) }
    var showMonochrome by remember { mutableStateOf(false) }
    var mirrorLiveView by remember { mutableStateOf(false) }
    var showGhost by remember { mutableStateOf(false) }

    var showLogDialog by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var showDisconnectConfirm by remember { mutableStateOf(false) }

    var lvAnalysis by remember { mutableStateOf<LiveViewAnalysis?>(null) }

    val visiblePhotos = remember(state.photos, filterStarredOnly) {
        if (filterStarredOnly) state.photos.filter { it.isStarred } else state.photos
    }
    val selectedPhoto = remember(state.photos, selectedPhotoBaseName) {
        selectedPhotoBaseName?.let { name -> state.photos.firstOrNull { it.baseName == name } }
    }
    val comparePartner = remember(state.photos, selectedPhoto) {
        if (selectedPhoto == null || state.photos.size < 2) null
        else state.photos.firstOrNull { it.baseName != selectedPhoto.baseName }
    }

    // Analyze Live View frames (and apply optional 3D LUT) off the main thread without cancelling in-flight work
    val latestLiveViewBmp by rememberUpdatedState(state.liveViewBitmap)
    val effectiveScopeMode = when {
        cinemaConfig.scopeMode != ScopeMode.NONE -> cinemaConfig.scopeMode
        showHistogram -> ScopeMode.HISTOGRAM
        else -> ScopeMode.NONE
    }
    val anyOverlayActive = effectiveScopeMode != ScopeMode.NONE || showZebra || showPeaking || showFalseColor || cinemaConfig.activeLut != null
    val isLiveViewVisible = selectedPhoto == null
    LaunchedEffect(
        anyOverlayActive,
        isLiveViewVisible,
        effectiveScopeMode,
        showZebra,
        showPeaking,
        showFalseColor,
        cinemaConfig
    ) {
        if (!isLiveViewVisible || !anyOverlayActive) {
            lvAnalysis = null
            gradedLiveViewBmp = null
            return@LaunchedEffect
        }
        snapshotFlow { latestLiveViewBmp }
            .conflate()
            .collect { bmp ->
                if (bmp != null) {
                    val activeLut = cinemaConfig.activeLut
                    val (analysisResult, gradedResult) = withContext(Dispatchers.Default) {
                        val analysis = LiveViewAnalyzer.analyze(
                            source = bmp,
                            computeHistogram = effectiveScopeMode == ScopeMode.HISTOGRAM,
                            computeZebra = showZebra,
                            computePeaking = showPeaking,
                            computeFalseColor = showFalseColor,
                            computeWaveform = effectiveScopeMode == ScopeMode.WAVEFORM,
                            computeParade = effectiveScopeMode == ScopeMode.RGB_PARADE,
                            computeVectorscope = effectiveScopeMode == ScopeMode.VECTORSCOPE,
                            zebraIrePercent = cinemaConfig.zebraIre,
                            peakingThreshold = cinemaConfig.peakingThreshold,
                            peakingColor = cinemaConfig.peakingColorArgb
                        )
                        val graded = activeLut?.applyToBitmap(bmp, cinemaConfig.lutIntensity)
                        analysis to graded
                    }
                    lvAnalysis = analysisResult
                    gradedLiveViewBmp = gradedResult
                } else {
                    lvAnalysis = null
                    gradedLiveViewBmp = null
                }
            }
    }

    // Auto-show Last Shot + haptic feedback
    LaunchedEffect(state.latestShotEventId) {
        if (state.latestShotEventId > 0L && state.latestShot != null) {
            if (settings.hapticOnCapture) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            }
            selectedPhotoBaseName = state.latestShot.baseName
            isAutoReview = true
            isCompareMode = false
            zoomScale = 1f
            panOffset = Offset.Zero
            showHud = true
        }
    }

    // Configurable auto-return timer (0 = Off)
    LaunchedEffect(selectedPhotoBaseName, isAutoReview, isCompareMode, zoomScale, settings.autoReturnSeconds) {
        val secs = settings.autoReturnSeconds
        if (selectedPhotoBaseName != null && isAutoReview && !isCompareMode && secs > 0 && zoomScale <= 1.02f) {
            delay(secs * 1000L)
            selectedPhotoBaseName = null
            isAutoReview = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0C0F))
    ) {
        // 1. Edge-to-Edge Live View / Photo Viewer / Side-by-Side Compare
        val activePhoto = selectedPhoto
        var onDemandPreview by remember(activePhoto?.baseName) { mutableStateOf<Bitmap?>(null) }
        LaunchedEffect(activePhoto?.baseName, activePhoto?.previewBitmap) {
            onDemandPreview = if (activePhoto != null && activePhoto.previewBitmap == null) {
                TetherSessionStore.loadPreviewBitmap(activePhoto)
            } else {
                null
            }
        }
        val activeDisplayPhoto = if (activePhoto != null && activePhoto.previewBitmap == null && onDemandPreview != null) {
            activePhoto.copy(previewBitmap = onDemandPreview)
        } else {
            activePhoto
        }

        if (activeDisplayPhoto != null && isCompareMode && comparePartner != null) {
            SideBySideCompareView(
                photoA = activeDisplayPhoto,
                photoB = comparePartner,
                isLandscape = isLandscape,
                scale = zoomScale,
                offset = panOffset,
                hud = hud,
                onTap = { showHud = !showHud },
                onScaleChange = { newScale, newOffset ->
                    zoomScale = newScale
                    panOffset = newOffset
                }
            )
        } else if (activeDisplayPhoto != null) {
            ZoomablePhotoView(
                photo = activeDisplayPhoto,
                contentScale = photoContentScale,
                scale = zoomScale,
                offset = panOffset,
                onViewportMeasured = { photoViewportSize = it },
                onTap = { showHud = !showHud },
                onScaleChange = { newScale, newOffset ->
                    zoomScale = newScale
                    panOffset = newOffset
                }
            )
        } else {
            val lvBmp = state.liveViewBitmap
            var lvContainerSize by remember { mutableStateOf(IntSize.Zero) }
            val currentTouchFocusMode by rememberUpdatedState(touchFocusMode)
            val currentLvBmp by rememberUpdatedState(lvBmp)
            val currentMirror by rememberUpdatedState(mirrorLiveView)
            val currentAnamorphic by rememberUpdatedState(cinemaConfig.anamorphicRatio)

            fun dispatchTouchFocus(tapOffset: Offset): Boolean {
                val boxW = lvContainerSize.width.toFloat()
                val boxH = lvContainerSize.height.toFloat()
                if (boxW <= 0f || boxH <= 0f) return false
                val bmp = currentLvBmp ?: return false
                if (bmp.width <= 0 || bmp.height <= 0) return false

                val bmpAspect = (bmp.width.toFloat() * currentAnamorphic) / bmp.height.toFloat()
                val boxAspect = boxW / boxH
                val (drawnW, drawnH) = if (bmpAspect > boxAspect) {
                    boxW to (boxW / bmpAspect)
                } else {
                    (boxH * bmpAspect) to boxH
                }
                val left = (boxW - drawnW) * 0.5f
                val top = (boxH - drawnH) * 0.5f

                // Ignore taps outside the actual Live View image frame (black letterbox bars)
                if (tapOffset.x < left || tapOffset.x > left + drawnW ||
                    tapOffset.y < top || tapOffset.y > top + drawnH
                ) {
                    return false
                }

                val overlayX = (tapOffset.x / boxW).coerceIn(0f, 1f)
                val overlayY = (tapOffset.y / boxH).coerceIn(0f, 1f)
                val nx = ((tapOffset.x - left) / drawnW).coerceIn(0f, 1f)
                val ny = ((tapOffset.y - top) / drawnH).coerceIn(0f, 1f)
                val imgX = if (currentMirror) 1f - nx else nx
                val imgY = ny

                android.util.Log.i("FujiDiag", "UI dispatchTouchFocus(img=$imgX,$imgY overlay=$overlayX,$overlayY)")
                TetherSessionStore.sendCameraCommand(
                    CameraRemoteCommand.TouchToFocus(
                        imageNormX = imgX,
                        imageNormY = imgY,
                        overlayNormX = overlayX,
                        overlayNormY = overlayY
                    )
                )
                return true
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { lvContainerSize = it }
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = { tapOffset ->
                                if (currentTouchFocusMode) {
                                    if (!dispatchTouchFocus(tapOffset)) {
                                        showHud = !showHud
                                    }
                                } else {
                                    showHud = !showHud
                                }
                            },
                            onLongPress = { tapOffset ->
                                dispatchTouchFocus(tapOffset)
                            },
                            onDoubleTap = {
                                if (lvZoomScale > 1.05f) {
                                    lvZoomScale = 1f
                                    lvPanOffset = Offset.Zero
                                } else {
                                    lvZoomScale = 2.5f
                                    lvPanOffset = Offset.Zero
                                }
                            }
                        )
                    }
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val nextScale = (lvZoomScale * zoom).coerceIn(1f, 4f)
                            lvZoomScale = nextScale
                            lvPanOffset = if (nextScale <= 1.01f) Offset.Zero else lvPanOffset + pan
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                if (state.liveViewEnabled && lvBmp != null) {
                    val displayBmp = gradedLiveViewBmp ?: lvBmp
                    LaunchedEffect(displayBmp, rtmpState) {
                        if (rtmpState is RtmpStreamState.Live || rtmpState is RtmpStreamState.Connecting) {
                            onSubmitRtmpFrame(displayBmp)
                        }
                    }
                    val scaleXSigned = (if (mirrorLiveView) -lvZoomScale else lvZoomScale) * cinemaConfig.anamorphicRatio
                    val zoomModifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer(
                            scaleX = scaleXSigned,
                            scaleY = lvZoomScale,
                            translationX = lvPanOffset.x,
                            translationY = lvPanOffset.y
                        )
                    val monoFilter = remember(showMonochrome) {
                        if (showMonochrome) {
                            ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
                        } else null
                    }

                    Image(
                        bitmap = displayBmp.asImageBitmap(),
                        contentDescription = "Canlı Görüntü",
                        contentScale = ContentScale.Fit,
                        colorFilter = monoFilter,
                        modifier = zoomModifier
                    )

                    if (showGhost) {
                        val ghostBmp = state.photos.firstOrNull()?.previewBitmap
                        if (ghostBmp != null) {
                            Image(
                                bitmap = ghostBmp.asImageBitmap(),
                                contentDescription = "Hayalet Bindirme",
                                contentScale = ContentScale.Fit,
                                modifier = zoomModifier.alpha(0.32f)
                            )
                        }
                    }

                    AfTargetOverlay(
                        afX = state.cameraState.afTargetX,
                        afY = state.cameraState.afTargetY,
                        afLocked = state.cameraState.afLocked,
                        touchFocusMode = touchFocusMode,
                        onDismissTouchFocus = { touchFocusMode = false }
                    )

                    if (cinemaConfig.showTallyBorder && state.cameraState.isRecordingVideo) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .border(3.dp, Color(0xFFEF4444))
                        )
                    }

                    lvAnalysis?.falseColorMask?.let { fc ->
                        Image(
                            bitmap = fc.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            filterQuality = FilterQuality.None,
                            modifier = zoomModifier
                        )
                    }

                    lvAnalysis?.peakingMask?.let { peak ->
                        Image(
                            bitmap = peak.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            filterQuality = FilterQuality.None,
                            modifier = zoomModifier
                        )
                    }

                    lvAnalysis?.zebraMask?.let { zebra ->
                        Image(
                            bitmap = zebra.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            filterQuality = FilterQuality.None,
                            modifier = zoomModifier
                        )
                    }

                    if (frameGuide != FrameGuideAspect.NONE) {
                        FrameGuideOverlay(aspect = frameGuide)
                    }

                    if (showGrid) {
                        RuleOfThirdsOverlay()
                    }
                } else {
                    Text(
                        if (state.liveViewEnabled) "Canlı görüntü bekleniyor..." else "Canlı görüntü duraklatıldı",
                        color = Color(0xFF94A3B8)
                    )
                }
            }
        }

        val toggleFitFillAction = {
            photoContentScale = if (photoContentScale == ContentScale.Fit) {
                ContentScale.Crop
            } else {
                ContentScale.Fit
            }
            zoomScale = 1f
            panOffset = Offset.Zero
        }
        val toggle100ZoomAction = {
            if (zoomScale > 1.05f) {
                zoomScale = 1f
                panOffset = Offset.Zero
            } else {
                photoContentScale = ContentScale.Fit
                val bmp = activePhoto?.previewBitmap
                val target100 = if (bmp != null && photoViewportSize.width > 0 && photoViewportSize.height > 0) {
                    val fitScale = minOf(
                        photoViewportSize.width.toFloat() / bmp.width.toFloat(),
                        photoViewportSize.height.toFloat() / bmp.height.toFloat()
                    )
                    (1f / fitScale).coerceIn(2.0f, 6.0f)
                } else {
                    2.6f
                }
                zoomScale = target100
                panOffset = Offset.Zero
            }
        }
        val returnToLiveAction = {
            selectedPhotoBaseName = null
            isAutoReview = false
            isCompareMode = false
            zoomScale = 1f
            panOffset = Offset.Zero
            photoContentScale = ContentScale.Fit
        }

        // 2. Floating Studio HUD (Structured 3-zone perimeter layout: Top / Middle / Bottom — zero overlap)
        AnimatedVisibility(
            visible = showHud,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (isLandscape) {
                    // Landscape Top Bar: single unified row (Status | Telemetry + LUT/Skop | System Actions)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TopStatusPill(
                            model = state.discovery.deviceInfo.model,
                            liveViewEnabled = state.liveViewEnabled,
                            showTelemetry = activePhoto == null,
                            fps = state.liveViewFps,
                            latencyMs = state.liveViewLatencyMs,
                            zoomFactor = if (activePhoto == null) lvZoomScale else zoomScale,
                            guideLabel = if (activePhoto == null) frameGuide.label else "",
                            hud = hud
                        )

                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.Center
                        ) {
                            CameraTelemetryPill(
                                cameraState = state.cameraState,
                                shutterAngleLabel = if (cinemaConfig.showShutterAngle) {
                                    computeShutterAngleLabel(state.cameraState.shutter?.currentLabel, cinemaConfig.projectFps)
                                } else null,
                                activeLutLabel = cinemaConfig.activeLut?.name,
                                anamorphicLabel = if (cinemaConfig.anamorphicRatio > 1.01f) "${cinemaConfig.anamorphicRatio}×" else null,
                                onOpenCinemaTools = { showCinemaToolsDialog = true }
                            )
                        }

                        SystemActionsPill(
                            vertical = false,
                            liveViewEnabled = state.liveViewEnabled,
                            maxBrightness = maxBrightness,
                            hud = hud,
                            onToggleMaxBrightness = onToggleMaxBrightness,
                            onToggleLiveView = { onToggleLiveView(!state.liveViewEnabled) },
                            onOpenSettings = { showSettingsDialog = true },
                            onShowLog = { showLogDialog = true },
                            onDisconnect = { showDisconnectConfirm = true }
                        )
                    }

                    // Landscape Middle Zone: open Live View center with strictly bounded side rails
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        // Left Rail: Monitor or Photo Review tools (vertically scrollable if compact height)
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .verticalScroll(rememberScrollState())
                        ) {
                            if (activePhoto == null) {
                                MonitorToolsPill(
                                    vertical = true,
                                    showGrid = showGrid,
                                    frameGuide = frameGuide,
                                    showHistogram = showHistogram,
                                    showZebra = showZebra,
                                    showFalseColor = showFalseColor,
                                    showPeaking = showPeaking,
                                    showMonochrome = showMonochrome,
                                    mirrorLiveView = mirrorLiveView,
                                    showGhost = showGhost,
                                    hasGhostPhoto = state.photos.isNotEmpty(),
                                    hud = hud,
                                    onToggleGrid = { showGrid = !showGrid },
                                    onCycleFrameGuide = { frameGuide = frameGuide.next() },
                                    onToggleHistogram = { showHistogram = !showHistogram },
                                    onToggleZebra = { showZebra = !showZebra },
                                    onToggleFalseColor = { showFalseColor = !showFalseColor },
                                    onTogglePeaking = { showPeaking = !showPeaking },
                                    onToggleMonochrome = { showMonochrome = !showMonochrome },
                                    onToggleMirror = { mirrorLiveView = !mirrorLiveView },
                                    onToggleGhost = { showGhost = !showGhost }
                                )
                            } else {
                                PhotoReviewControlsPill(
                                    vertical = true,
                                    isStarred = activePhoto.isStarred,
                                    isCompareMode = isCompareMode,
                                    canCompare = state.photos.size >= 2,
                                    isFillMode = photoContentScale == ContentScale.Crop,
                                    is100Zoom = zoomScale > 1.05f,
                                    canSharePhoto = activePhoto.primaryUri != null,
                                    hud = hud,
                                    onToggleStar = { onTogglePhotoStar(activePhoto.baseName) },
                                    onToggleCompare = {
                                        isCompareMode = !isCompareMode
                                        zoomScale = 1f
                                        panOffset = Offset.Zero
                                    },
                                    onToggleFitFill = toggleFitFillAction,
                                    onToggle100Zoom = toggle100ZoomAction,
                                    onSharePhoto = { activePhoto.primaryUri?.let(onSharePhotoClick) },
                                    onReturnToLive = returnToLiveAction
                                )
                            }
                        }

                        // Bottom-Left of Middle Zone (offset past left rail): Audio VU + Scope + Sim pills
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(start = 52.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (cinemaConfig.showAudioMeter) {
                                AudioMeterPill(reading = audioReading)
                            }
                            if (activePhoto == null && effectiveScopeMode != ScopeMode.NONE) {
                                lvAnalysis?.let {
                                    ScopeOverlayCard(
                                        scopeMode = effectiveScopeMode,
                                        analysis = it,
                                        onCycleScope = {
                                            val next = effectiveScopeMode.next()
                                            cinemaConfig = cinemaConfig.copy(scopeMode = next)
                                            showHistogram = next == ScopeMode.HISTOGRAM
                                        }
                                    )
                                }
                            }
                            if (state.isSimulated) {
                                SimulatedShotPills(hud = hud, onSimulatedShot = onSimulatedShot)
                            }
                        }

                        // Right Rail: Gallery strip
                        if (state.photos.isNotEmpty()) {
                            Surface(
                                color = hud.bg,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .width(66.dp)
                                    .border(1.dp, hud.border, RoundedCornerShape(14.dp))
                            ) {
                                LazyColumn(
                                    contentPadding = PaddingValues(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    item(key = "star_filter") {
                                        StarFilterChip(
                                            active = filterStarredOnly,
                                            hud = hud,
                                            onClick = { filterStarredOnly = !filterStarredOnly }
                                        )
                                    }
                                    items(visiblePhotos, key = { it.baseName }) { photo ->
                                        GalleryThumbnail(
                                            photo = photo,
                                            selected = selectedPhotoBaseName == photo.baseName,
                                            sizeDp = 50,
                                            onClick = {
                                                selectedPhotoBaseName = photo.baseName
                                                isAutoReview = false
                                                zoomScale = 1f
                                                panOffset = Offset.Zero
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Landscape Bottom Bar: full-width Exposure & Trigger Dock or Photo EXIF badge
                    if (activePhoto != null && !isCompareMode) {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            PhotoExifBadge(
                                photo = activePhoto,
                                scale = zoomScale,
                                hud = hud
                            )
                        }
                    } else if (activePhoto == null) {
                        CameraRemoteControlDock(
                            cameraState = state.cameraState,
                            touchFocusMode = touchFocusMode,
                            onToggleTouchFocus = { touchFocusMode = !touchFocusMode },
                            onSendCommand = { TetherSessionStore.sendCameraCommand(it) }
                        )
                    }
                } else {
                    // Portrait Top Stack
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TopStatusPill(
                            model = state.discovery.deviceInfo.model,
                            liveViewEnabled = state.liveViewEnabled,
                            showTelemetry = activePhoto == null,
                            fps = state.liveViewFps,
                            latencyMs = state.liveViewLatencyMs,
                            zoomFactor = if (activePhoto == null) lvZoomScale else zoomScale,
                            guideLabel = if (activePhoto == null) frameGuide.label else "",
                            hud = hud
                        )
                        SystemActionsPill(
                            vertical = false,
                            liveViewEnabled = state.liveViewEnabled,
                            maxBrightness = maxBrightness,
                            hud = hud,
                            onToggleMaxBrightness = onToggleMaxBrightness,
                            onToggleLiveView = { onToggleLiveView(!state.liveViewEnabled) },
                            onOpenSettings = { showSettingsDialog = true },
                            onShowLog = { showLogDialog = true },
                            onDisconnect = { showDisconnectConfirm = true }
                        )
                    }

                    CameraTelemetryPill(
                        cameraState = state.cameraState,
                        shutterAngleLabel = if (cinemaConfig.showShutterAngle) {
                            computeShutterAngleLabel(state.cameraState.shutter?.currentLabel, cinemaConfig.projectFps)
                        } else null,
                        activeLutLabel = cinemaConfig.activeLut?.name,
                        anamorphicLabel = if (cinemaConfig.anamorphicRatio > 1.01f) "${cinemaConfig.anamorphicRatio}×" else null,
                        onOpenCinemaTools = { showCinemaToolsDialog = true }
                    )

                    if (activePhoto == null) {
                        MonitorToolsPill(
                            vertical = false,
                            showGrid = showGrid,
                            frameGuide = frameGuide,
                            showHistogram = showHistogram,
                            showZebra = showZebra,
                            showFalseColor = showFalseColor,
                            showPeaking = showPeaking,
                            showMonochrome = showMonochrome,
                            mirrorLiveView = mirrorLiveView,
                            showGhost = showGhost,
                            hasGhostPhoto = state.photos.isNotEmpty(),
                            hud = hud,
                            onToggleGrid = { showGrid = !showGrid },
                            onCycleFrameGuide = { frameGuide = frameGuide.next() },
                            onToggleHistogram = { showHistogram = !showHistogram },
                            onToggleZebra = { showZebra = !showZebra },
                            onToggleFalseColor = { showFalseColor = !showFalseColor },
                            onTogglePeaking = { showPeaking = !showPeaking },
                            onToggleMonochrome = { showMonochrome = !showMonochrome },
                            onToggleMirror = { mirrorLiveView = !mirrorLiveView },
                            onToggleGhost = { showGhost = !showGhost }
                        )
                    } else {
                        PhotoReviewControlsPill(
                            vertical = false,
                            isStarred = activePhoto.isStarred,
                            isCompareMode = isCompareMode,
                            canCompare = state.photos.size >= 2,
                            isFillMode = photoContentScale == ContentScale.Crop,
                            is100Zoom = zoomScale > 1.05f,
                            canSharePhoto = activePhoto.primaryUri != null,
                            hud = hud,
                            onToggleStar = { onTogglePhotoStar(activePhoto.baseName) },
                            onToggleCompare = {
                                isCompareMode = !isCompareMode
                                zoomScale = 1f
                                panOffset = Offset.Zero
                            },
                            onToggleFitFill = toggleFitFillAction,
                            onToggle100Zoom = toggle100ZoomAction,
                            onSharePhoto = { activePhoto.primaryUri?.let(onSharePhotoClick) },
                            onReturnToLive = returnToLiveAction
                        )
                    }

                    // Portrait Middle Zone: open Live View viewport
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.align(Alignment.BottomStart),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (cinemaConfig.showAudioMeter) {
                                AudioMeterPill(reading = audioReading)
                            }
                            if (activePhoto == null && effectiveScopeMode != ScopeMode.NONE) {
                                lvAnalysis?.let {
                                    ScopeOverlayCard(
                                        scopeMode = effectiveScopeMode,
                                        analysis = it,
                                        onCycleScope = {
                                            val next = effectiveScopeMode.next()
                                            cinemaConfig = cinemaConfig.copy(scopeMode = next)
                                            showHistogram = next == ScopeMode.HISTOGRAM
                                        }
                                    )
                                }
                            }
                        }
                    }

                    // Portrait Bottom Stack
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (activePhoto != null && !isCompareMode) {
                            PhotoExifBadge(
                                photo = activePhoto,
                                scale = zoomScale,
                                hud = hud
                            )
                        }
                        if (activePhoto == null) {
                            CameraRemoteControlDock(
                                cameraState = state.cameraState,
                                touchFocusMode = touchFocusMode,
                                onToggleTouchFocus = { touchFocusMode = !touchFocusMode },
                                onSendCommand = { TetherSessionStore.sendCameraCommand(it) }
                            )
                        }
                        if (state.isSimulated) {
                            SimulatedShotPills(hud = hud, onSimulatedShot = onSimulatedShot)
                        }
                        if (state.photos.isNotEmpty()) {
                            Surface(
                                color = hud.bg,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, hud.border, RoundedCornerShape(14.dp))
                            ) {
                                LazyRow(
                                    contentPadding = PaddingValues(6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    item(key = "star_filter") {
                                        StarFilterChip(
                                            active = filterStarredOnly,
                                            hud = hud,
                                            onClick = { filterStarredOnly = !filterStarredOnly }
                                        )
                                    }
                                    items(visiblePhotos, key = { it.baseName }) { photo ->
                                        GalleryThumbnail(
                                            photo = photo,
                                            selected = selectedPhotoBaseName == photo.baseName,
                                            sizeDp = 48,
                                            onClick = {
                                                selectedPhotoBaseName = photo.baseName
                                                isAutoReview = false
                                                zoomScale = 1f
                                                panOffset = Offset.Zero
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDisconnectConfirm) {
        AlertDialog(
            onDismissRequest = { showDisconnectConfirm = false },
            title = { Text("Bağlantıyı Güvenli Kapat") },
            text = {
                Text("PTP oturumu kapatılacak. Oturum kapandıktan sonra makineyi kapatabilir veya USB kablosunu güvenle çıkarabilirsiniz.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDisconnectConfirm = false
                        onDisconnectClick()
                    }
                ) {
                    Text("Bağlantıyı Kes")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDisconnectConfirm = false }) {
                    Text("İptal")
                }
            }
        )
    }

    if (showCinemaToolsDialog) {
        CinemaToolsDialog(
            config = cinemaConfig,
            availableLuts = availableLuts,
            lutImportNotice = lutImportNotice,
            rtmpState = rtmpState,
            onConfigChange = { updated ->
                cinemaConfig = updated
                showHistogram = updated.scopeMode == ScopeMode.HISTOGRAM
            },
            onToggleAudioMeter = { enable ->
                onSetAudioMeterEnabled(enable) { active ->
                    cinemaConfig = cinemaConfig.copy(showAudioMeter = active)
                }
            },
            onImportCubeClick = {
                onImportCubeLut { imported, notice ->
                    lutImportNotice = notice
                    if (imported != null) {
                        availableLuts = availableLuts.filterNot { it.name == imported.name } + imported
                        cinemaConfig = cinemaConfig.copy(activeLut = imported)
                    }
                }
            },
            onOpenRtmpDialog = {
                showCinemaToolsDialog = false
                showRtmpDialog = true
            },
            onDismiss = { showCinemaToolsDialog = false }
        )
    }

    if (showRtmpDialog) {
        RtmpStreamDialog(
            state = rtmpState,
            onStart = { url, key -> onStartRtmpStream(url, key, cinemaConfig.projectFps) },
            onStop = onStopRtmpStream,
            onDismiss = { showRtmpDialog = false }
        )
    }

    if (showSettingsDialog) {
        TetherSettingsDialog(
            settings = settings,
            onSettingsChange = onSettingsChange,
            onDismiss = { showSettingsDialog = false }
        )
    }

    if (showLogDialog) {
        AlertDialog(
            onDismissRequest = { showLogDialog = false },
            title = { Text("PTP Keşif Logu") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        text = state.fullLogText,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showLogDialog = false
                    onShareLogClick(state.logFile)
                }) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(4.dp))
                    Text("Paylaş (.txt)")
                }
            },
            dismissButton = {
                TextButton(onClick = { showLogDialog = false }) {
                    Text("Kapat")
                }
            }
        )
    }
}

@Composable
private fun TetherSettingsDialog(
    settings: TetherSettings,
    onSettingsChange: (TetherSettings) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Monitör ve İş Akışı Ayarları") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("Tema", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                ThemeSegmentedSelector(
                    current = settings.themeMode,
                    onSelect = { onSettingsChange(settings.copy(themeMode = it)) }
                )

                OutlinedTextField(
                    value = settings.sessionName,
                    onValueChange = { onSettingsChange(settings.copy(sessionName = it)) },
                    label = { Text("Seans Klasörü") },
                    placeholder = { Text("FujiDeck") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Son Çekimden Canlıya Dönüş", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(2 to "2 sn", 4 to "4 sn", 0 to "Kapalı").forEach { (sec, label) ->
                        val selected = settings.autoReturnSeconds == sec
                        Surface(
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onSettingsChange(settings.copy(autoReturnSeconds = sec)) }
                        ) {
                            Text(
                                text = label,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Çekim Gelince Titreşim", fontSize = 13.sp)
                    Switch(
                        checked = settings.hapticOnCapture,
                        onCheckedChange = { onSettingsChange(settings.copy(hapticOnCapture = it)) }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Bağlıyken Ekranı Açık Tut", fontSize = 13.sp)
                    Switch(
                        checked = settings.keepScreenOn,
                        onCheckedChange = { onSettingsChange(settings.copy(keepScreenOn = it)) }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Tamam")
            }
        }
    )
}

@Composable
private fun MonitorToolsPill(
    vertical: Boolean,
    showGrid: Boolean,
    frameGuide: FrameGuideAspect,
    showHistogram: Boolean,
    showZebra: Boolean,
    showFalseColor: Boolean,
    showPeaking: Boolean,
    showMonochrome: Boolean,
    mirrorLiveView: Boolean,
    showGhost: Boolean,
    hasGhostPhoto: Boolean,
    hud: HudPalette,
    onToggleGrid: () -> Unit,
    onCycleFrameGuide: () -> Unit,
    onToggleHistogram: () -> Unit,
    onToggleZebra: () -> Unit,
    onToggleFalseColor: () -> Unit,
    onTogglePeaking: () -> Unit,
    onToggleMonochrome: () -> Unit,
    onToggleMirror: () -> Unit,
    onToggleGhost: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = hud.bg,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.border(1.dp, hud.border, RoundedCornerShape(16.dp))
    ) {
        val itemsContent: @Composable () -> Unit = {
            ToolIconChip(
                icon = if (showGrid) Icons.Default.GridOn else Icons.Default.GridOff,
                description = "Izgara",
                active = showGrid,
                hud = hud,
                onClick = onToggleGrid
            )
            ToolIconChip(
                icon = Icons.Default.CropFree,
                description = "Çerçeve Oranı",
                active = frameGuide != FrameGuideAspect.NONE,
                hud = hud,
                onClick = onCycleFrameGuide
            )
            ToolIconChip(
                icon = Icons.Default.BarChart,
                description = "Histogram",
                active = showHistogram,
                hud = hud,
                onClick = onToggleHistogram
            )
            ToolIconChip(
                icon = Icons.Default.WbSunny,
                description = "Zebra",
                active = showZebra,
                hud = hud,
                onClick = onToggleZebra
            )
            ToolIconChip(
                icon = Icons.Default.Palette,
                description = "False Color",
                active = showFalseColor,
                hud = hud,
                onClick = onToggleFalseColor
            )
            ToolIconChip(
                icon = Icons.Default.CenterFocusStrong,
                description = "Focus Peaking",
                active = showPeaking,
                hud = hud,
                onClick = onTogglePeaking
            )
            ToolIconChip(
                icon = Icons.Default.FilterBAndW,
                description = "Siyah-Beyaz Önizleme",
                active = showMonochrome,
                hud = hud,
                onClick = onToggleMonochrome
            )
            ToolIconChip(
                icon = Icons.Default.Flip,
                description = "Yatay Aynala",
                active = mirrorLiveView,
                hud = hud,
                onClick = onToggleMirror
            )
            if (hasGhostPhoto) {
                ToolIconChip(
                    icon = Icons.Default.Layers,
                    description = "Hayalet Bindirme",
                    active = showGhost,
                    hud = hud,
                    onClick = onToggleGhost
                )
            }
        }

        if (vertical) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalAlignment = Alignment.Start
            ) {
                itemsContent()
            }
        } else {
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 6.dp, vertical = 3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                itemsContent()
            }
        }
    }
}

@Composable
private fun ToolIconChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    active: Boolean,
    hud: HudPalette,
    onClick: () -> Unit
) {
    val activeColor = MaterialTheme.colorScheme.primary
    Surface(
        color = if (active) activeColor.copy(alpha = 0.22f) else Color.Transparent,
        shape = CircleShape,
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = description,
                tint = if (active) activeColor else hud.text,
                modifier = Modifier.size(17.dp)
            )
        }
    }
}

@Composable
private fun HistogramCard(
    bins: FloatArray,
    hud: HudPalette,
    modifier: Modifier = Modifier
) {
    Surface(
        color = hud.bg,
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
            .size(width = 124.dp, height = 52.dp)
            .border(1.dp, hud.border, RoundedCornerShape(10.dp))
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(6.dp)) {
            if (bins.isEmpty()) return@Canvas
            val barW = size.width / bins.size.toFloat()
            for (i in bins.indices) {
                val h = bins[i].coerceIn(0f, 1f) * size.height
                drawRect(
                    color = hud.text.copy(alpha = 0.8f),
                    topLeft = Offset(i * barW, size.height - h),
                    size = Size((barW - 1f).coerceAtLeast(1f), h)
                )
            }
        }
    }
}

@Composable
private fun FrameGuideOverlay(aspect: FrameGuideAspect) {
    val targetRatio = aspect.ratio ?: return
    Canvas(modifier = Modifier.fillMaxSize()) {
        val screenRatio = size.width / size.height
        val guideW: Float
        val guideH: Float
        if (screenRatio > targetRatio) {
            guideH = size.height
            guideW = guideH * targetRatio
        } else {
            guideW = size.width
            guideH = guideW / targetRatio
        }
        val left = (size.width - guideW) / 2f
        val top = (size.height - guideH) / 2f
        val mask = Color.Black.copy(alpha = 0.55f)

        if (top > 0f) {
            drawRect(mask, Offset.Zero, Size(size.width, top))
            drawRect(mask, Offset(0f, top + guideH), Size(size.width, size.height - (top + guideH)))
        }
        if (left > 0f) {
            drawRect(mask, Offset(0f, top), Size(left, guideH))
            drawRect(mask, Offset(left + guideW, top), Size(size.width - (left + guideW), guideH))
        }
        drawRect(
            color = Color.White.copy(alpha = 0.65f),
            topLeft = Offset(left, top),
            size = Size(guideW, guideH),
            style = Stroke(width = 1.5.dp.toPx())
        )
    }
}

@Composable
private fun RuleOfThirdsOverlay() {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val lineColor = Color.White.copy(alpha = 0.25f)
        val stroke = 1.dp.toPx()
        drawLine(lineColor, Offset(size.width / 3f, 0f), Offset(size.width / 3f, size.height), stroke)
        drawLine(lineColor, Offset(2f * size.width / 3f, 0f), Offset(2f * size.width / 3f, size.height), stroke)
        drawLine(lineColor, Offset(0f, size.height / 3f), Offset(size.width, size.height / 3f), stroke)
        drawLine(lineColor, Offset(0f, 2f * size.height / 3f), Offset(size.width, 2f * size.height / 3f), stroke)
    }
}

@Composable
private fun TopStatusPill(
    model: String,
    liveViewEnabled: Boolean,
    showTelemetry: Boolean,
    fps: Float,
    latencyMs: Long,
    zoomFactor: Float,
    guideLabel: String,
    hud: HudPalette,
    modifier: Modifier = Modifier
) {
    Surface(
        color = hud.bg,
        shape = RoundedCornerShape(20.dp),
        modifier = modifier.border(1.dp, hud.border, RoundedCornerShape(20.dp))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (liveViewEnabled) Color(0xFF10B981) else Color(0xFFF59E0B))
            )
            Text(
                text = model,
                color = hud.text,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp
            )
            if (showTelemetry && liveViewEnabled) {
                Text(
                    text = "%.1f FPS • %dms".format(fps, latencyMs),
                    color = hud.subText,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp
                )
            }
            if (guideLabel.isNotEmpty()) {
                Text(
                    text = guideLabel,
                    color = MaterialTheme.colorScheme.secondary,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp
                )
            }
            if (zoomFactor > 1.05f) {
                Text(
                    text = "%.1fx".format(zoomFactor),
                    color = MaterialTheme.colorScheme.primary,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp
                )
            }
        }
    }
}

@Composable
private fun PhotoReviewControlsPill(
    vertical: Boolean,
    isStarred: Boolean,
    isCompareMode: Boolean,
    canCompare: Boolean,
    isFillMode: Boolean,
    is100Zoom: Boolean,
    canSharePhoto: Boolean,
    hud: HudPalette,
    onToggleStar: () -> Unit,
    onToggleCompare: () -> Unit,
    onToggleFitFill: () -> Unit,
    onToggle100Zoom: () -> Unit,
    onSharePhoto: () -> Unit,
    onReturnToLive: () -> Unit,
    modifier: Modifier = Modifier
) {
    val content: @Composable () -> Unit = {
        Surface(
            color = MaterialTheme.colorScheme.primary,
            shape = CircleShape,
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .clickable(onClick = onReturnToLive)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.Videocam,
                    contentDescription = "Canlıya Dön",
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(17.dp)
                )
            }
        }

        Surface(
            color = if (isStarred) Color(0x33FACC15) else Color.Transparent,
            shape = CircleShape,
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .clickable(onClick = onToggleStar)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (isStarred) Icons.Default.Star else Icons.Default.StarBorder,
                    contentDescription = "Beğen",
                    tint = if (isStarred) Color(0xFFFACC15) else hud.text,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        if (canCompare) {
            Surface(
                color = if (isCompareMode) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f) else Color.Transparent,
                shape = CircleShape,
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onToggleCompare)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Compare,
                        contentDescription = "Yan Yana Karşılaştır",
                        tint = if (isCompareMode) MaterialTheme.colorScheme.primary else hud.text,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }

        if (!isCompareMode) {
            Surface(
                color = if (isFillMode) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f) else Color.Transparent,
                shape = CircleShape,
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onToggleFitFill)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (isFillMode) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                        contentDescription = if (isFillMode) "Sığdır" else "Doldur",
                        tint = if (isFillMode) MaterialTheme.colorScheme.primary else hud.text,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        Surface(
            color = if (is100Zoom) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f) else Color.Transparent,
            shape = CircleShape,
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .clickable(onClick = onToggle100Zoom)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (is100Zoom) Icons.Default.ZoomOut else Icons.Default.ZoomIn,
                    contentDescription = "%100 Yakınlaştır",
                    tint = if (is100Zoom) MaterialTheme.colorScheme.primary else hud.text,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        if (canSharePhoto) {
            Surface(
                color = Color.Transparent,
                shape = CircleShape,
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onSharePhoto)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Share,
                        contentDescription = "Fotoğrafı Paylaş",
                        tint = hud.text,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }

    Surface(
        color = hud.bg,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.border(1.dp, hud.border, RoundedCornerShape(16.dp))
    ) {
        if (vertical) {
            Column(
                modifier = Modifier.padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.Start
            ) {
                content()
            }
        } else {
            Row(
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                content()
            }
        }
    }
}

@Composable
private fun SystemActionsPill(
    vertical: Boolean,
    liveViewEnabled: Boolean,
    maxBrightness: Boolean,
    hud: HudPalette,
    onToggleMaxBrightness: () -> Unit,
    onToggleLiveView: () -> Unit,
    onOpenSettings: () -> Unit,
    onShowLog: () -> Unit,
    onDisconnect: () -> Unit,
    modifier: Modifier = Modifier
) {
    val actionIcons: @Composable () -> Unit = {
        IconButton(onClick = onToggleMaxBrightness, modifier = Modifier.size(34.dp)) {
            Icon(
                imageVector = Icons.Default.BrightnessHigh,
                contentDescription = "Güneş Modu",
                tint = if (maxBrightness) Color(0xFFFACC15) else hud.text,
                modifier = Modifier.size(17.dp)
            )
        }
        IconButton(onClick = onToggleLiveView, modifier = Modifier.size(34.dp)) {
            Icon(
                imageVector = if (liveViewEnabled) Icons.Default.Videocam else Icons.Default.VideocamOff,
                contentDescription = "Canlı Görüntü",
                tint = hud.text,
                modifier = Modifier.size(17.dp)
            )
        }
        IconButton(onClick = onOpenSettings, modifier = Modifier.size(34.dp)) {
            Icon(
                imageVector = Icons.Default.Tune,
                contentDescription = "Ayarlar",
                tint = hud.text,
                modifier = Modifier.size(17.dp)
            )
        }
        IconButton(onClick = onShowLog, modifier = Modifier.size(34.dp)) {
            Icon(
                imageVector = Icons.Default.Description,
                contentDescription = "Keşif Logu",
                tint = hud.text,
                modifier = Modifier.size(17.dp)
            )
        }
        IconButton(onClick = onDisconnect, modifier = Modifier.size(34.dp)) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "Bağlantıyı Kes",
                tint = Color(0xFFEF4444),
                modifier = Modifier.size(17.dp)
            )
        }
    }

    Surface(
        color = hud.bg,
        shape = RoundedCornerShape(20.dp),
        modifier = modifier.border(1.dp, hud.border, RoundedCornerShape(20.dp))
    ) {
        if (vertical) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                actionIcons()
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                actionIcons()
            }
        }
    }
}

@Composable
private fun SimulatedShotPills(
    hud: HudPalette,
    onSimulatedShot: (SimCaptureMode) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = hud.bg,
        shape = RoundedCornerShape(20.dp),
        modifier = modifier.border(1.dp, hud.border, RoundedCornerShape(20.dp))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.CameraAlt,
                contentDescription = null,
                tint = hud.subText,
                modifier = Modifier.size(15.dp)
            )
            SimChip("JPG", hud) { onSimulatedShot(SimCaptureMode.JPEG) }
            SimChip("RAF", hud) { onSimulatedShot(SimCaptureMode.RAF) }
            SimChip("RAW+JPG", hud) { onSimulatedShot(SimCaptureMode.RAW_PLUS_JPEG) }
        }
    }
}

@Composable
private fun SimChip(label: String, hud: HudPalette, onClick: () -> Unit) {
    Surface(
        color = hud.chipBg,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            color = hud.text,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun ZoomablePhotoView(
    photo: CapturedPhoto,
    contentScale: ContentScale,
    scale: Float,
    offset: Offset,
    onViewportMeasured: (IntSize) -> Unit,
    onTap: () -> Unit,
    onScaleChange: (Float, Offset) -> Unit
) {
    val bmp = photo.previewBitmap
    val currentScale by rememberUpdatedState(scale)
    val currentOffset by rememberUpdatedState(offset)
    val currentOnTap by rememberUpdatedState(onTap)
    val currentOnScaleChange by rememberUpdatedState(onScaleChange)
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged {
                viewportSize = it
                onViewportMeasured(it)
            }
            .pointerInput(photo.baseName) {
                detectTapGestures(
                    onTap = { currentOnTap() },
                    onDoubleTap = { tapOffset ->
                        if (currentScale > 1.05f) {
                            currentOnScaleChange(1f, Offset.Zero)
                        } else {
                            val targetScale = 2.6f
                            val center = Offset(viewportSize.width / 2f, viewportSize.height / 2f)
                            val rawOffset = (tapOffset - center) * (1f - targetScale)
                            val maxX = (viewportSize.width * (targetScale - 1f)) / 2f
                            val maxY = (viewportSize.height * (targetScale - 1f)) / 2f
                            val clamped = Offset(
                                rawOffset.x.coerceIn(-maxX, maxX),
                                rawOffset.y.coerceIn(-maxY, maxY)
                            )
                            currentOnScaleChange(targetScale, clamped)
                        }
                    }
                )
            }
            .pointerInput(photo.baseName) {
                detectTransformGestures { centroid, pan, zoom, _ ->
                    val oldScale = currentScale
                    val oldOffset = currentOffset
                    val nextScale = (oldScale * zoom).coerceIn(1f, 6f)
                    val nextOffset = if (nextScale <= 1.01f) {
                        Offset.Zero
                    } else {
                        val center = Offset(viewportSize.width / 2f, viewportSize.height / 2f)
                        val zoomRatio = nextScale / oldScale
                        val raw = (centroid - center) * (1f - zoomRatio) + oldOffset * zoomRatio + pan
                        val maxX = (viewportSize.width * (nextScale - 1f)) / 2f
                        val maxY = (viewportSize.height * (nextScale - 1f)) / 2f
                        Offset(
                            raw.x.coerceIn(-maxX, maxX),
                            raw.y.coerceIn(-maxY, maxY)
                        )
                    }
                    currentOnScaleChange(nextScale, nextOffset)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = photo.baseName,
                contentScale = contentScale,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offset.x,
                        translationY = offset.y
                    )
            )
        } else {
            Text("${photo.baseName} (Önizleme yok)", color = Color(0xFF94A3B8))
        }
    }
}

@Composable
private fun PhotoExifBadge(
    photo: CapturedPhoto,
    scale: Float,
    hud: HudPalette,
    modifier: Modifier = Modifier
) {
    val badge = buildString {
        append(photo.baseName)
        append(
            when {
                photo.isRawPlusJpeg -> " • RAW+JPG"
                photo.isRafOnly -> " • RAF"
                else -> " • JPG"
            }
        )
        if (scale > 1.05f) {
            append(" • %.1fx".format(scale))
        }
    }
    val exifLine = photo.exif.formatCompact()

    Surface(
        color = hud.bg.copy(alpha = 0.72f),
        shape = RoundedCornerShape(999.dp),
        modifier = modifier.border(0.5.dp, hud.border.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = badge,
                color = hud.text.copy(alpha = 0.92f),
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
            if (exifLine.isNotEmpty()) {
                Text(
                    text = exifLine,
                    color = hud.subText.copy(alpha = 0.85f),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.5.sp,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun SideBySideCompareView(
    photoA: CapturedPhoto,
    photoB: CapturedPhoto,
    isLandscape: Boolean,
    scale: Float,
    offset: Offset,
    hud: HudPalette,
    onTap: () -> Unit,
    onScaleChange: (Float, Offset) -> Unit
) {
    val currentScale by rememberUpdatedState(scale)
    val currentOffset by rememberUpdatedState(offset)
    val currentOnTap by rememberUpdatedState(onTap)
    val currentOnScaleChange by rememberUpdatedState(onScaleChange)

    val gestureModifier = Modifier
        .fillMaxSize()
        .pointerInput(photoA.baseName, photoB.baseName) {
            detectTapGestures(
                onTap = { currentOnTap() },
                onDoubleTap = {
                    if (currentScale > 1.05f) currentOnScaleChange(1f, Offset.Zero)
                    else currentOnScaleChange(2.6f, Offset.Zero)
                }
            )
        }
        .pointerInput(photoA.baseName, photoB.baseName) {
            detectTransformGestures { _, pan, zoom, _ ->
                val nextScale = (currentScale * zoom).coerceIn(1f, 6f)
                val nextOffset = if (nextScale <= 1.01f) Offset.Zero else currentOffset + pan
                currentOnScaleChange(nextScale, nextOffset)
            }
        }

    val paneContent: @Composable (CapturedPhoto, Modifier) -> Unit = { photo, mod ->
        Box(modifier = mod.clip(RoundedCornerShape(0.dp)), contentAlignment = Alignment.Center) {
            photo.previewBitmap?.let { bmp ->
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = photo.baseName,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer(
                            scaleX = scale,
                            scaleY = scale,
                            translationX = offset.x,
                            translationY = offset.y
                        )
                )
            }
            Surface(
                color = hud.bg,
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(6.dp)
            ) {
                Text(
                    text = photo.baseName,
                    color = hud.text,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
    }

    if (isLandscape) {
        Row(modifier = gestureModifier) {
            paneContent(photoA, Modifier.weight(1f).fillMaxHeight())
            Box(modifier = Modifier.width(2.dp).fillMaxHeight().background(Color.White.copy(alpha = 0.25f)))
            paneContent(photoB, Modifier.weight(1f).fillMaxHeight())
        }
    } else {
        Column(modifier = gestureModifier) {
            paneContent(photoA, Modifier.weight(1f).fillMaxWidth())
            Box(modifier = Modifier.height(2.dp).fillMaxWidth().background(Color.White.copy(alpha = 0.25f)))
            paneContent(photoB, Modifier.weight(1f).fillMaxWidth())
        }
    }
}

@Composable
private fun StarFilterChip(
    active: Boolean,
    hud: HudPalette,
    onClick: () -> Unit
) {
    Surface(
        color = if (active) Color(0x33FACC15) else hud.chipBg,
        shape = CircleShape,
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = if (active) Icons.Default.Star else Icons.Default.StarBorder,
                contentDescription = "Beğenilenleri Filtrele",
                tint = if (active) Color(0xFFFACC15) else hud.text,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun GalleryThumbnail(
    photo: CapturedPhoto,
    selected: Boolean,
    sizeDp: Int,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(RoundedCornerShape(8.dp))
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.22f),
                shape = RoundedCornerShape(8.dp)
            )
            .background(Color(0xFF1E242D))
            .clickable(onClick = onClick)
    ) {
        val bmp = photo.thumbBitmap ?: photo.previewBitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = photo.baseName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        if (photo.isStarred) {
            Icon(
                imageVector = Icons.Default.Star,
                contentDescription = null,
                tint = Color(0xFFFACC15),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(2.dp)
                    .size(12.dp)
            )
        }
        val tag = when {
            photo.isRawPlusJpeg -> "R+J"
            photo.isRafOnly -> "RAF"
            else -> "JPG"
        }
        Text(
            text = tag,
            color = Color.White,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .background(Color.Black.copy(alpha = 0.75f), RoundedCornerShape(topStart = 4.dp))
                .padding(horizontal = 4.dp, vertical = 1.dp)
        )
    }
}
