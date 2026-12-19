package app.ultimate.schedule

import app.ultimate.schedule.ScheduleMath.Headline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

class ScheduleMathTest {
    private val zone = ZoneId.of("America/Chicago")
    private val day = LocalDate.of(2026, 12, 18)
    private fun at(h: Int, m: Int = 0, d: LocalDate = day) = LocalDateTime.of(d, java.time.LocalTime.of(h, m)).atZone(zone).toInstant().toEpochMilli()
    private fun ev(title: String, s: Long, e: Long, cal: Long = 1, allDay: Boolean = false) = CalEvent(s, title, s, e, allDay, cal, "Cal $cal")
    private fun allDay(title: String, d: LocalDate) = CalEvent(1, title, d.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(), d.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(), true, 1, "Cal")
    private val rule = WorkRule()

    @Test fun workIsFoundByWholeWordsOrCalendar() {
        assertTrue(ScheduleMath.isWork(ev("Work", 0, 1), rule))
        assertTrue(ScheduleMath.isWork(ev("Morning shift - Store 12", 0, 1), rule))
        assertFalse(ScheduleMath.isWork(ev("Homework with Sam", 0, 1), rule))
        assertFalse(ScheduleMath.isWork(ev("Networking lunch", 0, 1), rule))
        assertTrue(ScheduleMath.isWork(ev("Opening", 0, 1, cal = 7), rule.copy(calendars = setOf(7))))
        assertTrue(ScheduleMath.isWork(ev("Store close", 0, 1), WorkRule(listOf("close"))))
    }

    @Test fun beforeWorkSaysHoursAndHowLongUntil() {
        val events = listOf(ev("Work", at(9), at(17, 30)))
        val h = ScheduleMath.headline(events, rule, at(6, 50), zone, h24 = false)
        assertTrue(h is Headline.WorkLater)
        assertEquals("Work 9 am \u2013 5:30 pm", h.title)
        assertEquals("starts in 2 h 10 min", h.detail)
    }

    @Test fun atWorkSaysWhenItEnds() {
        val h = ScheduleMath.headline(listOf(ev("Shift", at(9), at(17))), rule, at(15, 45), zone, h24 = true)
        assertTrue(h is Headline.AtWork)
        assertEquals("At work until 17:00", h.title)
        assertEquals("1 h 15 min to go \u00b7 started 09:00", h.detail)
    }

    @Test fun afterWorkPointsToTomorrow() {
        val events = listOf(ev("Work", at(9), at(17)), ev("Work", at(7, d = day.plusDays(1)), at(15, d = day.plusDays(1))))
        val h = ScheduleMath.headline(events, rule, at(18), zone, h24 = false)
        assertTrue(h is Headline.WorkDone)
        assertEquals("Tomorrow 7 am \u2013 3 pm", h.detail)
    }

    @Test fun splitShiftSpansFirstStartToLastEnd() {
        val events = listOf(ev("Work", at(8), at(12)), ev("Work", at(16), at(20)))
        assertEquals("Work 8 am \u2013 8 pm", ScheduleMath.headline(events, rule, at(7), zone, false).title)
    }

    @Test fun dayOffShowsWhatsNextAndTomorrowsWork() {
        val events = listOf(ev("Dentist", at(14), at(15)), ev("Work", at(9, d = day.plusDays(1)), at(17, d = day.plusDays(1))))
        val h = ScheduleMath.headline(events, rule, at(10), zone, false)
        assertTrue(h is Headline.Free)
        assertEquals("2 pm Dentist", h.title)
        assertEquals("Work tomorrow 9 am \u2013 5 pm", h.detail)
        val empty = ScheduleMath.headline(emptyList(), rule, at(10), zone, false)
        assertEquals("No work today", empty.title)
        assertEquals("Nothing else on your calendar today", empty.detail)
    }

    @Test fun allDayEventsKeepTheirDateWhateverTheTimeZone() {
        val bday = allDay("Mom's birthday", day)
        assertEquals(listOf(bday), ScheduleMath.onDay(listOf(bday), day, zone))
        assertEquals(emptyList<CalEvent>(), ScheduleMath.onDay(listOf(bday), day.plusDays(1), zone))
        // All-day events with "work" are not taken as work hours.
        assertEquals("No work today", ScheduleMath.headline(listOf(allDay("Work conference", day)), rule, at(10), zone, false).title)
    }

    @Test fun anOvernightShiftCountsOnBothDays() {
        val night = ev("Night shift", at(22), at(6, d = day.plusDays(1)))
        assertEquals(1, ScheduleMath.onDay(listOf(night), day, zone).size)
        assertEquals(1, ScheduleMath.onDay(listOf(night), day.plusDays(1), zone).size)
        assertEquals("At work until 6 am", ScheduleMath.headline(listOf(night), rule, at(2, d = day.plusDays(1)), zone, false).title)
    }

    @Test fun ruleSurvivesBeingSaved() {
        val r = WorkRule(listOf("work", "on call"), setOf(3, 9))
        assertEquals(r, ScheduleMath.decodeRule(ScheduleMath.encodeRule(r)))
        assertEquals(WorkRule(), ScheduleMath.decodeRule(null))
    }

    @Test fun untilReadsNaturally() {
        assertEquals("1 min", ScheduleMath.until(10_000))
        assertEquals("45 min", ScheduleMath.until(45 * 60_000L))
        assertEquals("3 h", ScheduleMath.until(180 * 60_000L))
    }
}
