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
    @Test fun onlyAsMuchAsNeeded() { val r = HomeRoom(); r.shows("a", 2); assertEquals(1, r.rest(4, 40f, 190f)); assertTrue(r.sceneFolded); assertFalse(r.musicSmall) }
    @Test fun icons() { val r = HomeRoom(); r.shows("a", 3); assertEquals(4, r.rest(4, 0f, 10f, 50f, 100f, 100f)); val one = HomeRoom(); one.shows("a", 3); assertEquals("one favourite needs one row", 3, one.rest(1, 0f, 10f, 50f, 100f)) }
    @Test fun openingOneFoldsTheNext() {
        val r = HomeRoom(); r.shows("a", 2); r.rest(4, 40f, 190f); r.sceneOpen = true; r.shows("b", 3)
        assertEquals("stays as folded as it was", 1, r.level); assertFalse(r.sceneFolded); assertEquals(2, r.rest(4, 40f, 40f, 160f)); assertTrue(r.musicSmall)
    }
    @Test fun itOpensAgainAndRemembers() {
        val r = HomeRoom(); r.shows("music", 2); r.rest(4, 40f, 190f); r.shows("quiet", 1); assertEquals(0, r.level); r.shows("music", 2); assertEquals("no folding all over again", 1, r.level)
    }
    @Test fun neverBeyondTheLast() { val r = HomeRoom(); r.shows("a", 1); assertEquals(4, r.rest(4, 0f)) }
}
