package app.ultimate.plate

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.*
import org.junit.Test

class PlateTest {
    private fun tone(vararg f: Pair<Float, Float>, n: Int = 4096) = FloatArray(n) { i -> f.sumOf { (hz, a) -> a * sin(2 * PI * hz * i / 44_100) }.toFloat() }

    @Test fun `it hears which tones there are`() { val e = ToneEar(44_100); repeat(8) { e.hear(FloatArray(1024) { i -> 0.0003f * ((i * 7919 % 13) - 6) / 6f }) }
        val one = e.hear(tone(440f to 0.2f)); assertEquals(440f, one.tones[0].hz, 1.5f); assertTrue(one.loud > 0.3f)
        val two = ToneEar(44_100).hear(tone(300f to 0.2f, 1_000f to 0.12f)); assertEquals(listOf(300, 1000), two.tones.take(2).map { Math.round(it.hz / 5) * 5 }); assertEquals(0.6f, two.tones[1].level, 0.08f) }
    @Test fun `a quiet room moves nothing`() { val e = ToneEar(44_100); val r = java.util.Random(3); var h = Heard.Quiet; repeat(60) { h = e.hear(FloatArray(1024) { r.nextGaussian().toFloat() * 0.0008f }) }; assertEquals(0f, h.loud, 0f)
        val s = Sand(200); val x = s.x.copyOf(); val p = Plate(); p.shake(listOf(Tone(500f, 1f))); s.step(p, 0f, 0.016f); assertArrayEquals(x, s.x, 0f) }
    @Test fun `sand gathers where the plate stands still`() { val p = Plate(); val f = p.clear()[6]; p.shake(listOf(Tone(f, 1f))); val s = Sand(3_000); fun mean() = (0 until s.count).map { p.swingAt(s.x[it], s.y[it]) }.average()
        val before = mean(); repeat(400) { s.step(p, 1f, 0.016f) }; assertTrue("$before to ${mean()}", mean() < before * 0.4); assertTrue(s.x.all { it in 0f..1f } && s.y.all { it in 0f..1f }) }
    @Test fun `shaken in the middle the figure is the same from all four sides, and higher tones make finer ones`() { val p = Plate(65); fun lines(f: Float): Int { p.shake(listOf(Tone(f, 1f))); val row = FloatArray(65) { p.swing[20 * 65 + it] }; return (1 until 64).count { row[it] < row[it - 1] && row[it] <= row[it + 1] } }
        p.shake(listOf(Tone(777f, 1f))); for (y in 0 until 65) for (x in 0 until 65) { assertEquals(p.swing[y * 65 + x], p.swing[x * 65 + y], 0.01f); assertEquals(p.swing[y * 65 + x], p.swing[y * 65 + 64 - x], 0.01f) }
        assertTrue(lines(3_000f) > lines(200f)) }
    @Test fun `shaken at the edge there are more figures`() { val p = Plate(); val mid = p.clear().size; p.at = 0f to 0f; assertTrue(p.clear().size > mid) }
    @Test fun `water ripples have their real length`() { assertEquals(0.0105f, Water.ripple(50f), 0.003f); assertTrue(Water.ripple(200f) < Water.ripple(50f)); assertTrue((55..4000 step 45).all { Water.ways(it.toFloat()) in 5..12 })
        val o = FloatArray(40 * 40); Water.fill(o, 40, listOf(Tone(120f, 1f)), 0f); assertTrue(o.all { abs(it) <= 1.01f }); assertTrue(o.max() > 0.5f) }
    @Test fun `slider, colours, notes`() { assertEquals(440f, Slide.hz(Slide.at(440f)), 0.5f); assertEquals("A4", Hue.note(440f)); assertEquals("C4", Hue.note(261.6f)); assertEquals(Hue.of(220f), Hue.of(440f), 0.5f) }
    @Test fun `the tone starts and ends without a click`() { val t = ToneMaker(48_000); val b = ShortArray(4800); t.fill(b, 440f, true); assertTrue(abs(b[1].toInt()) < 60); repeat(3) { t.fill(b, 880f, true) }; assertTrue(b.max() > 8_000); for (i in 1 until b.size) assertTrue(abs(b[i] - b[i - 1]) < 1_400); repeat(3) { t.fill(b, 880f, false) }; assertTrue(t.silent) }
}
