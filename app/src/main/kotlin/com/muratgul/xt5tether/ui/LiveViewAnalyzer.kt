package com.muratgul.xt5tether.ui

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.abs

data class LiveViewAnalysis(
    val histogramBins: FloatArray,
    val zebraMask: Bitmap?,
    val peakingMask: Bitmap?,
    val falseColorMask: Bitmap?
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is LiveViewAnalysis) return false
        return histogramBins.contentEquals(other.histogramBins) &&
            zebraMask === other.zebraMask &&
            peakingMask === other.peakingMask &&
            falseColorMask === other.falseColorMask
    }

    override fun hashCode(): Int {
        var result = histogramBins.contentHashCode()
        result = 31 * result + (zebraMask?.hashCode() ?: 0)
        result = 31 * result + (peakingMask?.hashCode() ?: 0)
        result = 31 * result + (falseColorMask?.hashCode() ?: 0)
        return result
    }
}

/**
 * Fast downsampled Live View frame analyzer for Luma Histogram,
 * Overexposure Zebra stripes, and Focus Peaking edge highlights.
 */
object LiveViewAnalyzer {
    private const val SAMPLE_W = 160
    private const val SAMPLE_H = 106
    private const val HIST_BINS = 32

    fun analyze(
        source: Bitmap,
        computeHistogram: Boolean,
        computeZebra: Boolean,
        computePeaking: Boolean,
        computeFalseColor: Boolean = false
    ): LiveViewAnalysis? {
        if (!computeHistogram && !computeZebra && !computePeaking && !computeFalseColor) return null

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

        val zebraBmp = if (computeZebra) {
            val out = IntArray(pixels.size)
            val zebraColor = Color.argb(190, 239, 68, 68)
            for (y in 0 until SAMPLE_H) {
                val rowOffset = y * SAMPLE_W
                for (x in 0 until SAMPLE_W) {
                    val idx = rowOffset + x
                    if (luma[idx] >= 242 && ((x + y) and 3) < 2) {
                        out[idx] = zebraColor
                    }
                }
            }
            Bitmap.createBitmap(out, SAMPLE_W, SAMPLE_H, Bitmap.Config.ARGB_8888)
        } else null

        val peakingBmp = if (computePeaking) {
            val out = IntArray(pixels.size)
            val peakColor = Color.argb(220, 16, 185, 129)
            for (y in 1 until SAMPLE_H - 1) {
                val row = y * SAMPLE_W
                for (x in 1 until SAMPLE_W - 1) {
                    val idx = row + x
                    val gx = abs(luma[idx + 1] - luma[idx - 1])
                    val gy = abs(luma[idx + SAMPLE_W] - luma[idx - SAMPLE_W])
                    if (gx + gy >= 48) {
                        out[idx] = peakColor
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

        return LiveViewAnalysis(
            histogramBins = normBins,
            zebraMask = zebraBmp,
            peakingMask = peakingBmp,
            falseColorMask = falseColorBmp
        )
    }
}
