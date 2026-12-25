package app.ultimate

import app.ultimate.orb.Ball
import app.ultimate.orb.Facing
import app.ultimate.orb.Feel
import app.ultimate.orb.Turned
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** It keeps looking at you, whichever way the phone turns. */
class GazeTest {
    /** Turned [deg] about an axis. */
    private fun q(x: Float, y: Float, z: Float, deg: Float): FloatArray { val h = Math.toRadians(deg / 2.0).toFloat(); return floatArrayOf(x * sin(h), y * sin(h), z * sin(h), cos(h)) }
    /** First [a], then in the phone's own axes [b]. */
    private fun then(a: FloatArray, b: FloatArray) = floatArrayOf(a[3] * b[0] + a[0] * b[3] + a[1] * b[2] - a[2] * b[1], a[3] * b[1] - a[0] * b[2] + a[1] * b[3] + a[2] * b[0], a[3] * b[2] + a[0] * b[1] - a[1] * b[0] + a[2] * b[3], a[3] * b[3] - a[0] * b[0] - a[1] * b[1] - a[2] * b[2])
    private val flat = floatArrayOf(0f, 0f, 0f, 1f)
    /** Held towards you, as one does. */
    private val upright = q(1f, 0f, 0f, 55f)

    @Test fun itLooksTheOtherWayFromWhereThePhoneTips() {
        for (start in listOf(flat, upright, q(1f, 0f, 0f, 90f))) for (deg in listOf(8f, 20f, 45f)) {
            fun whole(x: Float, y: Float, d: Float) = Facing().run { step(start, 0.02f); step(then(start, q(x, y, 0f, d)), 0.02f) }
            fun at(x: Float, y: Float, d: Float) = whole(x, y, d) - Facing().step(start, 0.02f)
            // The right edge goes away from you: you are to the left of it now.
            assertTrue(at(0f, 1f, deg).x < -0.1f); assertTrue(at(0f, 1f, -deg).x > 0.1f); if (start !== flat) assertEquals(0f, at(0f, 1f, deg).y, 0.01f)
            // The top edge goes away: you are below. Down is down once it is on the screen.
            val low = at(1f, 0f, -deg); assertTrue(low.y < -0.05f); assertTrue(Feel.across(low.x, low.y, 0).second > 0.05f)
            for ((x, y) in listOf(0f to 1f, 1f to 0f, 0.7f to 0.7f)) assertTrue(whole(x, y, 170f).let { hypot(it.x, it.y) } <= 1.001f)
        }
        val more = listOf(5f, 10f, 20f, 40f).map { d -> Facing().run { step(upright, 0.02f); abs(step(then(upright, q(0f, 1f, 0f, d)), 0.02f).x) } }; assertTrue("$more", more.zipWithNext().all { (a, b) -> b > a })
    }

    @Test fun turnedFlatLikeADialItStillLooksAtYou() { assertEquals(0f, Facing().run { step(upright, 0.02f); step(then(upright, q(0f, 0f, 1f, 80f)), 0.02f) }.getDistance(), 0.01f) }

    @Test fun heldTiltedItKeepsLookingAndComesRoundInTheEnd() {
        val f = Facing(); f.step(upright, 0.02f); val t = then(upright, q(0f, 1f, 0f, 25f)); val first = abs(f.step(t, 0.02f).x)
        var now = 0f; repeat(150) { now = abs(f.step(t, 0.02f).x) }; assertTrue("three seconds on, still at you: $first $now", now > first * 0.6f)
        repeat(2_500) { now = abs(f.step(t, 0.02f).x) }; assertTrue("in the end that is in front: $now", now < 0.03f)
    }

    /** Picked up lying back and then held up in front of you: it looks at you again, and not over your head. */
    @Test fun heldUpItDoesntStareAtTheCeiling() {
        val f = Facing(); val back = q(1f, 0f, 0f, 15f); val lying = f.step(back, 0.02f); assertTrue("you are below the middle: ${lying.y}", lying.y in -0.9f..-0.3f)
        val up = q(1f, 0f, 0f, 60f); var now = f.step(up, 0.02f); assertTrue("not all the way up: ${now.y}", now.y < 0.85f); repeat(100) { now = f.step(up, 0.02f) }; assertTrue("two seconds on: ${now.y}", now.y < 0.3f)
        // On its side, below is where the bottom of the screen is then.
        assertTrue(Facing().step(flat, 0.02f, -1f, 0f).x < -0.3f); assertEquals(0f, Facing().step(upright, 0.02f).getDistance(), 0.001f)
    }

    @Test fun aTremblingHandDrawsNothing() {
        val f = Facing(); val m = Turned(); f.step(upright, 0.02f); var drew = 0
        repeat(1_000) { val a = f.step(then(upright, q(0.6f, 0.8f, 0f, 0.5f * sin(it * 1.1f))), 0.02f); if (m.step(a.x, -a.y, 0.02f)) drew++ }; assertEquals(0, drew)
        // A real tilt: the eyes are there first, the head follows, and then it is still again.
        assertTrue(m.step(0.6f, 0f, 0.02f)); assertTrue(m.eyeX > m.headX); var n = 0; while (m.step(0.6f, 0f, 0.02f)) assertTrue(++n < 60); assertEquals(0.6f, m.headX, 0.02f); assertFalse(m.step(0.6f, 0f, 0.02f))
    }

    @Test fun itsFaceStaysOnTheBall() {
        for (x in listOf(-0.4f, 0f, 0.4f)) for (y in listOf(-0.2f, 0.3f)) { assertEquals(x, Ball.at(x, y, 0f, 0f).x, 0.001f); assertEquals(1f, Ball.at(x, y, 0f, 0f).wide, 0.001f)
            for (k in 0..15) { val a = k / 15f * 6.2832f; val s = Ball.at(x, y, 0.8f * cos(a), 0.8f * sin(a)); assertTrue("$x $y $k ${s.x} ${s.y}", hypot(s.x, s.y) < 1.001f) } }
        val s = Ball.at(0.33f, 0f, 0.7f, 0f); val o = Ball.at(-0.33f, 0f, 0.7f, 0f); assertTrue("the far eye gets narrow, the near one not", s.wide < o.wide && s.x > 0.8f)
    }
}
