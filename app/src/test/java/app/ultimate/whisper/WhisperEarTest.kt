package app.ultimate.whisper

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

class WhisperEarTest {
    private fun hear(x: FloatArray, piece: Int, ear: WhisperEar = WhisperEar()) = (0 until x.size step piece).flatMap { ear.feed(x.copyOfRange(it, minOf(x.size, it + piece))) }
    private fun line(vararg at: Pair<Int, FloatArray>, size: Int, noise: Double = 0.003): FloatArray { val r = Random(2); val x = FloatArray(size) { ((r.nextDouble() - 0.5) * 2 * noise).toFloat() }; for ((s, w) in at) for (i in w.indices) if (s + i < size) x[s + i] += w[i] * 0.1f; return x }

    @Test fun oneAfterTheOther() { val a = WhisperCode.write(1, "first".toByteArray()); val b = WhisperCode.write(2, "second one".toByteArray()); val c = WhisperCode.write(3, "third".toByteArray()); val x = line(14_300 to a, 14_300 + a.size + 9_000 to b, 30_000 + a.size + b.size + 60_000 to c, size = 480_000)
        for (piece in listOf(960, 4_800, 7_001)) assertEquals("$piece", listOf("first", "second one", "third"), hear(x, piece).map { String(it.message) }) }
    /** Wherever it begins, also across the seam between two stretches. */
    @Test fun itNeverFallsInACrack() { val w = WhisperCode.write(1, "hi".toByteArray()); for (at in 3_000..20_000 step 850) assertEquals("$at", 1, hear(line(at to w, size = at + w.size + 40_000), 4_800).size) }
    @Test fun anHourOfNothingIsNothing() { val ear = WhisperEar(); val r = Random(7); repeat(60) { k -> val x = FloatArray(48_000) { i -> ((r.nextDouble() - 0.5) * 0.2 + 0.1 * sin(2 * PI * (300 + 170 * (k % 9)) * i / 48_000)).toFloat() }; assertTrue(ear.feed(x).isEmpty()) } }
    @Test fun aTalkerThatStopsHalfWayDoesNotBlockTheNext() { val w = WhisperCode.write(1, "a long message that is cut off".toByteArray()); val b = WhisperCode.write(2, "whole".toByteArray()); val x = line(5_000 to w.copyOf(w.size / 2), 5_000 + w.size + 30_000 to b, size = 5_000 + w.size + b.size + 420_000); assertEquals(listOf("whole"), hear(x, 4_800).map { String(it.message) }) }

    private fun hum(vararg hz: Double, seed: Int, loud: Double = 0.004, noise: Double = 0.004, frames: Int = 12): Hum? { val r = Random(seed); val ph = hz.map { r.nextDouble() * 6 }; return Hums.of(List(frames) { k -> Spectrum.of(FloatArray(Spectrum.SIZE) { i -> val t = (k * Spectrum.SIZE + i) / 48_000.0; ((r.nextDouble() - 0.5) * noise + hz.indices.sumOf { sin(2 * PI * hz[it] * t + ph[it]) * loud / (it + 1) }).toFloat() }) }) }
    @Test fun aChargerIsKnownAgain() { val known = mapOf("Charger" to listOf(hum(8_120.0, 16_240.0, seed = 1)!!), "TV" to listOf(hum(15_734.0, 11_200.0, seed = 2)!!)); assertEquals("Charger", Hums.which(hum(8_128.0, 16_256.0, seed = 3, loud = 0.002)!!, known)?.first); assertEquals("TV", Hums.which(hum(15_734.0, 11_190.0, seed = 4)!!, known)?.first); assertNull(Hums.which(hum(9_500.0, 13_000.0, seed = 5)!!, known)); assertEquals(known.mapValues { it.value.size }, Hums.read(Hums.write(known)).mapValues { it.value.size }); assertEquals("TV", Hums.which(hum(15_734.0, 11_200.0, seed = 6)!!, Hums.read(Hums.write(known)))?.first) }
    @Test fun noiseAloneIsNoHum() { for (s in 1..8) assertNull(hum(seed = s)) }
    @Test fun twoTooMuchAlikeAreUnknown() { val a = hum(8_120.0, 16_240.0, seed = 1)!!; assertNull(Hums.which(a, mapOf("One" to listOf(a), "Two" to listOf(hum(8_121.0, 16_241.0, seed = 2)!!)))) }
    @Test fun theInvisibleIsBroughtDown() { fun loud(f: Double, at: Double): Float { val l = Lower(gain = 1f); val y = l.of(FloatArray(20_000) { (0.1 * sin(2 * PI * f * it / 48_000)).toFloat() }); val sp = Spectrum.of(y, 8_000); return sp[Math.round(at / Spectrum.HZ).toInt()] }; assertTrue("${loud(18_900.0, 2_500.0)}", loud(18_900.0, 2_500.0) > -26); assertTrue("${loud(1_000.0, 15_400.0)}", loud(1_000.0, 1_000.0) < -60) }
}
