package app.ultimate

import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.ultimate.audio.edit.Edit
import app.ultimate.audio.edit.EditOps
import app.ultimate.audio.edit.EditRender
import app.ultimate.audio.edit.PcmCache
import app.ultimate.audio.edit.Span
import app.ultimate.audio.engine.AudioConverter
import app.ultimate.audio.model.AudioSource
import app.ultimate.audio.model.OutFormat
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import kotlin.math.PI
import kotlin.math.sin

/**
 * The 2.71 audio editor on a real Android runtime (the CI emulator): a file is decoded into the working copy, edited (pauses
 * taken out, trimmed, faded), saved as MP3 and WAV with the right lengths, and the original file is byte for byte unchanged.
 * Synthetic sound only.
 */
@RunWith(AndroidJUnit4::class)
class AudioEditorTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val rate = 44_100

    /** 10 s of stereo tone, silent from 3 s to 7 s. */
    private fun writeWav(f: File) {
        val n = rate * 10
        val pcm = ByteBuffer.allocate(n * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until n) {
            val t = i.toDouble() / rate
            val v = if (t in 3.0..7.0) 0.0 else sin(2 * PI * 220 * t) * 12000
            pcm.putShort(v.toInt().toShort()); pcm.putShort((v * 0.8).toInt().toShort())
        }
        val h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        h.put("RIFF".toByteArray()).putInt(36 + n * 4).put("WAVE".toByteArray()).put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(2)
            .putInt(rate).putInt(rate * 4).putShort(4).putShort(16).put("data".toByteArray()).putInt(n * 4)
        f.outputStream().use { it.write(h.array()); it.write(pcm.array()) }
    }

    private fun durationS(uri: Uri): Double {
        val ex = MediaExtractor()
        try {
            ex.setDataSource(context, uri, null)
            return (0 until ex.trackCount).map { ex.getTrackFormat(it) }.first { it.getString(MediaFormat.KEY_MIME)!!.startsWith("audio/") }
                .getLong(MediaFormat.KEY_DURATION) / 1_000_000.0
        } finally { ex.release() }
    }

    private fun sha(f: File) = MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString("") { "%02x".format(it) }

    @Test fun editAndSaveLeavesTheOriginalAlone() = runBlocking {
        val dir = File(context.cacheDir, "editor-test").apply { mkdirs() }
        val wav = File(dir, "tone.wav").also(::writeWav)
        val before = sha(wav)
        val converter = AudioConverter(context)
        val builder = PcmCache.Builder(File(dir, "work.pcm"), 2)
        converter.decodeAll(Uri.fromFile(wav), AudioSource(10_000, "audio/raw", rate, 2, rate * 32), {}) { pcm, n, r, c -> builder.add(pcm, n, r, c) }
        val cache = builder.build()
        try {
            assertEquals(2, cache.channels)
            assertEquals(10.0, cache.frames.toDouble() / cache.rate, 0.05)

            // Pauses: the 4 s gap is cut to 0.3 s.
            var e = Edit.whole(cache.frames)
            e = EditOps.removePauses(e, cache.peaks, cache.block, cache.rate, EditOps.quietLevel(cache.peaks))
            Log.i("AudioEditor", "after pauses: ${e.length.toDouble() / cache.rate} s")
            assertEquals(6.3, e.length.toDouble() / cache.rate, 0.15)
            // Keep the first 5 s and fade the last second out.
            e = EditOps.trim(e, Span(0, 5L * cache.rate))
            e = EditOps.fadeOut(e, Span(4L * cache.rate, 5L * cache.rate))

            for (format in listOf(OutFormat.Mp3, OutFormat.Wav)) {
                val out = converter.savePcm("editor-test", format, 192, -1, cache.rate, cache.channels, e.length, {}) { emit ->
                    val chunk = 4096
                    val buf = ShortArray(chunk * 2); val scratch = ShortArray(chunk * 2)
                    var pos = 0L
                    while (pos < e.length) {
                        val n = EditRender.render(e, pos, minOf(chunk.toLong(), e.length - pos).toInt(), 2, buf, scratch) { s, k, into -> cache.read(s, k, into) }
                        emit(buf, n * 2); pos += n
                    }
                }
                try {
                    val secs = durationS(out.uri)
                    Log.i("AudioEditor", "$format: $secs s, ${out.bytes} bytes")
                    assertEquals("$format length", 5.0, secs, 0.15)
                    assertTrue(out.bytes > 10_000)
                } finally {
                    context.contentResolver.delete(out.uri, null, null)
                }
            }
            // The last frames were faded to silence.
            val tail = ShortArray(2 * 64)
            EditRender.render(e, e.length - 64, 64, 2, tail, ShortArray(2 * 64)) { s, k, into -> cache.read(s, k, into) }
            assertTrue(tail.all { kotlin.math.abs(it.toInt()) < 200 })
            assertEquals("the opened file is never changed", before, sha(wav))
        } finally {
            cache.close()
            dir.deleteRecursively()
        }
    }
}
