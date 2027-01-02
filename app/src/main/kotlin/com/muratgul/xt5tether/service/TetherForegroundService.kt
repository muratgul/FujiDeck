package com.muratgul.xt5tether.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.muratgul.xt5tether.MainActivity
import com.muratgul.xt5tether.data.CapturedPhoto
import com.muratgul.xt5tether.data.MediaStorePhotoRepository
import com.muratgul.xt5tether.data.SavePhotoResult
import com.muratgul.xt5tether.data.TetherSettingsStore
import com.muratgul.xt5tether.discovery.DiscoveryLogger
import com.muratgul.xt5tether.ptp.CameraControlState
import com.muratgul.xt5tether.ptp.CameraPropState
import com.muratgul.xt5tether.ptp.FujiCameraController
import com.muratgul.xt5tether.ptp.FujiDiscoveryResult
import com.muratgul.xt5tether.ptp.FujiSession
import com.muratgul.xt5tether.ptp.FujiTetherEngine
import com.muratgul.xt5tether.ptp.PtpClient
import com.muratgul.xt5tether.ptp.PtpConstants
import com.muratgul.xt5tether.ptp.PtpIpConstants
import com.muratgul.xt5tether.ptp.PtpIpException
import com.muratgul.xt5tether.ptp.PtpIpSession
import com.muratgul.xt5tether.ptp.PtpSession
import com.muratgul.xt5tether.ptp.PtpTransport
import com.muratgul.xt5tether.usb.AndroidUsbPtpTransport
import com.muratgul.xt5tether.usb.SimCaptureMode
import com.muratgul.xt5tether.usb.SimulatedFujiTransport
import com.muratgul.xt5tether.usb.UsbDeviceFinder
import com.muratgul.xt5tether.wifi.AndroidPtpIpTransport
import com.muratgul.xt5tether.wifi.WifiCameraDiscovery
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.time.Instant

sealed interface CameraRemoteCommand {
    data class SetProperty(val prop: CameraPropState, val value: Long) : CameraRemoteCommand
    data object TriggerShutter : CameraRemoteCommand
    data object ToggleVideoRecord : CameraRemoteCommand
    data class TouchToFocus(
        val imageNormX: Float,
        val imageNormY: Float,
        val overlayNormX: Float = imageNormX,
        val overlayNormY: Float = imageNormY
    ) : CameraRemoteCommand
    data class SetFaceEyeAf(val enabled: Boolean) : CameraRemoteCommand
}

sealed interface TetherUiState {
    data class Disconnected(
        val attachedUsbSummary: List<String> = emptyList(),
        val scanMessage: String? = null
    ) : TetherUiState
    data class Connecting(val deviceName: String) : TetherUiState
    data class Connected(
        val discovery: FujiDiscoveryResult,
        val usbInterfaceSummary: String,
        val fullLogText: String,
        val logFile: File,
        val isSimulated: Boolean,
        val liveViewEnabled: Boolean = true,
        val liveViewBitmap: Bitmap? = null,
        val liveViewFps: Float = 0f,
        val liveViewLatencyMs: Long = 0L,
        val photos: List<CapturedPhoto> = emptyList(),
        val latestShotEventId: Long = 0L,
        val latestShot: CapturedPhoto? = null,
        val statusNote: String = "Hazır",
        val cameraState: CameraControlState = CameraControlState()
    ) : TetherUiState

    data class Error(val message: String, val detail: String? = null) : TetherUiState
}

object TetherSessionStore {
    private val _state = MutableStateFlow<TetherUiState>(TetherUiState.Disconnected())
    val state: StateFlow<TetherUiState> = _state.asStateFlow()

    internal var liveViewRequested = MutableStateFlow(true)
    internal var simulatedTransportRef: SimulatedFujiTransport? = null
    internal var photoRepoRef: MediaStorePhotoRepository? = null
    internal val remoteCommands = Channel<CameraRemoteCommand>(Channel.BUFFERED)

    fun sendCameraCommand(command: CameraRemoteCommand) {
        remoteCommands.trySend(command)
    }

    internal fun update(newState: TetherUiState) {
        _state.value = newState
    }

    internal inline fun updateConnected(crossinline transform: (TetherUiState.Connected) -> TetherUiState.Connected) {
        _state.update { cur -> if (cur is TetherUiState.Connected) transform(cur) else cur }
    }

    @Synchronized
    internal fun getOrCreatePhotoRepo(appContext: Context): MediaStorePhotoRepository {
        return photoRepoRef ?: MediaStorePhotoRepository(appContext.applicationContext).also {
            photoRepoRef = it
        }
    }

    suspend fun togglePhotoStar(baseName: String) {
        val repo = photoRepoRef ?: return
        repo.toggleStar(baseName)
        val updatedList = repo.photos.value
        updateConnected { cur ->
            val updatedLatest = cur.latestShot?.let { latest ->
                updatedList.firstOrNull { it.baseName == latest.baseName } ?: latest
            }
            cur.copy(photos = updatedList, latestShot = updatedLatest)
        }
    }

    suspend fun loadPreviewBitmap(photo: CapturedPhoto): Bitmap? {
        return photo.previewBitmap ?: photoRepoRef?.loadPreviewBitmap(photo)
    }

    fun setLiveViewEnabled(enabled: Boolean) {
        liveViewRequested.value = enabled
        updateConnected { cur -> cur.copy(liveViewEnabled = enabled) }
    }

    fun triggerSimulatedShot(mode: SimCaptureMode) {
        simulatedTransportRef?.triggerSimulatedCapture(mode)
    }
}

class TetherForegroundService : Service() {

    private enum class SessionMode { NONE, USB, SIMULATED, WIFI }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeJob: Job? = null
    @Volatile
    private var activeSessionMode: SessionMode = SessionMode.NONE
    @Volatile
    private var activeTransportClose: (() -> Unit)? = null
    private var activeEngine: FujiTetherEngine? = null
    private lateinit var photoRepo: MediaStorePhotoRepository

    private val detachReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == UsbManager.ACTION_USB_DEVICE_DETACHED) {
                if (activeSessionMode != SessionMode.USB) return
                val usbManager = getSystemService(USB_SERVICE) as UsbManager
                if (UsbDeviceFinder.findFujifilmDevice(usbManager) == null) {
                    stopSessionAndService(
                        usbManager = usbManager,
                        scanMessage = "Kamera bağlantısı kesildi. Makine kapatılmış veya USB kablosu çıkarılmış olabilir."
                    )
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        photoRepo = TetherSessionStore.getOrCreatePhotoRepo(applicationContext)
        createNotificationChannel()
        val filter = IntentFilter(UsbManager.ACTION_USB_DEVICE_DETACHED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(detachReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(detachReceiver, filter)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        when (intent.action) {
            ACTION_STOP -> {
                val usbManager = getSystemService(USB_SERVICE) as UsbManager
                stopSessionAndService(usbManager = usbManager, scanMessage = null)
                return START_NOT_STICKY
            }
            ACTION_CONNECT_AND_DISCOVER -> {
                startForegroundWithStatus("X-T5 USB bağlantısı kuruluyor...", isSimulated = false)
                val device = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_USB_DEVICE, UsbDevice::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_USB_DEVICE)
                }
                startRealSession(device)
            }
            ACTION_CONNECT_SIMULATED -> {
                startForegroundWithStatus("Sahte X-T5 (Emülatör) bağlanıyor...", isSimulated = true)
                startSimulatedSession()
            }
            ACTION_CONNECT_WIFI -> {
                val host = intent.getStringExtra(EXTRA_WIFI_HOST)?.trim().orEmpty().ifEmpty { "192.168.0.1" }
                val port = intent.getIntExtra(EXTRA_WIFI_PORT, PtpIpConstants.DEFAULT_PORT)
                startForegroundWithStatus("X-T5 Wi-Fi ($host) bağlanıyor...", isSimulated = false)
                startWifiSession(host, port)
            }
            else -> {
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun startRealSession(explicitDevice: UsbDevice?) {
        val previousJob = activeJob
        activeJob = scope.launch {
            previousJob?.cancelAndJoin()
            closeActiveConnection()
            val usbManager = getSystemService(USB_SERVICE) as UsbManager
            val device = explicitDevice ?: UsbDeviceFinder.findFujifilmDevice(usbManager)
            if (device == null) {
                TetherSessionStore.update(
                    TetherUiState.Disconnected(UsbDeviceFinder.describeAttachedDevices(usbManager))
                )
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return@launch
            }

            if (!usbManager.hasPermission(device)) {
                TetherSessionStore.update(
                    TetherUiState.Error("USB erişim izni verilmedi. Lütfen tekrar bağlanıp USB iznini onaylayın.")
                )
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return@launch
            }

            val label = device.productName ?: device.deviceName
            activeSessionMode = SessionMode.USB
            TetherSessionStore.update(TetherUiState.Connecting(label))

            var reconnectAttempt = 0
            val maxReconnectAttempts = 2
            while (isActive) {
                try {
                    val currentDevice = UsbDeviceFinder.findFujifilmDevice(usbManager) ?: device
                    val transport = AndroidUsbPtpTransport.open(usbManager, currentDevice)
                    runTetherSession(
                        ptpClient = PtpSession(transport),
                        closeTransport = { transport.close() },
                        vendorId = currentDevice.vendorId,
                        productId = currentDevice.productId,
                        deviceName = label,
                        ifaceSummary = transport.interfaceSummary,
                        isSimulated = false,
                        isWifi = false
                    )
                    reconnectAttempt = 0
                    break
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    closeActiveConnection()
                    android.util.Log.w("FujiDiag", "USB session error (attempt=$reconnectAttempt): ${e::class.simpleName}: ${e.message}", e)
                    val stillAttached = UsbDeviceFinder.findFujifilmDevice(usbManager)
                    val transientError = e is IOException ||
                        e is IllegalStateException ||
                        (e is com.muratgul.xt5tether.ptp.PtpException && (
                            e.responseCode == PtpConstants.RESP_DEVICE_BUSY ||
                                e.responseCode == PtpConstants.RESP_FUJI_INVALID_STATE ||
                                e.responseCode == PtpConstants.RESP_FUJI_WRITE_REFUSED ||
                                e.responseCode == PtpConstants.RESP_SESSION_ALREADY_OPEN ||
                                e.responseCode == PtpConstants.RESP_INVALID_TRANSACTION_ID ||
                                e.responseCode == PtpConstants.RESP_PARAMETER_NOT_SUPPORTED ||
                                e.responseCode == PtpConstants.RESP_GENERAL_ERROR
                            ))
                    if (transientError && stillAttached != null && usbManager.hasPermission(stillAttached) && reconnectAttempt < maxReconnectAttempts) {
                        reconnectAttempt++
                        activeSessionMode = SessionMode.USB
                        TetherSessionStore.update(
                            TetherUiState.Connecting("$label (Bağlantı yenileniyor $reconnectAttempt/$maxReconnectAttempts)")
                        )
                        kotlinx.coroutines.delay(500L * reconnectAttempt)
                        continue
                    }

                    if (stillAttached == null) {
                        TetherSessionStore.update(
                            TetherUiState.Disconnected(
                                attachedUsbSummary = UsbDeviceFinder.describeAttachedDevices(usbManager),
                                scanMessage = "Kamera bağlantısı kesildi. Makine kapatılmış veya USB kablosu çıkarılmış olabilir."
                            )
                        )
                    } else {
                        TetherSessionStore.update(
                            TetherUiState.Error(
                                message = formatUserFriendlyError(e),
                                detail = e.stackTraceToString()
                            )
                        )
                    }
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    break
                }
            }
        }
    }

    private fun startSimulatedSession() {
        val previousJob = activeJob
        activeJob = scope.launch {
            previousJob?.cancelAndJoin()
            closeActiveConnection()
            activeSessionMode = SessionMode.SIMULATED
            TetherSessionStore.update(TetherUiState.Connecting("X-T5 (Sahte Emülatör)"))
            try {
                val transport = SimulatedFujiTransport()
                TetherSessionStore.simulatedTransportRef = transport
                runTetherSession(
                    ptpClient = PtpSession(transport),
                    closeTransport = { transport.close() },
                    vendorId = PtpConstants.FUJI_VENDOR_ID,
                    productId = PtpConstants.FUJI_XT5_PRODUCT_ID,
                    deviceName = "simulated://emulator-xt5",
                    ifaceSummary = "SimulatedFujiTransport (Emülatör Demo)",
                    isSimulated = true,
                    isWifi = false
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                closeActiveConnection()
                TetherSessionStore.update(
                    TetherUiState.Error(
                        message = formatUserFriendlyError(e),
                        detail = e.stackTraceToString()
                    )
                )
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    private fun startWifiSession(host: String, port: Int) {
        val previousJob = activeJob
        activeJob = scope.launch {
            previousJob?.cancelAndJoin()
            closeActiveConnection()
            activeSessionMode = SessionMode.WIFI
            TetherSessionStore.update(TetherUiState.Connecting("Wi-Fi $host:$port"))

            var reconnectAttempt = 0
            val maxReconnectAttempts = 3
            while (isActive) {
                val transport = AndroidPtpIpTransport(applicationContext)
                try {
                    val localIpv4 = AndroidPtpIpTransport.findLocalWifiIpv4(applicationContext)?.address
                        ?: throw IOException("Aktif Wi-Fi ağı bulunamadı. Önce telefonunuzu kameranın Wi-Fi ağına (veya ortak ağa) bağlayın.")
                    val pcssHits = WifiCameraDiscovery.discoverPcssCameras(
                        context = applicationContext,
                        preferredHost = host,
                        listenTimeoutMs = 2500,
                        stopAfterFirst = true
                    )
                    val targetHost = pcssHits.firstOrNull()?.host ?: host
                    val targetPort = pcssHits.firstOrNull()?.port ?: port
                    if (pcssHits.isNotEmpty()) {
                        kotlinx.coroutines.delay(250L)
                    }

                    val ptpIp = PtpIpSession(transport)
                    val handshake = ptpIp.connectAndInitFujiPcss(
                        host = targetHost,
                        port = targetPort,
                        localIpv4 = localIpv4,
                        timeoutMs = 6000
                    )
                    reconnectAttempt = 0
                    val ifaceSummary = "PTP/IP Wi-Fi ($targetHost:$targetPort) • ${transport.boundWifiSummary} • cam=${handshake.cameraName}"
                    runTetherSession(
                        ptpClient = ptpIp,
                        closeTransport = { transport.close() },
                        vendorId = PtpConstants.FUJI_VENDOR_ID,
                        productId = PtpConstants.FUJI_XT5_PRODUCT_ID,
                        deviceName = "ptpip://$targetHost:$targetPort",
                        ifaceSummary = ifaceSummary,
                        isSimulated = false,
                        isWifi = true
                    )
                    break
                } catch (e: CancellationException) {
                    transport.close()
                    throw e
                } catch (e: Exception) {
                    transport.close()
                    closeActiveConnection()
                    val wifiUp = AndroidPtpIpTransport.hasWifiOrHotspot(applicationContext)
                    val transientNet = e is IOException || e is PtpIpException
                    if (transientNet && wifiUp && reconnectAttempt < maxReconnectAttempts) {
                        reconnectAttempt++
                        activeSessionMode = SessionMode.WIFI
                        TetherSessionStore.update(
                            TetherUiState.Connecting("Wi-Fi $host yeniden bağlanıyor ($reconnectAttempt/$maxReconnectAttempts)")
                        )
                        kotlinx.coroutines.delay(1500L * reconnectAttempt)
                        continue
                    }
                    TetherSessionStore.update(
                        TetherUiState.Error(
                            message = formatUserFriendlyError(e, isWifi = true),
                            detail = e.stackTraceToString()
                        )
                    )
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    break
                }
            }
        }
    }

    private suspend fun kotlinx.coroutines.CoroutineScope.runTetherSession(
        ptpClient: PtpClient,
        closeTransport: () -> Unit,
        vendorId: Int,
        productId: Int,
        deviceName: String,
        ifaceSummary: String,
        isSimulated: Boolean,
        isWifi: Boolean
    ) {
        activeTransportClose = closeTransport
        val fuji = FujiSession(ptpClient)

        val discovery = fuji.discover(
            usbVendorId = vendorId,
            usbProductId = productId,
            usbDeviceName = deviceName,
            timestampIso = Instant.now().toString()
        )
        if (isWifi) {
            val isFujifilm = discovery.deviceInfo.manufacturer.contains("FUJI", ignoreCase = true) ||
                discovery.deviceInfo.vendorExtensionDesc.contains("Fuji", ignoreCase = true)
            if (!isFujifilm) {
                throw IllegalStateException(
                    "Bağlanılan Wi-Fi PTP/IP cihazı Fujifilm değil (${discovery.deviceInfo.manufacturer} ${discovery.deviceInfo.model})."
                )
            }
        }

        val fullLog = buildString {
            appendLine(discovery.formatReport())
            appendLine(if (isWifi) "--- Android Wi-Fi PTP/IP Arayüzü ---" else "--- Android USB Arayüzü ---")
            appendLine(ifaceSummary)
        }
        val logFile = DiscoveryLogger.saveLog(applicationContext, fullLog)

        val notifPrefix = if (isWifi) "Wi-Fi Bağlı" else "Bağlı"
        startForegroundWithStatus("$notifPrefix: ${discovery.deviceInfo.model}", isSimulated = isSimulated)
        TetherSessionStore.liveViewRequested.value = true
        val controller = FujiCameraController(
            ptp = ptpClient,
            deviceInfo = discovery.deviceInfo,
            storageIds = discovery.storageIds,
            onDiagLog = { msg -> android.util.Log.i("FujiDiag", msg) }
        )
        var currentCameraState = runCatching { controller.refreshFullState() }.getOrDefault(CameraControlState())

        // Drain stale commands from any previous session
        while (TetherSessionStore.remoteCommands.tryReceive().isSuccess) { /* discard */ }

        TetherSessionStore.update(
            TetherUiState.Connected(
                discovery = discovery,
                usbInterfaceSummary = ifaceSummary,
                fullLogText = fullLog,
                logFile = logFile,
                isSimulated = isSimulated,
                photos = photoRepo.photos.value,
                cameraState = currentCameraState
            )
        )

        var frameCount = 0
        var fpsWindowStart = System.currentTimeMillis()
        var currentFps = 0f
        var shotCounter = 0L

        val engine = FujiTetherEngine(
            ptp = ptpClient,
            skipRafDownloads = {
                isWifi && TetherSettingsStore.load(applicationContext).wifiJpegOnly
            },
            onSavePhoto = { _, info, bytes ->
                when (val result = photoRepo.saveAndVerify(info, bytes)) {
                    is SavePhotoResult.Success -> {
                        shotCounter++
                        TetherSessionStore.updateConnected { cur ->
                            cur.copy(
                                photos = photoRepo.photos.value,
                                latestShot = result.photo,
                                latestShotEventId = shotCounter,
                                statusNote = "Kaydedildi: ${info.filename}"
                            )
                        }
                        true
                    }
                    is SavePhotoResult.Failure -> {
                        TetherSessionStore.updateConnected { cur ->
                            cur.copy(statusNote = "KAYIT HATASI (${info.filename}): ${result.reason}")
                        }
                        false
                    }
                }
            },
            onLiveViewFrame = { jpegBytes, latencyMs ->
                val bmp = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size)
                if (bmp != null) {
                    frameCount++
                    val now = System.currentTimeMillis()
                    val elapsed = now - fpsWindowStart
                    if (elapsed >= 1000L) {
                        currentFps = frameCount * 1000f / elapsed.toFloat()
                        frameCount = 0
                        fpsWindowStart = now
                    }
                    TetherSessionStore.updateConnected { cur ->
                        cur.copy(
                            liveViewBitmap = bmp,
                            liveViewFps = currentFps,
                            liveViewLatencyMs = latencyMs
                        )
                    }
                }
            },
            onStatusLog = { msg ->
                TetherSessionStore.updateConnected { cur ->
                    cur.copy(statusNote = msg)
                }
            }
        )
        activeEngine = engine

        var lastPropSyncMs = android.os.SystemClock.elapsedRealtime()
        try {
            while (isActive) {
                // 1. Execute queued remote control commands serialized on the same PTP session
                while (true) {
                    val cmd = TetherSessionStore.remoteCommands.tryReceive().getOrNull() ?: break
                    when (cmd) {
                        is CameraRemoteCommand.SetProperty -> {
                            val ok = controller.setProperty(cmd.prop, cmd.value)
                            if (ok) {
                                currentCameraState = runCatching { controller.pollQuickState(currentCameraState) }
                                    .getOrDefault(currentCameraState)
                                TetherSessionStore.updateConnected { it.copy(cameraState = currentCameraState) }
                            } else {
                                TetherSessionStore.updateConnected {
                                    it.copy(statusNote = "Ayar kamerada değiştirilemedi (${PtpConstants.propertyName(cmd.prop.propCode)})")
                                }
                            }
                        }
                        CameraRemoteCommand.TriggerShutter -> {
                            val ok = controller.triggerShutter()
                            TetherSessionStore.updateConnected {
                                it.copy(statusNote = if (ok) "Uzaktan deklanşör tetiklendi" else "Deklanşör tetiklenemedi")
                            }
                        }
                        CameraRemoteCommand.ToggleVideoRecord -> {
                            val wasRec = currentCameraState.isRecordingVideo
                            val ok = controller.toggleVideoRecording(wasRec)
                            if (ok) {
                                currentCameraState = currentCameraState.copy(
                                    isRecordingVideo = !wasRec,
                                    recordingStartedAtMs = if (!wasRec) System.currentTimeMillis() else null
                                )
                                TetherSessionStore.updateConnected {
                                    it.copy(
                                        cameraState = currentCameraState,
                                        statusNote = if (!wasRec) "Video kaydı başlatıldı" else "Video kaydı durduruldu"
                                    )
                                }
                            } else {
                                TetherSessionStore.updateConnected {
                                    it.copy(statusNote = "Video kaydı başlatılamadı (makine video modunda olmayabilir)")
                                }
                            }
                        }
                        is CameraRemoteCommand.TouchToFocus -> {
                            // Immediately show amber focusing reticle at the exact tapped screen point
                            currentCameraState = currentCameraState.copy(
                                afTargetX = cmd.overlayNormX,
                                afTargetY = cmd.overlayNormY,
                                afLocked = false
                            )
                            TetherSessionStore.updateConnected { it.copy(cameraState = currentCameraState) }

                            val ok = controller.touchToFocus(cmd.imageNormX, cmd.imageNormY)
                            currentCameraState = currentCameraState.copy(
                                afTargetX = cmd.overlayNormX,
                                afTargetY = cmd.overlayNormY,
                                afLocked = ok
                            )
                            TetherSessionStore.updateConnected {
                                it.copy(
                                    cameraState = currentCameraState,
                                    statusNote = if (ok) "Netlendi (AF)" else "Makine AF komutunu reddetti (AF-S/AF-C modunu kontrol edin)"
                                )
                            }
                        }
                        is CameraRemoteCommand.SetFaceEyeAf -> {
                            val ok = controller.setFaceEyeAf(cmd.enabled)
                            if (ok) {
                                currentCameraState = currentCameraState.copy(faceEyeAfEnabled = cmd.enabled)
                                TetherSessionStore.updateConnected {
                                    it.copy(
                                        cameraState = currentCameraState,
                                        statusNote = if (cmd.enabled) "Yüz/Göz AF açık" else "Yüz/Göz AF kapalı"
                                    )
                                }
                            }
                        }
                    }
                }

                // 2. Run still capture & live view step
                engine.step(liveViewEnabled = TetherSessionStore.liveViewRequested.value)

                // 3. Periodic lightweight sync for physical camera dials & battery/card status
                val nowElapsed = android.os.SystemClock.elapsedRealtime()
                if (nowElapsed - lastPropSyncMs >= 1500L) {
                    lastPropSyncMs = nowElapsed
                    currentCameraState = runCatching { controller.pollQuickState(currentCameraState) }
                        .getOrDefault(currentCameraState)
                    TetherSessionStore.updateConnected { it.copy(cameraState = currentCameraState) }
                }
            }
        } finally {
            withContext(NonCancellable) {
                withTimeoutOrNull(1500L) { runCatching { engine.stopLiveView() } }
                withTimeoutOrNull(1000L) { runCatching { fuji.close() } }
                closeActiveConnection()
            }
        }
    }

    private fun stopSessionAndService(usbManager: UsbManager, scanMessage: String?) {
        val jobToStop = activeJob
        activeJob = null
        scope.launch {
            if (jobToStop != null) {
                withTimeoutOrNull(2500L) { jobToStop.cancelAndJoin() }
            }
            closeActiveConnection()
            TetherSessionStore.update(
                TetherUiState.Disconnected(
                    attachedUsbSummary = UsbDeviceFinder.describeAttachedDevices(usbManager),
                    scanMessage = scanMessage
                )
            )
            withContext(Dispatchers.Main) {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    private fun formatUserFriendlyError(e: Throwable, isWifi: Boolean = false): String {
        if (isWifi) {
            if (e is PtpIpException) {
                return "Wi-Fi PTP/IP el sıkışması reddedildi (${e.message}). Makinede 'WIRELESS TETHER SHOOTING' modunun açık olduğunu kontrol edin."
            }
            val msg = e.message.orEmpty()
            return when {
                msg.contains("Aktif Wi-Fi", ignoreCase = true) -> msg
                msg.contains("Fujifilm değil", ignoreCase = true) -> msg
                e is java.net.SocketTimeoutException ->
                    "Wi-Fi bağlantısı zaman aşımına uğradı. Kamera IP adresini ve Wi-Fi sinyalini kontrol edip tekrar deneyin."
                e is java.net.ConnectException ->
                    "Kameranın PTP/IP portuna (15740) bağlanılamadı. Kameranın kablosuz tether modunda ve doğru IP'de olduğundan emin olun."
                e is IOException ->
                    "Wi-Fi bağlantısı kesildi ($msg). Sinyali ve kamera gücünü kontrol edip tekrar bağlanın."
                else ->
                    "Wi-Fi bağlantısı sırasında beklenmeyen bir sorun oluştu: ${msg.ifBlank { e::class.simpleName }}"
            }
        }
        if (e is com.muratgul.xt5tether.ptp.PtpException) {
            return when (e.responseCode) {
                PtpConstants.RESP_DEVICE_BUSY ->
                    "Kamera şu anda meşgul (çekim veya kart yazma sürüyor olabilir). Birkaç saniye bekleyip tekrar deneyin."
                PtpConstants.RESP_SESSION_ALREADY_OPEN ->
                    "Kamerada açık kalmış bir oturum var. Makineyi kapatıp açarak tekrar bağlanın."
                PtpConstants.RESP_ACCESS_DENIED,
                PtpConstants.RESP_FUJI_INVALID_STATE,
                PtpConstants.RESP_FUJI_WRITE_REFUSED ->
                    "Kamera şu an tethering isteğini kabul etmiyor. Makinenin 'USB TETHER SHOOTING AUTO' modunda olduğundan emin olun."
                else ->
                    "Kamera ile iletişim kurulamadı (${PtpConstants.responseName(e.responseCode)}). Makineyi ve kabloyu kontrol edip tekrar deneyin."
            }
        }
        val msg = e.message.orEmpty()
        if (e is IOException || e is IllegalStateException) {
            return when {
                msg.contains("claimInterface", ignoreCase = true) ->
                    "USB bağlantısı başka bir uygulama tarafından kullanılıyor olabilir (Galeri, Dosya Yöneticisi veya Fujifilm XApp uygulamalarını kapatıp tekrar deneyin)."
                msg.contains("openDevice", ignoreCase = true) ->
                    "Kameraya USB erişimi açılamadı. USB iznini onaylayıp kabloyu kontrol edin."
                msg.contains("bulkTransfer", ignoreCase = true) || msg.contains("USB bulk", ignoreCase = true) ->
                    "Kamera ile USB bağlantısı kesildi. Makinenin açık olduğunu, 'USB TETHER SHOOTING AUTO' modunda bulunduğunu ve kablonun sağlam takılı olduğunu kontrol edin."
                else ->
                    "USB iletişim hatası oluştu. Kabloyu kontrol edip tekrar bağlanın."
            }
        }
        return "Kamera bağlantısı sırasında beklenmeyen bir sorun oluştu. Kabloyu çıkarıp tekrar bağlayın."
    }

    private fun closeActiveConnection() {
        activeSessionMode = SessionMode.NONE
        activeEngine = null
        TetherSessionStore.simulatedTransportRef = null
        runCatching { activeTransportClose?.invoke() }
        activeTransportClose = null
    }

    private fun startForegroundWithStatus(text: String, isSimulated: Boolean) {
        val notification = buildNotification(text)
        val fgsType = if (isSimulated && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        }
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            notification,
            fgsType
        )
    }

    private fun buildNotification(contentText: String): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentTitle("FujiDeck")
            .setContentText(contentText)
            .setContentIntent(openAppIntent)
            .setOngoing(true)
            .build()
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "X-T5 USB Tether Bağlantısı",
            NotificationManager.IMPORTANCE_LOW
        )
        manager.createNotificationChannel(channel)
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(detachReceiver) }
        closeActiveConnection()
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_CONNECT_AND_DISCOVER = "com.muratgul.xt5tether.CONNECT_AND_DISCOVER"
        const val ACTION_CONNECT_SIMULATED = "com.muratgul.xt5tether.CONNECT_SIMULATED"
        const val ACTION_CONNECT_WIFI = "com.muratgul.xt5tether.CONNECT_WIFI"
        const val ACTION_STOP = "com.muratgul.xt5tether.STOP"
        const val EXTRA_USB_DEVICE = "extra_usb_device"
        const val EXTRA_WIFI_HOST = "extra_wifi_host"
        const val EXTRA_WIFI_PORT = "extra_wifi_port"
        private const val CHANNEL_ID = "xt5_tether_channel"
        private const val NOTIFICATION_ID = 1001
    }
}
