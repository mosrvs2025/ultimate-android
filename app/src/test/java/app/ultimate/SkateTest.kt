package app.ultimate

import app.ultimate.skate.*
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class SkateTest {
    /** A hand holding the phone: turned about its axes for real, so gravity and the gyroscope belong together. [slant] is how it is held. */
    private class Hand(val slant: Float = 0.6f, seed: Int = 1) {
        val g = Grip(); val luck = Random(seed); val did = ArrayList<Flick>(); var jumps = 0
        /** Which way is up, seen from the phone. */ var up = floatArrayOf(0f, sin(slant), cos(slant))
        private fun shake(a: Float) = (luck.nextFloat() - 0.5f) * 2 * a
        fun turn(wx: Float, wy: Float, wz: Float, dt: Float = 0.005f) {
            // The phone turns by w, so what stands still turns the other way for it.
            val (x, y, z) = up; val n = floatArrayOf(x + (y * wz - z * wy) * dt, y + (z * wx - x * wz) * dt, z + (x * wy - y * wx) * dt); val l = kotlin.math.sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]); up = floatArrayOf(n[0] / l, n[1] / l, n[2] / l)
            g.gravity(up[0] * 9.81f + shake(0.15f), up[1] * 9.81f + shake(0.15f), up[2] * 9.81f + shake(0.15f)); g.turn(wx + shake(0.15f), wy + shake(0.15f), wz + shake(0.15f), dt)?.let { did += it }
        }
        fun hold(s: Float) = repeat((s / 0.005f).toInt()) { turn(0f, 0f, 0f) }
        /** There and back: [far] radians about one axis, quickly, and home again at half the speed. */
        fun flick(axis: Int, far: Float, s: Float = 0.12f) { fun go(a: Float, t: Float) { val n = (t / 0.005f).toInt(); for (i in 0 until n) { val w = a / t * (PI / 2).toFloat() * sin((i + 0.5f) / n * PI).toFloat(); turn(if (axis == 0) w else w * 0.1f, if (axis == 1) w else w * 0.12f, if (axis == 2) w else w * 0.1f) } }; go(far, s); hold(0.04f); go(-far, s * 2) }
    }
    private fun hand(slant: Float = 0.6f, seed: Int = 1) = Hand(slant, seed).apply { hold(0.3f); assertTrue(g.ready) }

    @Test fun howeverItIsHeldIsLevel() { for (s in listOf(0f, 0.6f, 1.4f)) { val h = hand(s); h.hold(0.3f); assertEquals(0f, h.g.lean, 0.05f); assertEquals(0f, h.g.nose, 0.05f) } }
    @Test fun leaningIsNotAFlick() { val h = hand(0f); repeat(200) { h.turn(0f, 0.5f, 0f) }; assertEquals(0.5f, h.g.lean, 0.06f); assertTrue(h.did.isEmpty()); repeat(100) { h.turn(0f, -2.5f, 0f) }; assertTrue(h.g.lean < -0.5f); assertTrue("steering quickly is still steering", h.did.isEmpty()) }
    @Test fun topUpIsNoseUp() { val h = hand(0.4f); repeat(100) { h.turn(1f, 0f, 0f) }; assertEquals(0.5f, h.g.nose, 0.06f) }
    @Test fun everyFlickOnceAndNotTheWayBack() {
        val want = mapOf((1 to 1f) to Trick.Heelflip, (1 to -1f) to Trick.Kickflip, (2 to 1f) to Trick.Shuvit, (2 to -1f) to Trick.Shuvit, (0 to 1f) to Trick.Ollie, (0 to -1f) to Trick.FrontFlip)
        for ((k, t) in want) for (seed in 1..12) for (slant in listOf(0.2f, 0.9f)) { val h = hand(slant, seed); repeat(3) { h.flick(k.first, k.second * (0.8f + seed * 0.03f)); h.hold(0.5f) }; assertEquals("$t held $slant, $seed", List(3) { t }, h.did.map { it.trick }) }
    }
    @Test fun aHardFlickIsTwo() { val h = hand(); h.flick(1, -1.6f, 0.1f); assertEquals(2, h.did.single().turns) }
    @Test fun walkingAboutDoesNothing() { val h = hand(); for (i in 0..4000) h.turn(sin(i * 0.06f) * 1.6f, sin(i * 0.045f) * 2f, sin(i * 0.03f) * 1.5f); assertTrue(h.did.isEmpty()) }
    @Test fun aJerkUpJumps() { val g = Grip(); repeat(20) { g.gravity(0f, 0f, 9.8f) }; repeat(40) { g.turn(0f, 0f, 0f, 0.005f) }; assertFalse((1..20).any { g.jerk(0f, 0f, 5f, 0.005f) }); assertEquals(1, (1..20).count { g.jerk(0f, 0f, 14f, 0.005f) }) }

    private fun Ride.go(s: Float, lean: Float = 0f, nose: Float = 0f) { var t = 0f; while (t < s) { step(1 / 60f, lean, nose); t += 1 / 60f } }
    private fun ride(seed: Long = 3) = Ride(seed).apply { start() }

    @Test fun nothingBeforeTheStart() { val r = Ride(1); r.push(); r.jump(); r.go(1f, 0.4f); assertEquals(0f, r.z, 0f); assertEquals(90f, r.left, 0f); assertTrue(r.roll > 0.3f) }
    @Test fun leaningSteers() { val a = ride(); a.go(1f, 0.5f); assertTrue(a.x > 0.5f); val b = ride(); b.go(1f, -0.5f); assertEquals(-a.x, b.x, 0.01f) }
    @Test fun aKickflipGoesRoundAndCounts() { val r = ride(); r.trick(Flick(Trick.Kickflip, 1, -1)); var least = 0f; var high = 0f; repeat(100) { r.step(1 / 60f, 0f, 0f); least = minOf(least, r.roll); high = maxOf(high, r.y) }; assertEquals(-2 * PI.toFloat(), least, 0.1f); assertTrue(high > 1f); assertFalse(r.air); assertEquals(0f, r.roll, 0.05f); r.go(1.2f); assertEquals(150, r.score); assertEquals("Kickflip", r.best) }
    @Test fun twoTricksInOneJumpCountTwice() { val r = ride(); r.trick(Flick(Trick.Kickflip, 1, -1)); r.trick(Flick(Trick.Shuvit, 1, 1)); r.go(2.4f); assertEquals((150 + 120) * 2, r.score) }
    @Test fun beingGreedyFalls() { val r = ride(); repeat(6) { r.trick(Flick(Trick.Kickflip, 1, -1)); r.go(0.12f) }; r.go(1f); assertEquals(Ride.Phase.Down, r.phase); assertEquals(0, r.score); val d = ride(); d.trick(Flick(Trick.Kickflip, 2, -1)); d.go(2.4f); assertEquals("a hard flick still lands", 300, d.score) }
    @Test fun tooLateFalls() { val r = ride(); r.jump(); r.go(0.85f); assertTrue(r.air); r.trick(Flick(Trick.Heelflip, 1, 1)); r.go(0.4f); assertEquals(Ride.Phase.Down, r.phase); assertEquals(0, r.worth); r.go(1.4f); assertEquals(Ride.Phase.Go, r.phase); assertEquals(0, r.score) }
    @Test fun landingCrookedFalls() { val r = ride(); r.jump(); r.go(1.2f, 1.1f); assertEquals(Ride.Phase.Down, r.phase) }
    @Test fun itEnds() { val r = Ride(5, 2f).apply { start() }; r.jump(); r.go(4f); assertEquals(Ride.Phase.Over, r.phase); assertEquals(0f, r.left, 0f); assertEquals("what was landed still counts", 50, r.score); val s = r.score; r.jump(); r.go(1f); assertEquals(s, r.score) }

    /** Rides towards what comes, jumps for the rails, and flips now and then. */
    private fun bot(seed: Long, idle: Boolean = false): Pair<Ride, Map<Beat, Int>> { val r = Ride(seed).apply { start() }; val luck = Random(seed); val all = HashMap<Beat, Int>(); var frames = 0
        while (r.phase != Ride.Phase.Over && frames++ < 60 * 100) {
            val to = r.things.filter { it.kind != Kind.Star && it.z + it.len > r.z && (it.h < 1f) && abs(it.x - r.x) < 5f }.minByOrNull { it.z }
            val lean = if (idle) 0f else to?.let { ((it.x - r.x) * 0.5f - r.head).coerceIn(-0.5f, 0.5f) } ?: 0f
            if (!idle && to != null && !r.air && !r.grinding) { val d = (to.z - r.z) / r.speed; if (to.kind != Kind.Ramp && d in 0.15f..0.5f) r.jump() else if (d > 2.2f && luck.nextInt(40) == 0) r.trick(Flick(Trick.entries.random(luck), 1, 1)); if (r.speed < 7f && luck.nextInt(30) == 0) r.push() }
            r.step(1 / 60f, lean, 0f); while (r.beats.isNotEmpty()) { val b = r.beats.removeFirst(); all[b] = (all[b] ?: 0) + 1 }
            assertTrue(r.x.isFinite() && r.y.isFinite() && r.y >= -0.01f && r.speed in 0f..13f); assertTrue(r.things.size < 160)
        }; assertEquals(Ride.Phase.Over, r.phase); return r to all }
    @Test fun wholeRunsHoldTogether() { val all = (1L..60L).map { bot(it) }; for ((r, b) in all) assertTrue(r.things.any { it.z > r.z + 30 }); val grinds = all.sumOf { it.second[Beat.Grind] ?: 0 } / 60f; val falls = all.sumOf { it.second[Beat.Bail] ?: 0 } / 60f; val score = all.map { it.first.score }.sorted()
        println("per run: grinds $grinds falls $falls stars ${all.sumOf { it.second[Beat.Star] ?: 0 } / 60f} score ${score[6]} ${score[30]} ${score[53]}, idle ${(1L..20L).map { bot(it, true).let { (r, b) -> r.score to (b[Beat.Bail] ?: 0) } }}"); assertTrue(grinds > 3); assertTrue(falls < 6) }
}
