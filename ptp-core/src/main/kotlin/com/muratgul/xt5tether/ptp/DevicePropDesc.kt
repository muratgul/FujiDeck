package com.muratgul.xt5tether.ptp

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Parsed PTP DevicePropDesc dataset (PIMA 15740 section 5.5.4).
 * Supports integer types (INT8/UINT8/INT16/UINT16/INT32/UINT32) with None, Range, or Enum forms.
 */
data class DevicePropDesc(
    val propCode: Int,
    val dataType: Int,
    val isWritable: Boolean,
    val defaultValue: Long,
    val currentValue: Long,
    val allowedValues: List<Long>
) {
    companion object {
        const val TYPE_INT8 = 0x0001
        const val TYPE_UINT8 = 0x0002
        const val TYPE_INT16 = 0x0003
        const val TYPE_UINT16 = 0x0004
        const val TYPE_INT32 = 0x0005
        const val TYPE_UINT32 = 0x0006
        const val TYPE_STR = 0xFFFF

        fun decodePtpString(bytes: ByteArray): String {
            if (bytes.isEmpty()) return ""
            return runCatching { PtpByteReader(bytes).readPtpString() }.getOrDefault("")
        }

        fun encodePtpString(value: String): ByteArray {
            if (value.isEmpty()) return byteArrayOf(0)
            val numChars = value.length + 1
            val buf = ByteBuffer.allocate(1 + numChars * 2).order(ByteOrder.LITTLE_ENDIAN)
            buf.put((numChars and 0xFF).toByte())
            value.forEach { buf.putShort(it.code.toShort()) }
            buf.putShort(0)
            return buf.array()
        }

        const val FORM_NONE = 0x00
        const val FORM_RANGE = 0x01
        const val FORM_ENUM = 0x02

        fun parse(data: ByteArray): DevicePropDesc {
            val r = PtpByteReader(data)
            val propCode = r.readUint16()
            val dataType = r.readUint16()
            val getSet = r.readUint8()
            val defaultVal = readTypedInt(r, dataType)
            val currentVal = readTypedInt(r, dataType)
            val formFlag = if (r.remaining > 0) r.readUint8() else FORM_NONE

            val allowed = when (formFlag) {
                FORM_RANGE -> {
                    val min = readTypedInt(r, dataType)
                    val max = readTypedInt(r, dataType)
                    val step = readTypedInt(r, dataType).coerceAtLeast(1L)
                    buildList {
                        var v = min
                        var guard = 0
                        while (v <= max && guard < 256) {
                            add(v)
                            v += step
                            guard++
                        }
                    }
                }
                FORM_ENUM -> {
                    val count = r.readUint16()
                    val safeCount = count.coerceIn(0, 512)
                    List(safeCount) { readTypedInt(r, dataType) }
                }
                else -> emptyList()
            }

            return DevicePropDesc(
                propCode = propCode,
                dataType = dataType,
                isWritable = getSet == 0x01,
                defaultValue = defaultVal,
                currentValue = currentVal,
                allowedValues = allowed
            )
        }

        fun readTypedInt(r: PtpByteReader, dataType: Int): Long = when (dataType) {
            TYPE_INT8 -> r.readUint8().toByte().toLong()
            TYPE_UINT8 -> r.readUint8().toLong()
            TYPE_INT16 -> r.readUint16().toShort().toLong()
            TYPE_UINT16 -> r.readUint16().toLong()
            TYPE_INT32 -> r.readUint32().toInt().toLong()
            TYPE_UINT32 -> r.readUint32()
            else -> throw IllegalArgumentException("Unsupported PTP property dataType=${PtpConstants.hex16(dataType)}")
        }

        fun decodeRawValue(bytes: ByteArray, dataType: Int): Long {
            return readTypedInt(PtpByteReader(bytes), dataType)
        }

        fun encodeValue(dataType: Int, value: Long): ByteArray = when (dataType) {
            TYPE_INT8, TYPE_UINT8 -> byteArrayOf((value and 0xFFL).toByte())
            TYPE_INT16, TYPE_UINT16 -> ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN)
                .putShort((value and 0xFFFFL).toShort()).array()
            TYPE_INT32, TYPE_UINT32 -> ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(value.toInt()).array()
            else -> throw IllegalArgumentException("Unsupported PTP property dataType=${PtpConstants.hex16(dataType)}")
        }
    }
}

/**
 * Parsed PTP StorageInfo dataset (PIMA 15740 section 5.5.3).
 */
data class StorageInfo(
    val storageType: Int,
    val filesystemType: Int,
    val accessCapability: Int,
    val maxCapacityBytes: Long,
    val freeSpaceBytes: Long,
    val freeSpaceInImages: Long,
    val description: String,
    val volumeLabel: String
) {
    companion object {
        fun parse(data: ByteArray): StorageInfo {
            val r = PtpByteReader(data)
            val storageType = r.readUint16()
            val fsType = r.readUint16()
            val access = r.readUint16()
            val maxCap = readUint64(r)
            val freeBytes = readUint64(r)
            val freeImages = r.readUint32()
            val desc = if (r.remaining > 0) r.readPtpString() else ""
            val label = if (r.remaining > 0) r.readPtpString() else ""
            return StorageInfo(
                storageType = storageType,
                filesystemType = fsType,
                accessCapability = access,
                maxCapacityBytes = maxCap,
                freeSpaceBytes = freeBytes,
                freeSpaceInImages = freeImages,
                description = desc,
                volumeLabel = label
            )
        }

        private fun readUint64(r: PtpByteReader): Long {
            val lo = r.readUint32()
            val hi = r.readUint32()
            return (hi shl 32) or (lo and 0xFFFFFFFFL)
        }
    }
}
