package app.ultimate.whisper

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

/** Made-up rooms: echoes, hiss, a voice, a knock, and a clock that runs a little fast. */
class WhisperCodeTest {
    private val words = "Dinner's ready, come down".toByteArray()
    private fun room(x: FloatArray, noise: Double = 0.0, echo: Boolean = true, before: Int = 9_000, far: Double = 0.1, seed: Int = 1, skew: Double = 1.0): FloatArray { val r = Random(seed); val out = FloatArray(before + (x.size / skew).toInt() + 12_000); val taps = listOf(0 to 1.0) + if (echo) listOf(170 to 0.6, 410 to -0.45, 900 to 0.3, 1_900 to 0.12) else emptyList()
        for (i in out.indices) { var v = 0.0; for ((d, g) in taps) { val p = (i - before - d) * skew; val k = p.toInt(); if (p >= 0 && k + 1 < x.size) v += g * (x[k] + (x[k + 1] - x[k]) * (p - k)) }; val n = (r.nextDouble() + r.nextDouble() + r.nextDouble() - 1.5) * 2; out[i] = (v * far + n * noise).toFloat() }; return out }
    private fun got(l: WhisperCode.Look) = (l as? WhisperCode.Look.Got)?.heard

    @Test fun aMessageArrives() { val h = got(WhisperCode.read(room(WhisperCode.write(3, words), noise = 0.002)))!!; assertArrayEquals(words, h.message); assertEquals(3, h.kind); assertTrue("${h.from}", h.from in 8_900..9_200); assertTrue("${WhisperCode.seconds(25)}", WhisperCode.seconds(25) < 2.6) }
    @Test fun itIsMostlyAboveHearing() { val x = WhisperCode.write(1, words); val n = 1 shl 17; val a = DoubleArray(n) { x.getOrElse(it) { 0f }.toDouble() }; val b = DoubleArray(n); app.ultimate.echo.Fft.transform(a, b, false); fun e(f: IntRange) = f.sumOf { hz -> val k = (hz.toLong() * n / 48_000).toInt(); a[k] * a[k] + b[k] * b[k] }
        assertTrue(e(100..16_500) < e(17_000..19_800) * 1e-4); assertTrue(x.max() <= 0.55f) }
    @Test fun aNoisyRoomIsRepairedOrDropped() { for (level in listOf(0.005, 0.01, 0.02, 0.04, 0.08)) { var ok = 0; for (s in 1..12) { val h = got(WhisperCode.read(room(WhisperCode.write(1, words), noise = level, seed = s))); if (h != null) { assertArrayEquals(words, h.message); ok++ } }; println("MESSY noise=$level heard=$ok/12"); if (level <= 0.01) assertEquals(12, ok) } }
    @Test fun aKnockAndAClockThatRunsFast() { val x = room(WhisperCode.write(1, words), noise = 0.002, skew = 1.0001); for (i in 40_000 until 45_000) x[i] += (Random(i).nextDouble() - 0.5).toFloat(); val h = got(WhisperCode.read(x))!!; assertArrayEquals(words, h.message); assertTrue(h.fixed > 0) }
    @Test fun silenceNoiseAndMusicSayNothing() { val r = Random(5); for (k in 0 until 20) { val x = FloatArray(60_000) { ((r.nextDouble() - 0.5) * 0.3 + 0.2 * kotlin.math.sin(it * 0.05 * (1 + k))).toFloat() }; assertNull(got(WhisperCode.read(x))) }; assertEquals(WhisperCode.Look.Nothing, WhisperCode.read(FloatArray(48_000))) }
    @Test fun halfAMessageWaits() { val x = room(WhisperCode.write(1, words), noise = 0.002); assertTrue(WhisperCode.read(x.copyOf(50_000)) is WhisperCode.Look.Wait) }
    @Test fun everyLengthSurvives() { val r = Random(3); for (n in listOf(1, 2, 7, 8, 31, 64, WhisperCode.MOST)) { val m = r.nextBytes(n); assertArrayEquals("$n", m, got(WhisperCode.read(room(WhisperCode.write(15, m), noise = 0.002)))!!.message) } }
    @Test fun wrongBytesArePutRight() { val r = Random(9); repeat(400) { val d = r.nextBytes(r.nextInt(1, 100)); val p = 2 * r.nextInt(2, 12); val c = Solomon.write(d, p); val bad = r.nextInt(0, p / 2 + 1).coerceAtMost(c.size); c.indices.shuffled(r).take(bad).forEach { c[it] = (c[it].toInt() xor r.nextInt(1, 256)).toByte() }; val (o, f) = Solomon.read(c, p)!!; assertArrayEquals(d, o); assertEquals(bad, f) } }
}
