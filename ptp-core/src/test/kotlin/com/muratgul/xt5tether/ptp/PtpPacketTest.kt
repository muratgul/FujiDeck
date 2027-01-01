package com.muratgul.xt5tether.ptp

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class PtpPacketTest {

    @Test
    fun `encodeCommand and decode roundtrip`() {
        val bytes = PtpPacket.encodeCommand(
            opCode = PtpConstants.OP_GET_OBJECT_HANDLES,
            transactionId = 42L,
            params = listOf(0x10000001L, 0L, 0L)
        )
        assertEquals(24, PtpPacket.decodeHeaderLength(bytes))

        val decoded = PtpPacket.decode(bytes)
        assertEquals(PtpConstants.CONTAINER_COMMAND, decoded.type)
        assertEquals(PtpConstants.OP_GET_OBJECT_HANDLES, decoded.code)
        assertEquals(42L, decoded.transactionId)

        val params = PtpPacket.decodeUint32Params(decoded.payload)
        assertEquals(listOf(0x10000001L, 0L, 0L), params)
    }

    @Test
    fun `encodeData and decode roundtrip`() {
        val payload = byteArrayOf(1, 2, 3, 4, 5)
        val bytes = PtpPacket.encodeData(PtpConstants.OP_SET_DEVICE_PROP_VALUE, 7L, payload)
        val decoded = PtpPacket.decode(bytes)
        assertEquals(PtpConstants.CONTAINER_DATA, decoded.type)
        assertEquals(PtpConstants.OP_SET_DEVICE_PROP_VALUE, decoded.code)
        assertEquals(7L, decoded.transactionId)
        assertArrayEquals(payload, decoded.payload)
    }
}
