package com.muratgul.xt5tether.streaming

import com.muratgul.xt5tether.audio.AudioLevelMonitor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RtmpAmfTest {
    @Test
    fun `parseRtmpUrl handles rtmp and rtmps with default ports`() {
        val rtmp = RtmpLiveStreamer.parseRtmpUrl("rtmp://a.rtmp.youtube.com/live2", "my-key")
        assertFalse(rtmp.isTls)
        assertEquals("a.rtmp.youtube.com", rtmp.host)
        assertEquals(1935, rtmp.port)
        assertEquals("live2", rtmp.app)
        assertEquals("my-key", rtmp.streamKey)

        val rtmps = RtmpLiveStreamer.parseRtmpUrl("rtmps://live-api-s.facebook.com/rtmp/", "fb-key")
        assertTrue(rtmps.isTls)
        assertEquals(443, rtmps.port)
        assertEquals("rtmp", rtmps.app)
    }

    @Test
    fun `Amf0 encodeCommand writes string marker and command name`() {
        val encoded = Amf0.encodeCommand("connect", 1.0, mapOf("app" to "live"))
        assertEquals(0x02, encoded[0].toInt() and 0xFF)
        assertTrue(String(encoded, Charsets.UTF_8).contains("connect"))
        assertTrue(String(encoded, Charsets.UTF_8).contains("live"))
    }

    @Test
    fun `buildAvcDecoderConfigRecord extracts SPS and PPS`() {
        val csd = byteArrayOf(
            0, 0, 0, 1, 0x67, 0x42, 0x00, 0x1E, 0xAB.toByte(),
            0, 0, 0, 1, 0x68, 0xCE.toByte(), 0x3C, 0x80.toByte()
        )
        val cfg = RtmpLiveStreamer.buildAvcDecoderConfigRecord(csd)
        assertNotNull(cfg)
        assertEquals(1, cfg!![0].toInt())
        assertEquals(0x42, cfg[1].toInt() and 0xFF)
    }

    @Test
    fun `AudioLevelMonitor computes silence and clipping accurately`() {
        val silence = ShortArray(256)
        val silentReading = AudioLevelMonitor.computeReading(silence, 256, 0f)
        assertEquals(-60f, silentReading.dbFs, 0.1f)
        assertFalse(silentReading.isClipping)

        val loud = ShortArray(256) { 32500 }
        val loudReading = AudioLevelMonitor.computeReading(loud, 256, 0f)
        assertTrue(loudReading.isClipping)
        assertTrue(loudReading.levelNorm > 0.9f)
    }
}
