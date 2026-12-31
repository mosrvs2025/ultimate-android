package app.ultimate

import app.ultimate.ask.Usual
import app.ultimate.blades.BladeWire
import app.ultimate.glass.Fist
import app.ultimate.glass.HandWords
import org.junit.Assert.*
import org.junit.Test

class BladesTest {
    /** Wrist at the bottom, fingers up; [out] is how far the tips are beyond the middle joints. */
    private fun hand(out: Float) = FloatArray(42).also { p -> p[1] = 1f; for (f in 0..4) for (j in 1..4) { val i = (f * 4 + j) * 2; p[i] = (f - 2) * 0.08f; p[i + 1] = 1f - when (j) { 1 -> 0.4f; 2 -> 0.55f; 3 -> 0.55f + out / 2; else -> 0.55f + out } } }
    @Test fun `a fist and an open hand`() { assertEquals(false, Fist.of(hand(0.25f))); assertEquals(true, Fist.of(hand(-0.2f))); assertNull(Fist.of(hand(0.05f))); assertNull(Fist.of(FloatArray(4))) }
    @Test fun `hands as the page wants them`() { assertEquals("[]", HandWords.of(emptyList(), 0.75f)); assertEquals("[[0.5000,0.5000,0.0000,-0.2000]]", HandWords.of(listOf(floatArrayOf(0.375f, 0.6f, 0.3f, 0.5f, 0.375f, 0.4f, 0.45f, 0.5f)), 0.75f)); assertEquals("[]", HandWords.of(listOf(FloatArray(8) { Float.NaN }), 1f)) }
    @Test fun `a cut to the watch and back`() { for (c in listOf(BladeWire.Cut(true, 2, 41), BladeWire.Cut(false, 0, 0))) assertEquals(c, BladeWire.read(BladeWire.cut(c))); for (s in listOf("", "blade:here", "blade:cut:2:1:1", "blade:cut:1:1", "blade:cut:a:b:c", "hr:70")) assertNull(BladeWire.read(s)) }
    @Test fun `a day beside the usual`() { val l = List(10) { 10_000L + it * 100 }
        assertEquals("6,000 more than usual, the most in two weeks", Usual.steps(16_584, l, false)); assertEquals("5,500 fewer than usual", Usual.steps(5_000, l, false)); assertEquals("About as many as usual", Usual.steps(10_600, l, false))
        assertEquals("A usual whole day is around 10,500", Usual.steps(3_000, l, true)); assertEquals("Already 2,500 more than on a usual whole day", Usual.steps(13_000, l, true)); assertNull(Usual.steps(9_000, l.take(4), false)) }
}
