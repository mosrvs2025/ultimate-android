package app.ultimate.audio

import app.ultimate.audio.engine.Hush
import app.ultimate.audio.engine.HushNet
import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.sin
import org.junit.Assert.*
import org.junit.Test

class HushTest {
    private object Same : HushNet { override fun step(from: FloatArray, to: FloatArray) { from.copyInto(to) }; override fun close() = Unit }
    private object Nothing : HushNet { override fun step(from: FloatArray, to: FloatArray) { to.fill(0f) }; override fun close() = Unit }
    private fun tone(rate: Int, ms: Int, vararg hz: Int) = ShortArray(rate * ms / 1000) { i -> (hz.sumOf { sin(2 * PI * it * i / rate) } * 8_000 / hz.size).toInt().toShort() }
    private fun run(x: ShortArray, rate: Int, ch: Int, net: HushNet, chunk: Int = 1_024): ShortArray { val h = Hush(rate, ch, { net }); val out = ArrayList<ShortArray>(); var i = 0; while (i < x.size) { val n = minOf(chunk, x.size - i); out += h.process(x.copyOfRange(i, i + n), n); i += n }; out += h.finish(); h.close(); return out.fold(ShortArray(0)) { a, b -> a + b } }
    private fun power(x: ShortArray) = x.sumOf { it.toDouble() * it } / x.size
    private fun left(x: ShortArray, y: ShortArray) = 10 * log10(power(x) / (power(ShortArray(x.size) { (x[it] - y[it]).toShort() }) + 1e-9))

    @Test fun `a net that changes nothing gives back the same sound, at every rate`() { for (r in listOf(8_000, 16_000, 22_050, 44_100, 48_000)) { val x = tone(r, 700, 220, 1_700, 3_300); val y = run(x, r, 1, Same); assertEquals("$r", x.size, y.size); assertTrue("$r ${left(x, y)}", left(x, y) > 45) } }
    @Test fun `also what it can't hear`() { val x = tone(48_000, 700, 440, 11_000, 14_000); val y = run(x, 48_000, 1, Same); assertTrue("${left(x, y)}", left(x, y) > 45) }
    @Test fun `a net that hears no voice leaves silence, high up too`() { val x = tone(48_000, 900, 300, 5_000, 12_000); val y = run(x, 48_000, 1, Nothing); assertEquals(x.size, y.size); val mid = y.copyOfRange(9_600, y.size - 4_800); assertTrue("${power(mid)}", 10 * log10(power(mid) / power(x) + 1e-12) < -45) }
    @Test fun `left stays left`() { val a = tone(44_100, 500, 500); val b = tone(44_100, 500, 2_000); val x = ShortArray(a.size * 2) { if (it % 2 == 0) a[it / 2] else b[it / 2] }; val y = run(x, 44_100, 2, Same, 777 * 2); assertEquals(x.size, y.size)
        assertTrue(left(a, ShortArray(a.size) { y[2 * it] }) > 45); assertTrue(left(b, ShortArray(b.size) { y[2 * it + 1] }) > 45) }
    @Test fun `any size of piece, and very short ones`() { val x = tone(44_100, 400, 900); val y = run(x, 44_100, 1, Same); assertArrayEquals(y, run(x, 44_100, 1, Same, 37)); assertArrayEquals(y, run(x, 44_100, 1, Same, 100_000)); for (n in listOf(0, 1, 100)) assertEquals(n, run(ShortArray(n) { 500 }, 44_100, 1, Same).size) }
}
