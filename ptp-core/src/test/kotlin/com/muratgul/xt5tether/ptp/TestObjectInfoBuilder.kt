package com.muratgul.xt5tether.ptp

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Helper to build binary ObjectInfo payloads for unit tests.
 */
object TestObjectInfoBuilder {
    fun build(
        storageId: Long,
        format: Int,
        compressedSize: Long,
        filename: String
    ): ByteArray {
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
        putU16(0) // protection
        putU32(compressedSize)
        putU16(0) // thumbFormat
        putU32(0) // thumbSize
        putU32(0) // thumbW
        putU32(0) // thumbH
        putU32(6000) // imgW
        putU32(4000) // imgH
        putU32(24) // bitDepth
        putU32(0) // parent
        putU16(0) // assocType
        putU32(0) // assocDesc
        putU32(1) // seqNum
        putString(filename)
        putString("20261230T120000")
        putString("20261230T120000")
        putString("")
        return out.toByteArray()
    }
}
