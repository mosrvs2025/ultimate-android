package app.ultimate.left

import app.ultimate.ask.AskRow
import app.ultimate.ask.LeftAnswers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Made-up devices and places. */
class LeftThingsTest {
    private val H = 3_600_000L; private val now = 1_800_000_000_000L
    private val park = Spot(40.0, -75.0, 12, now - 2 * H)
    private val buds = Thing("a", "Galaxy Buds3", ThingKind.Buds); private val watch = Thing("b", "Galaxy Watch Ultra", ThingKind.Watch); private val bose = Thing("c", "Bose QC45", ThingKind.Buds); private val car = Thing("d", "Uconnect", ThingKind.Car)
    private fun gone(t: Thing, at: Long, s: Spot? = park) = LeftThings.left(emptyList(), t, at).let { if (s != null) LeftThings.placed(it, t.address, at, s) else it }.single()

    @Test fun aNewDisconnectionNeverKeepsTheOldPlace() {
        var l = listOf(gone(buds, now - 5 * H)); assertEquals(park, l[0].spot)
        l = LeftThings.connected(l, buds, now - H); assertTrue(l[0].on); assertEquals("where it was before still counts until it lets go again", park, l[0].spot)
        l = LeftThings.left(l, buds, now); assertNull(l[0].spot); assertEquals(now, l[0].leftAt)
        // A place that turns up late, after it connected again or let go again, isn't used.
        assertNull(LeftThings.placed(l, "a", now - 5 * H, park)[0].spot)
        assertEquals(1, LeftThings.placed(LeftThings.connected(l, buds, now + 1), "a", now, park).count { it.spot == null })
    }

    @Test fun aRestartOrBluetoothOffEndsAConnection() {
        val l = LeftThings.connected(emptyList(), watch, now - H)
        assertTrue(LeftThings.settled(l, now - 2 * H, true)[0].on)
        assertFalse(LeftThings.settled(l, now - H / 2, true)[0].on); assertFalse(LeftThings.settled(l, now - 2 * H, false)[0].on)
    }

    @Test fun knowsWhatYouMean() {
        val all = listOf(gone(watch, now - H), gone(buds, now - 2 * H), gone(bose, now - 3 * H), gone(car, now - 4 * H))
        assertEquals(listOf(buds, bose).map { it.address }, LeftThings.find("where are my earbuds", all)!!.map { it.address })
        assertEquals("b", LeftThings.find("Where's my watch?", all)!!.single().address)
        assertEquals("c", LeftThings.find("where are my Bose headphones", all)!!.single().address)
        assertEquals(4, LeftThings.find("where did i leave my things", all)!!.size)
        assertNull("no laptop here", LeftThings.find("where is my laptop", all))
        assertTrue(LeftThings.asked("where are my bose", all)); assertFalse("not a question about it", LeftThings.asked("bose app", all)); assertFalse(LeftThings.asked("where is my galaxy", all))
    }

    @Test fun keysAreNotEarbuds() { assertNull(LeftThings.find("where are my keys", listOf(gone(buds, now)))); assertNull(LeftThings.find("where is my kayak", listOf(gone(buds, now)), listOf("kayak"))); assertFalse(LeftThings.speaksOf("where is my resume")) }

    @Test fun losingOneOfTwoLinksIsNotLeaving() {
        var l = LeftThings.connected(LeftThings.connected(emptyList(), watch, now - H, 1), watch, now, 2)
        assertEquals("connected since the first", now - H, l[0].since)
        l = LeftThings.unlinked(l, "b", 2)!!; assertTrue(l[0].on)
        assertNull("the last one", LeftThings.unlinked(l, "b", 1)); assertNull("Android didn't say which", LeftThings.unlinked(l, "b", 0))
    }

    @Test fun plainQuestionsNeedNoGuess() {
        listOf("Where did I put my earphones?", "where's my watch", "have you seen my watch", "find my galaxy buds").forEach { assertTrue(it, LeftThings.plainly(it)) }
        listOf("find something to watch", "where is my car", "where is my resume", "what is a good watch", "where are my watch photos").forEach { assertFalse(it, LeftThings.plainly(it)) }
    }

    @Test fun kindsFromTheDeviceOrItsName() {
        assertEquals(ThingKind.Car, ThingKind.of(0x0400, 0x0420, "Uconnect")); assertEquals(ThingKind.Watch, ThingKind.of(0x0700, 0x0704, "Galaxy Watch Ultra (1234)"))
        assertEquals(ThingKind.Buds, ThingKind.of(0x0400, 0x0404, "WF-1000XM5")); assertEquals(ThingKind.Buds, ThingKind.of(0, 0, "Galaxy Buds3 Pro")); assertEquals(ThingKind.Speaker, ThingKind.of(0x0400, 0x041C, "Flip 6"))
        assertEquals(ThingKind.Phone, ThingKind.of(0x0200, 0x020C, "Galaxy S21")); assertEquals(ThingKind.Other, ThingKind.of(0x0500, 0x0540, "MX Keys"))
    }

    @Test fun directionsAndDistances() {
        val me = Spot(40.0, -75.0, 10, now)
        assertEquals("north", LeftThings.way(me, me.copy(lat = 40.01))); assertEquals("east", LeftThings.way(me, me.copy(lon = -74.99))); assertEquals("south-west", LeftThings.way(me, Spot(39.99, -75.013, 5, now)))
        assertEquals("350 ft", LeftThings.distance(107.0, true)); assertEquals("1.2 mi", LeftThings.distance(1930.0, true)); assertEquals("80 m", LeftThings.distance(82.0, false)); assertEquals("12 km", LeftThings.distance(12_100.0, false))
        assertTrue(LeftThings.here(me, me.copy(lat = 40.0004))); assertFalse(LeftThings.here(me, me.copy(lat = 40.01)))
    }

    @Test fun savedAndReadBack() {
        val l = listOf(gone(buds, now), LeftThings.connected(emptyList(), watch, now, 2)[0]); assertEquals(2, l[1].links); assertEquals(l, LeftThings.decode(LeftThings.encode(l)))
        assertEquals(emptyList<Thing>(), LeftThings.decode("{broken"))
    }

    @Test fun theAnswerSaysOnlyWhatItKnows() {
        var opened: String? = null
        val a = LeftAnswers(true, { "Today" }, { "1:00 PM" }, { "2 hr. ago" })
        fun say(t: List<Thing>, me: Spot?) = a.answer(t, me, now, { _, n -> opened = n }, AskRow("All") {})
        val far = say(listOf(gone(buds, now - 2 * H), gone(watch, now - H, null)), Spot(40.02, -75.0, 10, now))
        assertEquals("1.4 mi south of you", far.title); assertTrue(far.detail, far.detail.startsWith("Galaxy Buds3 disconnected today at 1:00 PM. That's where your phone was, to within about 50 ft"))
        far.rows[0].run(); assertEquals("Galaxy Buds3", opened); assertEquals("Disconnected 2 hr. ago", far.rows[1].sub)
        assertEquals("About where you are now", say(listOf(gone(buds, now)), park.copy(at = now)).title)
        assertEquals("without knowing where you are, no distance", "Last connected 2 hr. ago", say(listOf(gone(buds, now)), null).title)
        assertEquals("your own place is too old to measure from", "Last connected 2 hr. ago", say(listOf(gone(buds, now)), park.copy(at = now - H)).title)
        assertTrue(say(listOf(gone(buds, now, null)), park).detail.endsWith("Your phone couldn't get the place"))
        assertEquals("Connected right now", say(LeftThings.connected(emptyList(), buds, now), park).title)
    }
}
