package com.muratgul.xt5tether.ui

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.abs

enum class ScopeMode(val label: String) {
    NONE("Kapalı"),
    HISTOGRAM("Histogram"),
    WAVEFORM("Waveform"),
    RGB_PARADE("RGB Parade"),
    VECTORSCOPE("Vectorscope");

    fun next(): ScopeMode {
        val all = entries
        return all[(ordinal + 1) % all.size]
    }
}

data class LiveViewAnalysis(
    val histogramBins: FloatArray,
    val zebraMask: Bitmap?,
    val peakingMask: Bitmap?,
    val falseColorMask: Bitmap?,
    val waveformBitmap: Bitmap? = null,
    val paradeBitmap: Bitmap? = null,
    val vectorscopeBitmap: Bitmap? = null
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is LiveViewAnalysis) return false
        return histogramBins.contentEquals(other.histogramBins) &&
            zebraMask === other.zebraMask &&
            peakingMask === other.peakingMask &&
            falseColorMask === other.falseColorMask &&
            waveformBitmap === other.waveformBitmap &&
            paradeBitmap === other.paradeBitmap &&
            vectorscopeBitmap === other.vectorscopeBitmap
    }

    override fun hashCode(): Int {
        var result = histogramBins.contentHashCode()
        result = 31 * result + (zebraMask?.hashCode() ?: 0)
        result = 31 * result + (peakingMask?.hashCode() ?: 0)
        result = 31 * result + (falseColorMask?.hashCode() ?: 0)
        result = 31 * result + (waveformBitmap?.hashCode() ?: 0)
        result = 31 * result + (paradeBitmap?.hashCode() ?: 0)
        result = 31 * result + (vectorscopeBitmap?.hashCode() ?: 0)
        return result
    }
}

/**
 * Fast downsampled Live View frame analyzer for Luma Histogram, Waveform, RGB Parade,
 * Vectorscope, Overexposure Zebra stripes (adjustable IRE), Focus Peaking (adjustable sensitivity/color),
 * and ARRI-style False Color.
 */
object LiveViewAnalyzer {
    private const val SAMPLE_W = 160
    private const val SAMPLE_H = 106
    private const val HIST_BINS = 32
    private const val SCOPE_H = 72
    private const val VEC_SIZE = 108

    fun analyze(
        source: Bitmap,
        computeHistogram: Boolean,
        computeZebra: Boolean,
        computePeaking: Boolean,
        computeFalseColor: Boolean = false,
        computeWaveform: Boolean = false,
        computeParade: Boolean = false,
        computeVectorscope: Boolean = false,
        zebraIrePercent: Int = 95,
        peakingThreshold: Int = 48,
        peakingColor: Int = Color.argb(220, 16, 185, 129)
    ): LiveViewAnalysis? {
        if (!computeHistogram && !computeZebra && !computePeaking && !computeFalseColor &&
            !computeWaveform && !computeParade && !computeVectorscope
        ) return null

        val scaled = Bitmap.createScaledBitmap(source, SAMPLE_W, SAMPLE_H, false)
        val pixels = IntArray(SAMPLE_W * SAMPLE_H)
        scaled.getPixels(pixels, 0, SAMPLE_W, 0, 0, SAMPLE_W, SAMPLE_H)
        if (scaled !== source) scaled.recycle()

        val luma = IntArray(pixels.size)
        val bins = IntArray(HIST_BINS)

        for (i in pixels.indices) {
            val p = pixels[i]
            val r = (p ushr 16) and 0xFF
            val g = (p ushr 8) and 0xFF
            val b = p and 0xFF
            val y = (77 * r + 150 * g + 29 * b) ushr 8
            luma[i] = y
            if (computeHistogram) {
                val bin = (y * HIST_BINS / 256).coerceIn(0, HIST_BINS - 1)
                bins[bin]++
            }
        }

        val normBins = FloatArray(HIST_BINS)
        if (computeHistogram) {
            val maxCount = (bins.maxOrNull() ?: 1).coerceAtLeast(1)
            for (i in 0 until HIST_BINS) {
                normBins[i] = bins[i].toFloat() / maxCount.toFloat()
            }
        }

        val zebraCutoff = (zebraIrePercent.coerceIn(70, 100) * 255 / 100).coerceIn(178, 255)
        val zebraBmp = if (computeZebra) {
            val out = IntArray(pixels.size)
            val zebraColor = Color.argb(190, 239, 68, 68)
            for (y in 0 until SAMPLE_H) {
                val rowOffset = y * SAMPLE_W
                for (x in 0 until SAMPLE_W) {
                    val idx = rowOffset + x
                    if (luma[idx] >= zebraCutoff && ((x + y) and 3) < 2) {
                        out[idx] = zebraColor
                    }
                }
            }
            Bitmap.createBitmap(out, SAMPLE_W, SAMPLE_H, Bitmap.Config.ARGB_8888)
        } else null

        val peakingBmp = if (computePeaking) {
            val out = IntArray(pixels.size)
            val thresh = peakingThreshold.coerceIn(20, 120)
            for (y in 1 until SAMPLE_H - 1) {
                val row = y * SAMPLE_W
                for (x in 1 until SAMPLE_W - 1) {
                    val idx = row + x
                    val gx = abs(luma[idx + 1] - luma[idx - 1])
                    val gy = abs(luma[idx + SAMPLE_W] - luma[idx - SAMPLE_W])
                    if (gx + gy >= thresh) {
                        out[idx] = peakingColor
                    }
                }
            }
            Bitmap.createBitmap(out, SAMPLE_W, SAMPLE_H, Bitmap.Config.ARGB_8888)
        } else null

        val falseColorBmp = if (computeFalseColor) {
            val out = IntArray(pixels.size)
            for (i in luma.indices) {
                val y = luma[i]
                out[i] = when {
                    y < 18 -> Color.argb(215, 109, 40, 217)   // Deep shadows (purple)
                    y < 45 -> Color.argb(215, 37, 99, 235)    // Shadows (blue)
                    y < 95 -> Color.argb(215, 13, 148, 136)   // Dark midtones (teal)
                    y < 135 -> Color.argb(215, 34, 197, 94)   // 18% gray / midtones (green)
                    y < 175 -> Color.argb(215, 156, 163, 175) // Neutral mid-high (gray)
                    y < 205 -> Color.argb(215, 244, 114, 182) // Skin tone ~70 IRE (pink)
                    y < 242 -> Color.argb(215, 250, 204, 21)  // Highlights (yellow)
                    else -> Color.argb(225, 239, 68, 68)      // Clipped (red)
                }
            }
            Bitmap.createBitmap(out, SAMPLE_W, SAMPLE_H, Bitmap.Config.ARGB_8888)
        } else null

        val waveformBmp = if (computeWaveform) {
            renderWaveform(luma)
        } else null

        val paradeBmp = if (computeParade) {
            renderRgbParade(pixels)
        } else null

        val vectorBmp = if (computeVectorscope) {
            renderVectorscope(pixels)
        } else null

        return LiveViewAnalysis(
            histogramBins = normBins,
            zebraMask = zebraBmp,
            peakingMask = peakingBmp,
            falseColorMask = falseColorBmp,
            waveformBitmap = waveformBmp,
            paradeBitmap = paradeBmp,
            vectorscopeBitmap = vectorBmp
        )
    }

    private fun renderWaveform(luma: IntArray): Bitmap {
        val out = IntArray(SAMPLE_W * SCOPE_H)
        // Graticule lines at 25%, 50%, 75% IRE
        val gridColor = Color.argb(70, 255, 255, 255)
        for (pct in intArrayOf(25, 50, 75)) {
            val gy = ((100 - pct) * (SCOPE_H - 1) / 100).coerceIn(0, SCOPE_H - 1)
            val rowOff = gy * SAMPLE_W
            for (x in 0 until SAMPLE_W) out[rowOff + x] = gridColor
        }
        val traceColor = Color.argb(220, 56, 189, 248)
        for (y in 0 until SAMPLE_H) {
            val row = y * SAMPLE_W
            for (x in 0 until SAMPLE_W) {
                val lv = luma[row + x]
                val sy = (SCOPE_H - 1) - (lv * (SCOPE_H - 1) / 255)
                out[sy * SAMPLE_W + x] = traceColor
            }
        }
        return Bitmap.createBitmap(out, SAMPLE_W, SCOPE_H, Bitmap.Config.ARGB_8888)
    }

    private fun renderRgbParade(pixels: IntArray): Bitmap {
        val colW = 56
        val totalW = colW * 3
        val out = IntArray(totalW * SCOPE_H)
        val rColor = Color.argb(220, 248, 113, 113)
        val gColor = Color.argb(220, 74, 222, 128)
        val bColor = Color.argb(220, 96, 165, 250)

        for (y in 0 until SAMPLE_H) {
            val row = y * SAMPLE_W
            for (x in 0 until SAMPLE_W) {
                val p = pixels[row + x]
                val r = (p ushr 16) and 0xFF
                val g = (p ushr 8) and 0xFF
                val b = p and 0xFF
                val sx = x * colW / SAMPLE_W

                val ry = (SCOPE_H - 1) - (r * (SCOPE_H - 1) / 255)
                val gy = (SCOPE_H - 1) - (g * (SCOPE_H - 1) / 255)
                val by = (SCOPE_H - 1) - (b * (SCOPE_H - 1) / 255)

                out[ry * totalW + sx] = rColor
                out[gy * totalW + colW + sx] = gColor
                out[by * totalW + colW * 2 + sx] = bColor
            }
        }
        return Bitmap.createBitmap(out, totalW, SCOPE_H, Bitmap.Config.ARGB_8888)
    }

    private fun renderVectorscope(pixels: IntArray): Bitmap {
        val out = IntArray(VEC_SIZE * VEC_SIZE)
        val half = VEC_SIZE / 2
        val axisColor = Color.argb(65, 255, 255, 255)
        for (i in 0 until VEC_SIZE) {
            out[half * VEC_SIZE + i] = axisColor
            out[i * VEC_SIZE + half] = axisColor
        }
        for (i in pixels.indices) {
            val p = pixels[i]
            val r = (p ushr 16) and 0xFF
            val g = (p ushr 8) and 0xFF
            val b = p and 0xFF
            // BT.709 Cb/Cr chroma offsets in [-128..127]
            val cb = ((-38 * r - 74 * g + 112 * b) shr 8)
            val cr = ((112 * r - 94 * g - 18 * b) shr 8)
            val vx = (half + (cb * (half - 4) / 128)).coerceIn(0, VEC_SIZE - 1)
            val vy = (half - (cr * (half - 4) / 128)).coerceIn(0, VEC_SIZE - 1)
            out[vy * VEC_SIZE + vx] = Color.argb(230, r.coerceAtLeast(80), g.coerceAtLeast(80), b.coerceAtLeast(80))
        }
        return Bitmap.createBitmap(out, VEC_SIZE, VEC_SIZE, Bitmap.Config.ARGB_8888)
    }
}
