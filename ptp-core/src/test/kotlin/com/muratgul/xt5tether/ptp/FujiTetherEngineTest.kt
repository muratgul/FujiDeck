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
}
