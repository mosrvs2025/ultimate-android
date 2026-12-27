package app.ultimate.squeeze

import app.ultimate.squeeze.model.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.util.Random

class SameLookTest {
    private fun pick(top: Int, tried: MutableList<Int> = ArrayList(), loss: (Int) -> Double?) = runBlocking { SameLook.pick(top) { tried += it; loss(it) } }
    @Test fun aCalmVideoGetsMuchSmaller() { val t = ArrayList<Int>(); val b = pick(4_000_000, t) { 0.012 }; assertTrue("$b", b in 1_200_000..1_500_000); assertEquals("four tries", 4, t.size) }
    @Test fun aBusyOneKeepsWhatItNeeds() { val b = pick(4_000_000) { 0.04 * Math.pow(4_000_000.0 / it, 0.8) }; assertTrue("$b", b in 2_800_000..3_300_000) }
    @Test fun alreadyLosingALotIsNotMadeWorse() { val loss = { b: Int -> 0.2 * Math.pow(4_000_000.0 / b, 0.2) }; assertTrue(loss(pick(4_000_000, loss = loss)) <= 0.2 + SameLook.EXTRA) }
    @Test fun whenItCannotTryItIsAsBalanced() { assertEquals(4_000_000, pick(4_000_000) { null }); var n = 0; assertEquals("keeps the last one that was good", 2_190_890, pick(4_000_000) { if (n++ < 2) 0.01 else null }) }
    @Test fun thePieces() {
        assertEquals(listOf(0L to 3_000L), SameLook.pieces(3_000)); assertTrue(SameLook.pieces(0).isEmpty()); val l = SameLook.pieces(60_000); assertEquals(3, l.size); l.zipWithNext { a, b -> assertTrue(a.second <= b.first) }
        SameLook.pieces(6_000).let { p -> assertTrue(p.all { it.first >= 0 && it.second <= 6_000 }); p.zipWithNext { a, b -> assertTrue(a.second <= b.first) } }
    }
    @Test fun itLooksAllOver() { for ((w, h) in listOf(1920 to 1080, 1080 to 1920, 3840 to 2160, 64 to 48)) { val s = SameLook.spots(w, h); assertTrue(s.size in 1..3_000); assertEquals(s.size, s.toSet().size); assertTrue(s.all { it.first + 8 <= w && it.second + 8 <= h }); if (w > 100) for (q in 0..1) assertTrue(s.count { it.second * 2 / h == q } > 1_000 && s.count { it.first * 2 / w == q } > 1_000) } }
    @Test fun moreChangedIsMoreLost() {
        val r = Random(1); val a = IntArray(64 * 200) { 60 + (it % 64) * 2 }; assertEquals(0.0, SameLook.lost(a, a), 1e-9)
        fun off(n: Int) = SameLook.lost(a, IntArray(a.size) { (a[it] + r.nextInt(2 * n + 1) - n).coerceIn(0, 255) })
        assertTrue(off(4) in 0.0001..0.1); assertTrue(off(20) > off(4) * 3)
        assertEquals(255, SameLook.luma(-1)); assertEquals(0, SameLook.luma(0xFF000000.toInt()))
    }
    private val src = Source(42_000_000, 20_000, 1920, 1080, 30f, 16_600_000, 128_000, true, false, "video/avc"); private val caps = Capabilities(hevc = true, av1 = false)
    @Test fun thePlanStartsAsBalanced() { val b = Planner.plan(src, Settings(), caps); assertEquals(b, Planner.plan(src, Settings(preset = Preset.Smart), caps)); assertTrue(Planner.tuned(b, b.videoBitrate / 2, src)!!.estimatedBytes < b.estimatedBytes * 6 / 10) }
    @Test fun aSmallVideoIsTriedButOnlyKeptWhenItPays() {
        val small = src.copy(sizeBytes = 4_700_000, videoBitrate = 1_750_000, mime = "video/hevc"); assertNotNull(Planner.plan(small, Settings(), caps).skipReason); val p = Planner.plan(small, Settings(preset = Preset.Smart), caps)
        assertNull(p.skipReason); assertNull(Planner.tuned(p, p.videoBitrate, small)); assertNotNull(Planner.tuned(p, p.videoBitrate / 2, small))
    }
}
