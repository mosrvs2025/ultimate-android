package app.ultimate.recorder

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer

/**
 * Copies the AAC sound of a file (a crash-safe ADTS recording, or an M4A) into a new M4A between two times, frame by frame, without
 * re-encoding: nothing is lost in quality and it takes moments. Used to finish a recording, to rescue one that was interrupted, and to
 * cut a clip out of one while leaving the original as it is.
 */
object AacRemux {
    /** The length of what was written, in ms; 0 when there was no sound to copy. */
    suspend fun copy(context: Context, from: Uri, to: File, startMs: Long = 0, endMs: Long = -1): Long = withContext(Dispatchers.IO) {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        var started = false
        var first = -1L; var last = 0L
        try {
            extractor.setDataSource(context, from, null)
            val track = (0 until extractor.trackCount).firstOrNull { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/") } ?: return@withContext 0L
            val format = extractor.getTrackFormat(track)
            extractor.selectTrack(track)
            val startUs = startMs.coerceAtLeast(0) * 1000
            val endUs = if (endMs > 0) endMs * 1000 else Long.MAX_VALUE
            if (startUs > 0) extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            to.delete()
            muxer = MediaMuxer(to.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val out = muxer.addTrack(format)
            muxer.start(); started = true
            val buffer = ByteBuffer.allocate(maxOf(1 shl 16, if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) else 0))
            val info = MediaCodec.BufferInfo()
            while (true) {
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) break
                val t = extractor.sampleTime
                if (t > endUs) break
                if (t >= startUs || startUs == 0L) {
                    if (first < 0) first = t
                    info.set(0, size, t - first, MediaCodec.BUFFER_FLAG_KEY_FRAME)
                    muxer.writeSampleData(out, buffer, info)
                    last = t
                }
                extractor.advance()
            }
        } finally {
            runCatching { if (started) muxer?.stop() }
            runCatching { muxer?.release() }
            extractor.release()
        }
        // The last frame lasts about 21 ms at 48 kHz (1024 samples); counted, so a clip's length matches what plays.
        if (first < 0) 0L else (last - first) / 1000 + 21
    }

    /**
     * Copies several stretches of [from] (in ms, in order) one after another into [to], frame for frame: the stretches end up joined with
     * nothing re-encoded. Returns the new length in ms.
     */
    suspend fun copyRanges(context: Context, from: Uri, to: File, ranges: List<LongRange>): Long = withContext(Dispatchers.IO) {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        var started = false
        var outUs = 0L
        try {
            extractor.setDataSource(context, from, null)
            val track = (0 until extractor.trackCount).firstOrNull { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/") } ?: return@withContext 0L
            val format = extractor.getTrackFormat(track)
            extractor.selectTrack(track)
            val frameUs = 1024L * 1_000_000 / (if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) format.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 48_000)
            to.delete()
            muxer = MediaMuxer(to.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val out = muxer.addTrack(format)
            muxer.start(); started = true
            val buffer = ByteBuffer.allocate(maxOf(1 shl 16, if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) else 0))
            val info = MediaCodec.BufferInfo()
            for (r in ranges) {
                val startUs = r.first * 1000; val endUs = (r.last + 1) * 1000
                extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                var first = -1L; var last = -1L
                while (true) {
                    kotlinx.coroutines.currentCoroutineContext().ensureActive()
                    val size = extractor.readSampleData(buffer, 0)
                    if (size < 0) break
                    val t = extractor.sampleTime
                    if (t >= endUs) break
                    if (t >= startUs) {
                        if (first < 0) first = t
                        info.set(0, size, outUs + (t - first), MediaCodec.BUFFER_FLAG_KEY_FRAME)
                        muxer.writeSampleData(out, buffer, info)
                        last = t
                    }
                    extractor.advance()
                }
                if (first >= 0) outUs += (last - first) + frameUs
            }
        } finally {
            runCatching { if (started) muxer?.stop() }
            runCatching { muxer?.release() }
            extractor.release()
        }
        outUs / 1000
    }
}
