package app.ultimate.room

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WhereIsTest {
    private val stats = RoomStats(0f, 2.5f, 0f, Span(0f, 4f, true), Span(0f, 3f, true), 8f, 9_000, Confidence.HIGH)
    private fun o(label: String, x: Float, y: Float, z: Float, at: Long = 100, state: String = "here", id: String = label) = RoomObject(label, P3(x, y, z), 9, 0.8f, id, 1, at, state)
    private val bedroom = SavedRoom("r1", "Bedroom", 1, stats, listOf(o("bed", 1f, 0.4f, 1f), o("backpack", 2.1f, 0.2f, 1.4f, 500), o("chair", 2.2f, 0.4f, 1.4f)))
    private val office = SavedRoom("r2", "Sam's office", 1, stats, listOf(o("couch", 0.5f, 0.4f, 0.5f), o("backpack", 3.5f, 1.6f, 2.8f, 900, "missing", "b2"), o("laptop", 3.4f, 0.8f, 0.4f, 300)))

    @Test fun itKnowsWhenItIsAskedForSomething() {
        for (t in listOf("where's my backpack", "Where is my backpack?", "where did I leave my backpack", "find my back pack", "I lost my backpack", "have you seen my backpack")) assertEquals(t, listOf("backpack"), WhereIs.asked(t))
        assertEquals(listOf("remote"), WhereIs.asked("where's the TV remote")); assertEquals(listOf("couch"), WhereIs.asked("where is the sofa")); assertEquals(setOf("backpack", "handbag"), WhereIs.asked("where is my bag").toSet())
        for (t in listOf("where is my resume", "where is my book club file", "backpack", "where did I park", "where are my earbuds", "where is my phone", "is my backpack red", "find a laptop repair shop")) assertTrue(t, WhereIs.asked(t).isEmpty())
    }

    @Test fun itSaysWhereAndByWhat() {
        val f = WhereIs.find(listOf("backpack"), listOf(office, bedroom)); assertEquals(listOf("backpack", "b2"), f.map { it.thing.id }); assertEquals("still there beats a newer one that is gone", "In the bedroom, by the bed, near the floor", WhereIs.place(f[0]))
        assertEquals("In Sam's office, up high", WhereIs.place(f[1])); assertEquals("In Sam's office", WhereIs.place(WhereIs.find(listOf("laptop"), listOf(office)).single())); assertTrue(WhereIs.find(listOf("remote"), listOf(office, bedroom)).isEmpty())
    }

    @Test fun onlyWhatCanBeLostIsOffered() { val l = WhereIs.losable(listOf(office, bedroom)); assertEquals(listOf("backpack" to "r1", "laptop" to "r2"), l.map { it.thing.label to it.room.id }) }

    @Test fun aLinkLeadsBack() { val s = WhereIs.find(listOf("laptop"), listOf(office)).single(); assertEquals("r2" to "laptop", WhereIs.unlink(WhereIs.link(s))); assertNull(WhereIs.unlink("Notification")); assertNull(WhereIs.unlink(null)) }

    /** The room drawn from outside: every point is kept, sorted by height, and turned about the middle. */
    @Test fun theCloudKeepsEveryPoint() {
        val p = List(1_000) { P3((it % 40) / 10f, (it % 25) / 10f, (it % 30) / 10f) }; val c = CloudShape(p, stats); assertEquals(1_000, c.count); assertEquals(1_000, c.starts.last()); assertTrue(c.starts.toList().zipWithNext().all { (a, b) -> a <= b })
        for (i in c.starts[0] until c.starts[1]) assertTrue(c.xyz[i * 3 + 1] < 2.5f / CloudShape.BANDS + 0.001f); assertEquals(2f, c.centre.x, 0.11f); assertEquals(0, CloudShape(emptyList(), stats).count)
    }
}
