package app.ultimate

import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.ultimate.audio.engine.AudioConverter
import app.ultimate.audio.engine.ConvertInput
import app.ultimate.audio.model.AudioSettings
import app.ultimate.audio.model.AudioSource
import app.ultimate.audio.model.OutFormat
import app.ultimate.core.JobLog
import app.ultimate.squeeze.engine.VideoCompressor
import app.ultimate.squeeze.model.Codec
import app.ultimate.squeeze.model.Plan
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Random
import kotlin.math.PI
import kotlin.math.sin

/**
 * The 2.60.0 size savings, on a real Android runtime (the CI emulator): long pauses are really taken out of a converted file, and
 * Squeeze really re-encodes a big sound track smaller (and copies it untouched otherwise). Synthetic sound only.
 */
@RunWith(AndroidJUnit4::class)
class ShorterAudioTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val rate = 48_000

    /** [channels] of speech-like sound, with silence (a whisper of noise) where [quiet] says. */
    private fun writeWav(f: File, seconds: Int, channels: Int, quiet: (Double) -> Boolean, noisy: Boolean = false) {
        val n = rate * seconds
        val pcm = ByteBuffer.allocate(n * 2 * channels).order(ByteOrder.LITTLE_ENDIAN)
        val rnd = Random(5)
        for (i in 0 until n) {
            val t = i.toDouble() / rate
            val env = if (quiet(t)) 0.0 else 0.5 + 0.5 * sin(2 * PI * 4 * t)
            val voiced = sin(2 * PI * 140 * t) * 0.6 + sin(2 * PI * 280 * t) * 0.3 + sin(2 * PI * 420 * t) * 0.2
            for (c in 0 until channels) {
                // Broadband content in the noisy version, so an AAC encoder really spends what it is given.
                val extra = if (noisy) rnd.nextGaussian() * 2500 else rnd.nextGaussian() * 20
                pcm.putShort((env * voiced * 9000 * (1 + 0.2 * c) + extra).toInt().coerceIn(-32768, 32767).toShort())
            }
        }
        val h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        h.put("RIFF".toByteArray()).putInt(36 + n * 2 * channels).put("WAVE".toByteArray()).put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(channels.toShort())
            .putInt(rate).putInt(rate * 2 * channels).putShort((2 * channels).toShort()).putShort(16).put("data".toByteArray()).putInt(n * 2 * channels)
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

    @Test fun longPausesAreTakenOut() = runBlocking {
        val dir = File(context.cacheDir, "shorter-test").apply { mkdirs() }
        // 3 s of talking, a 6 s pause, 3 s of talking, and a short 1 s pause inside the first part that must stay.
        val wav = File(dir, "pauses.wav").also { f -> writeWav(f, 12, 1, quiet = { t -> t in 1.0..2.0 || t in 3.0..9.0 }) }
        val input = ConvertInput(Uri.fromFile(wav), "pauses.wav", AudioSource(12_000, "audio/raw", rate, 1, rate * 16))
        val converter = AudioConverter(context)
        val heard = converter.check(input)
        Log.i("ShorterAudio", "check: $heard")
        assertEquals("the 6 s pause less 0.7 s, out of 12 s", 5.3 / 12, heard.pauseShare, 0.05)
        val log = JobLog()
        val out = converter.convert(listOf(input), AudioSettings(format = OutFormat.Mp3, vbr = 6, mono = true, shortenPauses = true), log) { _, _ -> }
        try {
            val secs = durationS(out.uri)
            Log.i("ShorterAudio", "shortened: ${out.durationMs} ms reported, $secs s in the file, ${out.bytes} bytes")
            assertEquals("12 s less 5.3 s", 6.7, secs, 0.35)
            assertEquals(6.7, out.durationMs / 1000.0, 0.35)
        } finally {
            context.contentResolver.delete(out.uri, null, null)
        }
    }

    @Test fun squeezeShrinksABigSoundTrackAndCopiesItOtherwise() = runBlocking {
        val dir = File(context.cacheDir, "shorter-test").apply { mkdirs() }
        val wav = File(dir, "loud.wav").also { f -> writeWav(f, 10, 2, quiet = { false }, noisy = true) }
        val converter = AudioConverter(context)
        // The kind of sound track a phone records: AAC, stereo, 256 kbps.
        val big = converter.convert(listOf(ConvertInput(Uri.fromFile(wav), "loud.wav", AudioSource(10_000, "audio/raw", rate, 2, rate * 32))),
            AudioSettings(format = OutFormat.M4a, kbps = 256), JobLog()) { _, _ -> }
        try {
            val compressor = VideoCompressor(context)
            fun plan(shrink: Boolean) = Plan(Codec.H264, 0, 0, resize = false, fps = null, videoBitrate = 1_000_000, audioBitrate = if (shrink) 128_000 else 256_000,
                estimatedBytes = 0, reencodeAudio = shrink)
            val shrunk = File(dir, "shrunk.mp4"); val copied = File(dir, "copied.mp4")
            val a = compressor.compress(big.uri, shrunk, plan(true), sourceIsHdr = false, muteAudio = false) {}
            val b = compressor.compress(big.uri, copied, plan(false), sourceIsHdr = false, muteAudio = false) {}
            Log.i("ShorterAudio", "source ${big.bytes} B; shrunk ${shrunk.length()} B (${a.audioEncoder}, ${a.averageAudioBitrate} bps); copied ${copied.length()} B (${b.audioEncoder})")
            assertTrue("the source really is big (${big.bytes} B for 10 s)", big.bytes > 200_000)
            assertTrue("re-encoded at about half: ${shrunk.length()} vs ${big.bytes}", shrunk.length() < big.bytes * 0.7)
            assertTrue("and still 10 s long", durationS(Uri.fromFile(shrunk)) in 9.5..10.5)
            assertTrue("copied as is: ${copied.length()} vs ${big.bytes}", copied.length() > big.bytes * 0.9)
        } finally {
            context.contentResolver.delete(big.uri, null, null)
        }
    }
}
