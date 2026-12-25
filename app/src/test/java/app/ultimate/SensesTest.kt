package app.ultimate

import androidx.compose.ui.geometry.Offset
import app.ultimate.orb.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import kotlin.math.pow

class SensesTest {
    private class Day { val a = Around(); var t = 1_000L; val out = ArrayList<Noticed>(); fun run(ms: Long, lux: Float? = null, near: Boolean? = null) { lux?.let(a::light); near?.let(a::near); repeat((ms / 100).toInt()) { t += 100; a.step(t)?.let { out += it } } } }

    @Test fun `a hand over it and away is peekaboo`() {
        Day().apply { run(3_000, 200f); run(1_000, near = true); run(500, near = false); assertEquals(listOf(Noticed.Covered, Noticed.Peekaboo), out) }
        Day().apply { run(3_000, 200f); run(1_000, 4f); run(1_000, 190f); assertEquals("the light alone is enough", listOf(Noticed.Covered, Noticed.Peekaboo), out) }
        Day().apply { run(3_000, 200f); run(100, near = true); run(1_000, near = false); assertEquals("a thumb passing by isn't", emptyList<Noticed>(), out) }
        Day().apply { run(3_000, 200f); run(9_000, near = true); run(500, near = false); assertEquals("in a pocket isn't a game", listOf(Noticed.Covered, Noticed.Uncovered), out) }
    }
    @Test fun `a dark room makes it a lamp until there is light`() {
        Day().apply { run(3_000, 200f); run(8_000, 0f); assertEquals(listOf(Noticed.Covered, Noticed.Dark), out); assertTrue(a.dark); run(4_000, 1f); run(2_000, 90f); assertEquals(Noticed.Lit, out.last()); assertEquals(3, out.size); assertFalse(a.dark) }
        Day().apply { run(8_000, 0f, true); assertFalse("a pocket is not a dark room", a.dark) }
    }
    @Test fun `shades are for the sun, not a bright office`() { Day().apply { run(5_000, 900f); assertTrue(out.isEmpty()); run(2_000, 30_000f); assertEquals(listOf(Noticed.Sun), out); run(1_000, 500f); assertTrue(a.sun); run(3_000, 500f); assertEquals(listOf(Noticed.Sun, Noticed.Shade), out) } }

    private fun ride(speed: (Float) -> Float, seconds: Int): List<Noticed> { val l = Lift(); var h = 50f; val out = ArrayList<Noticed>(); val r = java.util.Random(3); for (i in 0 until seconds * 5) { h += speed(i / 5f) * 0.2f; l.step(1013.25f * (1 - (h + r.nextGaussian().toFloat() * 0.08f) / 44_330f).pow(5.255f), i * 200L + 1)?.let { out += it } }; return out }
    @Test fun `a lift is felt, stairs and a gust are not`() {
        assertEquals(listOf(Noticed.Up, Noticed.Arrived), ride({ if (it in 5f..15f) 1.6f else 0f }, 25)); assertEquals(listOf(Noticed.Down, Noticed.Arrived), ride({ if (it in 5f..15f) -1.6f else 0f }, 25))
        assertEquals(emptyList<Noticed>(), ride({ if (it in 5f..25f) 0.4f else 0f }, 35)); assertEquals("a door", emptyList<Noticed>(), ride({ if (it in 5f..5.5f) 4f else if (it in 6f..6.5f) -4f else 0f }, 15))
    }
    private fun bend(vararg d: Pair<Float, Int>): List<Noticed> { val h = Hinge(); var t = 0L; val out = ArrayList<Noticed>(); for ((deg, ms) in d) { h.turn(deg); repeat(ms / 100) { t += 100; h.step(t)?.let { out += it } } }; return out }
    @Test fun `it feels the fold`() {
        assertEquals(listOf(Noticed.Opened), bend(0f to 500, 90f to 300, 180f to 500)); assertEquals(listOf(Noticed.Pinched, Noticed.Bent, Noticed.Flat), bend(180f to 500, 130f to 200, 95f to 1_500, 180f to 500)); assertEquals("just lying there open", emptyList<Noticed>(), bend(180f to 5_000))
        assertTrue("a flip, upright", Hinge.shelf(1080, 2640, 0)); assertFalse("a flip, turned", Hinge.shelf(2640, 1080, 1)); assertFalse("a book, upright", Hinge.shelf(1856, 2160, 0)); assertTrue("a book, turned", Hinge.shelf(2160, 1856, 1))
    }
    private fun rub(width: Float, ms: Long, times: Int): Int { val s = Strokes(); s.start(0f, 0f, 0); var t = 0L; var n = 0; repeat(times) { k -> for (i in 1..10) { t += ms / 10; val p = i / 10f; if (s.move(width * if (k % 2 == 0) p else 1 - p, 0f, t)) n++ } }; return n }
    @Test fun `gentle rubbing is petting, a drag and a wild swing are not`() { assertTrue(rub(40f, 200, 10) >= 4); assertEquals(0, rub(40f, 200, 3)); assertEquals(0, rub(200f, 150, 12)); assertEquals(0, rub(300f, 600, 1)) }

    @Test fun `it dresses for the day`() { assertEquals(Hat.Santa, Hat.of(LocalDate.of(2026, 12, 25))); assertEquals(Hat.None, Hat.of(LocalDate.of(2026, 12, 27))); assertEquals(Hat.Party, Hat.of(LocalDate.of(2027, 1, 1))); assertEquals(Hat.Witch, Hat.of(LocalDate.of(2027, 10, 31))) }
    @Test fun `hearts and light are over soon`() { val b = Bits(2f); b.hearts(Offset(10f, 10f)); b.stars(Offset(10f, 10f)); b.shine(); assertEquals(18, b.size); repeat(100) { b.hearts(Offset.Zero) }; assertEquals(60, b.size); repeat(60) { b.step(0.05f) }; assertTrue(b.done) }

    private fun knocks(vararg a: Pair<Float, Int>): List<Float> { val k = Knock(); var t = 1_000L; val out = ArrayList<Float>(); for ((v, ms) in a) repeat(ms / 20) { t += 20; k.step(v, t)?.let { out += it } }; return out }
    @Test fun `a tap is short and out of nothing`() { assertEquals(listOf(12f), knocks(0.3f to 600, 12f to 40, 0.4f to 300)); assertEquals("a shake", emptyList<Float>(), knocks(0.3f to 600, 12f to 400, 0.4f to 300)); assertEquals("already moving", emptyList<Float>(), knocks(4f to 600, 12f to 40, 0.4f to 300)) }
    @Test fun `both felt it, and he leaves the one you tapped with`() {
        val a = HighFive(); val b = HighFive(); assertNull(a.felt(1_000, 14f)); assertNull(b.felt(1_010, 9f)); assertEquals(HighFive.Match("b", "Flip", true), a.heard(1_090, "b", "Flip", 9f)); assertEquals(HighFive.Match("a", "Fold", false), b.heard(1_100, "a", "Fold", 14f))
        assertNull("once", a.heard(1_200, "b", "Flip", 9f)); val c = HighFive(); c.felt(1_000, 9f); assertNull("much later is something else", c.heard(3_000, "b", "Flip", 9f)); assertNull(c.felt(3_900, 9f))
        val d = HighFive(); assertNull(d.heard(500, "b", "Flip", 9f)); assertNotNull("theirs got here first", d.felt(620, 8f))
    }
    @Test fun `it misses you after hours, not minutes`() { val h = 3_600_000L; assertNull(Missed.of(h, 15)); assertEquals(Play.Missed, Missed.of(3 * h, 15)); assertEquals(Play.Morning, Missed.of(7 * h, 7)); assertEquals(Play.Missed, Missed.of(3 * h, 7)) }
}
