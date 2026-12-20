package app.ultimate.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartDockTest {
    private val day = 86_400_000L
    private val now = java.util.Calendar.getInstance().apply { set(2026, 11, 20, 9, 0, 0); set(java.util.Calendar.MILLISECOND, 0) }.timeInMillis
    private val installed = setOf("gemini", "maps", "yt", "chrome", "old")

    @Test fun oftenOpenedAppsLeadAndFavouritesAreLeftOut() {
        val opens = mapOf(
            "gemini" to List(10) { now - it * 3_600_000L },
            "maps" to List(3) { now - it * day },
            "chrome" to List(20) { now - it * 600_000L },
        )
        val dock = DockRank.rank(opens, installed, exclude = setOf("chrome"), now = now, hour = 9)
        assertEquals(listOf("gemini", "maps"), dock)
    }

    @Test fun oldHabitsFadeAndOneOffsDontCount() {
        val opens = mapOf("old" to List(10) { now - 40 * day - it * 60_000L }, "yt" to listOf(now - 3 * 3_600_000L))
        assertTrue(DockRank.rank(opens, installed, emptySet(), now, 9).isEmpty())
    }

    @Test fun thisHoursAppsComeFirst() {
        val morning = List(3) { now - (it + 1) * day }                 // 9:00 on the last three days
        val evening = List(3) { now - (it + 1) * day + 10 * 3_600_000L } // 19:00 on the same days
        val dock = DockRank.rank(mapOf("maps" to morning, "yt" to evening), installed, emptySet(), now, hour = 9)
        assertEquals(listOf("maps", "yt"), dock)
    }

    @Test fun uninstalledAppsNeverShow() {
        assertTrue(DockRank.rank(mapOf("gone" to List(10) { now }), installed, emptySet(), now, 9).isEmpty())
    }

    @Test fun returningToTheSameAppIsNotANewOpen() {
        val events = listOf("gemini" to 1L, "gemini" to 2L, "launcher" to 3L, "gemini" to 4L, "maps" to 5L, "maps" to 6L)
        val opens = DockRank.opensFromEvents(events, ignore = setOf("launcher"))
        assertEquals(listOf(1L, 4L), opens["gemini"])
        assertEquals(listOf(5L), opens["maps"])
    }

    @Test fun logRoundTripsAndStaysShort() {
        val log = List(400) { "app.$it" to it.toLong() }
        val back = DockRank.decodeLog(DockRank.encodeLog(log))
        assertEquals(300, back.size)
        assertEquals("app.399" to 399L, back.last())
        assertTrue(DockRank.decodeLog("junk,,a@x").isEmpty())
    }

    private val t: (Long) -> String = { "T" }

    @Test fun musicBeatsChargingBeatsAlarm() {
        val music = LiveLine.Playing("Song", "Band", true, "spotify")
        val charge = LiveLine.Charging(60, now + 3_600_000L)
        assertEquals("♪ Song · Band", LiveLine.pick(music, charge, now + 3_600_000L, now, 22, t)?.text)
        assertEquals("Charging · 60% · full around T", LiveLine.pick(null, charge, now + 3_600_000L, now, 22, t)?.text)
        assertEquals("Alarm T · in 7 h 30 min", LiveLine.pick(null, null, now + 450 * 60_000L, now, 22, t)?.text)
    }

    @Test fun pausedMusicChargedAndDaytimeAlarm() {
        assertEquals("❚❚ Song", LiveLine.pick(LiveLine.Playing("Song", null, false, "x"), null, null, now, 9, t)?.text)
        assertEquals("Charged · 100%", LiveLine.pick(null, LiveLine.Charging(100, null), null, now, 9, t)?.text)
        assertNull(LiveLine.pick(null, null, now + 3_600_000L, now, 9, t))
        assertEquals("Charging · 40%", LiveLine.pick(null, LiveLine.Charging(40, null), null, now, 9, t)?.text)
    }

    @Test fun draggingWithinThePinnedPartReordersIt() {
        val p = listOf("grok", "claude", "chatgpt"); val smart = listOf("maps", "yt")
        assertEquals(listOf("claude", "chatgpt", "grok"), DockOrder.drop(p, smart, from = 0, to = 2))
        assertEquals(listOf("chatgpt", "grok", "claude"), DockOrder.drop(p, smart, from = 2, to = 0))
    }

    @Test fun draggingAPinnedAppPastThePinnedPartUnpinsIt() {
        assertEquals(listOf("claude"), DockOrder.drop(listOf("grok", "claude"), listOf("maps", "yt"), from = 0, to = 3))
    }

    @Test fun droppingALearnedAppAmongThePinnedOnesPinsIt() {
        val p = listOf("grok", "claude"); val smart = listOf("gemini", "maps")
        assertEquals(listOf("gemini", "grok", "claude"), DockOrder.drop(p, smart, from = 2, to = 0))
        assertEquals(listOf("grok", "claude", "maps"), DockOrder.drop(p, smart, from = 3, to = 2)) // right after the pinned ones
        assertEquals(p, DockOrder.drop(p, smart, from = 2, to = 3)) // moved within the learned part: nothing to keep
        assertEquals(listOf("gemini"), DockOrder.drop(emptyList(), listOf("maps", "gemini"), from = 1, to = 0))
    }

    @Test fun theSlotUnderADragFollowsTheFingerAndStaysInTheRow() {
        assertEquals(2, DockOrder.target(0, 150f, 70f, 5))
        assertEquals(0, DockOrder.target(1, -400f, 70f, 5))
        assertEquals(4, DockOrder.target(3, 999f, 70f, 5))
        assertEquals(1, DockOrder.target(1, 30f, 70f, 5))
    }

    @Test fun pinnedAppsSurviveASaveAndLoad() {
        assertEquals(listOf("a", "b"), DockOrder.decode(DockOrder.encode(listOf("a", "b", "a"))))
        assertTrue(DockOrder.decode(null).isEmpty())
    }

    @Test fun aPlayingSongMovesOnFromItsLastReportAndAPausedOneDoesnt() {
        assertEquals(15_000L, TrackTime.position(10_000, 1_000, 1f, playing = true, now = 6_000, duration = 200_000))
        assertEquals(10_000L, TrackTime.position(10_000, 1_000, 1f, playing = false, now = 6_000, duration = 200_000))
        assertEquals(200_000L, TrackTime.position(199_000, 0 + 1, 1f, true, 50_000, 200_000))
        assertEquals(0.5f, TrackTime.fraction(100, 200))
        assertEquals("3:07", TrackTime.label(187_400))
    }
}
