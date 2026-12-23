package app.ultimate.launcher

import app.ultimate.drive.Trip
import app.ultimate.footprint.Played
import app.ultimate.inbox.Rec
import app.ultimate.schedule.CalEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class DayRideTest {
    private val zone = ZoneId.of("America/New_York")
    private val day = LocalDate.of(2026, 12, 23)
    private fun at(h: Int, m: Int = 0, d: Long = 0) = day.plusDays(d).atTime(h, m).atZone(zone).toInstant().toEpochMilli()
    private fun event(t: String, from: Long, place: String = "") = CalEvent(7, t, from, from + 3_600_000L, false, 1, "Mine", location = place)
    private fun rec(app: String, at: Long, who: String) = Rec("p.$app", app, at, who, "hello")

    @Test fun theDayHasRoomBothWays() {
        assertEquals(at(0)..at(0, 0, 1), DayRide.span(at(9), zone)); assertEquals(at(0)..at(12, 0, 1), DayRide.span(at(12), zone))
        assertEquals("just past midnight, the evening is still in reach", at(19, 0, -1)..at(0, 0, 1), DayRide.span(at(1), zone))
    }

    @Test fun rightIsLaterAndBothEndsAreInReach() {
        val now = at(15); val span = DayRide.span(now, zone); fun x(x: Float) = DayRide.at(x, 250f, 1080f, now, span)
        assertEquals(now, x(250f)); assertEquals(span.last, x(1000f)); assertEquals(span.first, x(20f)); assertEquals(span.first, x(-50f))
        var last = Long.MIN_VALUE; for (i in 0..1080 step 10) { val t = x(i.toFloat()); assertTrue(t >= last); last = t }
        assertTrue("gentle at first", x(280f) - now < 25 * 60_000L)
        // A second slide goes on from where the first one stopped.
        assertTrue(DayRide.at(300f, 250f, 1080f, at(20), span) > at(20))
    }

    @Test fun itSettlesOnThingsAndOnNow() {
        val now = at(15, 2); val m = listOf(DayMark(MarkKind.Event, at(18, 20), at(19), "Dinner", ""), DayMark(MarkKind.Notice, at(12, 3), at(12, 3), "Chat", ""))
        assertEquals(at(18, 20), DayRide.settle(at(18, 12), m, now)); assertEquals(at(18, 5), DayRide.settle(at(18, 8), m, now))
        assertEquals(at(12), DayRide.settle(at(12, 2), m, now)); assertEquals(now, DayRide.settle(at(15, 6), m, now))
    }

    @Test fun everythingTheDayHeld() {
        val trip = Trip(at(8, 10), at(8, 34), 9_000.0, 1, 0, 20f, 1, 0, 0, 0, 0, 0, 0, emptyList())
        val f = DayFacts(at(15), zone, events = listOf(event("Dinner", at(18, 30), "12 Elm St\nTown"), event("Birthday", at(0)).copy(allDay = true)), alarm = at(6, 45, 1), trips = listOf(trip),
            played = listOf(Played("p.tube", "Quiet fans", "Workshop", at(9), 600_000)), notices = listOf(rec("Chat", at(10), "Sam"), rec("Chat", at(10, 20), "Ana"), rec("Chat", at(10, 25), "Sam"), rec("Chat", at(13), "Sam"), rec("Old", at(9, 0, -3), "x")), labels = mapOf("p.tube" to "Tube"))
        val m = DayRide.marks(f)
        assertEquals(listOf("Drive, 24 min", "Quiet fans", "Chat, 3 notifications", "Chat", "Dinner", "Alarm"), m.map { it.title })
        assertEquals("10 am · Sam, Ana", m[2].sub); assertEquals("9 am · Workshop · Tube", m[1].sub); assertEquals("6:30 pm – 7:30 pm · 12 Elm St", m[4].sub)
        assertEquals(emptyList<DayMark>(), DayRide.marks(DayFacts(at(15), zone)))
    }

    @Test fun whenYouLeaveComesFromYourDrives() {
        val trips = (1L..9L).map { day.minusDays(it) }.filter { it.dayOfWeek.value <= 5 }.map { d -> d.atTime(8, 10).atZone(zone).toInstant().toEpochMilli().let { Trip(it, it + 24 * 60_000L, 9_000.0, 1, 0, 20f, 1, 0, 0, 0, 0, 0, 0, emptyList()) } }
        fun leave(now: Long) = DayRide.marks(DayFacts(now, zone, trips = trips)).filter { it.kind == MarkKind.Leave }.map { it.at }
        assertEquals(listOf(at(8, 10)), leave(at(7))); assertEquals("today's has gone by", listOf(at(8, 10, 1)), leave(at(15)))
    }

    @Test fun aroundThenKeepsNotificationsLast() {
        val busy = (0..6).map { DayMark(MarkKind.Notice, at(10, it), at(10, it), "n$it", "") }; val call = DayMark(MarkKind.Event, at(10, 30), at(11), "Call", ""); val far = DayMark(MarkKind.Event, at(12), at(13), "Lunch", "")
        val near = DayRide.near(busy + call + far, at(10, 5)); assertEquals(4, near.size); assertTrue(call in near); assertTrue(far !in near); assertEquals(near.sortedBy { it.at }, near)
        assertEquals(listOf(far), DayRide.near(listOf(far), at(12, 50)))
    }

    @Test fun anEmptyHourPointsFurtherTheSameWay() {
        val m = listOf(8, 12, 18, 21).map { DayMark(MarkKind.Event, at(it), at(it), "$it", "") }
        assertEquals("18", DayRide.beyond(m, at(16), at(15))?.title); assertEquals("8", DayRide.beyond(m, at(10), at(15))?.title); assertNull(DayRide.beyond(m, at(22), at(15))); assertNull(DayRide.beyond(m, at(15), at(15)))
    }

    @Test fun itSaysWhenThatIs() {
        val now = at(15); assertEquals("Now", DayRide.headline(now, now, zone)); assertEquals("In 3 h 20 min", DayRide.headline(at(18, 20), now, zone)); assertEquals("2 h ago", DayRide.headline(at(13), now, zone))
        assertEquals("Tomorrow, in 15 h", DayRide.headline(at(6, 0, 1), now, zone)); assertEquals("Yesterday, 2 h ago", DayRide.headline(at(23, 0, -1), at(1), zone))
    }

    @Test fun theSkyFollowsTheHour() {
        assertEquals(0f to 0f, DayRide.light(at(1), zone)); assertEquals(1f to 0f, DayRide.light(at(13), zone)); assertTrue(DayRide.light(at(18, 45), zone).second > 0.9f)
    }

    @Test fun aGlanceInTheNightDoesNotUseUpTheMorning() {
        val glance = FirstLook.woke(at(1), at(4, 30), null, zone)!!
        assertEquals("still that glance", glance, FirstLook.woke(at(4, 32), at(4, 40), glance, zone)); assertEquals(at(8), FirstLook.woke(at(4, 40), at(8), glance, zone))
        assertEquals("a real morning is kept", at(7), FirstLook.woke(at(7, 5), at(11, 30), at(7), zone)); assertEquals(glance, FirstLook.woke(at(4, 40), at(14), glance, zone))
    }

    @Test fun oneHintADayAndNeverTwice() {
        var m = HintMemory(); assertEquals(HomeHint.Slide, m.next(10)); m = m.finish(HomeHint.Slide, 10); assertNull(m.next(10)); assertEquals(HomeHint.Month, m.next(11))
        assertEquals(m, m.finish(HomeHint.Slide, 11)); assertEquals(m, HintMemory.decode(m.encode())); assertEquals(HintMemory(), HintMemory.decode("junk"))
        HomeHint.entries.forEach { m = m.finish(it, 12) }; assertNull(m.next(99))
    }
}
