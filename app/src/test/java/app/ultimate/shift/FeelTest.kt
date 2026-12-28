package app.ultimate.shift

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/** Made-up pockets: legs that swing, wheels that rattle, and a phone that lies in there any way it likes. */
class FeelTest {
    private class Body(seed: Int, tilt: Double = 0.4) { val r = Random(seed); val a = tilt; val b = r.nextDouble() * 6; var t = 0.0; val legs = 0.9 + r.nextDouble() * 0.2
        fun do_(s: Double, steps: Double, up: Double, side: Double, rattle: Double, turn: Double = 0.0): List<Motion> = List((s * Feel.RATE).toInt()) { t += 1.0 / Feel.RATE; val g = { (r.nextDouble() + r.nextDouble() + r.nextDouble() - 1.5) * 1.4 }; val p = 2 * PI * steps * legs * t
            val u = 9.81 + up * (sin(p) + 0.3 * sin(2 * p + 1)) + rattle * g() + 0.03 * g(); val h = side * sin(p / 2) + rattle * 0.5 * g() + 0.03 * g(); val w = turn * PI / 180 + 0.25 * side / 3 * sin(p / 2) + 0.02 * g()
            // Turned any way in the pocket.
            fun v(x: Double, y: Double, z: Double): Triple<Float, Float, Float> { val y1 = y * cos(a) - z * sin(a); val z1 = y * sin(a) + z * cos(a); return Triple((x * cos(b) - y1 * sin(b)).toFloat(), (x * sin(b) + y1 * cos(b)).toFloat(), z1.toFloat()) }
            val (ax, ay, az) = v(h, u, 0.0); val (gx, gy, gz) = v(0.0, w, 0.0); Motion(ax, ay, az, gx, gy, gz) }
        fun walk(s: Double, turn: Double = 0.0) = do_(s, 1.85, 2.4, 1.6, 0.05, turn)
        fun push(s: Double, turn: Double = 0.0) = do_(s, 1.45, 1.3, 0.8, 0.9, turn)
        fun stand(s: Double) = do_(s, 0.4, 0.04, 0.05, 0.01)
        fun sweep(s: Double) = do_(s, 0.8, 0.5, 1.5, 0.12, 0.0)
        fun drive(s: Double) = do_(s, 0.1, 0.0, 0.3, 0.25) }
    private fun lessons(b: Body) = mapOf("Walking" to Feel.looks(0, b.walk(60.0)), "Pushing carts" to Feel.looks(0, b.push(60.0)), "Standing" to Feel.looks(0, b.stand(60.0)), "Sweeping" to Feel.looks(0, b.sweep(60.0)))

    @Test fun itCountsTheRuns() { for (seed in 1..6) { val b = Body(seed); val mind = Feel.mind(lessons(b))!!; val c = Body(seed + 50, tilt = 1.3); val day = ArrayList<Motion>(); repeat(5) { day += c.walk(40.0); day += c.stand(12.0); day += c.push(50.0); if (it == 2) { day += c.stand(10.0); day += c.push(30.0) }; day += c.stand(15.0) }
        val story = Feel.story(Feel.looks(1_000_000, day), mind); assertEquals("$seed $story", 5, Feel.runs(story, "Pushing carts").size); val push = story.filter { it.what == "Pushing carts" }.sumOf { it.seconds }; assertTrue("$push", push in 255..310) } }
    /** The way the phone lies in the pocket changes nothing. */
    @Test fun anyWayUp() { val b = Body(1); val mind = Feel.mind(lessons(b))!!; for (tilt in listOf(0.0, 0.8, 1.6, 2.4, 3.1)) assertEquals("$tilt", listOf("Pushing carts"), Feel.story(Feel.looks(0, Body(9, tilt).push(40.0)), mind).map { it.what }) }
    @Test fun somethingNewIsUnknown() { val b = Body(3); val l = lessons(b); val mind = Feel.mind(l - "Sweeping" - "Standing")!!; val s = Feel.story(Feel.looks(0, Body(4).stand(60.0)), mind); assertNull("$s", s.maxByOrNull { it.seconds }!!.what); assertTrue(Feel.runs(s, "Pushing carts").isEmpty()) }
    @Test fun theExamIsHonest() { val b = Body(5); val good = Feel.exam(lessons(b)); assertTrue("$good", good.values.all { it > 0.85 }); val same = Feel.exam(mapOf("One" to Feel.looks(0, b.walk(60.0)), "Two" to Feel.looks(0, b.walk(60.0)))); assertTrue("$same", same.values.average() < 0.8) }
    @Test fun tooShortTeachesNothing() { assertNull(Feel.mind(mapOf("Walking" to Feel.looks(0, Body(1).walk(12.0))))) }
    @Test fun aHoleSplitsTheStory() { val b = Body(6); val mind = Feel.mind(lessons(b))!!; val s = Feel.story(Feel.looks(0, b.push(40.0)) + Feel.looks(600_000, b.push(40.0)), mind); assertEquals(2, Feel.runs(s, "Pushing carts").size); assertTrue(s.none { it.seconds > 60 }) }
    /** Round a square lot and back to where it began. */
    @Test fun aSquareComesBack() { val b = Body(7); val m = ArrayList<Motion>(); repeat(4) { m += b.walk(28.0); m += b.walk(2.0, turn = 45.0) }; val p = Path.of(Feel.looks(0, m)); val end = p.last(); val far = p.maxOf { hypot(it.x, it.y) }; assertTrue("$far", far in 35.0..75.0); assertTrue("${hypot(end.x, end.y)} of $far", hypot(end.x, end.y) < far * 0.35); assertTrue(abs(Feel.looks(0, m).sumOf { it.turned } / 2 - 360) < 50) }
}
