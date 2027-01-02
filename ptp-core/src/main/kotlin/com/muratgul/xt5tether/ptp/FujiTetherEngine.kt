package com.muratgul.xt5tether.ptp

import kotlinx.coroutines.delay

/**
 * Coordinates Fujifilm X-T5 tethered still capture polling and live view streaming
 * over a single serialized [PtpSession].
 *
 * Priority rules:
 * - Still photo downloads always preempt live view frames.
 * - Camera priority (0xD207) is never forced to host mode so the physical shutter works.
 * - Volatile objects in [PtpConstants.FUJI_STILL_STORE] are deleted ONLY after [onSavePhoto]
 *   confirms full write, size verification, and disk sync.
 */
class FujiTetherEngine(
    private val ptp: PtpClient,
    private val onSavePhoto: suspend (handle: Long, info: ObjectInfo, bytes: ByteArray) -> Boolean,
    private val onLiveViewFrame: suspend (jpegBytes: ByteArray, latencyMs: Long) -> Unit,
    private val onStatusLog: (String) -> Unit = {},
    private val maxSaveRetries: Int = 3,
    private val retryBackoffMs: Long = 500L,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val skipRafDownloads: () -> Boolean = { false }
) {
    private val seenHandles = HashSet<Long>()
    private val failedSaveAttempts = HashMap<Long, Int>()
    private val nextRetryAtMs = HashMap<Long, Long>()
    private var liveViewTxId: Long? = null

    suspend fun pollStillObjectsOnce(): Int {
        val handles = try {
            ptp.getObjectHandles(PtpConstants.FUJI_STILL_STORE)
        } catch (e: PtpException) {
            if (e.responseCode == PtpConstants.RESP_DEVICE_BUSY ||
                e.responseCode == PtpConstants.RESP_ACCESS_DENIED ||
                e.responseCode == PtpConstants.RESP_FUJI_INVALID_STATE ||
                e.responseCode == PtpConstants.RESP_PARAMETER_NOT_SUPPORTED ||
                e.responseCode == PtpConstants.RESP_INVALID_STORAGE_ID
            ) {
                onStatusLog("Still poll skipped (${PtpConstants.responseName(e.responseCode)})")
                return 0
            }
            throw e
        }

        // Prune handles that are no longer present in the buffer so reused handles are never skipped.
        val activeSet = handles.toHashSet()
        seenHandles.retainAll(activeSet)
        failedSaveAttempts.keys.retainAll(activeSet)
        nextRetryAtMs.keys.retainAll(activeSet)

        var downloaded = 0
        val now = clockMs()
        for (handle in handles) {
            if (handle == PtpConstants.FUJI_LIVE_VIEW_HANDLE) continue
            if (handle in seenHandles) continue
            val retryAt = nextRetryAtMs[handle]
            if (retryAt != null && now < retryAt) continue

            val info = ptp.getObjectInfo(handle)
            // 0x3001 is PTP Association (directory); ignore it rather than downloading as a photo.
            if (info.objectFormat == 0x3001) {
                seenHandles.add(handle)
                continue
            }
            if (info.isRaf && skipRafDownloads()) {
                seenHandles.add(handle)
                onStatusLog("Wi-Fi (Sadece JPEG): ${info.filename} atlandı")
                continue
            }
            val bytes = ptp.getObject(handle, timeoutMs = 20000)

            val expectedSize = info.objectCompressedSize
            if (expectedSize > 0L && bytes.size.toLong() != expectedSize) {
                onStatusLog("Boyut uyumsuzluğu (${info.filename}): beklenen=$expectedSize, gelen=${bytes.size}")
                scheduleRetryOrGiveUp(handle, info.filename, "boyut uyumsuzluğu")
                continue
            }

            val saved = onSavePhoto(handle, info, bytes)
            if (saved) {
                failedSaveAttempts.remove(handle)
                nextRetryAtMs.remove(handle)
                if (info.storageId == PtpConstants.FUJI_STILL_STORE) {
                    val deleted = runCatching { ptp.deleteObject(handle) }
                        .onFailure { onStatusLog("Tampon silinemedi (${info.filename}): ${it.message}") }
                        .isSuccess
                    if (deleted) {
                        seenHandles.remove(handle)
                    } else {
                        seenHandles.add(handle)
                    }
                } else {
                    seenHandles.add(handle)
                }
                downloaded++
            } else {
                scheduleRetryOrGiveUp(handle, info.filename, "kayıt hatası")
            }
        }
        return downloaded
    }

    private fun scheduleRetryOrGiveUp(handle: Long, filename: String, reason: String) {
        val attempts = (failedSaveAttempts[handle] ?: 0) + 1
        failedSaveAttempts[handle] = attempts
        if (attempts < maxSaveRetries) {
            nextRetryAtMs[handle] = clockMs() + retryBackoffMs * attempts
            onStatusLog("UYARI: $filename aktarılamadı ($reason), yeniden denenecek ($attempts/$maxSaveRetries)")
        } else {
            nextRetryAtMs.remove(handle)
            seenHandles.add(handle)
            onStatusLog("UYARI: $filename $maxSaveRetries denemede kaydedilemedi ($reason). Depolamayı kontrol edin; fotoğraf makineden silinmedi.")
        }
    }

    suspend fun ensureLiveViewStarted() {
        if (liveViewTxId != null) return
        var lastError: PtpException? = null
        repeat(10) { attempt ->
            try {
                val txId = ptp.initiateOpenCapture(0L, 0L)
                liveViewTxId = txId
                onStatusLog("LiveView başlatıldı (txId=$txId)")
                return
            } catch (e: PtpException) {
                if (e.responseCode == PtpConstants.RESP_DEVICE_BUSY ||
                    e.responseCode == PtpConstants.RESP_FUJI_INVALID_STATE ||
                    e.responseCode == PtpConstants.RESP_FUJI_WRITE_REFUSED ||
                    e.responseCode == PtpConstants.RESP_PARAMETER_NOT_SUPPORTED
                ) {
                    lastError = e
                    if (e.responseCode == PtpConstants.RESP_FUJI_WRITE_REFUSED ||
                        e.responseCode == PtpConstants.RESP_FUJI_INVALID_STATE
                    ) {
                        // Clear any stale open capture left on the camera from a previous session.
                        runCatching { ptp.terminateOpenCapture(0L) }
                    }
                    if (attempt < 9) delay(250)
                } else {
                    throw e
                }
            }
        }
        throw lastError ?: PtpException(PtpConstants.RESP_DEVICE_BUSY, PtpConstants.OP_INITIATE_OPEN_CAPTURE)
    }

    suspend fun stopLiveView() {
        val txId = liveViewTxId ?: return
        liveViewTxId = null
        // X-T5 may accept either the opening txId or 0, and can transiently return 0xA001/0xA002/0x2019.
        val candidates = if (txId != 0L) listOf(txId, 0L) else listOf(0L)
        var lastFailure: Throwable? = null
        repeat(2) { round ->
            for (param in candidates) {
                try {
                    ptp.terminateOpenCapture(param)
                    onStatusLog("LiveView durduruldu (txId=$param)")
                    return
                } catch (e: PtpException) {
                    lastFailure = e
                    if (e.responseCode != PtpConstants.RESP_DEVICE_BUSY &&
                        e.responseCode != PtpConstants.RESP_FUJI_INVALID_STATE &&
                        e.responseCode != PtpConstants.RESP_FUJI_WRITE_REFUSED
                    ) {
                        onStatusLog("LiveView kapatma uyarısı: ${e.message}")
                        return
                    }
                } catch (t: Throwable) {
                    lastFailure = t
                }
            }
            if (round == 0) delay(100)
        }
        onStatusLog("LiveView kapatma uyarısı: ${lastFailure?.message ?: "onay alınamadı"}")
    }

    suspend fun step(liveViewEnabled: Boolean) {
        // 1. Always prioritize new still shots over live view frames
        val downloaded = pollStillObjectsOnce()
        if (downloaded > 0) {
            return
        }

        // 2. Handle live view state
        if (!liveViewEnabled) {
            if (liveViewTxId != null) stopLiveView()
            delay(150)
            return
        }

        ensureLiveViewStarted()

        val t0 = System.nanoTime()
        try {
            val info = ptp.getObjectInfo(PtpConstants.FUJI_LIVE_VIEW_HANDLE)
            val bytes = ptp.getObject(PtpConstants.FUJI_LIVE_VIEW_HANDLE, timeoutMs = 5000)
            runCatching { ptp.deleteObject(PtpConstants.FUJI_LIVE_VIEW_HANDLE) }

            if (bytes.isNotEmpty() && (info.objectCompressedSize == 0L || bytes.size.toLong() == info.objectCompressedSize)) {
                val latencyMs = (System.nanoTime() - t0) / 1_000_000L
                onLiveViewFrame(bytes, latencyMs)
            }
        } catch (e: PtpException) {
            when (e.responseCode) {
                PtpConstants.RESP_INVALID_OBJECT_HANDLE,
                PtpConstants.RESP_DEVICE_BUSY,
                PtpConstants.RESP_ACCESS_DENIED,
                PtpConstants.RESP_FUJI_INVALID_STATE -> {
                    delay(40)
                }
                else -> throw e
            }
        }
    }
}
