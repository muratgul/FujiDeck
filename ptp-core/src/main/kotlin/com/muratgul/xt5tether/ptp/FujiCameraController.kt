package com.muratgul.xt5tether.ptp

import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.roundToInt

data class CameraPropOption(
    val rawValue: Long,
    val label: String
)

data class CameraPropState(
    val propCode: Int,
    val dataType: Int,
    val currentValue: Long,
    val currentLabel: String,
    val options: List<CameraPropOption>,
    val isWritable: Boolean
)

data class CameraControlState(
    val batteryPercent: Int? = null,
    val remainingShots: Long? = null,
    val freeSpaceMb: Long? = null,
    val isRecordingVideo: Boolean = false,
    val recordingStartedAtMs: Long? = null,
    val shutter: CameraPropState? = null,
    val aperture: CameraPropState? = null,
    val iso: CameraPropState? = null,
    val exposureBias: CameraPropState? = null,
    val whiteBalance: CameraPropState? = null,
    val kelvin: CameraPropState? = null,
    val filmSimulation: CameraPropState? = null,
    val faceEyeAfEnabled: Boolean = false,
    val faceEyeAfSupported: Boolean = false,
    val afTargetX: Float? = null,
    val afTargetY: Float? = null,
    val afLocked: Boolean = false,
    val remoteShutterSupported: Boolean = true
)

/**
 * Bidirectional camera state reader & remote control dispatcher over [PtpClient].
 * Safely probes only properties supported by the connected Fujifilm body.
 */
class FujiCameraController(
    private val ptp: PtpClient,
    private val deviceInfo: DeviceInfo,
    private val storageIds: List<Long>,
    private val onDiagLog: (String) -> Unit = {}
) {
    private val shutterPropCode: Int = when {
        deviceInfo.supportsProperty(PtpConstants.PROP_FUJI_EXPOSURE_TIME) -> PtpConstants.PROP_FUJI_EXPOSURE_TIME
        else -> PtpConstants.PROP_EXPOSURE_TIME
    }

    private val isoPropCode: Int = when {
        deviceInfo.supportsProperty(PtpConstants.PROP_FUJI_ISO) -> PtpConstants.PROP_FUJI_ISO
        else -> PtpConstants.PROP_EXPOSURE_INDEX
    }

    private val evPropCode: Int = when {
        deviceInfo.supportsProperty(PtpConstants.PROP_EXPOSURE_BIAS) -> PtpConstants.PROP_EXPOSURE_BIAS
        else -> PtpConstants.PROP_FUJI_EXPOSURE_BIAS
    }

    private val focusAreaPropCode: Int? = listOf(
        PtpConstants.PROP_FUJI_FOCUS_POINT,
        PtpConstants.PROP_FUJI_FOCUS_AREA_EXT,
        PtpConstants.PROP_FUJI_FOCUS_AREA
    ).firstOrNull { deviceInfo.supportsProperty(it) }

    private var cachedFocusAreaDataType: Int? = null

    /**
     * Fujifilm X-T5 in USB TETHER SHOOTING AUTO defaults to PriorityMode = 0x0001 (Camera),
     * which causes the body to ignore/refuse host SetDevicePropValue & AF/Shutter commands.
     * Temporarily switches 0xD207 to Host (0x0002) for the duration of the command and always
     * restores Camera (0x0001) so physical camera buttons and dials keep working.
     */
    private suspend inline fun <T> withHostPriority(block: () -> T): T {
        val supportsPriority = deviceInfo.supportsProperty(PtpConstants.PROP_PRIORITY_MODE)
        var switchedToHost = false
        if (supportsPriority) {
            val res = runCatching {
                ptp.setDevicePropValueUint16(PtpConstants.PROP_PRIORITY_MODE, PtpConstants.PRIORITY_HOST)
            }
            switchedToHost = res.isSuccess
            onDiagLog("PriorityMode->HOST ok=$switchedToHost err=${res.exceptionOrNull()?.message}")
            if (switchedToHost) delay(35)
        }
        return try {
            block()
        } finally {
            if (switchedToHost) {
                val res = runCatching {
                    ptp.setDevicePropValueUint16(PtpConstants.PROP_PRIORITY_MODE, PtpConstants.PRIORITY_CAMERA)
                }
                onDiagLog("PriorityMode->CAMERA ok=${res.isSuccess} err=${res.exceptionOrNull()?.message}")
            }
        }
    }
    private val cardStorageId: Long? = storageIds.firstOrNull {
        it != PtpConstants.FUJI_STILL_STORE && it != PtpConstants.FUJI_LIVE_STORE
    } ?: storageIds.firstOrNull()

    suspend fun refreshFullState(previous: CameraControlState = CameraControlState()): CameraControlState {
        val battery = readBatteryPercent()
        val (remainingShots, freeMb) = readStorageMetrics()

        val shutter = readPropState(shutterPropCode) { formatShutter(it, shutterPropCode) }
        val aperture = readPropState(PtpConstants.PROP_F_NUMBER) { formatAperture(it) }
        val iso = readPropState(isoPropCode) { formatIso(it) }
        val ev = readPropState(evPropCode) { formatEv(it) }
        val wb = readPropState(PtpConstants.PROP_WHITE_BALANCE) { formatWhiteBalance(it) }
        val kelvin = readPropState(PtpConstants.PROP_COLOR_TEMPERATURE) { "${it}K" }
        val filmSim = readPropState(PtpConstants.PROP_FILM_SIMULATION) { formatFilmSimulation(it) }
        val faceEye = readPropState(PtpConstants.PROP_FUJI_FACE_EYE_AF) { if (it != 0L) "Açık" else "Kapalı" }

        return previous.copy(
            batteryPercent = battery ?: previous.batteryPercent,
            remainingShots = remainingShots ?: previous.remainingShots,
            freeSpaceMb = freeMb ?: previous.freeSpaceMb,
            shutter = shutter ?: previous.shutter,
            aperture = aperture ?: previous.aperture,
            iso = iso ?: previous.iso,
            exposureBias = ev ?: previous.exposureBias,
            whiteBalance = wb ?: previous.whiteBalance,
            kelvin = kelvin ?: previous.kelvin,
            filmSimulation = filmSim ?: previous.filmSimulation,
            faceEyeAfSupported = faceEye != null || previous.faceEyeAfSupported,
            faceEyeAfEnabled = faceEye?.let { it.currentValue != 0L } ?: previous.faceEyeAfEnabled,
            remoteShutterSupported = deviceInfo.supportsOperation(PtpConstants.OP_INITIATE_CAPTURE) ||
                deviceInfo.supportsProperty(PtpConstants.PROP_RELEASE_GESTURE)
        )
    }

    /**
     * Lightweight poll to keep UI synced when physical dials on the camera are turned.
     */
    suspend fun pollQuickState(current: CameraControlState): CameraControlState {
        val battery = readBatteryPercent()
        val (remainingShots, freeMb) = readStorageMetrics()

        suspend fun refreshValue(prop: CameraPropState?, formatter: (Long) -> String): CameraPropState? {
            if (prop == null) return null
            val raw = runCatching { ptp.getDevicePropValueRaw(prop.propCode) }.getOrNull() ?: return prop
            if (raw.isEmpty()) return prop
            val v = runCatching { DevicePropDesc.decodeRawValue(raw, prop.dataType) }.getOrNull() ?: return prop
            if (v == prop.currentValue) return prop
            return prop.copy(currentValue = v, currentLabel = formatter(v))
        }

        return current.copy(
            batteryPercent = battery ?: current.batteryPercent,
            remainingShots = remainingShots ?: current.remainingShots,
            freeSpaceMb = freeMb ?: current.freeSpaceMb,
            shutter = refreshValue(current.shutter) { formatShutter(it, shutterPropCode) },
            aperture = refreshValue(current.aperture) { formatAperture(it) },
            iso = refreshValue(current.iso) { formatIso(it) },
            exposureBias = refreshValue(current.exposureBias) { formatEv(it) },
            whiteBalance = refreshValue(current.whiteBalance) { formatWhiteBalance(it) },
            kelvin = refreshValue(current.kelvin) { "${it}K" },
            filmSimulation = refreshValue(current.filmSimulation) { formatFilmSimulation(it) }
        )
    }

    suspend fun setProperty(prop: CameraPropState, value: Long): Boolean {
        val payload = DevicePropDesc.encodeValue(prop.dataType, value)
        return withHostPriority {
            runCatching {
                ptp.setDevicePropValueRaw(prop.propCode, payload)
            }.isSuccess
        }
    }

    suspend fun triggerShutter(): Boolean = withHostPriority {
        if (deviceInfo.supportsProperty(PtpConstants.PROP_RELEASE_GESTURE) &&
            deviceInfo.supportsOperation(PtpConstants.OP_INITIATE_CAPTURE)
        ) {
            val ok = runCatching {
                ptp.setDevicePropValueUint16(PtpConstants.PROP_RELEASE_GESTURE, 0x0304) // Fuji S1+S2 shutter
                ptp.initiateCapture(0L, 0L)
                delay(120)
                ptp.setDevicePropValueUint16(PtpConstants.PROP_RELEASE_GESTURE, 0x0004) // Fuji S1+S2 release
                ptp.initiateCapture(0L, 0L)
            }.isSuccess
            onDiagLog("triggerShutter(0xD208=0x0304->0x0004 + InitiateCapture): ok=$ok")
            if (ok) return@withHostPriority true
        }
        if (deviceInfo.supportsOperation(PtpConstants.OP_INITIATE_CAPTURE)) {
            if (runCatching { ptp.initiateCapture(0L, 0L) }.isSuccess) return@withHostPriority true
        }
        false
    }

    suspend fun toggleVideoRecording(currentlyRecording: Boolean): Boolean = withHostPriority {
        val targetVal = if (currentlyRecording) 0x0000 else 0x0001
        if (deviceInfo.supportsProperty(PtpConstants.PROP_FUJI_MOVIE_RECORD)) {
            if (runCatching { ptp.setDevicePropValueUint16(PtpConstants.PROP_FUJI_MOVIE_RECORD, targetVal) }.isSuccess) {
                return@withHostPriority true
            }
        }
        runCatching {
            val gesture = if (currentlyRecording) 0x0000 else 0x0004
            ptp.setDevicePropValueUint16(PtpConstants.PROP_RELEASE_GESTURE, gesture)
        }.isSuccess
    }

    /**
     * Maps normalized Live View coordinates (0f..1f) to a Fujifilm AF grid coordinate,
     * writes the focus point (0xD347 / 0xD17E / 0xD17C) under temporary Host Priority (0xD207=2),
     * and triggers S1 half-press AF (0xD208=1 -> poll 0xD209 -> 0xD208=0).
     */
    suspend fun touchToFocus(normX: Float, normY: Float): Boolean = withHostPriority {
        val xGrid = (normX.coerceIn(0f, 1f) * 12f).roundToInt().coerceIn(1, 13)
        val yGrid = (normY.coerceIn(0f, 1f) * 8f).roundToInt().coerceIn(1, 9)
        onDiagLog("touchToFocus(norm=$normX,$normY -> grid=$xGrid,$yGrid) prop=${focusAreaPropCode?.let { PtpConstants.hex16(it) }}")

        var movedArea = false
        val propCode = focusAreaPropCode
        if (propCode == PtpConstants.PROP_FUJI_FOCUS_POINT) {
            // X-T5 0xD347 (FocusPoint) is a PTP String "x,y,size" e.g. "0,0,17" or "3,-1,17"
            // where x is signed horizontal offset (-6..+6) and y is signed vertical offset (-4..+4).
            val curRaw = runCatching { ptp.getDevicePropValueRaw(propCode) }.getOrNull()
            val curStr = curRaw?.let { DevicePropDesc.decodePtpString(it) }.orEmpty()
            onDiagLog("FocusPoint(0xD347) current='$curStr'")
            val parts = curStr.split(',')
            val third = parts.getOrNull(2)?.takeIf { it.isNotBlank() } ?: "17"
            val xSigned = ((normX.coerceIn(0f, 1f) - 0.5f) * 12f).roundToInt().coerceIn(-6, 6)
            val ySigned = ((0.5f - normY.coerceIn(0f, 1f)) * 8f).roundToInt().coerceIn(-4, 4)
            val strVal = "$xSigned,$ySigned,$third"
            val payload = DevicePropDesc.encodePtpString(strVal)
            val setRes = runCatching { ptp.setDevicePropValueRaw(propCode, payload) }
            movedArea = setRes.isSuccess
            onDiagLog("setFocusPoint(0xD347, '$strVal'): ok=$movedArea err=${setRes.exceptionOrNull()?.message}")
        } else if (propCode != null) {
            val descRes = runCatching { ptp.getDevicePropDesc(propCode) }
            val desc = descRes.getOrNull()
            onDiagLog("focusPropDesc(${PtpConstants.hex16(propCode)}): ok=${desc != null} type=${desc?.dataType?.let { PtpConstants.hex16(it) }} err=${descRes.exceptionOrNull()?.message}")
            val dataType = cachedFocusAreaDataType ?: desc?.dataType?.also { cachedFocusAreaDataType = it } ?: DevicePropDesc.TYPE_UINT16
            val packed = when (dataType) {
                DevicePropDesc.TYPE_UINT16, DevicePropDesc.TYPE_INT16 ->
                    (((xGrid and 0xFF) shl 8) or (yGrid and 0xFF)).toLong()
                else ->
                    (((xGrid and 0xFFFF) shl 16) or (yGrid and 0xFFFF)).toLong()
            }
            val payload = DevicePropDesc.encodeValue(dataType, packed)
            val setRes = runCatching { ptp.setDevicePropValueRaw(propCode, payload) }
            movedArea = setRes.isSuccess
            onDiagLog("setFocusArea(${PtpConstants.hex16(propCode)}, val=${PtpConstants.hex32(packed)}): ok=$movedArea err=${setRes.exceptionOrNull()?.message}")
        }

        // Trigger S1 half-press autofocus (0xD208=0x0200 + 0x100E) and ALWAYS release S1 (0xD208=0x0004 + 0x100E).
        var afTriggered = false
        if (deviceInfo.supportsProperty(PtpConstants.PROP_RELEASE_GESTURE) &&
            deviceInfo.supportsOperation(PtpConstants.OP_INITIATE_CAPTURE)
        ) {
            val s1Res = runCatching {
                ptp.setDevicePropValueUint16(PtpConstants.PROP_RELEASE_GESTURE, 0x0200) // S1 ON
                ptp.initiateCapture(0L, 0L)
                try {
                    repeat(4) {
                        delay(100)
                        if (deviceInfo.supportsProperty(PtpConstants.PROP_AF_STATUS)) {
                            val st = runCatching { ptp.getDevicePropValueRaw(PtpConstants.PROP_AF_STATUS) }.getOrNull()
                            val hex = st?.joinToString(" ") { "%02X".format(it) }
                            onDiagLog("AFStatus(0xD209) poll=$hex")
                            if (st != null && st.isNotEmpty() && (st[0].toInt() and 0xFF) == 0x02) {
                                return@repeat
                            }
                        }
                    }
                } finally {
                    // Release S1 so the camera does not stay locked in half-press (0xA002)
                    runCatching {
                        ptp.setDevicePropValueUint16(PtpConstants.PROP_RELEASE_GESTURE, 0x0004) // S1 OFF
                        ptp.initiateCapture(0L, 0L)
                    }
                }
            }
            afTriggered = s1Res.isSuccess
            onDiagLog("S1 AF(0x0200->0x0004 + 0x100E): ok=$afTriggered err=${s1Res.exceptionOrNull()?.message}")
        }

        movedArea || afTriggered
    }

    suspend fun setFaceEyeAf(enabled: Boolean): Boolean = withHostPriority {
        if (!deviceInfo.supportsProperty(PtpConstants.PROP_FUJI_FACE_EYE_AF)) return@withHostPriority false
        val value = if (enabled) 0x0001 else 0x0000
        runCatching {
            ptp.setDevicePropValueUint16(PtpConstants.PROP_FUJI_FACE_EYE_AF, value)
        }.isSuccess
    }

    private suspend fun readBatteryPercent(): Int? {
        if (deviceInfo.supportsProperty(PtpConstants.PROP_FUJI_BATTERY_INFO2)) {
            val raw = runCatching { ptp.getDevicePropValueRaw(PtpConstants.PROP_FUJI_BATTERY_INFO2) }.getOrNull()
            if (raw != null && raw.isNotEmpty()) {
                val str = DevicePropDesc.decodePtpString(raw)
                // Format on X-T5: "60,0,0" -> first number is body battery percent.
                val pct = str.substringBefore(',').trim().toIntOrNull()
                if (pct != null) return pct.coerceIn(0, 100)
            }
        }
        if (!deviceInfo.supportsProperty(PtpConstants.PROP_BATTERY_LEVEL)) return null
        val raw = runCatching { ptp.getDevicePropValueRaw(PtpConstants.PROP_BATTERY_LEVEL) }.getOrNull() ?: return null
        if (raw.isEmpty()) return null
        val v = when (raw.size) {
            1 -> raw[0].toInt() and 0xFF
            2 -> (raw[0].toInt() and 0xFF) or ((raw[1].toInt() and 0xFF) shl 8)
            else -> raw[0].toInt() and 0xFF
        }
        return v.coerceIn(0, 100)
    }

    private suspend fun readStorageMetrics(): Pair<Long?, Long?> {
        val sid = cardStorageId ?: return null to null
        if (!deviceInfo.supportsOperation(PtpConstants.OP_GET_STORAGE_INFO)) return null to null
        val info = runCatching { ptp.getStorageInfo(sid) }.getOrNull() ?: return null to null
        val shots = info.freeSpaceInImages.takeIf { it in 0L..999_999L }
        val freeMb = (info.freeSpaceBytes / (1024L * 1024L)).takeIf { it >= 0L }
        return shots to freeMb
    }

    private suspend fun readPropState(propCode: Int, formatter: (Long) -> String): CameraPropState? {
        if (!deviceInfo.supportsProperty(propCode)) return null
        val desc = runCatching { ptp.getDevicePropDesc(propCode) }.getOrNull() ?: return null
        val opts = desc.allowedValues.map { v -> CameraPropOption(v, formatter(v)) }
        return CameraPropState(
            propCode = desc.propCode,
            dataType = desc.dataType,
            currentValue = desc.currentValue,
            currentLabel = formatter(desc.currentValue),
            options = opts,
            isWritable = desc.isWritable
        )
    }

    companion object {
        fun formatAperture(raw: Long): String {
            if (raw <= 0L) return "AUTO"
            val f = raw / 100.0
            return String.format(Locale.US, "f/%.1f", f)
        }

        fun formatShutter(raw: Long, propCode: Int): String {
            if (raw <= 0L) return "AUTO"
            if (raw == 0xFFFFFFFFL) return "BULB"
            // Standard PTP 0x500D is in 100us units; Fujifilm 0xD00F is in microseconds.
            val seconds = if (propCode == PtpConstants.PROP_FUJI_EXPOSURE_TIME) {
                raw / 1_000_000.0
            } else {
                raw / 10_000.0
            }
            return when {
                seconds >= 1.0 -> String.format(Locale.US, "%.1fs", seconds)
                seconds > 0.0 -> "1/${(1.0 / seconds).roundToInt()}s"
                else -> "AUTO"
            }
        }

        fun formatIso(raw: Long): String {
            if (raw == 0xFFFFFFFFL || (raw and 0x80000000L) != 0L) {
                val base = raw and 0x7FFFFFFFL
                return if (base in 50L..102400L) "AUTO ($base)" else "AUTO"
            }
            return if (raw > 0L) "$raw" else "AUTO"
        }

        fun formatEv(raw: Long): String {
            // Millistops (e.g. -333 = -0.3 EV, +1000 = +1.0 EV)
            val stops = raw / 1000.0
            return when {
                raw == 0L -> "0.0 EV"
                raw > 0L -> String.format(Locale.US, "+%.1f EV", stops)
                else -> String.format(Locale.US, "%.1f EV", stops)
            }
        }

        fun formatWhiteBalance(raw: Long): String = when (raw.toInt() and 0xFFFF) {
            0x0002 -> "AUTO"
            0x0004 -> "Gün Işığı"
            0x0005 -> "Floresan"
            0x0006 -> "Tungsten"
            0x0007 -> "Flaş"
            0x8006 -> "Gölge"
            0x800A -> "Kelvin"
            0x800B -> "Özel 1"
            0x800C -> "Özel 2"
            else -> "WB ${PtpConstants.hex16(raw.toInt())}"
        }

        fun formatFilmSimulation(raw: Long): String = when (raw.toInt() and 0xFFFF) {
            0x0001 -> "PROVIA"
            0x0002 -> "Velvia"
            0x0003 -> "ASTIA"
            0x0004 -> "PRO Neg. Hi"
            0x0005 -> "PRO Neg. Std"
            0x0006 -> "Monochrome"
            0x0007 -> "ACROS"
            0x0008 -> "ACROS + Ye"
            0x0009 -> "ACROS + R"
            0x000A -> "ACROS + G"
            0x000B -> "CLASSIC CHROME"
            0x000C -> "ETERNA"
            0x000D -> "ETERNA Bleach"
            0x000E -> "CLASSIC Neg."
            0x000F -> "SEPIA"
            0x0010 -> "NOSTALGIC Neg."
            0x0011 -> "REALA ACE"
            else -> "Sim ${PtpConstants.hex16(raw.toInt())}"
        }
    }
}
