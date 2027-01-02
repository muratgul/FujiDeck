package com.muratgul.xt5tether.ptp

import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.ArrayDeque

class FujiTetherEngineTest {

    private class EngineFakeTransport : PtpTransport {
        val ops = mutableListOf<Pair<Int, List<Long>>>()
        val deletedHandles = mutableListOf<Long>()
        var terminatedTxId: Long? = null
        var busyOnceOnNextCommand = false

        val stillObjects = linkedMapOf<Long, Pair<ObjectInfo, ByteArray>>()
        var liveFrameBytes: ByteArray? = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x01, 0x02, 0xFF.toByte(), 0xD9.toByte())
        private val queue = ArrayDeque<ByteArray>()

        override suspend fun writeBulk(data: ByteArray, timeoutMs: Int) {
            val cmd = PtpPacket.decode(data)
            val params = PtpPacket.decodeUint32Params(cmd.payload)
            ops.add(cmd.code to params)

            if (busyOnceOnNextCommand) {
                busyOnceOnNextCommand = false
                enqueueResponse(PtpConstants.RESP_DEVICE_BUSY, cmd.transactionId)
                return
            }

            when (cmd.code) {
                PtpConstants.OP_OPEN_SESSION,
                PtpConstants.OP_INITIATE_OPEN_CAPTURE -> enqueueResponse(PtpConstants.RESP_OK, cmd.transactionId)

                PtpConstants.OP_TERMINATE_OPEN_CAPTURE -> {
                    terminatedTxId = params.firstOrNull()
                    enqueueResponse(PtpConstants.RESP_OK, cmd.transactionId)
                }

                PtpConstants.OP_GET_OBJECT_HANDLES -> {
                    val handles = stillObjects.keys.toList()
                    enqueueData(cmd.code, cmd.transactionId, FakePtpTransport.encodeUint32Array(handles))
                    enqueueResponse(PtpConstants.RESP_OK, cmd.transactionId)
                }

                PtpConstants.OP_GET_OBJECT_INFO -> {
                    val h = params.first()
                    if (h == PtpConstants.FUJI_LIVE_VIEW_HANDLE) {
                        val lv = liveFrameBytes
                        if (lv == null) {
                            enqueueResponse(PtpConstants.RESP_INVALID_OBJECT_HANDLE, cmd.transactionId)
                        } else {
                            enqueueData(
                                cmd.code,
                                cmd.transactionId,
                                TestObjectInfoBuilder.build(PtpConstants.FUJI_LIVE_STORE, ObjectInfo.FORMAT_EXIF_JPEG, lv.size.toLong(), "LV.JPG")
                            )
                            enqueueResponse(PtpConstants.RESP_OK, cmd.transactionId)
                        }
                    } else {
                        val obj = stillObjects[h]
                        if (obj == null) {
                            enqueueResponse(PtpConstants.RESP_INVALID_OBJECT_HANDLE, cmd.transactionId)
                        } else {
                            val (info, _) = obj
                            enqueueData(
                                cmd.code,
                                cmd.transactionId,
                                TestObjectInfoBuilder.build(info.storageId, info.objectFormat, info.objectCompressedSize, info.filename)
                            )
                            enqueueResponse(PtpConstants.RESP_OK, cmd.transactionId)
                        }
                    }
                }

                PtpConstants.OP_GET_OBJECT -> {
                    val h = params.first()
                    val bytes = if (h == PtpConstants.FUJI_LIVE_VIEW_HANDLE) {
                        liveFrameBytes ?: ByteArray(0)
                    } else {
                        stillObjects[h]?.second ?: ByteArray(0)
                    }
                    enqueueData(cmd.code, cmd.transactionId, bytes)
                    enqueueResponse(PtpConstants.RESP_OK, cmd.transactionId)
                }

                PtpConstants.OP_DELETE_OBJECT -> {
                    val h = params.first()
                    deletedHandles.add(h)
                    stillObjects.remove(h)
                    enqueueResponse(PtpConstants.RESP_OK, cmd.transactionId)
                }

                else -> enqueueResponse(PtpConstants.RESP_OPERATION_NOT_SUPPORTED, cmd.transactionId)
            }
        }

        override suspend fun readBulk(maxBytes: Int, timeoutMs: Int): ByteArray = queue.pollFirst() ?: ByteArray(0)
        override suspend fun readInterrupt(maxBytes: Int, timeoutMs: Int): ByteArray? = null
        override fun close() {}

        private fun enqueueData(opCode: Int, txId: Long, data: ByteArray) {
            queue.addLast(PtpPacket.encodeData(opCode, txId, data))
        }

        private fun enqueueResponse(respCode: Int, txId: Long) {
            val buf = ByteBuffer.allocate(PtpConstants.HEADER_SIZE).order(ByteOrder.LITTLE_ENDIAN)
            buf.putInt(PtpConstants.HEADER_SIZE)
            buf.putShort(PtpConstants.CONTAINER_RESPONSE.toShort())
            buf.putShort(respCode.toShort())
            buf.putInt(txId.toInt())
            queue.addLast(buf.array())
        }
    }

    @Test
    fun `still capture preempts live view and deletes only verified volatile object`() = runTest {
        val transport = EngineFakeTransport()
        val session = PtpSession(transport)
        session.openSession()

        val jpegData = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x0A, 0x0B, 0xFF.toByte(), 0xD9.toByte())
        val stillHandle = 0x00000101L
        transport.stillObjects[stillHandle] = ObjectInfo.parse(
            TestObjectInfoBuilder.build(PtpConstants.FUJI_STILL_STORE, ObjectInfo.FORMAT_EXIF_JPEG, jpegData.size.toLong(), "DSCF0001.JPG")
        ) to jpegData

        val savedFiles = mutableListOf<String>()
        val liveFrames = mutableListOf<ByteArray>()

        val engine = FujiTetherEngine(
            ptp = session,
            onSavePhoto = { _, info, _ ->
                savedFiles.add(info.filename)
                true
            },
            onLiveViewFrame = { bytes, _ ->
                liveFrames.add(bytes)
            }
        )

        // Step 1: still object exists -> downloads still photo first, skips live view this tick
        engine.step(liveViewEnabled = true)
        assertEquals(listOf("DSCF0001.JPG"), savedFiles)
        assertTrue(transport.deletedHandles.contains(stillHandle))
        assertTrue(liveFrames.isEmpty())

        // Step 2: no still objects -> starts live view and fetches frame
        transport.busyOnceOnNextCommand = true // test DeviceBusy retry on InitiateOpenCapture
        engine.step(liveViewEnabled = true)
        assertEquals(1, liveFrames.size)
        assertTrue(transport.deletedHandles.contains(PtpConstants.FUJI_LIVE_VIEW_HANDLE))

        // Step 3: stop live view -> sends TerminateOpenCapture with opening txId
        engine.stopLiveView()
        assertTrue(transport.terminatedTxId != null)
    }

    @Test
    fun `never deletes object if save callback returns false or storage is not StillStore`() = runTest {
        val transport = EngineFakeTransport()
        val session = PtpSession(transport)
        session.openSession()

        val sdCardHandle = 0x00000202L
        val data = byteArrayOf(1, 2, 3)
        transport.stillObjects[sdCardHandle] = ObjectInfo.parse(
            TestObjectInfoBuilder.build(0x00010001L, ObjectInfo.FORMAT_EXIF_JPEG, data.size.toLong(), "CARD.JPG")
        ) to data

        val engine = FujiTetherEngine(
            ptp = session,
            onSavePhoto = { _, _, _ -> false },
            onLiveViewFrame = { _, _ -> }
        )

        engine.step(liveViewEnabled = false)
        assertFalse(transport.deletedHandles.contains(sdCardHandle))
    }

    @Test
    fun `retries failed save with backoff and deletes only after eventual success`() = runTest {
        val transport = EngineFakeTransport()
        val session = PtpSession(transport)
        session.openSession()

        val handle = 0x00000303L
        val data = byteArrayOf(10, 20, 30, 40)
        transport.stillObjects[handle] = ObjectInfo.parse(
            TestObjectInfoBuilder.build(PtpConstants.FUJI_STILL_STORE, ObjectInfo.FORMAT_EXIF_JPEG, data.size.toLong(), "RETRY.JPG")
        ) to data

        var now = 1000L
        var saveCalls = 0
        val logs = mutableListOf<String>()
        val engine = FujiTetherEngine(
            ptp = session,
            onSavePhoto = { _, _, _ ->
                saveCalls++
                saveCalls >= 2 // fail first, succeed second
            },
            onLiveViewFrame = { _, _ -> },
            onStatusLog = { logs.add(it) },
            maxSaveRetries = 3,
            retryBackoffMs = 500L,
            clockMs = { now }
        )

        // First attempt fails -> not deleted, returns 0
        assertEquals(0, engine.pollStillObjectsOnce())
        assertEquals(1, saveCalls)
        assertFalse(transport.deletedHandles.contains(handle))
        assertTrue(logs.any { it.contains("RETRY.JPG") && it.contains("1/3") })

        // Before backoff expires -> skipped
        now += 200L
        assertEquals(0, engine.pollStillObjectsOnce())
        assertEquals(1, saveCalls)

        // After backoff -> retries and succeeds, then deletes volatile buffer object
        now += 400L
        assertEquals(1, engine.pollStillObjectsOnce())
        assertEquals(2, saveCalls)
        assertTrue(transport.deletedHandles.contains(handle))
    }

    @Test
    fun `reused handle after deletion is downloaded again`() = runTest {
        val transport = EngineFakeTransport()
        val session = PtpSession(transport)
        session.openSession()

        val reusedHandle = 0x00000404L
        val shot1 = byteArrayOf(1, 2, 3)
        val shot2 = byteArrayOf(4, 5, 6, 7)
        val savedNames = mutableListOf<String>()

        val engine = FujiTetherEngine(
            ptp = session,
            onSavePhoto = { _, info, _ ->
                savedNames.add(info.filename)
                true
            },
            onLiveViewFrame = { _, _ -> }
        )

        transport.stillObjects[reusedHandle] = ObjectInfo.parse(
            TestObjectInfoBuilder.build(PtpConstants.FUJI_STILL_STORE, ObjectInfo.FORMAT_EXIF_JPEG, shot1.size.toLong(), "SHOT1.JPG")
        ) to shot1
        assertEquals(1, engine.pollStillObjectsOnce())

        // Camera reuses the exact same handle for the next shot
        transport.stillObjects[reusedHandle] = ObjectInfo.parse(
            TestObjectInfoBuilder.build(PtpConstants.FUJI_STILL_STORE, ObjectInfo.FORMAT_EXIF_JPEG, shot2.size.toLong(), "SHOT2.JPG")
        ) to shot2
        assertEquals(1, engine.pollStillObjectsOnce())

        assertEquals(listOf("SHOT1.JPG", "SHOT2.JPG"), savedNames)
    }

    @Test
    fun `size mismatch does not delete object and retries up to limit`() = runTest {
        val transport = EngineFakeTransport()
        val session = PtpSession(transport)
        session.openSession()

        val handle = 0x00000505L
        val truncated = byteArrayOf(1, 2) // expectedSize is 10
        transport.stillObjects[handle] = ObjectInfo.parse(
            TestObjectInfoBuilder.build(PtpConstants.FUJI_STILL_STORE, ObjectInfo.FORMAT_EXIF_JPEG, 10L, "TRUNC.JPG")
        ) to truncated

        var now = 0L
        val logs = mutableListOf<String>()
        val engine = FujiTetherEngine(
            ptp = session,
            onSavePhoto = { _, _, _ -> true },
            onLiveViewFrame = { _, _ -> },
            onStatusLog = { logs.add(it) },
            maxSaveRetries = 2,
            retryBackoffMs = 100L,
            clockMs = { now }
        )

        assertEquals(0, engine.pollStillObjectsOnce())
        now += 200L
        assertEquals(0, engine.pollStillObjectsOnce())
        assertFalse(transport.deletedHandles.contains(handle))
        assertTrue(logs.any { it.contains("2 denemede kaydedilemedi") })
    }

    @Test
    fun `skipRafDownloads skips RAF files while still downloading JPEG`() = runTest {
        val transport = EngineFakeTransport()
        val session = PtpSession(transport)
        session.openSession()

        val jpgData = byteArrayOf(1, 2, 3)
        val rafData = byteArrayOf(4, 5, 6, 7)
        val jpgHandle = 0x00000601L
        val rafHandle = 0x00000602L
        transport.stillObjects[jpgHandle] = ObjectInfo.parse(
            TestObjectInfoBuilder.build(PtpConstants.FUJI_STILL_STORE, ObjectInfo.FORMAT_EXIF_JPEG, jpgData.size.toLong(), "DSCF0100.JPG")
        ) to jpgData
        transport.stillObjects[rafHandle] = ObjectInfo.parse(
            TestObjectInfoBuilder.build(PtpConstants.FUJI_STILL_STORE, ObjectInfo.FORMAT_FUJI_RAF, rafData.size.toLong(), "DSCF0100.RAF")
        ) to rafData

        val saved = mutableListOf<String>()
        val engine = FujiTetherEngine(
            ptp = session,
            onSavePhoto = { _, info, _ ->
                saved.add(info.filename)
                true
            },
            onLiveViewFrame = { _, _ -> },
            skipRafDownloads = { true }
        )

        assertEquals(1, engine.pollStillObjectsOnce())
        assertEquals(listOf("DSCF0100.JPG"), saved)
        assertTrue(transport.deletedHandles.contains(jpgHandle))
        assertFalse(transport.deletedHandles.contains(rafHandle))
    }
}
