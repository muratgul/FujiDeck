package com.muratgul.xt5tether.ptp

data class ProbedProperty(
    val code: Int,
    val name: String,
    val rawHex: String?,
    val error: String?
)

data class FujiDiscoveryResult(
    val usbVendorId: Int,
    val usbProductId: Int,
    val usbDeviceName: String,
    val deviceInfo: DeviceInfo,
    val storageIds: List<Long>,
    val probedProperties: List<ProbedProperty>,
    val timestampIso: String
) {
    fun formatReport(): String = buildString {
        appendLine("=== X-T5 USB/PTP Keşif Raporu ===")
        appendLine("Zaman: $timestampIso")
        appendLine("USB: VID=${PtpConstants.hex16(usbVendorId)} PID=${PtpConstants.hex16(usbProductId)} ($usbDeviceName)")
        appendLine()
        appendLine("--- DeviceInfo ---")
        appendLine("Üretici: ${deviceInfo.manufacturer}")
        appendLine("Model: ${deviceInfo.model}")
        appendLine("Sürüm: ${deviceInfo.deviceVersion}")
        appendLine("Seri No: ${deviceInfo.serialNumber}")
        appendLine("PTP Standart Sürümü: ${deviceInfo.standardVersion}")
        appendLine("Vendor Ext ID: ${PtpConstants.hex32(deviceInfo.vendorExtensionId)} v${deviceInfo.vendorExtensionVersion} (${deviceInfo.vendorExtensionDesc})")
        appendLine("Functional Mode: ${PtpConstants.hex16(deviceInfo.functionalMode)}")
        appendLine()
        appendLine("--- Storage IDs (${storageIds.size}) ---")
        if (storageIds.isEmpty()) {
            appendLine("(Yok)")
        } else {
            storageIds.forEach { appendLine("  ${PtpConstants.hex32(it)}") }
        }
        appendLine()
        appendLine("--- Kritik Fuji Özellikleri ---")
        probedProperties.forEach { prop ->
            if (prop.error == null) {
                appendLine("  ${PtpConstants.hex16(prop.code)} (${prop.name}): ${prop.rawHex}")
            } else {
                appendLine("  ${PtpConstants.hex16(prop.code)} (${prop.name}): HATA -> ${prop.error}")
            }
        }
        appendLine()
        appendLine("--- Desteklenen İşlemler (${deviceInfo.operationsSupported.size}) ---")
        deviceInfo.operationsSupported.forEach { op ->
            appendLine("  ${PtpConstants.hex16(op)}  ${PtpConstants.operationName(op)}")
        }
        appendLine()
        appendLine("--- Desteklenen Olaylar (${deviceInfo.eventsSupported.size}) ---")
        deviceInfo.eventsSupported.forEach { ev ->
            appendLine("  ${PtpConstants.hex16(ev)}  ${PtpConstants.eventName(ev)}")
        }
        appendLine()
        appendLine("--- Desteklenen Özellikler (${deviceInfo.devicePropertiesSupported.size}) ---")
        deviceInfo.devicePropertiesSupported.forEach { p ->
            appendLine("  ${PtpConstants.hex16(p)}  ${PtpConstants.propertyName(p)}")
        }
        appendLine()
        appendLine("--- Yakalama / Görüntü Formatları ---")
        appendLine("CaptureFormats: ${deviceInfo.captureFormats.joinToString { PtpConstants.hex16(it) }}")
        appendLine("ImageFormats:   ${deviceInfo.imageFormats.joinToString { PtpConstants.hex16(it) }}")
    }
}

/**
 * Fujifilm X-T5 session wrapper.
 * Phase 1 implements discovery (OpenSession, GetDeviceInfo, GetStorageIDs, key property probes).
 */
class FujiSession(private val ptp: PtpClient) {
    suspend fun discover(
        usbVendorId: Int,
        usbProductId: Int,
        usbDeviceName: String,
        timestampIso: String
    ): FujiDiscoveryResult {
        // PIMA 15740: GetDeviceInfo is valid before OpenSession and wakes Fujifilm's PTP state machine.
        runCatching { ptp.getDeviceInfo() }
        ptp.openSession()
        val info = ptp.getDeviceInfo()
        val storages = runCatching { ptp.getStorageIds() }.getOrElse { emptyList() }

        val targetProps = listOf(
            PtpConstants.PROP_PRIORITY_MODE,
            PtpConstants.PROP_RELEASE_GESTURE,
            PtpConstants.PROP_CURRENT_STATE,
            PtpConstants.PROP_MEDIA_RECORD,
            PtpConstants.PROP_FUJI_FOCUS_POINT,
            0xD17B,
            0xD17F,
            0xD180,
            0xD181,
            PtpConstants.PROP_FUJI_BATTERY_INFO2
        )

        val probed = targetProps.map { code ->
            try {
                val raw = ptp.getDevicePropValueRaw(code)
                val hex = raw.joinToString(" ") { "%02X".format(it) }.ifEmpty { "(boş)" }
                val descSummary = runCatching {
                    val d = ptp.getDevicePropDesc(code)
                    " [type=${PtpConstants.hex16(d.dataType)} rw=${d.isWritable} cur=${PtpConstants.hex32(d.currentValue)} enum=${d.allowedValues.take(12).joinToString(",") { PtpConstants.hex16(it.toInt()) }}]"
                }.getOrDefault("")
                ProbedProperty(code, PtpConstants.propertyName(code), hex + descSummary, null)
            } catch (e: Exception) {
                ProbedProperty(code, PtpConstants.propertyName(code), null, e.message ?: e::class.simpleName)
            }
        }

        return FujiDiscoveryResult(
            usbVendorId = usbVendorId,
            usbProductId = usbProductId,
            usbDeviceName = usbDeviceName,
            deviceInfo = info,
            storageIds = storages,
            probedProperties = probed,
            timestampIso = timestampIso
        )
    }

    suspend fun close() {
        ptp.closeSession()
    }
}
