package app.ultimate

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.ultimate.recorder.AacRemux
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.PI
import kotlin.math.sin

/**
 * The Recorder's crash-safe path on a real Android runtime (the CI emulator), since Robolectric has no media codecs: it encodes a few
 * seconds of tone to ADTS AAC (what the Recorder writes while recording), then checks that the whole file becomes an M4A of the right
 * length, that a copy cut off mid-frame (as a crash would leave it) still becomes a playable M4A of what was there, and that a clip of
 * part of it has the right length. Synthetic sound only.
 */
@RunWith(AndroidJUnit4::class)
class RecorderRemuxTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val rate = 48_000

    /** [seconds] of a 220 Hz tone encoded to AAC-LC mono, each frame given an ADTS header, as MediaRecorder's AAC_ADTS output is. */
    private fun writeAdts(f: File, seconds: Int) {
        val fmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, rate, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC); setInteger(MediaFormat.KEY_BIT_RATE, 64_000)
        }
        val enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        enc.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); enc.start()
        val total = rate * seconds; var fed = 0; var inDone = false
        val info = MediaCodec.BufferInfo()
        f.outputStream().use { out ->
            while (true) {
                if (!inDone) {
                    val i = enc.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        val buf = enc.getInputBuffer(i)!!
                        val n = minOf(1024, total - fed)
                        if (n <= 0) { enc.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inDone = true }
                        else {
                            for (k in 0 until n) { val v = (sin(2 * PI * 220 * (fed + k) / rate) * 8000).toInt(); buf.put(v.toByte()); buf.put((v shr 8).toByte()) }
                            enc.queueInputBuffer(i, 0, n * 2, fed * 1_000_000L / rate, 0); fed += n
                        }
                    }
                }
                val o = enc.dequeueOutputBuffer(info, 10_000)
                if (o >= 0) {
                    if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0 && info.size > 0) {
                        val data = ByteArray(info.size); enc.getOutputBuffer(o)!!.apply { position(info.offset); get(data) }
                        out.write(adtsHeader(data.size)); out.write(data)
                    }
                    enc.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
            }
        }
        enc.stop(); enc.release()
    }

    private fun adtsHeader(payload: Int): ByteArray {
        val len = payload + 7; val profile = 1 /* LC - 1 */; val freq = 3 /* 48 kHz */; val ch = 1
        return byteArrayOf(0xFF.toByte(), 0xF1.toByte(), ((profile shl 6) or (freq shl 2) or (ch shr 2)).toByte(), (((ch and 3) shl 6) or (len shr 11)).toByte(),
            ((len shr 3) and 0xFF).toByte(), (((len and 7) shl 5) or 0x1F).toByte(), 0xFC.toByte())
    }

    private fun m4aMs(f: File): Long {
        val x = MediaExtractor(); x.setDataSource(f.path)
        try {
            assertEquals(1, x.trackCount)
            assertEquals(MediaFormat.MIMETYPE_AUDIO_AAC, x.getTrackFormat(0).getString(MediaFormat.KEY_MIME))
            return x.getTrackFormat(0).getLong(MediaFormat.KEY_DURATION) / 1000
        } finally { x.release() }
    }

    @Test fun aFinishedRecordingBecomesAnM4aOfTheSameLength() = runBlocking {
        val dir = context.cacheDir; val adts = File(dir, "t-full.aac"); val m4a = File(dir, "t-full.m4a")
        writeAdts(adts, 6)
        val ms = AacRemux.copy(context, Uri.fromFile(adts), m4a)
        assertTrue("copied length $ms", ms in 5_800..6_200)
        assertTrue("the file says ${m4aMs(m4a)}", m4aMs(m4a) in 5_800..6_200)
    }

    @Test fun aRecordingCutOffByACrashIsStillRecovered() = runBlocking {
        val dir = context.cacheDir; val adts = File(dir, "t-crash.aac"); val cut = File(dir, "t-crash-cut.aac"); val m4a = File(dir, "t-crash.m4a")
        writeAdts(adts, 6)
        // What a killed app leaves: the file stops part way through, mid-frame.
        val bytes = adts.readBytes(); cut.writeBytes(bytes.copyOf(bytes.size * 2 / 3 + 5))
        val ms = AacRemux.copy(context, Uri.fromFile(cut), m4a)
        assertTrue("about two thirds survive: $ms", ms in 3_400..4_400)
        assertTrue(m4aMs(m4a) in 3_400..4_400)
    }

    @Test fun aClipHasExactlyTheChosenStretch() = runBlocking {
        val dir = context.cacheDir; val adts = File(dir, "t-src.aac"); val m4a = File(dir, "t-src.m4a"); val clip = File(dir, "t-clip.m4a")
        writeAdts(adts, 8)
        AacRemux.copy(context, Uri.fromFile(adts), m4a)
        val ms = AacRemux.copy(context, Uri.fromFile(m4a), clip, 2_000, 5_000)
        assertTrue("clip length $ms", ms in 2_900..3_100)
        assertTrue(m4aMs(clip) in 2_900..3_100)
        assertTrue("the original is untouched", m4aMs(m4a) in 7_800..8_200)
    }

    @Test fun stretchesAreJoinedInOrderAsOneFile() = runBlocking {
        val dir = context.cacheDir; val adts = File(dir, "t-join.aac"); val m4a = File(dir, "t-join.m4a"); val out = File(dir, "t-joined.m4a")
        writeAdts(adts, 10)
        AacRemux.copy(context, Uri.fromFile(adts), m4a)
        // Keep 0-2 s and 6-9 s, as taking out a silence between them would.
        val ms = AacRemux.copyRanges(context, Uri.fromFile(m4a), out, listOf(0L until 2_000L, 6_000L until 9_000L))
        assertTrue("joined length $ms", ms in 4_850..5_150)
        assertTrue(m4aMs(out) in 4_850..5_150)
    }
}
