package com.muratgul.xt5tether.ptp

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class RafEmbeddedJpegExtractorTest {

    @Test
    fun `extracts embedded jpeg from valid RAF header`() {
        val fakeJpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x11, 0x22, 0xFF.toByte(), 0xD9.toByte())
        val raf = ByteArray(128)
        "FUJIFILMCCD-RAW ".toByteArray(Charsets.US_ASCII).copyInto(raf, 0)
        val jpegOffset = 100
        val buf = ByteBuffer.wrap(raf).order(ByteOrder.BIG_ENDIAN)
        buf.putInt(84, jpegOffset)
        buf.putInt(88, fakeJpeg.size)
        fakeJpeg.copyInto(raf, jpegOffset)

        val extracted = RafEmbeddedJpegExtractor.extract(raf)
        assertArrayEquals(fakeJpeg, extracted)
    }

    @Test
    fun `returns null for invalid magic`() {
        val bad = ByteArray(128)
        assertNull(RafEmbeddedJpegExtractor.extract(bad))
    }
}
