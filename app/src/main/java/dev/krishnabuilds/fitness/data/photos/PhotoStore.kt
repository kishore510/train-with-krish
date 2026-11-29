package dev.krishnabuilds.fitness.data.photos

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.exifinterface.media.ExifInterface
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.krishnabuilds.fitness.data.db.JournalDao
import dev.krishnabuilds.fitness.data.db.ProgressPhoto
import dev.krishnabuilds.fitness.data.db.ProgressPhotoDao
import dev.krishnabuilds.fitness.domain.progress.Pose
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max

/**
 * Progress photos on disk. Every image is re-encoded on the way in: upright, mirrored
 * like the preview for the front camera, at most [MAX_EDGE_PX] on its long edge, and
 * with no metadata (so no location ever travels with it). Files live in
 * files/progress, which is private to the app and excluded from backup.
 */
@Singleton
class PhotoStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: ProgressPhotoDao,
    private val journal: JournalDao,
    private val clock: Clock,
) {
    private val dir: File get() = File(context.filesDir, DIR).apply { mkdirs() }
    private val cache = object : LruCache<String, ImageBitmap>(CACHE_BYTES) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }

    fun observe(profileId: Long): Flow<List<ProgressPhoto>> = dao.observeAll(profileId)

    suspend fun latest(profileId: Long, pose: Pose): ProgressPhoto? = dao.latest(profileId, pose)

    suspend fun get(id: Long): ProgressPhoto? = dao.get(id)

    /** Where the camera writes before the photo is kept or thrown away. */
    fun newCaptureFile(): File = File(context.cacheDir, "capture-${UUID.randomUUID()}.jpg")

    /** Keeps a camera capture as today's [pose] photo. [mirror] for the front camera. */
    suspend fun keepCapture(profileId: Long, pose: Pose, capture: File, mirror: Boolean): ProgressPhoto = withContext(Dispatchers.IO) {
        try {
            val name = normalise({ capture.inputStream() }, mirror)
            insert(profileId, pose, name, LocalDate.now(clock))
        } finally {
            capture.delete()
        }
    }

    /** Imports a picture from the gallery, dated by when it was taken if the file says. */
    suspend fun import(profileId: Long, pose: Pose, uri: Uri): ProgressPhoto = withContext(Dispatchers.IO) {
        val open = { context.contentResolver.openInputStream(uri) ?: error("Can't open the picture") }
        val day = runCatching { open().use { takenDay(ExifInterface(it)) } }.getOrNull() ?: LocalDate.now(clock)
        insert(profileId, pose, normalise(open, mirror = false), day.coerceAtMost(LocalDate.now(clock)))
    }

    suspend fun delete(photo: ProgressPhoto) = withContext(Dispatchers.IO) {
        dao.delete(photo.id)
        File(dir, photo.fileName).delete()
        cache.evictAll()
    }

    suspend fun deleteAllFor(profileId: Long) = withContext(Dispatchers.IO) {
        dao.fileNames(profileId).forEach { File(dir, it).delete() }
        cache.evictAll()
    }

    /** Decodes a stored photo no larger than about [maxPx] on its long edge; null if it's gone. */
    suspend fun load(fileName: String, maxPx: Int): ImageBitmap? {
        val key = "$fileName@$maxPx"
        cache.get(key)?.let { return it }
        return withContext(Dispatchers.IO) {
            val file = File(dir, fileName)
            if (!file.exists()) return@withContext null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, bounds)
            val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize(max(bounds.outWidth, bounds.outHeight), maxPx) }
            BitmapFactory.decodeFile(file.path, opts)?.asImageBitmap()?.also { cache.put(key, it) }
        }
    }

    private suspend fun insert(profileId: Long, pose: Pose, name: String, day: LocalDate): ProgressPhoto {
        val photo = ProgressPhoto(profileId = profileId, day = day, pose = pose, fileName = name, takenAt = Instant.now(clock), weightKg = journal.latestWeight(profileId))
        return photo.copy(id = dao.insert(photo))
    }

    /** Writes an upright, downscaled, metadata-free JPEG and returns its file name. */
    private fun normalise(open: () -> InputStream, mirror: Boolean): String {
        val orientation = open().use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open().use { BitmapFactory.decodeStream(it, null, bounds) }
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "That file isn't a picture" }
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize(max(bounds.outWidth, bounds.outHeight), MAX_EDGE_PX) }
        val raw = open().use { BitmapFactory.decodeStream(it, null, opts) } ?: error("Couldn't read the picture")
        val scale = (MAX_EDGE_PX.toFloat() / max(raw.width, raw.height)).coerceAtMost(1f)
        val matrix = Matrix().apply {
            postScale(scale, scale)
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> postRotate(270f)
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> postScale(-1f, 1f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> postScale(1f, -1f)
                ExifInterface.ORIENTATION_TRANSPOSE -> { postRotate(90f); postScale(-1f, 1f) }
                ExifInterface.ORIENTATION_TRANSVERSE -> { postRotate(270f); postScale(-1f, 1f) }
            }
            if (mirror) postScale(-1f, 1f)
        }
        val upright = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
        val name = "${UUID.randomUUID()}.jpg"
        File(dir, name).outputStream().use { upright.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
        if (upright !== raw) upright.recycle()
        raw.recycle()
        return name
    }

    private fun takenDay(exif: ExifInterface): LocalDate? {
        val text = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL) ?: exif.getAttribute(ExifInterface.TAG_DATETIME) ?: return null
        return runCatching { LocalDateTime.parse(text.trim(), EXIF_DATE).toLocalDate() }.getOrNull()
    }

    companion object {
        const val DIR = "progress"
        const val MAX_EDGE_PX = 1600
        private const val JPEG_QUALITY = 88
        private const val CACHE_BYTES = 48 * 1024 * 1024
        private val EXIF_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy:MM:dd HH:mm:ss")

        /** The largest power of two that keeps the long edge at or above [target]. */
        fun sampleSize(longEdge: Int, target: Int): Int {
            var size = 1
            while (longEdge / (size * 2) >= target) size *= 2
            return size
        }
    }
}
