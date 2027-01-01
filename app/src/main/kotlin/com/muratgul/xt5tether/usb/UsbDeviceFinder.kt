package com.muratgul.xt5tether.usb

import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import com.muratgul.xt5tether.ptp.PtpConstants

object UsbDeviceFinder {
    fun findFujifilmDevice(usbManager: UsbManager): UsbDevice? {
        val devices = usbManager.deviceList.values
        return devices.firstOrNull {
            it.vendorId == PtpConstants.FUJI_VENDOR_ID && it.productId == PtpConstants.FUJI_XT5_PRODUCT_ID
        } ?: devices.firstOrNull {
            it.vendorId == PtpConstants.FUJI_VENDOR_ID
        }
    }

    fun describeAttachedDevices(usbManager: UsbManager): List<String> {
        return usbManager.deviceList.values.map { d ->
            "VID=${PtpConstants.hex16(d.vendorId)} PID=${PtpConstants.hex16(d.productId)} (${d.productName ?: d.deviceName})"
        }
    }
}
