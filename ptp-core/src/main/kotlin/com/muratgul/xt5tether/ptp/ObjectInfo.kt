package com.muratgul.xt5tether.ptp

/**
 * Parsed PTP ObjectInfo dataset (PIMA 15740 section 5.5.3).
 */
data class ObjectInfo(
    val storageId: Long,
    val objectFormat: Int,
    val protectionStatus: Int,
    val objectCompressedSize: Long,
    val thumbFormat: Int,
    val thumbCompressedSize: Long,
    val thumbPixWidth: Long,
    val thumbPixHeight: Long,
    val imagePixWidth: Long,
    val imagePixHeight: Long,
    val imageBitDepth: Long,
    val parentObject: Long,
    val associationType: Int,
    val associationDesc: Long,
    val sequenceNumber: Long,
    val filename: String,
    val captureDate: String,
    val modificationDate: String,
    val keywords: String
) {
    val isJpeg: Boolean
        get() = filename.endsWith(".JPG", ignoreCase = true) ||
            filename.endsWith(".JPEG", ignoreCase = true) ||
            objectFormat == FORMAT_EXIF_JPEG ||
            objectFormat == FORMAT_JFIF

    val isRaf: Boolean
        get() = filename.endsWith(".RAF", ignoreCase = true) ||
            objectFormat == FORMAT_FUJI_RAF

    val baseNameWithoutExt: String
        get() = filename.substringBeforeLast('.', filename)

    companion object {
        const val FORMAT_EXIF_JPEG = 0x3801
        const val FORMAT_JFIF = 0x3808
        const val FORMAT_FUJI_RAF = 0xB101

        fun parse(data: ByteArray): ObjectInfo {
            val r = PtpByteReader(data)
            return ObjectInfo(
                storageId = r.readUint32(),
                objectFormat = r.readUint16(),
                protectionStatus = r.readUint16(),
                objectCompressedSize = r.readUint32(),
                thumbFormat = r.readUint16(),
                thumbCompressedSize = r.readUint32(),
                thumbPixWidth = r.readUint32(),
                thumbPixHeight = r.readUint32(),
                imagePixWidth = r.readUint32(),
                imagePixHeight = r.readUint32(),
                imageBitDepth = r.readUint32(),
                parentObject = r.readUint32(),
                associationType = r.readUint16(),
                associationDesc = r.readUint32(),
                sequenceNumber = r.readUint32(),
                filename = r.readPtpString(),
                captureDate = r.readPtpString(),
                modificationDate = r.readPtpString(),
                keywords = if (r.remaining > 0) r.readPtpString() else ""
            )
        }
    }
}
