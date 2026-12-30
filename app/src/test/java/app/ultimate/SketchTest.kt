package app.ultimate

import app.ultimate.strings.*
import java.util.Random
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.*
import org.junit.Test

class SketchTest {
    /** Draws [s] the way a hand does: turned and squashed a bit, shaking, begun late or run past the end, seen 30 times a second. */
    private fun messy(s: Shape, r: Random): List<Spot> { val c = Spot(0.35f, 0.5f); val size = 0.12f + r.nextFloat() * 0.16f; val t = (r.nextFloat() - 0.5f) * 0.4f; val sx = 0.85f + r.nextFloat() * 0.3f; val sy = 0.85f + r.nextFloat() * 0.3f; val neat = Sketch.example(s, c, size)
        val closed = s == Shape.Drum || s == Shape.Keys || s == Shape.Bell; val n = 22 + r.nextInt(30); val way = if (closed) { val over = (r.nextFloat() - 0.6f) * 0.12f; Sketch.even(neat + neat.drop(1), 400).let { it.take((200 * (1 + over)).toInt()) } } else neat; val pts = Sketch.even(way, n).let { if (r.nextBoolean()) it.reversed() else it }; var dx = 0f; var dy = 0f
        return pts.map { p -> dx = dx * 0.7f + (r.nextGaussian() * 0.0025).toFloat(); dy = dy * 0.7f + (r.nextGaussian() * 0.0025).toFloat(); val x = (p.x - c.x) * sx; val y = (p.y - c.y) * sy; Spot(c.x + x * cos(t) - y * sin(t) + dx, c.y + x * sin(t) + y * cos(t) + dy) } }

    @Test fun shakyDrawingsAreUnderstood() { val r = Random(7); val report = StringBuilder(); var worst = 1f
        for (s in Shape.entries) { val got = List(300) { Sketch.read(messy(s, r))?.shape }; val right = got.count { it == s } / 300f; worst = minOf(worst, right); report.append("$s ${(right * 100).toInt()}% ${got.filter { it != s }.groupingBy { it }.eachCount()}\n") }; println(report); assertTrue(report.toString(), worst >= 0.93f) }
    @Test fun neatOnesAlways() { for (s in Shape.entries) assertEquals(s, Sketch.read(Sketch.example(s, Spot(0.4f, 0.5f), 0.2f))!!.shape) }
    @Test fun aTwitchIsNothing() { assertNull(Sketch.read(listOf(Spot(0.3f, 0.3f), Spot(0.33f, 0.31f), Spot(0.31f, 0.34f)))); assertNull(Sketch.read(listOf(Spot(0.3f, 0.3f)))) }
    @Test fun roundAndRoundIsStillADrum() { val p = List(90) { val t = it * 0.17f; Spot(0.4f + cos(t) * 0.12f, 0.5f + sin(t) * 0.12f) }; assertEquals(Shape.Drum, Sketch.read(p)!!.shape) }
    @Test fun aBoxHasKeysInARow() { val k = AirThing(1, Shape.Keys, Sketch.rect(0.1f, 0.4f, 0.6f, 0.6f)); assertEquals(6, k.keys); assertEquals(0, k.key(Spot(0.12f, 0.5f))); assertEquals(5, k.key(Spot(0.59f, 0.5f))); assertEquals(-1, k.key(Spot(0.7f, 0.5f)))
        val tall = AirThing(2, Shape.Keys, Sketch.rect(0.1f, 0.2f, 0.25f, 0.7f)); assertEquals("low is low", 0, tall.key(Spot(0.2f, 0.69f))); for (i in 0 until k.keys) { val b = k.keyBox(i); assertEquals(i, k.key(Spot((b[0] + b[2]) / 2, (b[1] + b[3]) / 2))) } }
}
