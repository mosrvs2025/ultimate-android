package app.ultimate

import app.ultimate.orb.Body
import app.ultimate.orb.Thump
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThumpTest {
    @Test fun harderFeelsHarder() {
        assertNull(Thump.hit(80f))
        val hits = listOf(160f, 600f, 1_500f, 2_600f, 4_500f, 6_500f).map { Thump.hit(it)!! }
        hits.zipWithNext { a, b -> assertTrue(b.peak > a.peak); assertTrue(b.lasts > a.lasts) }
        assertTrue("a light one is only a tap", hits[0].peak < 70 && hits[0].lasts < 15); assertEquals(255, hits.last().peak); assertEquals(255, Thump.hit(20_000f)!!.peak)
    }
    @Test fun aSplatIsMoreThanABounce() { val k = Body.SPLAT + 1; assertTrue(Thump.splat(k).lasts > 2 * Thump.hit(k)!!.lasts); assertTrue(Thump.splat(6_000f).peak > Thump.splat(k).peak) }
    @Test fun glassBreaksIntoPieces() {
        val s = Thump.shatter; assertEquals(255, s.hard[0]); assertTrue(s.hard.count { it == 0 } >= 7); assertTrue(s.hard.last() < 80)
        // It is over before he bumps into the glass from behind, and gaps are never the same twice.
        assertTrue(s.lasts < 620); s.ms.filterIndexed { i, _ -> s.hard[i] == 0 }.let { assertEquals(it.size, it.toSet().size) }
        assertTrue(Thump.burst.lasts < s.lasts); assertTrue(Thump.knocking(1).peak > Thump.knocking(0).peak)
    }
    @Test fun whatTheMotorAccepts() { for (t in listOf(Thump.hit(200f)!!, Thump.hit(9_000f)!!, Thump.splat(9_000f), Thump.shatter, Thump.burst, Thump.behind(1), Thump.knocking(1))) { assertEquals(t.ms.size, t.hard.size); assertTrue(t.ms.all { it > 0 }); assertTrue(t.hard.all { it in 0..255 }) } }
}
