package com.muratgul.xt5tether.ptp

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Extracts the embedded JPEG preview from a Fujifilm .RAF file.
 *
 * RAF header layout (big-endian):
 * - Bytes 0..15: "FUJIFILMCCD-RAW "
 * - Bytes 84..87: uint32 JPEG image offset
 * - Bytes 88..91: uint32 JPEG image length
 */
object RafEmbeddedJpegExtractor {
    private val RAF_MAGIC = "FUJIFILMCCD-RAW".toByteArray(Charsets.US_ASCII)
    private const val OFFSET_JPEG_POS = 84
    private const val OFFSET_JPEG_LEN = 88
    private const val MIN_HEADER_SIZE = 92

    data class EmbeddedJpegRange(val offset: Long, val length: Long)

    fun parseHeaderRange(headerBytes: ByteArray): EmbeddedJpegRange? {
        if (headerBytes.size < MIN_HEADER_SIZE) return null
        for (i in RAF_MAGIC.indices) {
            if (headerBytes[i] != RAF_MAGIC[i]) return null
        }
        val buf = ByteBuffer.wrap(headerBytes).order(ByteOrder.BIG_ENDIAN)
        val jpegOffset = buf.getInt(OFFSET_JPEG_POS).toLong() and 0xFFFFFFFFL
        val jpegLength = buf.getInt(OFFSET_JPEG_LEN).toLong() and 0xFFFFFFFFL
        if (jpegOffset < MIN_HEADER_SIZE || jpegLength <= 4 || jpegLength > 32L * 1024L * 1024L) return null
        return EmbeddedJpegRange(jpegOffset, jpegLength)
    }

    fun extract(rafBytes: ByteArray): ByteArray? {
        val range = parseHeaderRange(rafBytes) ?: return null
        val end = range.offset + range.length
        if (end > rafBytes.size.toLong()) return null

        val startInt = range.offset.toInt()
        val endInt = end.toInt()
        // Verify JPEG SOI marker (0xFF 0xD8)
        if ((rafBytes[startInt].toInt() and 0xFF) != 0xFF ||
            (rafBytes[startInt + 1].toInt() and 0xFF) != 0xD8
        ) {
            return null
        }
        return rafBytes.copyOfRange(startInt, endInt)
    }
}
