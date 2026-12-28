package app.ultimate.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeRoomTest {
    private val row = 62f; private val icon = 60f
    /** Lets it fold until it rests, with [room] for the favourites at each step. */
    private fun HomeRoom.rest(count: Int, vararg room: Float): Int { repeat(10) { settled(room[level.coerceAtMost(room.size - 1)], RoomMath.need(count, true, row, icon, level)) }; return level }

    @Test fun nothingFoldsWhenItFits() { val r = HomeRoom(); r.shows("a", 1); assertEquals(0, r.rest(4, 124f)); assertFalse(r.sceneFolded); assertFalse(r.musicSmall) }
    /** Your empty gap gives way first, and in the car every favourite stays big enough to hit. */
    @Test fun theGapGivesWayAndCarIconsAreBig() {
        assertEquals(90f, RoomMath.gap(90f, 400f, 300f), 0.1f); assertEquals(30f, RoomMath.gap(90f, 330f, 300f), 0.1f); assertEquals(0f, RoomMath.gap(90f, 100f, 300f), 0.1f)
        val (big, per) = RoomMath.icons(5, 288f, 175f, 64f); assertEquals(64f, big, 0.1f); assertEquals(3, per)
        val (one, all) = RoomMath.icons(5, 288f, 60f, 64f); assertEquals(5, all); assertTrue("$one", one > 38f)
        assertEquals(310f, RoomMath.need(5, true, 62f, 60f, 0, car = true), 0.1f); assertEquals(60f, RoomMath.need(5, true, 62f, 60f, RoomMath.ICONS, car = true), 0.1f)
    }
    @Test fun carMusic() {
        val all = setOf("com.suno.android", "yt", "sp"); val usual = { s: Set<String> -> listOf("yt", "sp").firstOrNull { it in s } }; val m = app.ultimate.drive.MusicApp
        assertEquals(listOf("com.suno.android", "yt"), m.forCar(true, all, null, usual))
        assertEquals("what plays has its own card", listOf("com.suno.android", "sp"), m.forCar(true, all, "yt", usual))
        assertEquals(listOf("yt", "sp"), m.forCar(false, all, null, usual)); assertEquals(listOf("yt"), m.forCar(true, all - "sp", "com.suno.android", usual)); assertEquals(emptyList<String>(), m.forCar(true, emptySet(), null, usual))
    }
    @Test fun onlyAsMuchAsNeeded() { val r = HomeRoom(); r.shows("a", 2); assertEquals(1, r.rest(4, 40f, 190f)); assertTrue(r.sceneFolded); assertFalse(r.musicSmall) }
    @Test fun icons() { val r = HomeRoom(); r.shows("a", 3); assertEquals(4, r.rest(4, 0f, 10f, 50f, 100f, 100f)); val one = HomeRoom(); one.shows("a", 3); assertEquals("one favourite needs one row", 3, one.rest(1, 0f, 10f, 50f, 100f)) }
    @Test fun openingOneFoldsTheNext() {
        val r = HomeRoom(); r.shows("a", 2); r.rest(4, 40f, 190f); r.sceneOpen = true; r.shows("b", 3)
        assertEquals("stays as folded as it was", 1, r.level); assertFalse(r.sceneFolded); assertEquals(2, r.rest(4, 40f, 40f, 160f)); assertTrue(r.musicSmall)
    }
    @Test fun itOpensAgainAndRemembers() {
        val r = HomeRoom(); r.shows("music", 2); r.rest(4, 40f, 190f); r.shows("quiet", 1); assertEquals(0, r.level); r.shows("music", 2); assertEquals("no folding all over again", 1, r.level)
    }
    /** On its side there is no room, and upright there is: the names and the dial are back, however often it is turned. */
    @Test fun turnedAndTurnedBack() {
        val r = HomeRoom(); r.shows("upright", 0, 800f); assertEquals(0, r.rest(5, 500f))
        repeat(3) { r.shows("side", 0, 380f); assertEquals(4, r.rest(5, 20f)); r.shows("upright", 0, 800f); assertEquals(0, r.rest(5, 500f)) }
    }
    /** Something took the room for a moment, with nothing else on home changing. */
    @Test fun whatFoldedForAMomentOpensAgain() {
        fun HomeRoom.go(room: Float) { repeat(10) { settled(room, RoomMath.need(5, true, row, icon, level), RoomMath.need(5, true, row, icon, RoomMath.CARDS)) } }
        val r = HomeRoom(); r.shows("a", 1); r.go(20f); assertEquals(4, r.level); r.go(500f); assertEquals(0, r.level)
        // Really full: it stays put, and doesn't go to and fro.
        r.go(100f); assertEquals(4, r.level); repeat(20) { r.settled(100f, RoomMath.need(5, true, row, icon, r.level), 124f); assertEquals(4, r.level) }
    }
    /** The dial is used all the time: the cards fold for it, but the names of the favourites don't. */
    @Test fun theCardsMakeRoomForTheDial() {
        val r = HomeRoom(); r.shows("evening", 1); repeat(10) { r.settled(if (r.level == 0) 140f else 280f, RoomMath.need(4, true, row, icon, r.level), side = true) }; assertEquals(1, r.level); assertTrue(r.sceneFolded)
        val full = HomeRoom(); full.shows("a", 1); repeat(10) { full.settled(140f, RoomMath.need(4, true, row, icon, full.level), side = true) }; assertEquals(RoomMath.CARDS, full.level)
        val none = HomeRoom(); none.shows("a", 1); repeat(10) { none.settled(140f, RoomMath.need(4, true, row, icon, none.level)) }; assertEquals(0, none.level)
    }
    @Test fun pushedFarOrFastItGoes() { assertTrue(PutAway.goes(-400f, 0f, 1000f, 2000f)); assertTrue(PutAway.goes(80f, 3000f, 1000f, 2000f)); assertFalse(PutAway.goes(200f, 500f, 1000f, 2000f)); assertFalse("pushed back", PutAway.goes(400f, -900f, 1000f, 2000f)) }
    @Test fun neverBeyondTheLast() { val r = HomeRoom(); r.shows("a", 1); assertEquals(4, r.rest(4, 0f)) }
}
