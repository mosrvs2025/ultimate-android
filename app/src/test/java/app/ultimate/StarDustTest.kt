package app.ultimate

import app.ultimate.launcher.StarDust
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StarDustTest {
    private val w = 10
    private fun box(x: IntRange, y: IntRange) = IntArray(w * 20) { if (it % w in x && it / w in y) 255 else 0 }

    @Test fun `stars start in the old digit and end in the new one`() {
        val a = StarDust.places(box(1..2, 2..17), w, StarDust.STARS, 7); val b = StarDust.places(box(6..8, 4..9), w, StarDust.STARS, 11)
        for (i in 0 until StarDust.STARS) {
            val s = StarDust.at(a, b, i, 0f, 30f); val e = StarDust.at(a, b, i, 1f, 30f)
            assertTrue("$s", s.x in 1f..3f && s.y in 2f..18f); assertTrue("$e", e.x in 5.99f..9.01f && e.y in 3.99f..10.01f)
        }
    }
    @Test fun `an empty digit has no stars`() = assertEquals(0, StarDust.places(IntArray(200), w, 50, 1).size)
    @Test fun `it only plays as the minute turns, so coming home shows the time at once`() {
        assertTrue(StarDust.plays(60_000L * 7 + 400)); assertTrue(!StarDust.plays(60_000L * 7 + 5_000))
    }
    @Test fun `the time is whole again at the end and never fully dark`() {
        assertEquals(1f, StarDust.newAlpha(1f), 0f); assertEquals(0f, StarDust.light(1f), 1e-4f); assertEquals(1f, StarDust.oldAlpha(0f), 0f)
        for (k in 0..100) { val p = k / 100f; assertTrue("$p", maxOf(StarDust.oldAlpha(p), StarDust.newAlpha(p), StarDust.light(p)) > 0.45f) }
    }
}
