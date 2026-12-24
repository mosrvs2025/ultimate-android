package app.ultimate

import app.ultimate.orb.Body
import app.ultimate.orb.Feel
import app.ultimate.orb.Felt
import app.ultimate.orb.Room
import app.ultimate.orb.Spin
import app.ultimate.orb.Wall
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class FeelTest {
    private val ms = 1_000_000L
    /** [n] readings, 50 a second, of an upright phone sped up by [a] across its screen. */
    private fun run(f: Feel, n: Int, from: Int = 0, gx: Float = 0f, gy: Float = 9.8f, gz: Float = 0f, a: (Float) -> Triple<Float, Float, Float>) = (from until from + n).flatMap { val (x, y, z) = a((it - from) / 50f); f.step(x, y, z, gx, gy, gz, (it + 1) * 20 * ms) }

    @Test fun everydayMovesDoNothing() {
        assertTrue("walking", run(Feel(), 500) { t -> Triple(3f * sin(2 * PI.toFloat() * 2 * t), 4f * sin(2 * PI.toFloat() * 2 * t), 2f) }.isEmpty())
        assertTrue("running", run(Feel(), 500) { t -> Triple(4f, 12f * sin(2 * PI.toFloat() * 2.7f * t), 0f) }.isEmpty())
        assertTrue("a knock on the table", run(Feel(), 50) { t -> if (abs(t - 0.4f) < 0.005f) Triple(35f, 0f, 60f) else Triple(0f, 0f, 0f) }.isEmpty())
        assertTrue("put down flat", run(Feel(), 200, gy = 0f, gz = 9.8f) { Triple(0f, 0f, 0f) }.isEmpty())
    }

    /** Jerked by [a] for a tenth of a second and stopped as hard: how hard it hits, in the end. */
    private fun jerk(a: Float): Pair<Float, Wall> {
        val f = Feel(); val b = Body(500f, 1_000f, 3f); val r = Room(18f, 90f, 900f, 2_200f); var most = 0f; var at = Wall.Floor; var up = false; var t = 0
        while (t < 200) { val x = if (t in 5 until 10) a else if (t in 10 until 15) -a else 0f
            f.step(x, 0f, 0f, 0f, 9.8f, 0f, (t + 1) * 20 * ms).forEach { if (it is Felt.Jolt && !up) { up = true; b.throwIt(it.vx * 3, it.vy * 3) } }
            if (up) repeat(2) { b.push(f.pushX, f.pushY, 0.01f); b.fly(r, 0.01f); if (b.knock > most) { most = b.knock; at = b.wall }; assertTrue(b.x in 18f..900f && b.y in 90f..2_200f) }; t++ }
        return most to at
    }
    @Test fun aHardJerkSplatsAndASofterOneBounces() {
        assertEquals(0f, jerk(8f).first, 0f)
        val soft = jerk(16f).first; assertTrue("$soft", soft > 300 && soft < Body.SPLAT)
        val (hard, wall) = jerk(35f); assertTrue("$hard", hard > Body.SPLAT); assertTrue(wall.side)
        val f = Feel(); val j = run(f, 6) { Triple(30f, 0f, 0f) }.filterIsInstance<Felt.Jolt>().single(); assertTrue("the other way", j.vx < -1_000 && j.vy == 0f)
    }

    @Test fun fallingFloatsAndLandingEndsIt() {
        val f = Feel(); assertEquals(listOf(Felt.Falling), run(f, 15) { Triple(0f, 9.8f, 0f) }); assertTrue(f.falling); assertTrue(run(f, 3, 15) { Triple(0f, -30f, 0f) }.contains(Felt.Landed)); assertFalse(f.falling)
        val b = Body(300f, 900f, 3f); b.throwIt(0f, -600f); repeat(60) { assertFalse(b.fly(Room(0f, 0f, 900f, 2_000f), 1 / 60f, weight = 0f)) }; assertTrue(b.y < 900f)
    }

    @Test fun itFallsTowardsTheRealFloor() {
        val f = Feel(); assertTrue(run(f, 60, gy = -9.8f) { Triple(0f, 0f, 0f) }.isEmpty()); assertEquals(listOf(Felt.Lean(Wall.Ceiling)), run(f, 60, 60, gy = -9.8f) { Triple(0f, 0f, 0f) }); f.turned(); assertEquals(Wall.Floor, f.down)
        val r = Room(10f, 50f, 900f, 2_000f)
        for (w in Wall.entries) { val b = Body(400f, 900f, 3f); b.throwIt(500f, 700f); val s = Spin(); var n = 0; while (!b.fly(r, 1 / 60f, w)) { s.upright(1 / 60f, w); assertTrue("$w never settles", ++n < 600) }; repeat(120) { s.upright(1 / 60f, w) }
            assertEquals("$w", when (w) { Wall.Left -> r.left; Wall.Right -> r.right; Wall.Ceiling -> r.top; Wall.Floor -> r.bottom }, if (w.side) b.x else b.y, 1f); assertEquals(Spin.feet(w), s.angle, 1f) }
    }

    @Test fun theSameSpotOnTheGlassAfterTurning() {
        // Top left of an upright phone is bottom left once its top points left, and four quarters is where it was.
        assertEquals(0f to 1_000f, Feel.moved(0f, 0f, 1_000f, 2_000f, 1)); assertEquals(2_000f to 0f, Feel.moved(0f, 0f, 1_000f, 2_000f, 3).let { it }); assertEquals(120f to 340f, Feel.moved(120f, 340f, 1_000f, 2_000f, 4))
        val once = Feel.moved(120f, 340f, 1_000f, 2_000f, 1); assertEquals(120f to 340f, Feel.moved(once.first, once.second, 2_000f, 1_000f, -1))
        // Pushed towards its own top, a phone whose top points left goes left.
        assertEquals(0f to -1f, Feel.across(0f, 1f, 0)); assertEquals(-1f, Feel.across(0f, 1f, 1).first, 0f); assertEquals(1f, Feel.across(0f, 1f, 3).first, 0f)
        assertTrue(abs(Spin.hang(1, 0f) + 90f) < 1f && abs(Spin.hang(3, 0f) - 90f) < 1f && abs(Spin.hang(-1, 0f) - 90f) < 1f)
    }

    /** Side to side at [hz], [cm] each way. */
    private fun waves(hz: Double, cm: Double, up: Double = 0.0, secs: Double = 3.0): Boolean {
        val w = app.ultimate.orb.Waver(); val a = cm / 100 * (2 * Math.PI * hz).let { it * it }; var hit = false
        for (i in 1..(secs * 60).toInt()) { val t = i / 60.0; val s = Math.sin(2 * Math.PI * hz * t); if (w.step((a * s).toFloat(), (up * s).toFloat(), (t * 1e9).toLong())) hit = true }
        return hit
    }
    @Test fun aSmallWaveIsAWaveAndWalkingAndDrivingAreNot() {
        org.junit.Assert.assertTrue(waves(2.5, 3.0)); org.junit.Assert.assertTrue(waves(4.0, 1.5))
        org.junit.Assert.assertFalse("a step", waves(0.9, 12.0)); org.junit.Assert.assertFalse("up and down", waves(2.5, 3.0, up = 12.0)); org.junit.Assert.assertFalse("a rough road", waves(12.0, 0.2)); org.junit.Assert.assertFalse("once", waves(3.0, 3.0, secs = 0.4)); org.junit.Assert.assertFalse("held", waves(3.0, 0.2))
    }
}
