package app.ultimate.alfie

import java.time.LocalDate
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Days kept for longer, all made up. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DayBookTest {
    private val today = LocalDate.of(2026, 6, 30)
    private fun day(ago: Long, apps: Set<String> = emptySet(), sleep: Double? = null) = DayRow(today.minusDays(ago), listOfNotNull(sleep?.let { Measure.Sleep to it }).toMap(), apps, if (apps.isEmpty()) emptyMap() else mapOf(NoteKind.Phone to apps))
    private val both = setOf(NoteKind.Phone, NoteKind.Body)

    @Test fun `what the phone forgets stays, what you delete goes`() {
        val first = DayBook.settle(emptyMap(), listOf(day(9, setOf("maps"), 7.0), day(2, setOf("chess"), 6.0)), today, both)
        val then = DayBook.settle(first, listOf(day(9, emptySet(), 7.5), day(2, emptySet(), 6.5)), today, both)
        assertEquals("the week it can't forget is as it is now", null, then.getValue(today.minusDays(2))[NoteKind.Phone]); assertEquals(6.5, then.getValue(today.minusDays(2)).getValue(NoteKind.Body).values[Measure.Sleep])
        assertEquals(setOf("maps"), then.getValue(today.minusDays(9)).getValue(NoteKind.Phone).tags); assertEquals("and never changed", 7.0, then.getValue(today.minusDays(9)).getValue(NoteKind.Body).values[Measure.Sleep])
        assertEquals("couldn't be read is not deleted", setOf("chess"), DayBook.settle(first, listOf(day(2, emptySet(), 6.0)), today, setOf(NoteKind.Body)).getValue(today.minusDays(2)).getValue(NoteKind.Phone).tags)
    }
    @Test fun `a year is the most, and what is switched off isn't shown`() {
        val l = DayBook.settle(mapOf(today.minusDays(401) to mapOf(NoteKind.Body to Piece(mapOf(Measure.Sleep to 7.0)))), listOf(day(1, setOf("maps"), 7.0), day(0, setOf("maps"))), today, both)
        assertEquals("not today either: it isn't over", setOf(today.minusDays(1)), l.keys); val p = l.getValue(today.minusDays(1))
        assertEquals(emptySet<String>(), DayBook.row(today, p, setOf(NoteKind.Body))!!.tags); assertEquals(null, DayBook.row(today, p, setOf(NoteKind.Road))); assertEquals(day(1, setOf("maps"), 7.0), DayBook.row(today.minusDays(1), p, both))
    }
    @Test fun `it comes back as it was written`() { val l = DayBook.settle(emptyMap(), listOf(day(3, setOf("maps", "a \"b\""), 7.25), day(1, setOf("x"))), today, both); assertEquals(l, DayBook.parse(DayBook.text(l))) }

    @Test fun `an app isn't blamed because the phone only remembers it lately`() {
        // A month of days; short nights only in the last week. The app was used all month, but the phone knows only the last week of it.
        val r = Random(4); val l = (30L downTo 1L).map { ago -> val sleep = if (ago <= 7) 5.0 + r.nextDouble() else 7.0 + r.nextDouble(); val music = setOf(if (r.nextBoolean()) "a" else "b"); val apps = if (ago <= 7) setOf("chess") else emptySet()
            DayRow(today.minusDays(ago), mapOf(Measure.Sleep to sleep), music + apps, mapOf(NoteKind.Music to music, NoteKind.Phone to apps).filterValues { it.isNotEmpty() }) }
        val low = Links.low(Measure.Sleep); assertTrue(Links.to(Links.Web(l.map { it.copy(by = emptyMap()) }), low).any { it.cause == "chess" }); assertTrue(Links.to(Links.Web(l), low).none { it.cause == "chess" })
    }
    @Test fun `a year of days finds weaker links, and is quick`() {
        fun life(n: Int, seed: Int): List<DayRow> { val r = Random(seed); var late = false; return (n downTo 1).map { ago -> val sleep = 7.0 + r.nextDouble(-1.0, 1.0) - (if (late) 0.7 else 0.0); late = r.nextDouble() < 0.3
            DayRow(today.minusDays(ago.toLong()), mapOf(Measure.Sleep to sleep, Measure.Steps to r.nextDouble(2e3, 1.2e4), Measure.Screen to r.nextDouble(60.0, 400.0)), (0 until 300).filter { r.nextDouble() < 0.06 }.map { "song $it" }.toSet() + if (late) setOf("a late shift") else emptySet()) } }
        fun found(n: Int) = (0 until 10).count { s -> Links.to(Links.Web(life(n, s)), Links.low(Measure.Sleep)).any { it.cause == "a late shift" && it.before } }
        val month = found(30); val year = found(365); println("found in a month $month/10, in a year $year/10"); assertTrue("$month then $year", year >= 9 && year > month)
        val web = Links.Web(life(400, 1)); val t = System.nanoTime(); Links.all(web); val ms = (System.nanoTime() - t) / 1_000_000; println("a year in $ms ms"); assertTrue("$ms ms", ms < 3_000)
    }
}
