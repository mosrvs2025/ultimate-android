package app.ultimate.karaoke

import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], application = android.app.Application::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
class KaraokeTest { private val rate = Splitter.RATE
    /** Made up: low hum is the music, a high tone is the voice. The stand-in model knows the pitch where one ends and the other begins. */
    private fun song(n: Int, voice: Boolean = true) = ShortArray(n * 2) { i -> val t = (i / 2) / rate.toDouble(); ((sin(2 * PI * 200 * t) * 0.3 + (if (voice) sin(2 * PI * 3000 * t) * 0.3 else 0.0)) * (if (i % 2 == 0) 1.0 else 0.6) * 32767).toInt().toShort() }
    private val byPitch = object : Parts { override fun of(loud: FloatArray) = FloatArray(loud.size) { if (it % Splitter.B >= 100) loud[it] else 0f } to FloatArray(loud.size) { if (it % Splitter.B < 100) loud[it] else 0f } }
    private fun take(x: ShortArray, parts: Parts): ShortArray { val n = x.size / 2L; val out = ArrayList<Short>(x.size); assertTrue(Splitter.voice(n, parts, { from, k, into -> for (i in 0 until k * 2) into[i] = x.getOrElse((from * 2 + i).toInt()) { 0 } }, { b, k -> for (i in 0 until k) out += b[i] }) { true }); assertEquals(x.size, out.size); return out.toShortArray() }
    private fun db(ref: ShortArray, err: (Int) -> Int): Double { var a = 0.0; var b = 1e-9; for (i in ref.indices) { a += ref[i].toDouble() * ref[i]; b += err(i).toDouble() * err(i) }; return 10 * log10(a / b) }
    @Test fun theVoiceComesOutWholeAcrossPieces() { val n = 512 * 1024 * 2 + 777; val all = song(n); val hum = song(n, false); val v = take(all, byPitch); val want = ShortArray(n * 2) { (all[it] - hum[it]).toShort() }; assertTrue("${db(want) { want[it] - v[it] }}", db(want) { want[it] - v[it] } > 35) }
    @Test fun allVoiceIsTheSongItself() { for (n in listOf(1, 1000, 4096, 512 * 1024 - 3, 512 * 1024 + 1)) { val x = song(n); val v = take(x, object : Parts { override fun of(loud: FloatArray) = loud to FloatArray(loud.size) }); assertTrue("$n", x.indices.all { i -> abs(x[i] - v[i]) <= 40 || x[i].toInt() == 0 }) } }
    @Test fun itStopsWhenAsked() { val x = song(2_000_000); var got = 0; assertFalse(Splitter.voice(2_000_000, byPitch, { _, _, _ -> }, { _, k -> got += k }) { it < 0.5f }); assertTrue(got < x.size) }
    @Test fun theSliderInTheMiddleIsTheOriginal() { val s = shortArrayOf(1000, -32768, 32767, 5); val v = shortArrayOf(400, -20000, 10, 5); val o = ShortArray(4); Fader.mix(s, v, 4, 0.5f, o); assertArrayEquals(s, o); Fader.mix(s, v, 4, 0f, o); assertArrayEquals(shortArrayOf(600, -12768, 32757, 0), o); Fader.mix(s, v, 4, 1f, o); assertArrayEquals(v, o); assertEquals("Only the music", Fader.word(0f)) }
    @Test fun tapeKeepsItsPlace() { val f = File.createTempFile("tape", ".pcm"); Tape.Writer(f).use { it.add(ShortArray(20) { i -> i.toShort() }, 20) }; Tape(f).use { t -> assertEquals(10L, t.frames); val b = ShortArray(8); t.read(8, 4, b); assertArrayEquals(shortArrayOf(16, 17, 18, 19, 0, 0, 0, 0), b); t.read(-2, 4, b); assertArrayEquals(shortArrayOf(0, 0, 0, 0, 0, 1, 2, 3), b) }; assertFalse(f.exists()) }
    /** With the real files: KARAOKE=folder with vocals.onnx, accompaniment.onnx, and mix.pcm and voice.pcm (44.1 kHz, two channels). */
    @Test fun theRealModel() { val d = System.getenv("KARAOKE")?.let(::File); assumeTrue(d != null); fun pcm(n: String) = File(d, n).readBytes().let { b -> ShortArray(b.size / 2).also { java.nio.ByteBuffer.wrap(b).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(it) } }
        val mix = pcm("mix.pcm"); val want = pcm("voice.pcm"); val t = System.nanoTime(); val v = SpleeterParts(File(d, "vocals.onnx"), File(d, "accompaniment.onnx")).use { take(mix, it) }; val r = db(want) { want[it] - v[it] }; println("KARAOKE ${mix.size / 2 / rate} s of song in ${(System.nanoTime() - t) / 1_000_000} ms, voice $r dB"); assertTrue("$r", r > 9) }
}
