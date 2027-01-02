package com.muratgul.xt5tether.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.log10
import kotlin.math.sqrt

data class AudioMeterReading(
    val levelNorm: Float = 0f,
    val peakNorm: Float = 0f,
    val dbFs: Float = -60f,
    val isClipping: Boolean = false
)

/**
 * Lightweight real-time microphone RMS / Peak dBFS meter using Android [AudioRecord].
 * Caller must verify RECORD_AUDIO permission before calling [start].
 */
class AudioLevelMonitor {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private val _reading = MutableStateFlow(AudioMeterReading())
    val reading: StateFlow<AudioMeterReading> = _reading.asStateFlow()

    @SuppressLint("MissingPermission")
    fun start() {
        if (job?.isActive == true) return
        job = scope.launch {
            val sampleRate = 44100
            val minBuf = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(2048)

            val recorder = runCatching {
                AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf * 2
                )
            }.getOrNull() ?: return@launch

            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                runCatching { recorder.release() }
                return@launch
            }

            val samples = ShortArray(minBuf / 2)
            var peakHold = 0f
            try {
                recorder.startRecording()
                while (isActive) {
                    val read = recorder.read(samples, 0, samples.size)
                    if (read > 0) {
                        val next = computeReading(samples, read, peakHold)
                        peakHold = next.peakNorm
                        _reading.value = next
                    }
                }
            } finally {
                runCatching { recorder.stop() }
                runCatching { recorder.release() }
                _reading.value = AudioMeterReading()
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        _reading.value = AudioMeterReading()
    }

    companion object {
        fun computeReading(samples: ShortArray, count: Int, prevPeak: Float): AudioMeterReading {
            if (count <= 0) return AudioMeterReading()
            var sumSq = 0.0
            var maxAbs = 0
            for (i in 0 until count) {
                val s = samples[i].toInt()
                val a = if (s < 0) -s else s
                if (a > maxAbs) maxAbs = a
                sumSq += s.toDouble() * s.toDouble()
            }
            val rms = sqrt(sumSq / count.toDouble())
            val db = if (rms <= 1.0) -60f else (20.0 * log10(rms / 32768.0)).toFloat().coerceIn(-60f, 0f)
            val norm = ((db + 60f) / 60f).coerceIn(0f, 1f)
            val decayedPeak = (prevPeak - 0.025f).coerceAtLeast(0f)
            val peak = maxOf(norm, decayedPeak)
            return AudioMeterReading(
                levelNorm = norm,
                peakNorm = peak,
                dbFs = db,
                isClipping = maxAbs >= 32000
            )
        }
    }
}
