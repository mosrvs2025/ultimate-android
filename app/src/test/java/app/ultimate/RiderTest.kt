package app.ultimate

import app.ultimate.air.Rider
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.hypot

class RiderTest {
    private val w = 1000f; private val h = 2400f
    private fun Rider.settle(x: Float, y: Float): Int { var n = 0; while (step(x, y, w, h, 0.016f) && n < 300) n++; return n }
    @Test fun heNeverCoversThePointAndNeverLeavesTheScreen() {
        val r = Rider(20f, 60f)
        for (x in listOf(0f, 40f, 500f, 960f, 1000f)) for (y in listOf(0f, 50f, 1200f, 2350f, 2400f)) { r.settle(x, y); assertTrue("$x $y", hypot(r.x - x, r.y - y) > 60f); assertTrue("$x $y: ${r.x} ${r.y}", r.x - 60 >= 0 && r.x + 60 <= w && r.y - 60 >= 0 && r.y + 60 <= h) }
    }
    @Test fun heFliesOverAndThenRests() { val r = Rider(20f, 60f); r.from(900f, 300f); val n = r.settle(200f, 1500f); assertTrue("took $n frames", n in 10..75); assertEquals(0f, r.vx, 0f) }
    @Test fun aLongFrameDoesNotThrowHim() { val r = Rider(20f, 60f); r.from(0f, 0f); repeat(200) { r.step(500f, 500f, w, h, 1f); assertTrue(r.x in -100f..1100f) } }
    @Test fun atTheLineHeKeepsHisSide() { val r = Rider(20f, 60f); r.settle(870f, 500f); val side = r.x > 870f; repeat(20) { i -> r.settle(870f + i % 2, 500f); assertEquals(side, r.x > 870f) } }
}
