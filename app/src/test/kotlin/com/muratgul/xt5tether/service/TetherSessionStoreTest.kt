package com.muratgul.xt5tether.service

import com.muratgul.xt5tether.ptp.DeviceInfo
import com.muratgul.xt5tether.ptp.FujiDiscoveryResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class TetherSessionStoreTest {
    private fun sampleConnected(): TetherUiState.Connected {
        val info = DeviceInfo(
            standardVersion = 100,
            vendorExtensionId = 6L,
            vendorExtensionVersion = 100,
            vendorExtensionDesc = "FujiPTP",
            functionalMode = 0,
            operationsSupported = emptyList(),
            eventsSupported = emptyList(),
            devicePropertiesSupported = emptyList(),
            captureFormats = emptyList(),
            imageFormats = emptyList(),
            manufacturer = "FUJIFILM",
            model = "X-T5",
            deviceVersion = "4.00",
            serialNumber = "TEST"
        )
        val discovery = FujiDiscoveryResult(
            usbVendorId = 0x04CB,
            usbProductId = 0x02FC,
            usbDeviceName = "test",
            deviceInfo = info,
            storageIds = emptyList(),
            probedProperties = emptyList(),
            timestampIso = "2027-01-02T00:00:00Z"
        )
        return TetherUiState.Connected(
            discovery = discovery,
            usbInterfaceSummary = "test",
            fullLogText = "",
            logFile = File("test.txt"),
            isSimulated = true
        )
    }

    @Test
    fun `updateConnected modifies Connected state and ignores Disconnected`() {
        TetherSessionStore.update(TetherUiState.Disconnected())
        TetherSessionStore.updateConnected { it.copy(statusNote = "should-not-apply") }
        assertTrue(TetherSessionStore.state.value is TetherUiState.Disconnected)

        TetherSessionStore.update(sampleConnected())
        TetherSessionStore.updateConnected { it.copy(statusNote = "Kaydedildi") }
        val cur = TetherSessionStore.state.value as TetherUiState.Connected
        assertEquals("Kaydedildi", cur.statusNote)

        TetherSessionStore.setLiveViewEnabled(false)
        assertFalse((TetherSessionStore.state.value as TetherUiState.Connected).liveViewEnabled)

        TetherSessionStore.update(TetherUiState.Disconnected())
    }
}
