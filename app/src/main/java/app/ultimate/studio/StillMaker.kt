package app.ultimate.studio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import java.io.File
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/**
 * Turns a photo into a short still video in the app's own storage, so everything that works on a clip (trimming, moves, text, looks, export)
 * works on a photo in just the same way. The photo itself is only read.
 */
@androidx.annotation.OptIn(UnstableApi::class)
object StillMaker {
    /** How long a photo can be stretched to, and how long it starts at. */
    const val LONGEST_MS = 10_000L
    const val STARTS_AT_MS = 3_000L
    private const val LONG_SIDE = 1920

    /** The size to encode at: the long side at most 1920, both sides even, never bigger than the photo. */
    fun size(w: Int, h: Int): Pair<Int, Int> {
        val k = minOf(1f, LONG_SIDE.toFloat() / maxOf(w, h, 1))
        fun side(n: Int) = ((n * k).toInt() / 2 * 2).coerceAtLeast(16)
        return side(w) to side(h)
    }

    suspend fun fromPhoto(context: Context, photo: Uri, dir: File): File {
        val picture = withContext(Dispatchers.IO) {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, photo)) { d, info, _ ->
                val (w, h) = size(info.size.width, info.size.height)
                d.setTargetSize(w, h); d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }
        return fromBitmap(context, picture, dir)
    }

    suspend fun fromBitmap(context: Context, picture: Bitmap, dir: File): File {
        dir.mkdirs()
        val out = File(dir, "${UUID.randomUUID()}.mp4"); val image = File(context.cacheDir, "still-${UUID.randomUUID()}.jpg")
        try {
            withContext(Dispatchers.IO) {
                val (w, h) = size(picture.width, picture.height)
                val fitted = if (w == picture.width && h == picture.height) picture else Bitmap.createScaledBitmap(picture, w, h, true)
                image.outputStream().use { check(fitted.compress(Bitmap.CompressFormat.JPEG, 95, it)) { "The picture couldn't be read" } }
            }
            encode(context, image, out)
            return out
        } catch (e: Throwable) { out.delete(); throw e } finally { image.delete() }
    }

    private suspend fun encode(context: Context, image: File, out: File) = withContext(Dispatchers.Main.immediate) {
        val item = EditedMediaItem.Builder(MediaItem.Builder().setUri(Uri.fromFile(image)).setMimeType(MimeTypes.IMAGE_JPEG).setImageDurationMs(LONGEST_MS).build())
            .setFrameRate(30).build()
        var worker: Transformer? = null
        try {
            suspendCancellableCoroutine { k ->
                worker = Transformer.Builder(context).setVideoMimeType(MimeTypes.VIDEO_H264)
                    .setEncoderFactory(DefaultEncoderFactory.Builder(context).setEnableFallback(true).setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(8_000_000).build()).build())
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) { if (k.isActive) k.resume(Unit) }
                        override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) { if (k.isActive) k.resumeWithException(exportException) }
                    }).build().also { it.start(item, out.absolutePath) }
            }
        } finally { worker?.cancel() }
    }
}
