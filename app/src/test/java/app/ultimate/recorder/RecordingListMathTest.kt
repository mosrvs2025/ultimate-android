package app.ultimate.recorder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class RecordingListMathTest {
    private val zone = ZoneId.of("Europe/London")
    private fun at(y: Int, mo: Int, d: Int, h: Int = 12) = LocalDateTime.of(y, mo, d, h, 0).atZone(zone).toInstant().toEpochMilli()
    private fun rec(id: String, name: String = id, at: Long = 0, ms: Long = 1_000, bytes: Long = 1_000, fav: Boolean = false) =
        Recording(id, name, "content://media/$id", at, ms, bytes, emptyList(), favorite = fav)

    private val now = at(2026, 12, 10, 15)

    @Test fun sortsEveryWay() {
        val a = rec("a", "beta", at(2026, 12, 9), ms = 5_000)
        val b = rec("b", "Alpha", at(2026, 12, 10), ms = 2_000)
        val c = rec("c", "gamma", at(2026, 11, 1), ms = 9_000)
        val all = listOf(a, b, c)
        assertEquals(listOf("b", "a", "c"), RecordingListMath.sort(all, RecSort.Newest).map { it.id })
        assertEquals(listOf("c", "a", "b"), RecordingListMath.sort(all, RecSort.Oldest).map { it.id })
        assertEquals(listOf("c", "a", "b"), RecordingListMath.sort(all, RecSort.Longest).map { it.id })
        assertEquals("case does not matter", listOf("b", "a", "c"), RecordingListMath.sort(all, RecSort.Name).map { it.id })
    }

    @Test fun groupsByDayInOrder() {
        val list = RecordingListMath.sort(listOf(
            rec("t1", at = at(2026, 12, 10, 9)), rec("t2", at = at(2026, 12, 10, 1)), rec("y", at = at(2026, 12, 9)),
            rec("w", at = at(2026, 12, 6)), rec("n", at = at(2026, 11, 3)), rec("old", at = at(2025, 11, 3)),
        ), RecSort.Newest)
        val g = RecordingListMath.groups(list, RecSort.Newest, now, zone)
        assertEquals(listOf("Today", "Yesterday", "This week", "November", "November 2025"), g.map { it.first })
        assertEquals(listOf("t1", "t2"), g[0].second.map { it.id })
    }

    @Test fun otherOrdersAreOneUntitledGroup() {
        val list = listOf(rec("a", at = at(2026, 12, 10)), rec("b", at = at(2026, 1, 1)))
        val g = RecordingListMath.groups(list, RecSort.Longest, now, zone)
        assertEquals(1, g.size); assertEquals("", g[0].first)
        assertTrue(RecordingListMath.groups(emptyList(), RecSort.Name, now, zone).isEmpty())
    }

    @Test fun midnightIsTheEdgeOfToday() {
        assertEquals("Today", RecordingListMath.dayLabel(at(2026, 12, 10, 0), now, zone))
        assertEquals("Yesterday", RecordingListMath.dayLabel(at(2026, 12, 9, 23), now, zone))
    }

    @Test fun fileNamesAreSafeForEveryApp() {
        assertEquals("Recording Nov 3, 01.35.m4a", RecordingListMath.fileName("Recording Nov 3, 01.35", "m4a"))
        assertEquals("a b c d.mp3", RecordingListMath.fileName("a/b:c*d", "mp3"))
        assertEquals("Recording.wav", RecordingListMath.fileName("  ///  ", "wav"))
        assertEquals("no trailing dots", "x.m4a", RecordingListMath.fileName("x...", "m4a"))
        assertTrue(RecordingListMath.fileName("z".repeat(500), "m4a").length <= 124)
    }

    @Test fun choosingTogglesAndPendingHides() {
        var s = RecordingListMath.toggle(emptySet(), "a")
        s = RecordingListMath.toggle(s, "b"); s = RecordingListMath.toggle(s, "a")
        assertEquals(setOf("b"), s)
        val all = listOf(rec("a"), rec("b"))
        assertEquals(listOf("a"), RecordingListMath.visible(all, setOf("b")).map { it.id })
        assertEquals(all, RecordingListMath.visible(all, emptySet()))
    }

    @Test fun summaryAddsLengthsAndSizes() {
        val s = RecordingListMath.summary(listOf(rec("a", ms = 60_000, bytes = 1_000_000), rec("b", ms = 30_000, bytes = 500_000)))
        assertTrue(s, s.startsWith("2 selected · 1:30 · "))
    }

    @Test fun joiningGoesOldestFirst() {
        val list = listOf(rec("late", "Late", at(2026, 12, 10)), rec("early", "Early", at(2026, 12, 1)), rec("mid", "Mid", at(2026, 12, 5)))
        assertEquals(listOf("early", "mid", "late"), RecordingListMath.joinOrder(list).map { it.id })
        assertEquals("Early + 2 more", RecordingListMath.joinedName(list))
        assertEquals("Late", RecordingListMath.joinedName(list.take(1)))
    }

    @Test fun playedIsAShare() {
        assertEquals(0.5f, RecordingListMath.played(500, 1_000), 1e-6f)
        assertEquals(1f, RecordingListMath.played(5_000, 1_000), 1e-6f)
        assertEquals(0f, RecordingListMath.played(5, 0), 1e-6f)
    }

    @Test fun swipesNeedToGoFarEnough() {
        assertEquals(RecordingListMath.Swipe.Favourite, RecordingListMath.swipe(0.5f))
        assertEquals(RecordingListMath.Swipe.Delete, RecordingListMath.swipe(-0.4f))
        assertNull(RecordingListMath.swipe(0.2f))
    }
}
