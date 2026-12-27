package app.ultimate.alfie

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class WeeksTest {
    private val sat = LocalDate.of(2026, 3, 21)
    private fun steps(vararg v: Double?) = v.mapIndexed { i, x -> DayRow(sat.minusDays(v.size - 1L - i), if (x == null) emptyMap() else mapOf(Measure.Steps to x)) }
    @Test fun aWeekEndsOnSaturday() { assertEquals(sat, Weeks.end(sat.plusDays(1))); assertEquals(sat.minusDays(7), Weeks.end(sat)); assertEquals(sat, Weeks.end(sat.plusDays(7))); assertEquals("Sunday", Weeks.name(Weeks.days(sat).start)) }
    @Test fun itIsComparedADayAtATime() {
        val l = Weeks.facts(sat, steps(5000.0, 5000.0, 5000.0, 5000.0, 5000.0, 5000.0, 5000.0, 6000.0, 6000.0, null, 6000.0, 6000.0, 6000.0, 6000.0), emptyList())
        assertEquals("Steps: 6,000 steps a day, 20% more than the week before", l.first().text); assertEquals("no single best day", 1, l.size)
        assertTrue(Weeks.facts(sat, steps(6000.0, 6100.0, 5900.0, 6000.0, 6000.0, 6000.0, 6000.0, 6000.0, 6100.0, 6000.0, 6000.0, 6000.0, 6000.0, 6000.0), emptyList()).first().text.endsWith("about the same as the week before"))
    }
    @Test fun theBestDay() { assertTrue(Weeks.facts(sat, steps(4000.0, 4000.0, 4000.0, 14100.0, 4000.0, 4000.0, 4000.0), emptyList()).any { it.text == "The most steps was on Wednesday: 14,100 steps" }) }
    @Test fun tooLittleIsNotAStory() { assertTrue(Weeks.facts(sat, steps(4000.0, 4000.0, 4000.0), emptyList()).isEmpty()) }
    @Test fun plansAndWhatYouSaid() {
        val p = (0L..4L).map { Page(sat.minusDays(it), listOf(Note(NoteKind.Plans, if (it == 0L) "Lunch with Kim was on the calendar at 12:30 PM" else "Busy was on the calendar")), why = if (it == 1L) "road trip" else "") }
        assertEquals(listOf("Saturday: Lunch with Kim was on the calendar at 12:30 PM", "Friday: road trip"), Weeks.facts(sat, emptyList(), p).map { it.text })
    }
    @Test fun theSongs() { val d = sat; assertEquals(listOf("A" to 3, "B" to 2), Weeks.songs(mapOf(d to listOf("A", "A", "B"), d.minusDays(1) to listOf("A", "C"), d.minusDays(2) to listOf("B", "A")))) }
    @Test fun photosFromEveryDay() { val l = List(20) { sat to it } + (sat.minusDays(3) to 99); assertEquals(listOf(99, 0, 1, 2), Weeks.spread(l, 4)); assertTrue(Weeks.spread(emptyList<Pair<LocalDate, Int>>()).isEmpty()) }

    private fun odd(back: Long, why: String = "", m: String = "high:Steps") = Page(sat.minusDays(back), emptyList(), say = Clue("$m:${sat.minusDays(back)}", "x", listOf(NoteKind.Body), 2f), why = why)
    @Test fun heAsksNowAndThen() {
        assertTrue(Wonder.asks(odd(0), emptyList(), null)); assertFalse("asked yesterday", Wonder.asks(odd(0), emptyList(), sat.minusDays(1))); assertTrue(Wonder.asks(odd(0), emptyList(), sat.minusDays(3))); assertTrue("the same page keeps its question", Wonder.asks(odd(0), emptyList(), sat))
        assertFalse("answered", Wonder.asks(odd(0, "a hike"), emptyList(), null)); assertFalse("a run of days isn't one day's reason", Wonder.asks(odd(0, m = "run:Steps:up"), emptyList(), null)); assertFalse(Wonder.asks(Page(sat, emptyList()), emptyList(), null))
    }
    @Test fun heRemembersWhatYouSaid() { val old = odd(20, "a hike"); assertEquals(old, Wonder.again(odd(0), listOf(odd(30, "moving"), old, odd(5)))); assertNull(Wonder.again(odd(0, m = "low:Steps"), listOf(old))); assertFalse("he knows one already", Wonder.asks(odd(0), listOf(old), null)) }
}
