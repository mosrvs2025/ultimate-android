package app.ultimate.alfie

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.util.Random

class NightTest {
    private val day = LocalDate.of(2026, 3, 20)
    private fun rows(n: Int = 28, seed: Long = 1, last: Map<Measure, Double> = emptyMap(), f: (Int, Random) -> Map<Measure, Double>): List<DayRow> { val r = Random(seed); return (n downTo 1).map { DayRow(day.minusDays(it.toLong()), f(it, r)) } + DayRow(day, last) }

    @Test fun anUnusualDayStandsOut() {
        val r = rows(last = mapOf(Measure.Steps to 16_400.0)) { _, x -> mapOf(Measure.Steps to 6_000.0 + x.nextInt(2_500)) }; val c = Night.pick(day, r, emptyList())!!
        assertEquals("Steps: 16,400 steps, more than on any of the 28 days before.", c.text); assertEquals("Yesterday stood out. " + c.text, Night.morning(Page(day, emptyList(), say = c))); assertEquals(listOf(NoteKind.Body), c.kinds); assertNull("only once", Night.pick(day, r, listOf(c.key)))
    }
    @Test fun anOrdinaryDayIsLeftAlone() { assertNull(Night.pick(day, rows(last = mapOf(Measure.Steps to 7_100.0, Measure.Sleep to 7.2)) { _, x -> mapOf(Measure.Steps to 6_000.0 + x.nextInt(2_500), Measure.Sleep to 6.8 + x.nextDouble()) }, emptyList())) }
    @Test fun notWithoutKnowingYou() { assertNull(Night.pick(day, rows(n = 6, last = mapOf(Measure.Steps to 20_000.0)) { _, _ -> mapOf(Measure.Steps to 5_000.0) }, emptyList())) }
    @Test fun aRunOfShortNights() {
        val r = rows(last = mapOf(Measure.Sleep to 6.1)) { d, x -> mapOf(Measure.Sleep to if (d <= 4) 6.2 else 7.4 + x.nextDouble() * 0.4) }; val c = Night.clues(day, r).first { it.key.startsWith("run:") }
        assertTrue(c.text, c.text.startsWith("Sleep has been below your usual 7 h") && c.text.endsWith("for 5 days in a row."))
        // Tomorrow it is the same run, not a new thing to say.
        val next = r + DayRow(day.plusDays(1), mapOf(Measure.Sleep to 6.0)); assertEquals(c.key, Night.clues(day.plusDays(1), next).first { it.key.startsWith("run:") }.key)
    }
    @Test fun aRealLinkIsFound() {
        val r = Random(3); val steps = List(31) { if (it % 2 == 0) 12_000.0 else 4_000.0 }
        val l = steps.indices.map { i -> DayRow(day.minusDays(30L - i), mapOf(Measure.Steps to steps[i] + r.nextInt(900), Measure.Sleep to if (i > 0 && steps[i - 1] > 8_000) 8.0 + r.nextDouble() * 0.4 else 6.4 + r.nextDouble() * 0.4)) }
        assertTrue(Night.links(l).any { it.text.startsWith("You sleep more on days with more steps, the day after,") })
    }
    /** Nothing goes together here. Out of 200 months of it he should hardly ever think so. */
    @Test fun heRarelySeesWhatIsNotThere() {
        val wrong = (1L..200L).count { s -> val r = Random(s); Night.links((30 downTo 0).map { d -> DayRow(day.minusDays(d.toLong()), Measure.entries.associateWith { 100 + 30 * r.nextGaussian() }) }).isNotEmpty() }
        assertTrue("$wrong of 200", wrong <= 12)
    }

    private val facts = listOf(Note(NoteKind.Body, "9,300 steps"), Note(NoteKind.Plans, "Lunch with Kim was on the calendar at 12:30 PM"), Note(NoteKind.Music, "played Blue Train by John Coltrane"))
    @Test fun hisWordsAreKeptWhenTrue() { assertNotNull(Night.checked("You walked 9,300 steps and had lunch with Kim at 12:30 PM. Blue Train by John Coltrane was on.", facts)) }
    @Test fun nothingMadeUpGetsIn() {
        for (t in listOf("You walked 9,800 steps and had lunch with Kim.", "You had a nice lunch with Kim and Sarah at 12:30 PM.", "After five songs you had lunch with Kim at 12:30 PM.", "You walked 9,300 steps in Paris after lunch.", "", "Ok.")) assertNull(t, Night.checked(t, facts))
        assertNull(Night.checked(null, facts))
    }
    @Test fun yourPageStaysYours() {
        val p = Page(day, facts, "His words."); val mine = p.copy(words = "Mine.", mine = true); val all = Diary.put(Diary.put(emptyList(), p), mine)
        assertEquals("Mine.", Diary.put(all, p).single().words); assertTrue("thrown away stays away", Diary.put(emptyList(), p, setOf(day)).isEmpty())
        assertEquals(1, Diary.find(all, "coltrane").size); assertEquals(0, Diary.find(all, "dentist").size); assertEquals("9,300 steps", Diary.text(p.copy(words = "")).lines().first())
    }
}
