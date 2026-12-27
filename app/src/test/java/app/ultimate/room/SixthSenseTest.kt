package app.ultimate.room

import app.ultimate.find.FindWire
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Being led to a thing: directions, the way round furniture, the ping, and remembering where things were. All made up, no real rooms. */
class SixthSenseTest {
    /** A phone at [at], turned [yaw] degrees to the right of -z and tilted [pitch] down. */
    private fun view(at: P3, yaw: Double, pitch: Double = 0.0): FloatArray {
        val y = Math.toRadians(yaw); val p = Math.toRadians(pitch); val cy = cos(y); val sy = sin(y); val cp = cos(p); val sp = sin(p)
        val fwd = doubleArrayOf(sy * cp, -sp, -cy * cp); val right = doubleArrayOf(cy, 0.0, sy)
        val up = doubleArrayOf(right[1] * fwd[2] - right[2] * fwd[1], right[2] * fwd[0] - right[0] * fwd[2], right[0] * fwd[1] - right[1] * fwd[0])
        val m = FloatArray(16); m[15] = 1f; val t = doubleArrayOf(at.x.toDouble(), at.y.toDouble(), at.z.toDouble())
        for (c in 0..2) { m[c * 4] = right[c].toFloat(); m[c * 4 + 1] = up[c].toFloat(); m[c * 4 + 2] = -fwd[c].toFloat() }
        m[12] = -(0..2).sumOf { right[it] * t[it] }.toFloat(); m[13] = -(0..2).sumOf { up[it] * t[it] }.toFloat(); m[14] = (0..2).sumOf { fwd[it] * t[it] }.toFloat()
        return m
    }

    @Test fun itKnowsWhichWay() {
        val me = P3(1f, 1.4f, 2f); val e = Guide.eye(view(me, 37.0, 12.0)); assertEquals(0f, e.dist(me), 0.001f)
        val north = P3(1f, 0.5f, -1f)
        assertEquals(0f, Guide.aim(view(me, 0.0), north).right, 0.5f); assertEquals(3f, Guide.aim(view(me, 0.0), north).away, 0.01f); assertEquals(-0.9f, Guide.aim(view(me, 0.0), north).up, 0.01f)
        assertEquals(-90f, Guide.aim(view(me, 90.0), north).right, 0.5f); assertEquals(90f, Guide.aim(view(me, -90.0), north).right, 0.5f)
        assertEquals("Behind you", Guide.aim(view(me, 180.0), north).words()); assertEquals("To your left", Guide.aim(view(me, 90.0), north).words())
        // Held flat, looking at the floor, the way it points is still the way you face.
        assertEquals(-90f, Guide.aim(view(me, 90.0, 85.0), north).right, 1f); assertEquals(-90f, Guide.aim(view(me, 90.0, -85.0), north).right, 1f)
        assertEquals("About 4 steps", Guide.aim(view(me, 0.0), north).far()); assertEquals("It's right here, down low", Aim(120f, 0.4f, -1.2f).words())
    }

    @Test fun itWalksRoundTheTable() {
        // A table straight across the way, with a gap on its right.
        val table = ArrayList<P3>(); for (x in 0..40) for (y in 4..14) table += P3(-1.5f + x * 0.05f, y * 0.05f, -2f); val floor = Floor(table + table, 0f)
        val way = floor.way(P3(0f, 1.4f, 0f), P3(0f, 0.7f, -4f)); assertTrue(way.isNotEmpty())
        assertTrue("goes round it on the right: ${way.maxOf { it.x }}", way.maxOf { it.x } > 0.6f); assertTrue(way.none { abs(it.z + 2f) < 0.1f && it.x < 0.6f })
        assertTrue(way.last().let { it.dist(P3(0f, 0f, -4f)) } < 1.1f)
        val next = Guide.next(way, P3(0f, 1.4f, 0f), P3(0f, 0.7f, -4f)); assertTrue(next.dist(P3(0f, 0f, 0f)) in 0.8f..1.3f)
        assertEquals(P3(0f, 0.7f, -4f), Guide.next(way, P3(0f, 1.4f, -3.2f), P3(0f, 0.7f, -4f)))
        // Walled in all round: it says nothing about the way rather than leading you through a wall.
        val box = ArrayList<P3>(); for (i in -30..30) for (y in 4..20) { val t = i * 0.05f; box += P3(t, y * 0.05f, -1.5f); box += P3(t, y * 0.05f, 1.5f); box += P3(-1.5f, y * 0.05f, t); box += P3(1.5f, y * 0.05f, t) }
        assertTrue(Floor(box + box, 0f).way(P3(0f, 1.4f, 0f), P3(0f, 0.7f, -5f)).isEmpty())
    }

    @Test fun thePingComesFromThere() {
        val left = Ping.render(Aim(-80f, 2f, 0f)); val right = Ping.render(Aim(80f, 2f, 0f)); val front = Ping.render(Aim(0f, 2f, 0f))
        assertTrue(Ping.loud(left, 0) > 1.5f * Ping.loud(left, 1)); assertTrue(Ping.loud(right, 1) > 1.5f * Ping.loud(right, 0)); assertEquals(Ping.loud(front, 0), Ping.loud(front, 1), 1f)
        assertTrue("the near ear hears it first", first(left, 0) < first(left, 1)); assertTrue(front.maxOf { abs(it.toInt()) } in 3_000..32_000)
        assertTrue(Ping.loud(Ping.render(Aim(170f, 2f, 0f)), 0) < Ping.loud(front, 0)); assertTrue(Ping.every(0.5f) < Ping.every(4f))
    }
    private fun first(s: ShortArray, ear: Int) = (ear until s.size step 2).first { abs(s[it].toInt()) > 60 }

    @Test fun wallsAnswer() {
        val room = RoomStats(0f, 2.5f, 0f, null, null, 10f, 1, Confidence.HIGH, walls = listOf(WallSeg(0, 3f, -2f, 2f), WallSeg(1, -4f, -2f, 2f)))
        val b = Ping.bounces(P3(0f, 1.4f, 0f), P3(0f, 1f, -2f), room) { Guide.aim(view(P3(0f, 1.4f, 0f), 0.0), it).right }
        assertEquals(2, b.size); assertTrue("the wall on the right answers from the right", b[0].right > 45f); assertEquals(0f, b[1].right, 1f); assertEquals(4f, b[1].extra, 0.05f)
        assertFalse(Ping.render(Aim(0f, 2f, 0f), b).contentEquals(Ping.render(Aim(0f, 2f, 0f))))
    }

    private var n = 0; private val id = { "n${n++}" }
    private val bed = RoomObject("bed", P3(0f, 0.5f, 0f), 9, 0.9f, "bed", 1, 1); private val couch = RoomObject("couch", P3(4f, 0.5f, 0f), 9, 0.9f, "couch", 1, 1)

    @Test fun itNoticesWhatMoved() {
        val bag = RoomObject("backpack", P3(0.9f, 0.2f, 0.3f), 5, 0.8f, "bag", 1, 1)
        val now = ObjectIdentity.merge(listOf(bed, couch, bag), listOf(bed.copy(id = ""), couch.copy(id = ""), RoomObject("backpack", P3(3.4f, 0.2f, 0.5f), 4, 0.8f)), 50L, { true }, id)
        val b = now.single { it.label == "backpack" }; assertEquals("bag", b.id); assertEquals("here", b.state); assertEquals("bed", b.was.single().by)
        assertEquals(listOf("Backpack moved. It was by the bed"), WhereIs.moves(now, 50L)); assertEquals("Before that it was by the bed", WhereIs.habit(b))
        // Two of them: which one moved is anyone's guess, so it doesn't.
        val two = ObjectIdentity.merge(listOf(bag, bag.copy(id = "c", at = P3(0.9f, 0.2f, 2.5f))), listOf(RoomObject("backpack", P3(3.4f, 0.2f, 0.5f), 4, 0.8f)), 50L, { true }, id)
        assertTrue(two.all { it.was.isEmpty() }); assertEquals(3, two.size)
        // The scan never looked where it was: that one may still be there.
        assertEquals(2, ObjectIdentity.merge(listOf(bag), listOf(RoomObject("backpack", P3(3.4f, 0.2f, 0.5f), 4, 0.8f)), 50L, { false }, id).size)
    }

    @Test fun whatYouNameStaysUntilYouSayOtherwise() {
        var all = ObjectIdentity.pin(listOf(bed, couch), "Car keys", P3(0.6f, 0.6f, 0f), 10L, id); val keys = all.single { it.pin }
        repeat(3) { all = ObjectIdentity.merge(all, listOf(bed.copy(id = ""), couch.copy(id = "")), 20L + it, { true }, id) }
        assertEquals("a scan can't see keys, so it can't say they're gone", keys.id, all.single { it.pin && it.state == "here" }.id)
        all = ObjectIdentity.pin(all, "car keys", P3(3.7f, 0.6f, 0f), 40L, id); assertEquals(keys.id, all.single { it.pin }.id); assertEquals("bed", all.single { it.pin }.was.single().by)
        val room = SavedRoom("r", "Bedroom", 1L, RoomStats(0f, 2.5f, 0f, null, null, 10f, 1, Confidence.HIGH), all)
        for (q in listOf("where are my keys", "where are my car keys", "find my car keys")) assertEquals(q, listOf("Car keys"), WhereIs.asked(q, listOf("Car keys")))
        assertTrue(WhereIs.asked("where are my shoes", listOf("Car keys")).isEmpty()); assertEquals("In the bedroom, by the couch", WhereIs.place(WhereIs.find(listOf("Car keys"), listOf(room)).single()))
        assertEquals("Car keys", WhereIs.losable(listOf(room)).first().thing.label)
    }

    @Test fun theWatchUnderstands() {
        for (w in FindWire.Way.entries) { assertEquals(w to 4, FindWire.read(FindWire.send(w, 4))); assertTrue(FindWire.buzz(w).size % 2 == 0) }
        assertNull(FindWire.read("find:Up:3")); assertNull(FindWire.read("wave:back")); assertEquals(5, FindWire.Way.entries.map { FindWire.buzz(it).toList() }.distinct().size)
    }
}
