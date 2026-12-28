package app.ultimate.alfie

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import kotlin.random.Random

class TwoThingsTest {
    private val start = LocalDate.of(2026, 1, 5)
    private fun days(n: Int = 40, f: (Int) -> DayRow) = List(n, f)
    @Test fun aRealDifferenceIsSaidWithItsNumbers() {
        val r = Random(1); val t = TwoThings.answer(Two(Measure.Sleep, Split.High(Measure.Steps)), days { i -> val far = i % 2 == 0; DayRow(start.plusDays(i.toLong()), mapOf(Measure.Steps to if (far) 9_000.0 + i else 3_000.0 + i, Measure.Sleep to (if (far) 7.5 else 6.0) + r.nextDouble(-.4, .4))) })
        assertEquals(Verdict.More, t.verdict); assertTrue(t.text, "sleep more on days with more steps" in t.text && "doesn't prove" in t.text)
    }
    @Test fun chanceIsNotAPattern() {
        var wrong = 0
        repeat(100) { s -> val r = Random(s); if (TwoThings.answer(Two(Measure.Sleep, Split.Has("kim")), days { i -> DayRow(start.plusDays(i.toLong()), mapOf(Measure.Sleep to r.nextDouble(5.0, 9.0)), if (r.nextBoolean()) setOf("kim") else emptySet()) }).verdict in setOf(Verdict.More, Verdict.Less)) wrong++ }
        assertTrue("$wrong of 100 made-up patterns", wrong <= 10)
    }
    @Test fun aFewDaysAreNotEnough() = assertEquals(Verdict.TooFew, TwoThings.answer(Two(Measure.Sleep, Split.Has("gym")), days(20) { i -> DayRow(start.plusDays(i.toLong()), mapOf(Measure.Sleep to 7.0), if (i < 3) setOf("gym") else emptySet()) }).verdict)
    @Test fun aMissingDayIsNotZero() { val t = TwoThings.answer(Two(Measure.Steps, Split.Weekend), days { i -> DayRow(start.plusDays(i.toLong()), if (i % 3 == 0) emptyMap() else mapOf(Measure.Steps to 5_000.0)) }); assertEquals(Verdict.Same, t.verdict); assertTrue(t.text, "5,000 steps" in t.text) }
    @Test fun theDayAfter() {
        val t = TwoThings.answer(Two(Measure.Sleep, Split.Has("night shift"), next = true), days { i -> DayRow(start.plusDays(i.toLong()), mapOf(Measure.Sleep to if (i % 4 == 1) 5.0 else 8.0), if (i % 4 == 0) setOf("night shift") else emptySet()) })
        assertEquals(Verdict.Less, t.verdict); assertTrue(t.text, "the day after" in t.text)
    }
    @Test fun readingWhatHeUnderstood() {
        val tags = setOf("kim", "daft punk", "night shift at the depot")
        assertEquals(Two(Measure.Sleep, Split.High(Measure.Steps)), TwoThings.read("sleep | more steps | same", tags)); assertEquals(Two(Measure.Focus, Split.Has("daft punk")), TwoThings.read("Focus | with Daft Punk | same", tags))
        assertEquals(Two(Measure.Sleep, Split.Has("night shift"), true), TwoThings.read("sleep | night shift | next", tags)); assertEquals(Two(Measure.Steps, Split.On(java.time.DayOfWeek.MONDAY)), TwoThings.read("steps | mondays | same", tags))
        // What his brain really wrote for made-up questions (scripts/brain/two.py).
        assertEquals(Two(Measure.Sleep, Split.Has("night shift"), true), TwoThings.read("sleep | after the night shift | next", tags)); assertEquals(Two(Measure.Music, Split.High(Measure.Focus)), TwoThings.read("music | more focus | same", tags)); assertNull(TwoThings.read("steps | less steps | same", tags))
        for (bad in listOf("mood | weekend | same", "sleep | with coffee | same", "sleep | more sleep | same", "I don't know")) assertNull(bad, TwoThings.read(bad, tags))
    }

    @Test fun daysBeforeTheFirstRecordSayNothing() {
        val t = LocalDate.of(2026, 3, 31); val r = DayRows(t.minusDays(30), t)
        r.counted(Measure.Pings, listOf(t.minusDays(10) to 1.0, t.minusDays(8) to 1.0, t.minusDays(8) to 1.0, t to 9.0)); r.put(Measure.Sleep, t.minusDays(20), 7.0); r.tag(t.minusDays(8), " Sam ", NoteKind.People); val by = r.rows().associateBy { it.day }
        assertNull(by[t.minusDays(20)]!!.values[Measure.Pings]); assertNull(by[t.minusDays(10)]); assertEquals(0.0, by[t.minusDays(9)]!!.values[Measure.Pings]!!, 0.0); assertEquals(2.0, by[t.minusDays(8)]!!.values[Measure.Pings]!!, 0.0); assertEquals(setOf("sam"), by[t.minusDays(8)]!!.tags); assertNull(by[t])
    }
    @Test fun onlyAQuestionAboutTwoThingsIsOne() {
        listOf("Do I sleep better on days I walk more?", "Am I on my phone more on Sundays?", "How do I sleep after the gym?", "Does driving a lot mess up my sleep?", "do I take more photos when I'm with Sam").forEach { assertTrue(it, TwoTalk.asks(it)) }
        listOf("Am I sleeping enough lately?", "Am I sleeping worse than last week?", "What do you know about me?", "Do cats sleep more on Sundays?", "I walk more on Sundays", "How far did I drive yesterday?", "Can you help me sleep better?", "What's on my calendar on Monday?").forEach { assertFalse(it, TwoTalk.asks(it)) }
    }
}
