package com.muratgul.xt5tether.ui

import android.graphics.Bitmap
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import kotlin.math.floor
import kotlin.math.pow

/**
 * Standard Adobe .cube 3D LUT container, parser, built-in presets, and fast trilinear applier.
 */
class Lut3D(
    val name: String,
    val size: Int,
    /** Packed R, G, B floats in [0f..1f], length = size * size * size * 3 (R varies fastest). */
    val table: FloatArray
) {
    init {
        require(size in 2..65) { "Desteklenmeyen LUT_3D_SIZE: $size (2..65 olmalı)" }
        require(table.size == size * size * size * 3) {
            "LUT tablo boyutu uyumsuz: beklenen=${size * size * size * 3}, gelen=${table.size}"
        }
    }

    fun applyToBitmap(source: Bitmap, intensity: Float = 1f): Bitmap {
        val alpha = intensity.coerceIn(0f, 1f)
        if (alpha <= 0.001f) return source

        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        val maxIdx = (size - 1).toFloat()
        val s = size
        val s2 = size * size
        val inv255 = 1f / 255f
        val invAlpha = 1f - alpha

        for (i in pixels.indices) {
            val p = pixels[i]
            val a = p and 0xFF000000.toInt()
            val rIn = ((p ushr 16) and 0xFF) * inv255
            val gIn = ((p ushr 8) and 0xFF) * inv255
            val bIn = (p and 0xFF) * inv255

            val rPos = rIn * maxIdx
            val gPos = gIn * maxIdx
            val bPos = bIn * maxIdx

            val r0 = floor(rPos).toInt().coerceIn(0, s - 1)
            val g0 = floor(gPos).toInt().coerceIn(0, s - 1)
            val b0 = floor(bPos).toInt().coerceIn(0, s - 1)
            val r1 = (r0 + 1).coerceAtMost(s - 1)
            val g1 = (g0 + 1).coerceAtMost(s - 1)
            val b1 = (b0 + 1).coerceAtMost(s - 1)

            val fr = rPos - r0
            val fg = gPos - g0
            val fb = bPos - b0

            // Trilinear interpolation across 8 cube corners
            val idx000 = (b0 * s2 + g0 * s + r0) * 3
            val idx100 = (b0 * s2 + g0 * s + r1) * 3
            val idx010 = (b0 * s2 + g1 * s + r0) * 3
            val idx110 = (b0 * s2 + g1 * s + r1) * 3
            val idx001 = (b1 * s2 + g0 * s + r0) * 3
            val idx101 = (b1 * s2 + g0 * s + r1) * 3
            val idx011 = (b1 * s2 + g1 * s + r0) * 3
            val idx111 = (b1 * s2 + g1 * s + r1) * 3

            val rLut = trilerp(table, idx000, idx100, idx010, idx110, idx001, idx101, idx011, idx111, 0, fr, fg, fb)
            val gLut = trilerp(table, idx000, idx100, idx010, idx110, idx001, idx101, idx011, idx111, 1, fr, fg, fb)
            val bLut = trilerp(table, idx000, idx100, idx010, idx110, idx001, idx101, idx011, idx111, 2, fr, fg, fb)

            val rOut = ((rIn * invAlpha + rLut * alpha).coerceIn(0f, 1f) * 255f + 0.5f).toInt()
            val gOut = ((gIn * invAlpha + gLut * alpha).coerceIn(0f, 1f) * 255f + 0.5f).toInt()
            val bOut = ((bIn * invAlpha + bLut * alpha).coerceIn(0f, 1f) * 255f + 0.5f).toInt()

            pixels[i] = a or (rOut shl 16) or (gOut shl 8) or bOut
        }

        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun trilerp(
        t: FloatArray,
        i000: Int, i100: Int, i010: Int, i110: Int,
        i001: Int, i101: Int, i011: Int, i111: Int,
        ch: Int,
        fr: Float, fg: Float, fb: Float
    ): Float {
        val c00 = t[i000 + ch] + (t[i100 + ch] - t[i000 + ch]) * fr
        val c10 = t[i010 + ch] + (t[i110 + ch] - t[i010 + ch]) * fr
        val c01 = t[i001 + ch] + (t[i101 + ch] - t[i001 + ch]) * fr
        val c11 = t[i011 + ch] + (t[i111 + ch] - t[i011 + ch]) * fr
        val c0 = c00 + (c10 - c00) * fg
        val c1 = c01 + (c11 - c01) * fg
        return c0 + (c1 - c0) * fb
    }

    companion object {
        fun parseCube(input: InputStream, fallbackName: String = "Özel LUT"): Lut3D {
            var title = fallbackName
            var size = 0
            val values = ArrayList<Float>(17 * 17 * 17 * 3)

            BufferedReader(InputStreamReader(input, Charsets.UTF_8)).use { reader ->
                var line = reader.readLine()
                while (line != null) {
                    val trimmed = line.trim()
                    if (trimmed.isNotEmpty() && !trimmed.startsWith("#")) {
                        when {
                            trimmed.startsWith("TITLE", ignoreCase = true) -> {
                                val parsed = trimmed.substringAfter("TITLE").trim().trim('"')
                                if (parsed.isNotEmpty()) title = parsed
                            }
                            trimmed.startsWith("LUT_3D_SIZE", ignoreCase = true) -> {
                                size = trimmed.substringAfter("LUT_3D_SIZE").trim().toIntOrNull() ?: 0
                            }
                            trimmed.startsWith("DOMAIN_MIN", ignoreCase = true) ||
                                trimmed.startsWith("DOMAIN_MAX", ignoreCase = true) ||
                                trimmed.startsWith("LUT_1D_SIZE", ignoreCase = true) -> {
                                // Ignore optional metadata headers
                            }
                            else -> {
                                val parts = trimmed.split(Regex("\\s+"))
                                if (parts.size >= 3) {
                                    val r = parts[0].toFloatOrNull()
                                    val g = parts[1].toFloatOrNull()
                                    val b = parts[2].toFloatOrNull()
                                    if (r != null && g != null && b != null) {
                                        values.add(r.coerceIn(0f, 1f))
                                        values.add(g.coerceIn(0f, 1f))
                                        values.add(b.coerceIn(0f, 1f))
                                    }
                                }
                            }
                        }
                    }
                    line = reader.readLine()
                }
            }

            require(size in 2..65) { "Geçersiz veya eksik LUT_3D_SIZE: $size" }
            val expected = size * size * size * 3
            require(values.size == expected) {
                ".cube dosyası eksik veya bozuk (beklenen=${expected / 3} satır, okunan=${values.size / 3})"
            }
            return Lut3D(name = title, size = size, table = values.toFloatArray())
        }

        fun builtInPresets(): List<Lut3D> = listOf(
            buildProcedural("F-Log2 → Rec.709", 17) { r, g, b ->
                // Lift flat Log contrast + gentle Rec.709 saturation
                fun curve(x: Float): Float {
                    val c = ((x - 0.12f) / 0.78f).coerceIn(0f, 1f)
                    return (c * c * (3f - 2f * c)).pow(0.92f)
                }
                val rc = curve(r); val gc = curve(g); val bc = curve(b)
                val luma = 0.2126f * rc + 0.7152f * gc + 0.0722f * bc
                val sat = 1.28f
                Triple(
                    (luma + (rc - luma) * sat).coerceIn(0f, 1f),
                    (luma + (gc - luma) * sat).coerceIn(0f, 1f),
                    (luma + (bc - luma) * sat).coerceIn(0f, 1f)
                )
            },
            buildProcedural("Warm Film", 17) { r, g, b ->
                val rc = (r * 1.06f + 0.015f).coerceIn(0f, 1f)
                val gc = (g * 1.01f + 0.005f).coerceIn(0f, 1f)
                val bc = (b * 0.91f).coerceIn(0f, 1f)
                Triple(rc, gc, bc)
            },
            buildProcedural("Teal & Orange", 17) { r, g, b ->
                val luma = 0.299f * r + 0.587f * g + 0.114f * b
                val shadowWeight = (1f - luma).coerceIn(0f, 1f) * 0.14f
                val hiWeight = luma.coerceIn(0f, 1f) * 0.12f
                Triple(
                    (r + hiWeight - shadowWeight * 0.5f).coerceIn(0f, 1f),
                    (g + shadowWeight * 0.25f).coerceIn(0f, 1f),
                    (b + shadowWeight - hiWeight * 0.6f).coerceIn(0f, 1f)
                )
            },
            buildProcedural("Mono Contrast", 17) { r, g, b ->
                val y = (0.299f * r + 0.587f * g + 0.114f * b).coerceIn(0f, 1f)
                val s = (y * y * (3f - 2f * y)).coerceIn(0f, 1f)
                Triple(s, s, s)
            }
        )

        private fun buildProcedural(
            name: String,
            size: Int,
            fn: (Float, Float, Float) -> Triple<Float, Float, Float>
        ): Lut3D {
            val table = FloatArray(size * size * size * 3)
            val denom = (size - 1).toFloat()
            var idx = 0
            for (bi in 0 until size) {
                val b = bi / denom
                for (gi in 0 until size) {
                    val g = gi / denom
                    for (ri in 0 until size) {
                        val r = ri / denom
                        val (ro, go, bo) = fn(r, g, b)
                        table[idx++] = ro
                        table[idx++] = go
                        table[idx++] = bo
                    }
                }
            }
            return Lut3D(name, size, table)
        }
    }
}
