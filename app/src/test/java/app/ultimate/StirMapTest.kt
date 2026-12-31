package app.ultimate

import app.ultimate.stir.StirMap
import app.ultimate.stir.StirMap.Spot
import java.util.Random
import kotlin.math.exp
import kotlin.math.hypot
import org.junit.Assert.*
import org.junit.Test

class StirMapTest {
    private val corners = mapOf("a" to Spot(0.05f, 0.05f), "b" to Spot(0.95f, 0.08f), "c" to Spot(0.92f, 0.95f), "d" to Spot(0.06f, 0.9f))
    /** A made-up body: lines near it waver, a bit unevenly, and quiet ones waver a little too. */
    private fun levels(p: Map<String, Spot>, x: Float, y: Float, r: Random): Map<String, Float> { val k = p.keys.toList(); return k.indices.flatMap { i -> (i + 1 until k.size).map { j -> val a = p.getValue(k[i]); val b = p.getValue(k[j]); val e = hypot(x - a.x, y - a.y) + hypot(x - b.x, y - b.y) - hypot(a.x - b.x, a.y - b.y)
        StirMap.key(k[i], k[j]) to (2.4f * exp(-e / 0.07f) * (0.6f + r.nextFloat() * 0.8f) + r.nextFloat() * 0.35f) } }.toMap() }
    @Test fun itFindsAboutWhere() { val m = StirMap(corners); val r = Random(2); val off = ArrayList<Float>(); var none = 0; repeat(300) { val x = 0.12f + r.nextFloat() * 0.76f; val y = 0.12f + r.nextFloat() * 0.76f; val at = m.look(levels(corners, x, y, r)).at; if (at == null) none++ else off += hypot(at.x - x, at.y - y) }
        off.sort(); println("four phones: middle error ${off[off.size / 2]} of the room, 80% within ${off[off.size * 8 / 10]}, no answer $none of 300"); assertTrue(off[off.size / 2] < 0.2f) }
    @Test fun aQuietRoomHasNoPlace() { val l = StirMap(corners).look(mapOf("a|b" to 0.3f, "c|d" to 0.8f)); assertNull(l.at); assertTrue(l.heat.all { it == 0f }) }
    @Test fun oneLineIsNoPlace() { val two = mapOf("a" to Spot(0.1f, 0.5f), "b" to Spot(0.9f, 0.5f)); val l = StirMap(two).look(mapOf("a|b" to 2f)); assertNull(l.at); assertEquals(1f, l.heat.max(), 0.01f); assertEquals(StirMap.key("b", "a"), "a|b") }
}
