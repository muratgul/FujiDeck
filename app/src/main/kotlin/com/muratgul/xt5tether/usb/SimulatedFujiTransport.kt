package com.muratgul.xt5tether.usb

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.muratgul.xt5tether.ptp.DevicePropDesc
import com.muratgul.xt5tether.ptp.ObjectInfo
import com.muratgul.xt5tether.ptp.PtpConstants
import com.muratgul.xt5tether.ptp.PtpContainer
import com.muratgul.xt5tether.ptp.PtpPacket
import com.muratgul.xt5tether.ptp.PtpTransport
import kotlinx.coroutines.delay
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.ArrayDeque
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.cos
import kotlin.math.sin

enum class SimCaptureMode {
    JPEG,
    RAF,
    RAW_PLUS_JPEG
}

/**
 * Emülatör üzerinde fiziksel Fujifilm X-T5 olmadan tüm aşamaları (Keşif, Anlık Çekim,
 * Canlı Görüntü, RAW+JPEG ve hata kurtarma) test etmek için sahte USB taşıma katmanı.
 */
class SimulatedFujiTransport : PtpTransport {

    private val responseQueue = ArrayDeque<ByteArray>()
    private val deviceInfoPayload = buildSampleDeviceInfo()
    private val storageIdsPayload = encodeUint32Array(
        listOf(0x00010001L, PtpConstants.FUJI_STILL_STORE, PtpConstants.FUJI_LIVE_STORE)
    )
    private data class SimProp(
        val dataType: Int,
        var current: Long,
        val allowed: List<Long>,
        val writable: Boolean = true
    )

    private val simProps = linkedMapOf(
        PtpConstants.PROP_BATTERY_LEVEL to SimProp(DevicePropDesc.TYPE_UINT8, 87L, emptyList(), writable = false),
        PtpConstants.PROP_F_NUMBER to SimProp(DevicePropDesc.TYPE_UINT16, 200L, listOf(120L, 140L, 200L, 280L, 400L, 560L, 800L, 1100L, 1600L)),
        PtpConstants.PROP_EXPOSURE_TIME to SimProp(DevicePropDesc.TYPE_UINT32, 40L, listOf(1L, 2L, 5L, 10L, 20L, 40L, 80L, 166L, 333L, 1000L, 10000L)),
        PtpConstants.PROP_EXPOSURE_INDEX to SimProp(DevicePropDesc.TYPE_UINT16, 320L, listOf(125L, 160L, 320L, 400L, 800L, 1600L, 3200L, 6400L, 12800L)),
        PtpConstants.PROP_EXPOSURE_BIAS to SimProp(DevicePropDesc.TYPE_INT16, 0L, listOf(-2000L, -1333L, -1000L, -667L, -333L, 0L, 333L, 667L, 1000L, 1333L, 2000L)),
        PtpConstants.PROP_WHITE_BALANCE to SimProp(DevicePropDesc.TYPE_UINT16, 0x0002L, listOf(0x0002L, 0x0004L, 0x0005L, 0x0006L, 0x8006L, 0x800AL)),
        PtpConstants.PROP_COLOR_TEMPERATURE to SimProp(DevicePropDesc.TYPE_UINT16, 5600L, listOf(2500L, 3200L, 4000L, 4800L, 5200L, 5600L, 6500L, 7500L, 9000L)),
        PtpConstants.PROP_FILM_SIMULATION to SimProp(DevicePropDesc.TYPE_UINT16, 0x000BL, listOf(0x0001L, 0x0002L, 0x0003L, 0x0004L, 0x0005L, 0x0007L, 0x000BL, 0x000CL, 0x000EL, 0x0010L, 0x0011L)),
        PtpConstants.PROP_FUJI_FACE_EYE_AF to SimProp(DevicePropDesc.TYPE_UINT16, 1L, listOf(0L, 1L)),
        PtpConstants.PROP_FUJI_FOCUS_AREA to SimProp(DevicePropDesc.TYPE_UINT16, 0x0705L, emptyList()),
        PtpConstants.PROP_FUJI_MOVIE_RECORD to SimProp(DevicePropDesc.TYPE_UINT16, 0L, listOf(0L, 1L)),
        PtpConstants.PROP_PRIORITY_MODE to SimProp(DevicePropDesc.TYPE_UINT16, 1L, listOf(1L, 2L)),
        PtpConstants.PROP_CURRENT_STATE to SimProp(DevicePropDesc.TYPE_UINT16, 0L, emptyList(), writable = false),
        PtpConstants.PROP_MEDIA_RECORD to SimProp(DevicePropDesc.TYPE_UINT16, 1L, listOf(1L, 2L))
    )
    private var pendingSetPropCode: Int? = null
    private var pendingSetPropTxId: Long = 0L

    private val stillStore = ConcurrentHashMap<Long, Pair<ObjectInfo, ByteArray>>()
    private val nextHandle = AtomicLong(0x00000100L)
    private val shotSeq = AtomicInteger(1)
    private val liveFrameCounter = AtomicInteger(0)
    private var liveViewActive = false
    private var currentLiveFrame: ByteArray = ByteArray(0)

    fun triggerSimulatedCapture(mode: SimCaptureMode) {
        val seq = shotSeq.getAndIncrement()
        val base = "DSCF%04d".format(seq)
        val jpegBytes = renderSimulatedJpeg(
            width = 1600,
            height = 1066,
            title = "FUJIFILM X-T5 • $base",
            subtitle = "Mod: ${mode.name} • 56mm f/1.2 • 1/500s • ISO 160",
            accentColor = when (mode) {
                SimCaptureMode.JPEG -> Color.rgb(76, 175, 80)
                SimCaptureMode.RAF -> Color.rgb(255, 167, 38)
                SimCaptureMode.RAW_PLUS_JPEG -> Color.rgb(66, 165, 245)
            },
            frameNum = seq * 17
        )

        if (mode == SimCaptureMode.JPEG || mode == SimCaptureMode.RAW_PLUS_JPEG) {
            val h = nextHandle.getAndIncrement()
            val info = ObjectInfo(
                storageId = PtpConstants.FUJI_STILL_STORE,
                objectFormat = ObjectInfo.FORMAT_EXIF_JPEG,
                protectionStatus = 0,
                objectCompressedSize = jpegBytes.size.toLong(),
                thumbFormat = 0,
                thumbCompressedSize = 0,
                thumbPixWidth = 0,
                thumbPixHeight = 0,
                imagePixWidth = 1600,
                imagePixHeight = 1066,
                imageBitDepth = 24,
                parentObject = 0,
                associationType = 0,
                associationDesc = 0,
                sequenceNumber = seq.toLong(),
                filename = "$base.JPG",
                captureDate = "",
                modificationDate = "",
                keywords = ""
            )
            stillStore[h] = info to jpegBytes
        }

        if (mode == SimCaptureMode.RAF || mode == SimCaptureMode.RAW_PLUS_JPEG) {
            val rafBytes = wrapJpegInFakeRaf(jpegBytes)
            val h = nextHandle.getAndIncrement()
            val info = ObjectInfo(
                storageId = PtpConstants.FUJI_STILL_STORE,
                objectFormat = ObjectInfo.FORMAT_FUJI_RAF,
                protectionStatus = 0,
                objectCompressedSize = rafBytes.size.toLong(),
                thumbFormat = 0,
                thumbCompressedSize = 0,
                thumbPixWidth = 0,
                thumbPixHeight = 0,
                imagePixWidth = 1600,
                imagePixHeight = 1066,
                imageBitDepth = 24,
                parentObject = 0,
                associationType = 0,
                associationDesc = 0,
                sequenceNumber = seq.toLong(),
                filename = "$base.RAF",
                captureDate = "",
                modificationDate = "",
                keywords = ""
            )
            stillStore[h] = info to rafBytes
        }
    }

    override suspend fun writeBulk(data: ByteArray, timeoutMs: Int) {
        delay(12)
        val cmd = PtpPacket.decode(data)
        when (cmd.type) {
            PtpConstants.CONTAINER_COMMAND -> handleCommand(cmd)
            PtpConstants.CONTAINER_DATA -> handleIncomingData(cmd)
        }
    }

    private fun handleIncomingData(dataContainer: PtpContainer) {
        val propCode = pendingSetPropCode ?: return
        pendingSetPropCode = null
        val prop = simProps[propCode]
        if (prop != null && dataContainer.payload.isNotEmpty()) {
            prop.current = runCatching {
                DevicePropDesc.decodeRawValue(dataContainer.payload, prop.dataType)
            }.getOrDefault(prop.current)
            enqueueResponse(PtpConstants.RESP_OK, pendingSetPropTxId)
        } else {
            enqueueResponse(PtpConstants.RESP_DEVICE_PROP_NOT_SUPPORTED, pendingSetPropTxId)
        }
    }

    override suspend fun readBulk(maxBytes: Int, timeoutMs: Int): ByteArray {
        val next = responseQueue.pollFirst() ?: return ByteArray(0)
        if (next.size <= maxBytes) return next
        responseQueue.addFirst(next.copyOfRange(maxBytes, next.size))
        return next.copyOfRange(0, maxBytes)
    }

    override suspend fun readInterrupt(maxBytes: Int, timeoutMs: Int): ByteArray? = null

    override fun close() {
        responseQueue.clear()
        stillStore.clear()
        liveViewActive = false
    }

    private fun handleCommand(cmd: PtpContainer) {
        val params = PtpPacket.decodeUint32Params(cmd.payload)
        when (cmd.code) {
            PtpConstants.OP_OPEN_SESSION,
            PtpConstants.OP_CLOSE_SESSION -> enqueueResponse(PtpConstants.RESP_OK, cmd.transactionId)

            PtpConstants.OP_GET_DEVICE_INFO -> {
                enqueueData(cmd.code, cmd.transactionId, deviceInfoPayload)
                enqueueResponse(PtpConstants.RESP_OK, cmd.transactionId)
            }

            PtpConstants.OP_GET_STORAGE_IDS -> {
                enqueueData(cmd.code, cmd.transactionId, storageIdsPayload)
                enqueueResponse(PtpConstants.RESP_OK, cmd.transactionId)
            }

            PtpConstants.OP_GET_STORAGE_INFO -> {
                val buf = ByteBuffer.allocate(26).order(ByteOrder.LITTLE_ENDIAN)
                buf.putShort(3) // Removable RAM (SD card)
                buf.putShort(2) // DCF
                buf.putShort(0) // Read-Write
                buf.putLong(128L * 1024L * 1024L * 1024L)
                buf.putLong(84L * 1024L * 1024L * 1024L)
                buf.putInt((1840 - shotSeq.get()).coerceAtLeast(0))
                enqueueData(cmd.code, cmd.transactionId, buf.array())
                enqueueResponse(PtpConstants.RESP_OK, cmd.transactionId)
            }

            PtpConstants.OP_GET_DEVICE_PROP_DESC -> {
                val propCode = params.firstOrNull()?.toInt() ?: 0
                val prop = simProps[propCode]
                if (prop != null) {
                    enqueueData(cmd.code, cmd.transactionId, encodePropDesc(propCode, prop))
                    enqueueResponse(PtpConstants.RESP_OK, cmd.transactionId)
                } else {
                    enqueueResponse(PtpConstants.RESP_DEVICE_PROP_NOT_SUPPORTED, cmd.transactionId)
                }
            }

            PtpConstants.OP_GET_DEVICE_PROP_VALUE -> {
                val propCode = params.firstOrNull()?.toInt() ?: 0
                val prop = simProps[propCode]
                if (prop != null) {
                    val payload = DevicePropDesc.encodeValue(prop.dataType, prop.current)
                    enqueueData(cmd.code, cmd.transactionId, payload)
                    enqueueResponse(PtpConstants.RESP_OK, cmd.transactionId)
                } else {
                    enqueueResponse(PtpConstants.RESP_DEVICE_PROP_NOT_SUPPORTED, cmd.transactionId)
                }
            }

            PtpConstants.OP_SET_DEVICE_PROP_VALUE -> {
                pendingSetPropCode = params.firstOrNull()?.toInt()
                pendingSetPropTxId = cmd.transactionId
            }

            PtpConstants.OP_INITIATE_CAPTURE -> {
                triggerSimulatedCapture(SimCaptureMode.JPEG)
                enqueueResponse(PtpConstants.RESP_OK, cmd.transactionId)
            }

            PtpConstants.OP_INITIATE_OPEN_CAPTURE -> {
                liveViewActive = true
                enqueueResponse(PtpConstants.RESP_OK, cmd.transactionId)
            }

            PtpConstants.OP_TERMINATE_OPEN_CAPTURE -> {
                liveViewActive = false
                enqueueResponse(PtpConstants.RESP_OK, cmd.transactionId)
            }

            PtpConstants.OP_GET_OBJECT_HANDLES -> {
                val handles = stillStore.keys.sorted()
                enqueueData(cmd.code, cmd.transactionId, encodeUint32Array(handles))
                enqueueResponse(PtpConstants.RESP_OK, cmd.transactionId)
            }

            PtpConstants.OP_GET_OBJECT_INFO -> {
                val handle = params.firstOrNull() ?: 0L
                if (handle == PtpConstants.FUJI_LIVE_VIEW_HANDLE) {
                    if (!liveViewActive) {
                        enqueueResponse(PtpConstants.RESP_INVALID_OBJECT_HANDLE, cmd.transactionId)
                        return
                    }
                    val idx = liveFrameCounter.incrementAndGet()
                    currentLiveFrame = renderSimulatedJpeg(
                        width = 960,
                        height = 640,
                        title = "CANLI GÖRÜNTÜ • X-T5 EMÜLATÖR",
                        subtitle = "Kare #$idx • AF-C • F2.0 • 1/250 • ISO 320",
                        accentColor = Color.rgb(128, 203, 196),
                        frameNum = idx
                    )
                    val infoBytes = encodeObjectInfo(
                        storageId = PtpConstants.FUJI_LIVE_STORE,
                        format = ObjectInfo.FORMAT_EXIF_JPEG,
                        size = currentLiveFrame.size.toLong(),
                        filename = "LV.JPG"
                    )
                    enqueueData(cmd.code, cmd.transactionId, infoBytes)
                    enqueueResponse(PtpConstants.RESP_OK, cmd.transactionId)
                } else {
                    val entry = stillStore[handle]
                    if (entry == null) {
                        enqueueResponse(PtpConstants.RESP_INVALID_OBJECT_HANDLE, cmd.transactionId)
                    } else {
                        val (info, bytes) = entry
                        val infoBytes = encodeObjectInfo(info.storageId, info.objectFormat, bytes.size.toLong(), info.filename)
                        enqueueData(cmd.code, cmd.transactionId, infoBytes)
                        enqueueResponse(PtpConstants.RESP_OK, cmd.transactionId)
                    }
                }
            }

            PtpConstants.OP_GET_OBJECT -> {
                val handle = params.firstOrNull() ?: 0L
                if (handle == PtpConstants.FUJI_LIVE_VIEW_HANDLE) {
                    enqueueData(cmd.code, cmd.transactionId, currentLiveFrame)
                    enqueueResponse(PtpConstants.RESP_OK, cmd.transactionId)
                } else {
                    val entry = stillStore[handle]
                    if (entry == null) {
                        enqueueResponse(PtpConstants.RESP_INVALID_OBJECT_HANDLE, cmd.transactionId)
                    } else {
                        enqueueData(cmd.code, cmd.transactionId, entry.second)
                        enqueueResponse(PtpConstants.RESP_OK, cmd.transactionId)
                    }
                }
            }

            PtpConstants.OP_DELETE_OBJECT -> {
                val handle = params.firstOrNull() ?: 0L
                if (handle != PtpConstants.FUJI_LIVE_VIEW_HANDLE) {
                    stillStore.remove(handle)
                }
                enqueueResponse(PtpConstants.RESP_OK, cmd.transactionId)
            }

            else -> enqueueResponse(PtpConstants.RESP_OPERATION_NOT_SUPPORTED, cmd.transactionId)
        }
    }

    private fun encodePropDesc(propCode: Int, prop: SimProp): ByteArray {
        val out = ByteArrayOutputStream()
        fun u16(v: Int) = out.write(ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN).putShort(v.toShort()).array())
        u16(propCode)
        u16(prop.dataType)
        out.write(if (prop.writable) 1 else 0)
        out.write(DevicePropDesc.encodeValue(prop.dataType, prop.allowed.firstOrNull() ?: prop.current))
        out.write(DevicePropDesc.encodeValue(prop.dataType, prop.current))
        if (prop.allowed.isNotEmpty()) {
            out.write(DevicePropDesc.FORM_ENUM)
            u16(prop.allowed.size)
            prop.allowed.forEach { out.write(DevicePropDesc.encodeValue(prop.dataType, it)) }
        } else {
            out.write(DevicePropDesc.FORM_NONE)
        }
        return out.toByteArray()
    }

    private fun enqueueData(opCode: Int, txId: Long, data: ByteArray) {
        responseQueue.addLast(PtpPacket.encodeData(opCode, txId, data))
    }

    private fun enqueueResponse(respCode: Int, txId: Long) {
        val buf = ByteBuffer.allocate(PtpConstants.HEADER_SIZE).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(PtpConstants.HEADER_SIZE)
        buf.putShort(PtpConstants.CONTAINER_RESPONSE.toShort())
        buf.putShort(respCode.toShort())
        buf.putInt(txId.toInt())
        responseQueue.addLast(buf.array())
    }

    private fun renderSimulatedJpeg(
        width: Int,
        height: Int,
        title: String,
        subtitle: String,
        accentColor: Int,
        frameNum: Int
    ): ByteArray {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.rgb(18, 22, 26))

        val gridPaint = Paint().apply {
            color = Color.argb(60, 255, 255, 255)
            strokeWidth = 2f
        }
        canvas.drawLine(width / 3f, 0f, width / 3f, height.toFloat(), gridPaint)
        canvas.drawLine(2f * width / 3f, 0f, 2f * width / 3f, height.toFloat(), gridPaint)
        canvas.drawLine(0f, height / 3f, width.toFloat(), height / 3f, gridPaint)
        canvas.drawLine(0f, 2f * height / 3f, width.toFloat(), 2f * height / 3f, gridPaint)

        val angle = frameNum * 0.12
        val cx = width / 2f + (cos(angle) * width * 0.22).toFloat()
        val cy = height / 2f + (sin(angle * 0.8) * height * 0.18).toFloat()
        val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            style = Paint.Style.STROKE
            strokeWidth = 5f
        }
        canvas.drawCircle(cx, cy, 70f, circlePaint)
        canvas.drawLine(cx - 24f, cy, cx + 24f, cy, circlePaint)
        canvas.drawLine(cx, cy - 24f, cx, cy + 24f, circlePaint)

        // Bright highlight patch so Zebra & Focus Peaking overlays are visibly testable on emulator
        val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        canvas.drawCircle(cx, cy, 18f, highlightPaint)

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = width * 0.036f
            isFakeBoldText = true
        }
        canvas.drawText(title, 36f, 64f, textPaint)

        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            textSize = width * 0.026f
        }
        canvas.drawText(subtitle, 36f, height - 42f, subPaint)

        val baos = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 82, baos)
        bmp.recycle()
        return baos.toByteArray()
    }

    private fun wrapJpegInFakeRaf(jpeg: ByteArray): ByteArray {
        val headerSize = 128
        val raf = ByteArray(headerSize + jpeg.size)
        "FUJIFILMCCD-RAW ".toByteArray(Charsets.US_ASCII).copyInto(raf, 0)
        val buf = ByteBuffer.wrap(raf).order(ByteOrder.BIG_ENDIAN)
        buf.putInt(84, headerSize)
        buf.putInt(88, jpeg.size)
        jpeg.copyInto(raf, headerSize)
        return raf
    }

    companion object {
        private fun encodeUint32Array(values: List<Long>): ByteArray {
            val buf = ByteBuffer.allocate(4 + values.size * 4).order(ByteOrder.LITTLE_ENDIAN)
            buf.putInt(values.size)
            values.forEach { buf.putInt(it.toInt()) }
            return buf.array()
        }

        private fun encodeObjectInfo(storageId: Long, format: Int, size: Long, filename: String): ByteArray {
            val out = mutableListOf<Byte>()
            fun putU16(v: Int) {
                out.add((v and 0xFF).toByte())
                out.add(((v ushr 8) and 0xFF).toByte())
            }
            fun putU32(v: Long) {
                out.add((v and 0xFF).toByte())
                out.add(((v ushr 8) and 0xFF).toByte())
                out.add(((v ushr 16) and 0xFF).toByte())
                out.add(((v ushr 24) and 0xFF).toByte())
            }
            fun putString(s: String) {
                if (s.isEmpty()) {
                    out.add(0)
                    return
                }
                out.add((s.length + 1).toByte())
                s.forEach { putU16(it.code) }
                putU16(0)
            }
            putU32(storageId)
            putU16(format)
            putU16(0)
            putU32(size)
            putU16(0)
            putU32(0)
            putU32(0)
            putU32(0)
            putU32(1600)
            putU32(1066)
            putU32(24)
            putU32(0)
            putU16(0)
            putU32(0)
            putU32(1)
            putString(filename)
            putString("")
            putString("")
            putString("")
            return out.toByteArray()
        }

        private fun buildSampleDeviceInfo(): ByteArray {
            val out = mutableListOf<Byte>()
            fun putU16(v: Int) {
                out.add((v and 0xFF).toByte())
                out.add(((v ushr 8) and 0xFF).toByte())
            }
            fun putU32(v: Long) {
                out.add((v and 0xFF).toByte())
                out.add(((v ushr 8) and 0xFF).toByte())
                out.add(((v ushr 16) and 0xFF).toByte())
                out.add(((v ushr 24) and 0xFF).toByte())
            }
            fun putU16Array(arr: List<Int>) {
                putU32(arr.size.toLong())
                arr.forEach { putU16(it) }
            }
            fun putString(s: String) {
                if (s.isEmpty()) {
                    out.add(0)
                    return
                }
                out.add((s.length + 1).toByte())
                s.forEach { putU16(it.code) }
                putU16(0)
            }

            putU16(100)
            putU32(0x00000006L)
            putU16(100)
            putString("FujiPTP (Simulated)")
            putU16(0)
            putU16Array(
                listOf(
                    PtpConstants.OP_GET_DEVICE_INFO,
                    PtpConstants.OP_OPEN_SESSION,
                    PtpConstants.OP_CLOSE_SESSION,
                    PtpConstants.OP_GET_STORAGE_IDS,
                    PtpConstants.OP_GET_STORAGE_INFO,
                    PtpConstants.OP_GET_OBJECT_HANDLES,
                    PtpConstants.OP_GET_OBJECT_INFO,
                    PtpConstants.OP_GET_OBJECT,
                    PtpConstants.OP_DELETE_OBJECT,
                    PtpConstants.OP_INITIATE_CAPTURE,
                    PtpConstants.OP_GET_DEVICE_PROP_DESC,
                    PtpConstants.OP_GET_DEVICE_PROP_VALUE,
                    PtpConstants.OP_SET_DEVICE_PROP_VALUE,
                    PtpConstants.OP_TERMINATE_OPEN_CAPTURE,
                    PtpConstants.OP_INITIATE_OPEN_CAPTURE
                )
            )
            putU16Array(
                listOf(
                    PtpConstants.EVENT_OBJECT_ADDED,
                    PtpConstants.EVENT_OBJECT_REMOVED,
                    PtpConstants.EVENT_DEVICE_PROP_CHANGED,
                    PtpConstants.EVENT_CAPTURE_COMPLETE
                )
            )
            putU16Array(
                listOf(
                    PtpConstants.PROP_BATTERY_LEVEL,
                    PtpConstants.PROP_F_NUMBER,
                    PtpConstants.PROP_EXPOSURE_TIME,
                    PtpConstants.PROP_EXPOSURE_INDEX,
                    PtpConstants.PROP_EXPOSURE_BIAS,
                    PtpConstants.PROP_WHITE_BALANCE,
                    PtpConstants.PROP_COLOR_TEMPERATURE,
                    PtpConstants.PROP_FILM_SIMULATION,
                    PtpConstants.PROP_FUJI_FACE_EYE_AF,
                    PtpConstants.PROP_FUJI_FOCUS_AREA,
                    PtpConstants.PROP_FUJI_MOVIE_RECORD,
                    PtpConstants.PROP_PRIORITY_MODE,
                    PtpConstants.PROP_RELEASE_GESTURE,
                    PtpConstants.PROP_AF_STATUS,
                    PtpConstants.PROP_MEDIA_RECORD,
                    PtpConstants.PROP_CURRENT_STATE
                )
            )
            putU16Array(listOf(0x3801, 0xB101))
            putU16Array(listOf(0x3801, 0xB101))
            putString("FUJIFILM")
            putString("X-T5 (Emülatör Demo)")
            putString("4.00-SIM")
            putString("XT5-EMULATOR-001")
            return out.toByteArray()
        }
    }
}
