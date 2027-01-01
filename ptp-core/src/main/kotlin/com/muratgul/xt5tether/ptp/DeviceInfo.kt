package com.muratgul.xt5tether.ptp

/**
 * Parsed PTP DeviceInfo dataset (PIMA 15740 section 5.5.2).
 */
data class DeviceInfo(
    val standardVersion: Int,
    val vendorExtensionId: Long,
    val vendorExtensionVersion: Int,
    val vendorExtensionDesc: String,
    val functionalMode: Int,
    val operationsSupported: List<Int>,
    val eventsSupported: List<Int>,
    val devicePropertiesSupported: List<Int>,
    val captureFormats: List<Int>,
    val imageFormats: List<Int>,
    val manufacturer: String,
    val model: String,
    val deviceVersion: String,
    val serialNumber: String
) {
    fun supportsOperation(opCode: Int): Boolean = operationsSupported.any { (it and 0xFFFF) == (opCode and 0xFFFF) }
    fun supportsProperty(propCode: Int): Boolean = devicePropertiesSupported.any { (it and 0xFFFF) == (propCode and 0xFFFF) }
    fun supportsEvent(eventCode: Int): Boolean = eventsSupported.any { (it and 0xFFFF) == (eventCode and 0xFFFF) }

    companion object {
        fun parse(data: ByteArray): DeviceInfo {
            val r = PtpByteReader(data)
            return DeviceInfo(
                standardVersion = r.readUint16(),
                vendorExtensionId = r.readUint32(),
                vendorExtensionVersion = r.readUint16(),
                vendorExtensionDesc = r.readPtpString(),
                functionalMode = r.readUint16(),
                operationsSupported = r.readUint16Array(),
                eventsSupported = r.readUint16Array(),
                devicePropertiesSupported = r.readUint16Array(),
                captureFormats = r.readUint16Array(),
                imageFormats = r.readUint16Array(),
                manufacturer = r.readPtpString(),
                model = r.readPtpString(),
                deviceVersion = r.readPtpString(),
                serialNumber = r.readPtpString()
            )
        }
    }
}
