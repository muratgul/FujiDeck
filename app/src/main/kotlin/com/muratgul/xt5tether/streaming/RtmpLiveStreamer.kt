package com.muratgul.xt5tether.streaming

import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.net.ssl.SSLSocketFactory

data class ParsedRtmpUrl(
    val isTls: Boolean,
    val host: String,
    val port: Int,
    val app: String,
    val streamKey: String,
    val tcUrl: String
)

sealed interface RtmpStreamState {
    data object Idle : RtmpStreamState
    data class Connecting(val target: String) : RtmpStreamState
    data class Live(val elapsedSec: Long, val framesSent: Long, val kbps: Int) : RtmpStreamState
    data class Error(val message: String) : RtmpStreamState
}

/**
 * Pure-Kotlin RTMP/RTMPS live streamer powered by Android [MediaCodec] H.264 encoder.
 * Encodes the currently displayed Live View bitmap (with active 3D LUT applied) and publishes FLV/AVC
 * tags to YouTube / Facebook / Twitch / custom RTMP(S) endpoints.
 */
class RtmpLiveStreamer {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    private val _state = MutableStateFlow<RtmpStreamState>(RtmpStreamState.Idle)
    val state: StateFlow<RtmpStreamState> = _state.asStateFlow()

    @Volatile
    private var latestFrame: Bitmap? = null

    fun submitFrame(bitmap: Bitmap?) {
        latestFrame = bitmap
    }

    fun start(
        serverUrl: String,
        streamKey: String,
        width: Int = 1280,
        height: Int = 720,
        fps: Int = 24,
        bitrateBps: Int = 2_500_000
    ) {
        stop()
        val parsed = runCatching { parseRtmpUrl(serverUrl, streamKey) }.getOrElse { e ->
            _state.value = RtmpStreamState.Error(e.message ?: "Geçersiz RTMP adresi")
            return
        }

        _state.value = RtmpStreamState.Connecting("${parsed.host}:${parsed.port}/${parsed.app}")
        job = scope.launch {
            var socket: Socket? = null
            var codec: MediaCodec? = null
            try {
                socket = openSocket(parsed)
                val inp = BufferedInputStream(socket.getInputStream())
                val out = BufferedOutputStream(socket.getOutputStream())

                performRtmpHandshake(inp, out)
                sendConnectAndPublish(out, parsed)

                // Configure H.264 MediaCodec encoder (YUV420Flexible)
                val encW = width - (width % 16)
                val encH = height - (height % 16)
                val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, encW, encH).apply {
                    setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
                    setInteger(MediaFormat.KEY_BIT_RATE, bitrateBps)
                    setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                    setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
                }
                codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC).apply {
                    configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                    start()
                }

                val startMs = System.currentTimeMillis()
                val frameIntervalMs = (1000L / fps.coerceIn(5, 30)).coerceAtLeast(33L)
                var framesSent = 0L
                var bytesInWindow = 0L
                var windowStartMs = startMs
                var currentKbps = 0
                var seqHeaderSent = false
                val bufferInfo = MediaCodec.BufferInfo()
                val yuvBuf = ByteArray(encW * encH * 3 / 2)

                _state.value = RtmpStreamState.Live(0L, 0L, 0)

                while (isActive) {
                    val tickStart = System.currentTimeMillis()
                    val src = latestFrame
                    if (src != null) {
                        val inIdx = codec.dequeueInputBuffer(10_000L)
                        if (inIdx >= 0) {
                            val scaled = if (src.width == encW && src.height == encH) {
                                src
                            } else {
                                Bitmap.createScaledBitmap(src, encW, encH, false)
                            }
                            encodeBitmapToNv12(scaled, yuvBuf)
                            if (scaled !== src) scaled.recycle()

                            val inBuf = codec.getInputBuffer(inIdx)
                            inBuf?.clear()
                            inBuf?.put(yuvBuf, 0, minOf(yuvBuf.size, inBuf.capacity()))
                            val ptsUs = (System.currentTimeMillis() - startMs) * 1000L
                            codec.queueInputBuffer(inIdx, 0, yuvBuf.size, ptsUs, 0)
                        }
                    }

                    var outIdx = codec.dequeueOutputBuffer(bufferInfo, 5_000L)
                    while (outIdx >= 0) {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && bufferInfo.size > 0) {
                            val encoded = ByteArray(bufferInfo.size)
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            outBuf.get(encoded)

                            val tsMs = (System.currentTimeMillis() - startMs).toInt().coerceAtLeast(0)
                            val isConfig = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                            val isKey = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0

                            if (isConfig && !seqHeaderSent) {
                                val avcCfg = buildAvcDecoderConfigRecord(encoded)
                                if (avcCfg != null) {
                                    writeFlvVideoTag(out, tsMs, avcCfg, isKeyFrame = true, isSeqHeader = true)
                                    seqHeaderSent = true
                                }
                            } else if (!isConfig) {
                                val avcc = annexBToAvcc(encoded)
                                writeFlvVideoTag(out, tsMs, avcc, isKeyFrame = isKey, isSeqHeader = false)
                                framesSent++
                                bytesInWindow += avcc.size
                            }
                            out.flush()
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        outIdx = codec.dequeueOutputBuffer(bufferInfo, 0L)
                    }

                    val now = System.currentTimeMillis()
                    if (now - windowStartMs >= 1000L) {
                        currentKbps = ((bytesInWindow * 8L) / (now - windowStartMs)).toInt()
                        bytesInWindow = 0L
                        windowStartMs = now
                        _state.value = RtmpStreamState.Live(
                            elapsedSec = (now - startMs) / 1000L,
                            framesSent = framesSent,
                            kbps = currentKbps
                        )
                    }

                    val elapsedTick = System.currentTimeMillis() - tickStart
                    if (elapsedTick < frameIntervalMs) {
                        delay(frameIntervalMs - elapsedTick)
                    }
                }
            } catch (e: Exception) {
                if (isActive) {
                    _state.value = RtmpStreamState.Error("Canlı yayın hatası: ${e.message ?: e::class.simpleName}")
                }
            } finally {
                runCatching { codec?.stop() }
                runCatching { codec?.release() }
                runCatching { socket?.close() }
                if (_state.value !is RtmpStreamState.Error) {
                    _state.value = RtmpStreamState.Idle
                }
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        _state.value = RtmpStreamState.Idle
    }

    private fun openSocket(parsed: ParsedRtmpUrl): Socket {
        val sock = if (parsed.isTls) {
            SSLSocketFactory.getDefault().createSocket()
        } else {
            Socket()
        }
        sock.tcpNoDelay = true
        sock.soTimeout = 8000
        sock.connect(InetSocketAddress(parsed.host, parsed.port), 8000)
        return sock
    }

    private fun performRtmpHandshake(inp: InputStream, out: OutputStream) {
        out.write(0x03) // C0: RTMP v3
        val c1 = ByteArray(1536)
        out.write(c1)
        out.flush()

        val s0 = inp.read()
        if (s0 != 0x03) throw IllegalStateException("Sunucu RTMP v3 desteklemiyor (S0=$s0)")
        val s1 = readExact(inp, 1536)
        readExact(inp, 1536) // S2

        out.write(s1) // C2 echoes S1
        out.flush()
    }

    private fun sendConnectAndPublish(out: OutputStream, parsed: ParsedRtmpUrl) {
        val connectCmd = Amf0.encodeCommand(
            name = "connect",
            txId = 1.0,
            props = linkedMapOf(
                "app" to parsed.app,
                "type" to "nonprivate",
                "flashVer" to "FMLE/3.0",
                "tcUrl" to parsed.tcUrl
            )
        )
        writeRtmpMessage(out, chunkStreamId = 3, msgTypeId = 20, msgStreamId = 0, timestamp = 0, payload = connectCmd)

        val releaseCmd = Amf0.encodeCommand("releaseStream", 2.0, null, parsed.streamKey)
        writeRtmpMessage(out, 3, 20, 0, 0, releaseCmd)

        val fcPubCmd = Amf0.encodeCommand("FCPublish", 3.0, null, parsed.streamKey)
        writeRtmpMessage(out, 3, 20, 0, 0, fcPubCmd)

        val createStreamCmd = Amf0.encodeCommand("createStream", 4.0, null)
        writeRtmpMessage(out, 3, 20, 0, 0, createStreamCmd)

        val publishCmd = Amf0.encodeCommand("publish", 5.0, null, parsed.streamKey, "live")
        writeRtmpMessage(out, 8, 20, 1, 0, publishCmd)
        out.flush()
    }

    private fun writeFlvVideoTag(
        out: OutputStream,
        timestampMs: Int,
        payload: ByteArray,
        isKeyFrame: Boolean,
        isSeqHeader: Boolean
    ) {
        val flv = ByteArray(5 + payload.size)
        flv[0] = (if (isKeyFrame) 0x17 else 0x27).toByte() // Key/Inter + AVC(7)
        flv[1] = (if (isSeqHeader) 0x00 else 0x01).toByte() // 0=SeqHeader, 1=NALU
        flv[2] = 0
        flv[3] = 0
        flv[4] = 0
        System.arraycopy(payload, 0, flv, 5, payload.size)
        writeRtmpMessage(out, chunkStreamId = 6, msgTypeId = 9, msgStreamId = 1, timestamp = timestampMs, payload = flv)
    }

    private fun writeRtmpMessage(
        out: OutputStream,
        chunkStreamId: Int,
        msgTypeId: Int,
        msgStreamId: Int,
        timestamp: Int,
        payload: ByteArray
    ) {
        val chunkSize = 128
        var offset = 0
        var first = true
        while (offset < payload.size) {
            val len = minOf(chunkSize, payload.size - offset)
            if (first) {
                // Format 0 chunk header (12 bytes)
                out.write(chunkStreamId and 0x3F)
                out.write((timestamp ushr 16) and 0xFF)
                out.write((timestamp ushr 8) and 0xFF)
                out.write(timestamp and 0xFF)
                out.write((payload.size ushr 16) and 0xFF)
                out.write((payload.size ushr 8) and 0xFF)
                out.write(payload.size and 0xFF)
                out.write(msgTypeId and 0xFF)
                // Message stream ID is little-endian
                out.write(msgStreamId and 0xFF)
                out.write((msgStreamId ushr 8) and 0xFF)
                out.write((msgStreamId ushr 16) and 0xFF)
                out.write((msgStreamId ushr 24) and 0xFF)
                first = false
            } else {
                // Format 3 continuation header (1 byte)
                out.write(0xC0 or (chunkStreamId and 0x3F))
            }
            out.write(payload, offset, len)
            offset += len
        }
    }

    private fun encodeBitmapToNv12(bmp: Bitmap, outYuv: ByteArray) {
        val w = bmp.width
        val h = bmp.height
        val pixels = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)

        var yIdx = 0
        var uvIdx = w * h
        for (j in 0 until h) {
            val row = j * w
            for (i in 0 until w) {
                val p = pixels[row + i]
                val r = (p ushr 16) and 0xFF
                val g = (p ushr 8) and 0xFF
                val b = p and 0xFF
                val y = ((66 * r + 129 * g + 25 * b + 128) shr 8) + 16
                outYuv[yIdx++] = y.coerceIn(0, 255).toByte()
                if ((j and 1) == 0 && (i and 1) == 0 && uvIdx + 1 < outYuv.size) {
                    val u = ((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128
                    val v = ((112 * r - 94 * g - 18 * b + 128) shr 8) + 128
                    outYuv[uvIdx++] = u.coerceIn(0, 255).toByte()
                    outYuv[uvIdx++] = v.coerceIn(0, 255).toByte()
                }
            }
        }
    }

    private fun readExact(inp: InputStream, length: Int): ByteArray {
        val buf = ByteArray(length)
        var off = 0
        while (off < length) {
            val n = inp.read(buf, off, length - off)
            if (n < 0) throw EOFException("RTMP bağlantısı kapandı")
            off += n
        }
        return buf
    }

    companion object {
        fun parseRtmpUrl(serverUrl: String, streamKey: String): ParsedRtmpUrl {
            val trimmed = serverUrl.trim()
            val key = streamKey.trim()
            require(trimmed.startsWith("rtmp://", ignoreCase = true) || trimmed.startsWith("rtmps://", ignoreCase = true)) {
                "Sunucu adresi rtmp:// veya rtmps:// ile başlamalı"
            }
            require(key.isNotEmpty()) { "Yayın anahtarı (Stream Key) boş olamaz" }
            val uri = URI(trimmed)
            val isTls = uri.scheme.equals("rtmps", ignoreCase = true)
            val host = uri.host ?: throw IllegalArgumentException("RTMP sunucu adı okunamadı")
            val port = if (uri.port > 0) uri.port else if (isTls) 443 else 1935
            val app = uri.path.orEmpty().trim('/').ifEmpty { "live" }
            val tcUrl = "${uri.scheme.lowercase()}://$host:$port/$app"
            return ParsedRtmpUrl(isTls, host, port, app, key, tcUrl)
        }

        fun splitAnnexBNalus(data: ByteArray): List<ByteArray> {
            val nalus = mutableListOf<ByteArray>()
            var i = 0
            var start = -1
            while (i < data.size - 3) {
                val is4 = data[i] == 0.toByte() && data[i + 1] == 0.toByte() && data[i + 2] == 0.toByte() && data[i + 3] == 1.toByte()
                val is3 = !is4 && data[i] == 0.toByte() && data[i + 1] == 0.toByte() && data[i + 2] == 1.toByte()
                if (is4 || is3) {
                    if (start >= 0 && i > start) {
                        nalus += data.copyOfRange(start, i)
                    }
                    i += if (is4) 4 else 3
                    start = i
                } else {
                    i++
                }
            }
            if (start >= 0 && start < data.size) {
                nalus += data.copyOfRange(start, data.size)
            }
            return nalus
        }

        fun annexBToAvcc(data: ByteArray): ByteArray {
            val nalus = splitAnnexBNalus(data)
            val out = ByteArrayOutputStream()
            for (nalu in nalus) {
                out.write(ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(nalu.size).array())
                out.write(nalu)
            }
            return out.toByteArray()
        }

        fun buildAvcDecoderConfigRecord(csd: ByteArray): ByteArray? {
            val nalus = splitAnnexBNalus(csd)
            val sps = nalus.firstOrNull { (it[0].toInt() and 0x1F) == 7 } ?: return null
            val pps = nalus.firstOrNull { (it[0].toInt() and 0x1F) == 8 } ?: return null
            if (sps.size < 4) return null
            val out = ByteArrayOutputStream()
            out.write(1) // configurationVersion
            out.write(sps[1].toInt() and 0xFF) // AVCProfileIndication
            out.write(sps[2].toInt() and 0xFF) // profile_compatibility
            out.write(sps[3].toInt() and 0xFF) // AVCLevelIndication
            out.write(0xFF) // lengthSizeMinusOne = 3 (4-byte NALU length)
            out.write(0xE1) // numOfSequenceParameterSets = 1
            out.write((sps.size ushr 8) and 0xFF)
            out.write(sps.size and 0xFF)
            out.write(sps)
            out.write(1) // numOfPictureParameterSets = 1
            out.write((pps.size ushr 8) and 0xFF)
            out.write(pps.size and 0xFF)
            out.write(pps)
            return out.toByteArray()
        }
    }
}

object Amf0 {
    fun encodeCommand(name: String, txId: Double, props: Map<String, String>?, vararg args: String): ByteArray {
        val out = ByteArrayOutputStream()
        writeString(out, name)
        writeNumber(out, txId)
        if (props != null) {
            out.write(0x03) // Object marker
            props.forEach { (k, v) ->
                val kb = k.toByteArray(Charsets.UTF_8)
                out.write((kb.size ushr 8) and 0xFF)
                out.write(kb.size and 0xFF)
                out.write(kb)
                writeString(out, v)
            }
            out.write(0x00); out.write(0x00); out.write(0x09) // Object end
        } else {
            out.write(0x05) // Null
        }
        args.forEach { writeString(out, it) }
        return out.toByteArray()
    }

    private fun writeString(out: ByteArrayOutputStream, value: String) {
        val bytes = value.toByteArray(Charsets.UTF_8)
        out.write(0x02) // String marker
        out.write((bytes.size ushr 8) and 0xFF)
        out.write(bytes.size and 0xFF)
        out.write(bytes)
    }

    private fun writeNumber(out: ByteArrayOutputStream, value: Double) {
        out.write(0x00) // Number marker
        out.write(ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN).putDouble(value).array())
    }
}
