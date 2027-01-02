package com.muratgul.xt5tether.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ExifInterface
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import com.muratgul.xt5tether.ptp.ObjectInfo
import com.muratgul.xt5tether.ptp.RafEmbeddedJpegExtractor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

data class ExifSummary(
    val iso: String? = null,
    val shutter: String? = null,
    val aperture: String? = null,
    val focalLength: String? = null,
    val filmSimulation: String? = null
) {
    fun formatCompact(): String = listOfNotNull(
        focalLength,
        aperture,
        shutter,
        iso?.let { "ISO $it" },
        filmSimulation
    ).joinToString(" • ")
}

data class CapturedPhoto(
    val baseName: String,
    val jpegUri: Uri? = null,
    val rafUri: Uri? = null,
    val previewBitmap: Bitmap? = null,
    val thumbBitmap: Bitmap? = null,
    val exif: ExifSummary = ExifSummary(),
    val isStarred: Boolean = false,
    val timestampMs: Long = System.currentTimeMillis()
) {
    val isRawPlusJpeg: Boolean get() = jpegUri != null && rafUri != null
    val isRafOnly: Boolean get() = jpegUri == null && rafUri != null
    val primaryUri: Uri? get() = jpegUri ?: rafUri
}

sealed interface SavePhotoResult {
    data class Success(val photo: CapturedPhoto) : SavePhotoResult
    data class Failure(val reason: String, val cause: Throwable? = null) : SavePhotoResult
}

/**
 * Saves downloaded JPEG and RAF files into MediaStore (Pictures/FujiDeck)
 * using IS_PENDING=1 + fd.sync() so partial transfers never appear in the gallery.
 */
class MediaStorePhotoRepository(private val context: Context) {

    private val listMutex = Mutex()
    private val _photos = MutableStateFlow<List<CapturedPhoto>>(emptyList())
    val photos: StateFlow<List<CapturedPhoto>> = _photos.asStateFlow()

    private fun loadStarredSet(): MutableSet<String> {
        val sp = context.getSharedPreferences(STAR_PREFS, Context.MODE_PRIVATE)
        return sp.getStringSet(KEY_STARRED_NAMES, emptySet())?.toMutableSet() ?: mutableSetOf()
    }

    private fun saveStarredSet(starred: Set<String>) {
        context.getSharedPreferences(STAR_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putStringSet(KEY_STARRED_NAMES, starred.toSet())
            .apply()
    }

    suspend fun toggleStar(baseName: String) {
        listMutex.withLock {
            val starred = loadStarredSet()
            val nowStarred = if (starred.contains(baseName)) {
                starred.remove(baseName)
                false
            } else {
                starred.add(baseName)
                true
            }
            saveStarredSet(starred)
            _photos.value = _photos.value.map { photo ->
                if (photo.baseName == baseName) photo.copy(isStarred = nowStarred) else photo
            }
        }
    }

    suspend fun saveAndVerify(info: ObjectInfo, bytes: ByteArray): SavePhotoResult = withContext(Dispatchers.IO) {
        if (bytes.isEmpty()) {
            return@withContext SavePhotoResult.Failure("Boş fotoğraf verisi alındı (${info.filename})")
        }

        val isRaf = info.isRaf
        val mime = if (isRaf) "image/x-fuji-raf" else "image/jpeg"
        val resolver = context.contentResolver

        val uri = insertMediaStoreEntry(resolver, info.filename, mime, isRaf)
            ?: return@withContext SavePhotoResult.Failure("MediaStore kaydı oluşturulamadı (depolama izni veya dolu disk olabilir)")

        // Phase A: Atomic disk write, fsync, size verification, and publish (IS_PENDING=0).
        // Any failure BEFORE publish cleans up the pending entry; CancellationException is always rethrown.
        try {
            resolver.openFileDescriptor(uri, "w")?.use { pfd ->
                java.io.FileOutputStream(pfd.fileDescriptor).use { fos ->
                    fos.write(bytes)
                    fos.flush()
                    pfd.fileDescriptor.sync()
                }
            } ?: throw IllegalStateException("Cannot open MediaStore descriptor for $uri")

            val writtenSize = resolver.openFileDescriptor(uri, "r")?.use { it.statSize } ?: -1L
            if (writtenSize != bytes.size.toLong()) {
                throw IllegalStateException("Written size mismatch: expected=${bytes.size}, actual=$writtenSize")
            }

            val publish = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            val updatedRows = resolver.update(uri, publish, null, null)
            if (updatedRows <= 0) {
                throw IllegalStateException("MediaStore publish (IS_PENDING=0) failed for $uri")
            }
        } catch (t: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            if (t is CancellationException) throw t
            return@withContext SavePhotoResult.Failure(formatSaveError(t), t)
        }

        // Phase B: Photo is already safely published on disk. NEVER delete it if preview/EXIF decoding fails.
        val previewBytes = safeDecodeStep { if (isRaf) RafEmbeddedJpegExtractor.extract(bytes) else bytes }
        val bitmap = previewBytes?.let { safeDecodeStep { decodeSampledBitmap(it, maxDim = 2048) } }
        val thumb = previewBytes?.let { safeDecodeStep { decodeSampledBitmap(it, maxDim = 320) } }
        val exif = previewBytes?.let { safeDecodeStep { parseExifSummary(it) } } ?: ExifSummary()

        val base = info.baseNameWithoutExt
        val savedPhoto = listMutex.withLock {
            val starred = loadStarredSet()
            val current = _photos.value.toMutableList()
            val existingIdx = current.indexOfFirst { it.baseName.equals(base, ignoreCase = true) }
            val updated = if (existingIdx >= 0) {
                val prev = current[existingIdx]
                val merged = prev.copy(
                    jpegUri = if (!isRaf) uri else prev.jpegUri,
                    rafUri = if (isRaf) uri else prev.rafUri,
                    previewBitmap = if (!isRaf && bitmap != null) bitmap else (prev.previewBitmap ?: bitmap),
                    thumbBitmap = if (!isRaf && thumb != null) thumb else (prev.thumbBitmap ?: thumb),
                    exif = if (!isRaf && exif.formatCompact().isNotEmpty()) exif else prev.exif,
                    isStarred = prev.isStarred || starred.contains(base),
                    timestampMs = System.currentTimeMillis()
                )
                current[existingIdx] = merged
                merged
            } else {
                val created = CapturedPhoto(
                    baseName = base,
                    jpegUri = if (!isRaf) uri else null,
                    rafUri = if (isRaf) uri else null,
                    previewBitmap = bitmap,
                    thumbBitmap = thumb,
                    exif = exif,
                    isStarred = starred.contains(base)
                )
                current.add(0, created)
                created
            }
            // Keep full 2048px previews only for the latest N photos to avoid OOM on long shoots
            for (i in MAX_IN_MEMORY_PREVIEWS until current.size) {
                if (current[i].previewBitmap != null) {
                    current[i] = current[i].copy(previewBitmap = null)
                }
            }
            _photos.value = current
            updated
        }
        SavePhotoResult.Success(savedPhoto)
    }

    private inline fun <T> safeDecodeStep(block: () -> T): T? {
        return try {
            block()
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            null
        }
    }

    private fun formatSaveError(t: Throwable): String {
        val msg = t.message.orEmpty()
        return when {
            msg.contains("ENOSPC", ignoreCase = true) ||
                msg.contains("No space left", ignoreCase = true) ||
                msg.contains("disk full", ignoreCase = true) ->
                "Depolama alanı dolu! Fotoğraf kaydedilemedi."
            msg.contains("Written size mismatch", ignoreCase = true) ->
                "Dosya boyut doğrulaması başarısız (eksik yazım)."
            t is OutOfMemoryError ->
                "Bellek yetersizliği nedeniyle kayıt tamamlanamadı."
            else ->
                "Depolama hatası: ${msg.ifBlank { t::class.simpleName ?: "bilinmeyen hata" }}"
        }
    }

    private fun insertMediaStoreEntry(
        resolver: android.content.ContentResolver,
        filename: String,
        mime: String,
        isRaf: Boolean
    ): Uri? {
        val settings = TetherSettingsStore.load(context)
        val picturesDir = settings.relativePicturesDir()
        val primaryValues = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, filename)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, picturesDir)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val primaryUri = runCatching {
            resolver.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), primaryValues)
        }.getOrNull()
        if (primaryUri != null || !isRaf) return primaryUri

        // Fallback for Android versions that reject custom RAW MIME types in MediaStore.Images:
        // MediaStore.Files requires Documents or Download as the primary directory.
        val documentsDir = settings.relativeDocumentsDir()
        val fallbackValues = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, filename)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, documentsDir)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        return runCatching {
            resolver.insert(MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), fallbackValues)
        }.getOrNull()
    }

    private fun parseExifSummary(jpegBytes: ByteArray): ExifSummary {
        return runCatching {
            val exif = ExifInterface(ByteArrayInputStream(jpegBytes))
            val iso = exif.getAttribute(ExifInterface.TAG_ISO_SPEED_RATINGS)
            val expSec = exif.getAttributeDouble(ExifInterface.TAG_EXPOSURE_TIME, 0.0)
            val shutter = when {
                expSec <= 0.0 -> null
                expSec >= 1.0 -> "${"%.1f".format(expSec)}s"
                else -> "1/${(1.0 / expSec).roundToInt()}s"
            }
            val fNum = exif.getAttributeDouble(ExifInterface.TAG_F_NUMBER, 0.0)
            val aperture = if (fNum > 0.0) "f/${"%.1f".format(fNum)}" else null
            val focal = exif.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, 0.0)
            val focalStr = if (focal > 0.0) "${focal.roundToInt()}mm" else null
            val film = parseFujiFilmSimulation(exif.getAttributeBytes(ExifInterface.TAG_MAKER_NOTE))
            ExifSummary(iso = iso, shutter = shutter, aperture = aperture, focalLength = focalStr, filmSimulation = film)
        }.getOrDefault(ExifSummary())
    }

    private fun parseFujiFilmSimulation(makerNote: ByteArray?): String? {
        if (makerNote == null || makerNote.size < 14) return null
        if (String(makerNote, 0, 8, Charsets.US_ASCII) != "FUJIFILM") return null
        val buf = ByteBuffer.wrap(makerNote).order(ByteOrder.LITTLE_ENDIAN)
        val ifdStart = buf.getInt(8)
        if (ifdStart !in 12..(makerNote.size - 2)) return null
        fun u16(offset: Int): Int = buf.getShort(offset).toInt() and 0xFFFF
        val count = u16(ifdStart)
        if (count > (makerNote.size - ifdStart - 2) / 12) return null

        var simulation: String? = null
        var monochrome: String? = null
        for (i in 0 until count) {
            val entry = ifdStart + 2 + i * 12
            if (u16(entry + 2) != 3 || buf.getInt(entry + 4) != 1) continue
            val value = u16(entry + 8)
            when (u16(entry)) {
                0x1401 -> simulation = when (value) {
                    0 -> "PROVIA"
                    0x120 -> "ASTIA"
                    0x200, 0x400 -> "Velvia"
                    0x500 -> "PRO Neg. Std"
                    0x501 -> "PRO Neg. Hi"
                    0x600 -> "CLASSIC CHROME"
                    0x700 -> "ETERNA"
                    0x800 -> "CLASSIC Neg."
                    0x900 -> "ETERNA Bleach"
                    0xA00 -> "NOSTALGIC Neg."
                    0xB00 -> "REALA ACE"
                    else -> null
                }
                0x1003 -> monochrome = when (value) {
                    in 0x300..0x303 -> "B&W" + listOf("", " + R", " + Ye", " + G")[value and 3]
                    in 0x500..0x503 -> "ACROS" + listOf("", " + R", " + Ye", " + G")[value and 3]
                    0x310 -> "SEPIA"
                    else -> null
                }
            }
        }
        return monochrome ?: simulation
    }

    suspend fun loadPreviewBitmap(photo: CapturedPhoto): Bitmap? = withContext(Dispatchers.IO) {
        photo.previewBitmap?.let { return@withContext it }
        val uri = photo.jpegUri ?: photo.rafUri ?: return@withContext null
        runCatching {
            val jpegBytes = if (photo.jpegUri != null) {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            } else {
                // Stream only the 92-byte RAF header and embedded JPEG slice instead of loading 60-80MB RAF into RAM.
                context.contentResolver.openInputStream(uri)?.use { inp ->
                    val header = readExactOrNull(inp, 92) ?: return@use null
                    val range = RafEmbeddedJpegExtractor.parseHeaderRange(header) ?: return@use null
                    val toSkip = range.offset - 92L
                    if (toSkip < 0L || !skipExact(inp, toSkip)) return@use null
                    readExactOrNull(inp, range.length.toInt())
                }
            } ?: return@runCatching null
            decodeSampledBitmap(jpegBytes, maxDim = 2048)
        }.getOrNull()
    }

    private fun readExactOrNull(inp: java.io.InputStream, length: Int): ByteArray? {
        if (length <= 0) return null
        val buf = ByteArray(length)
        var off = 0
        while (off < length) {
            val n = inp.read(buf, off, length - off)
            if (n < 0) return null
            off += n
        }
        return buf
    }

    private fun skipExact(inp: java.io.InputStream, bytes: Long): Boolean {
        var remaining = bytes
        val scratch = ByteArray(8192)
        while (remaining > 0L) {
            val skipped = inp.skip(remaining)
            if (skipped > 0L) {
                remaining -= skipped
            } else {
                val n = inp.read(scratch, 0, minOf(remaining, scratch.size.toLong()).toInt())
                if (n < 0) return false
                remaining -= n
            }
        }
        return true
    }

    private fun decodeSampledBitmap(bytes: ByteArray, maxDim: Int): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        var sample = 1
        while (opts.outWidth / sample > maxDim || opts.outHeight / sample > maxDim) {
            sample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
    }

    companion object {
        private const val MAX_IN_MEMORY_PREVIEWS = 8
        private const val STAR_PREFS = "xt5_photo_stars"
        private const val KEY_STARRED_NAMES = "starred_base_names"
    }
}
