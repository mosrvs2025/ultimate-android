package app.ultimate.voices

import app.ultimate.speech.Line
import app.ultimate.speech.TranscriptDoc
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Made-up people: a voice is a loudness here, so what is tested is the sorting and not the models. The last two use the real ones when they are on the computer. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VoicesTest {
    /** Hears "voice" 0.1, 0.2, 0.3 as three directions, a little off each time. In every piece it numbers people in the order they come. */
    private class Fake : Hearing {
        var turn = 0
        override fun turns(ten: FloatArray): IntArray {
            val order = ArrayList<Int>()
            return IntArray(589) { m -> val v = Math.round(ten[min(ten.size - 1, m * Voices.MOMENT + 495)] * 10); if (v == 0) 0 else { if (v !in order) order += v; 1 shl order.indexOf(v) } }
        }
        override fun voice(x: FloatArray): FloatArray { val v = Math.round(x[x.size / 2] * 10); turn++; return Voices.unit(FloatArray(8) { (if (it == v) 1f else 0f) + 0.2f * ((turn * 7 + it * 3) % 5 - 2) / 2f }) }
    }

    private fun talk(vararg t: Pair<Int, Int>): ShortArray { val o = ArrayList<Short>(); for ((who, sec) in t) { repeat(sec * Voices.RATE) { o += (who * 3277).toShort() }; repeat(Voices.RATE / 2) { o += 0 } }; return o.toShortArray() }
    private fun listen(x: ShortArray, h: Hearing) = runBlocking { Listener.listen({ a, b -> x.copyOfRange((a * 16).toInt().coerceAtMost(x.size), (b * 16).toInt().coerceAtMost(x.size)) }, x.size / 16L, h) {} }

    @Test fun findsHowManyAndWho() {
        val x = talk(2 to 6, 1 to 5, 2 to 4, 3 to 7, 1 to 6, 2 to 3)
        val l = listen(x, Fake()); val v = Voices.group(l.heard); assertEquals(3, v.size)
        val t = Voices.turns(l.heard, v, l.samples)
        assertEquals("Numbered in the order they are first heard", listOf(0, 1, 0, 2, 1, 0), t.map { it.who })
        assertTrue("The first one ends after 6 s: ${t[0]}", abs(t[0].endMs - 6000) < 60)
        assertTrue("$t", abs(t[3].startMs - 16_500) < 60)
    }

    @Test fun believesThePersonAboutHowMany() {
        val l = listen(talk(1 to 6, 2 to 6, 3 to 6, 1 to 6, 2 to 6), Fake())
        for (n in 1..3) assertEquals(n, Voices.group(l.heard, n).size)
        assertTrue("Never more than asked for", Voices.group(l.heard, 6).size in 3..6)
    }

    @Test fun aLongTalkGoesInPieces() {
        val parts = Array(80) { (if (it % 3 == 0) 2 else 1) to 9 }; val x = talk(*parts); val l = listen(x, Fake())
        assertEquals(Voices.pieces(x.size.toLong()), l.heard.maxOf { it.piece } + 1)
        val t = Voices.turns(l.heard, Voices.group(l.heard), l.samples); assertEquals(80, t.size); assertTrue(abs(t.last().endMs - (x.size / 16L - 500)) < 80)
    }

    @Test fun silenceHasNoVoices() { val l = listen(ShortArray(Voices.RATE * 12), Fake()); assertTrue(l.heard.isEmpty()); assertTrue(Voices.group(l.heard).isEmpty()); assertTrue(Voices.turns(l.heard, emptyList(), l.samples).isEmpty()) }

    @Test fun namesStayWithTheirVoiceAndWordsAreNeverTouched() {
        val d = TranscriptDoc("x", listOf(Line(0, 2000, "Hello there", speaker = 0), Line(2100, 4000, "Hi, how was it?", speaker = 1), Line(4100, 6000, "Good.", speaker = 0, edited = true), Line(9000, 9500, "(door)", speaker = 1)), listOf("Robin", "Speaker 2"))
        val n = Voices.write(d, listOf(Turn(0, 2050, 0), Turn(2050, 4050, 1), Turn(4050, 6000, 0)))
        assertEquals(listOf("Robin", "Speaker 2"), n.speakers); assertEquals(listOf(0, 1, 0, null), n.lines.map { it.speaker })
        assertEquals(d.lines.map { it.text to it.edited }, n.lines.map { it.text to it.edited })
        val swapped = Voices.write(d, listOf(Turn(0, 2050, 1), Turn(2050, 4050, 0), Turn(4050, 6000, 1)))
        assertEquals("Robin goes along with the voice", listOf("Speaker 1", "Robin"), swapped.speakers); assertNull(swapped.lines[3].speaker)
        assertEquals("Nothing heard changes nothing", d, Voices.write(d, emptyList()))
    }

    private val real get() = System.getenv("VOICES")?.let(::File)?.takeIf { File(it, "seg.onnx").exists() }

    @Test fun hearsAVoiceLikeTheOriginal() {
        val k = real; assumeTrue(k != null); val pcm = read(File(k, "1_0.01.pcm")).copyOf(80_000)
        val ref = File(k, "ref.f32").readBytes().let { b -> ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().let { f -> FloatArray(f.remaining()).also(f::get) } }
        OnnxHearing(File(k, "seg.onnx"), File(k, "sound.onnx")).use { h -> val a = Voices.dot(h.voice(FloatArray(pcm.size) { pcm[it] / 32768f })!!, ref); println("VOICES same as the reference: $a"); assertTrue("$a", a > 0.999f) }
    }

    @Test fun tellsRealVoicesApart() {
        val k = real; assumeTrue(k != null)
        OnnxHearing(File(k, "seg.onnx"), File(k, "sound.onnx")).use { h ->
            for (f in k!!.listFiles()!!.filter { it.extension == "pcm" }.sorted()) {
                val x = read(f); val truth = File(k, f.nameWithoutExtension + ".txt").readLines().map { it.split(" ").map(String::toLong) }; val at = System.nanoTime()
                val l = listen(x, h); val v = Voices.group(l.heard); val t = Voices.turns(l.heard, v, l.samples)
                val d = Voices.write(TranscriptDoc("x", truth.map { Line(it[0], it[1], "words") }), t); val n = truth.maxOf { it[2] } + 1
                // Which of our numbers goes with which person: whatever fits best.
                val right = perms((0 until max(n.toInt(), v.size)).toList()).maxOf { p -> truth.indices.count { d.lines[it].speaker?.let { s -> p[s] } == truth[it][2].toInt() } }
                println("VOICES ${f.name}: ${v.size} people, $right of ${truth.size} lines right, ${(System.nanoTime() - at) / 1_000_000} ms for ${x.size / 16000} s")
                assertEquals(f.name, n.toInt(), v.size); assertTrue("${f.name}: $right of ${truth.size}", right >= truth.size - 1)
            }
        }
    }

    private fun perms(l: List<Int>): List<List<Int>> = if (l.size <= 1) listOf(l) else l.flatMap { a -> perms(l - a).map { listOf(a) + it } }
    private fun read(f: File) = f.readBytes().let { b -> ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().let { s -> ShortArray(s.remaining()).also(s::get) } }
}
