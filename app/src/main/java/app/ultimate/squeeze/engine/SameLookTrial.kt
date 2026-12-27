package app.ultimate.squeeze.engine

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import app.ultimate.squeeze.model.Plan
import app.ultimate.squeeze.model.SameLook
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

/**
 * Tries a few seconds of a video on this phone's own encoder. The comparison goes through the same crop, size and frame rate at a very
 * high bitrate, so its frames are the same ones, and only what the lower bitrate loses is measured.
 */
internal class SameLookTrial(private val app: Context, private val compressor: VideoCompressor) {
    /** The bitrate to use for [plan], or null when nothing could be tried in time. [say] hears each try. */
    suspend fun bitrate(input: Uri, plan: Plan, durationMs: Long, sourceBitrate: Int, hdr: Boolean, dir: File, say: (String) -> Unit): Int? {
        val pieces = SameLook.pieces(durationMs).ifEmpty { return null }; val best = File(dir, "same_best.mp4"); val out = File(dir, "same_try.mp4")
        suspend fun encode(f: File, bps: Int) { f.delete(); compressor.compress(input, f, plan.copy(videoBitrate = bps, audioBitrate = 0), hdr, true, pieces) {} }
        try {
            return withTimeoutOrNull(MOST_MS) {
                encode(best, SameLook.reference(plan.videoBitrate, sourceBitrate)); val want = looks(best) ?: return@withTimeoutOrNull null
                var tried = false
                SameLook.pick(plan.videoBitrate) { bps ->
                    try {
                        encode(out, bps); val got = looks(out)
                        if (got == null || got.size != want.size) null else SameLook.together(want.indices.map { SameLook.lost(want[it], got[it]) }).also { tried = true; say("  tried   ${bps / 1000} kbps · ${"%.1f".format(java.util.Locale.US, it * 100)}% lost") }
                    } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
                }.takeIf { tried }
            }
        } catch (e: CancellationException) { throw e } catch (_: Exception) { return null } finally { best.delete(); out.delete() }
    }

    /** The brightness of the spots compared, for each frame. Null when a frame couldn't be read. */
    private suspend fun looks(f: File): List<IntArray>? = withContext(Dispatchers.IO) {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(f.path); val ms = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.takeIf { it > 0 } ?: return@withContext null
            List(SameLook.FRAMES) { i -> ensureActive(); val b = r.getFrameAtTime((ms * 1000 * (i + 0.5) / SameLook.FRAMES).toLong(), MediaMetadataRetriever.OPTION_CLOSEST) ?: return@withContext null; try { blocks(b) } finally { b.recycle() } }
        } finally { runCatching { r.release() } }
    }
    private fun blocks(b: Bitmap): IntArray {
        val n = SameLook.SIDE; val spots = SameLook.spots(b.width, b.height); val out = IntArray(spots.size * n * n); val px = IntArray(n * n); var o = 0
        for ((x, y) in spots) { b.getPixels(px, 0, n, x, y, n, n); for (p in px) out[o++] = SameLook.luma(p) }
        return out
    }
    private companion object { const val MOST_MS = 90_000L }
}
