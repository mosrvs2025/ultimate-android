package app.ultimate

import app.ultimate.morse.*
import java.util.Random
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import org.junit.Assert.*
import org.junit.Test

class MorseTest {
    private val said = "MEET ME AT THE GATE AT 7"
    /** Someone's hand: every time a bit off. */
    private fun hand(t: List<Long>, off: Double, r: Random) = t.map { (it * exp(r.nextGaussian() * off)).toLong().coerceAtLeast(1) }

    @Test fun aWordTakesAsLongAsItShould() { val u = Morse.unit(12); assertEquals(100L, u); assertEquals(43 * u, Morse.times("PARIS", u).sum())
        assertEquals("... --- ... / . --.-", Morse.dots("sos  éq")); assertEquals("DON'T", Morse.clean("don\u2019t \u2728")); assertTrue(Morse.times(" \u2728 ", 100).isEmpty()) }

    @Test fun itReadsEverySpeed() { for (wpm in 4..25) assertEquals("at $wpm", said, MorseRead.read(Morse.times(said, Morse.unit(wpm)), 5000).text)
        for (t in listOf("SOS", "HI", "OK", "HELLO", "NO", "YES", "WHERE ARE YOU?", "TOMMY", "EISH 555")) assertEquals(t, MorseRead.read(Morse.times(t, 110), 5000).text) }

    @Test fun anUnevenHandIsRead() { val r = Random(4); var right = 0; val all = listOf(said, "SOS", "COME HOME", "ON MY WAY", "HELLO ALFIE")
        repeat(20) { for (t in all) if (MorseRead.read(hand(Morse.times(t, 120), 0.14, r), 4000).text == t) right++ }; println("a hand, 14% off: $right of 100"); assertTrue("$right", right >= 85) }

    @Test fun theLetterBeingMadeIsShown() { val h = MorseRead.read(listOf(100, 100, 300, 100, 100), 90, 100.0); assertEquals(".-.", h.open); assertEquals("", h.text)
        assertEquals("R", MorseRead.read(listOf(100, 100, 300, 100, 100), 400, 100.0).text) }

    @Test fun slipsAreLeftOut() { val log = MorseLog(); var t = 1000L
        Morse.times("SOS", 120).forEachIndexed { i, d -> if (i % 2 == 0) { log.set(true, t); if (i == 6) { log.set(false, t + 150); log.set(true, t + 160) }; t += d; log.set(false, t) } else { if (i == 5) { log.set(true, t + 200); log.set(false, t + 210) }; t += d } }
        assertEquals("SOS", log.read(t + 2000).text) }

    private fun sound(text: String, unit: Long, pitch: Double, loud: Double, noise: Double, room: Double = 0.0, seed: Long = 1): ShortArray { val rate = 16000; val t = Morse.times(text, unit); val r = Random(seed); val lead = 900L
        val total = ((lead + t.sum() + 1500) * rate / 1000).toInt(); val a = DoubleArray(total); var at = lead
        t.forEachIndexed { i, d -> if (i % 2 == 0) { val from = (at * rate / 1000).toInt(); val n = (d * rate / 1000).toInt(); for (k in 0 until n) { val edge = minOf(1.0, k / 80.0, (n - k) / 80.0); a[from + k] += loud * edge * sin(2 * PI * pitch * k / rate) } }; at += d }
        if (room > 0) for (k in 700 until total) a[k] += room * a[k - 700]   // walls
        return ShortArray(total) { ((a[it] + noise * r.nextGaussian()) * 32767).toInt().coerceIn(-32768, 32767).toShort() } }
    private fun heard(pcm: ShortArray): String { val log = MorseLog(); val ear = MorseEar(16000) { on, ms -> log.set(on, ms) }; var i = 0; while (i < pcm.size) { val n = minOf(777, pcm.size - i); ear.add(pcm.copyOfRange(i, i + n)); i += n }; return log.read(pcm.size / 16L).text }

    @Test fun itHearsATone() { for ((pitch, unit) in listOf(600.0 to 100L, 733.0 to 80L, 1000.0 to 60L, 455.0 to 150L)) assertEquals("$pitch", said, heard(sound(said, unit, pitch, 0.2, 0.002))) }
    @Test fun andAFaintOneInNoiseAndARoom() { assertEquals(said, heard(sound(said, 100, 700.0, 0.02, 0.012))); assertEquals(said, heard(sound(said, 100, 700.0, 0.2, 0.01, room = 0.45))) }
    @Test fun noiseAloneSaysNearlyNothing() { val r = Random(3); val pcm = ShortArray(16000 * 20) { (r.nextGaussian() * 900).toInt().toShort() }; val t = heard(pcm); println("20 s of noise: '$t'"); assertTrue(t, t.count { it.isLetterOrDigit() } <= 2) }

    @Test fun itSeesALight() { val r = Random(5); val log = MorseLog(40); val eye = MorseEye { on, ms -> log.set(on, ms) }; val t = Morse.times("SOS HELP", 150); var at = 1500L; val edges = t.map { d -> (at to at + d).also { at += d } }
        var ms = 0L; while (ms < at + 2500) { val lit = edges.withIndex().any { (i, e) -> i % 2 == 0 && ms in e.first until e.second }
            // A window that is always bright, a hand that shakes, and the light in one corner.
            val c = FloatArray(24 * 32) { i -> val x = i % 24; val y = i / 24; (60 + (if (x > 18) 160 else 0) + (if (lit && x in 5..7 && y in 9..11) 120 else 0) + r.nextGaussian() * 5).toFloat().coerceIn(0f, 255f) }
            eye.add(c, ms); ms += 33 }
        assertEquals("SOS HELP", log.read(ms).text); assertTrue(eye.at % 24 in 5..7) }
}
