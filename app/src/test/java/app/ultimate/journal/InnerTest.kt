package app.ultimate.journal

import app.ultimate.health.*
import app.ultimate.voice.Say
import app.ultimate.voice.VoiceParser
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlin.math.abs

/** The journal, the check-ins and the seven centers as one thing. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class InnerTest {
    @get:Rule val tmp = TemporaryFolder()
    private val zone = ZoneId.of("America/Los_Angeles"); private val day = LocalDate.of(2026, 3, 20); private fun at(d: LocalDate, h: Int = 12) = d.atTime(h, 0).atZone(zone).toInstant().toEpochMilli()
    private fun page(id: Long, d: LocalDate, mood: Int?, text: String = "x", place: String = "") = JournalPage(id, at(d), text, mood, place = place)
    private fun check(d: LocalDate, mood: Int?, id: String = "c$d", practice: String? = null) = JournalEntry(id, d.toEpochDay(), at(d, 9), CheckInMode.FullCheckIn, emotional = mood, practice = practice)

    @Test fun `a page's mood and its check-in count once`() {
        val p = page(7, day, 5); val own = Inner.check(p, zone)!!; assertEquals("page-7", own.id); assertEquals(day.toEpochDay(), own.day); assertEquals(5, own.emotional); assertNull("words stay where they are", own.note); assertNull(Inner.check(p.copy(mood = null), zone))
        assertEquals(5.0, Inner.days(listOf(p), listOf(own), zone).getValue(day).mood!!, 0.0)
        assertEquals("the page is right when they differ", 2.0, Inner.days(listOf(p.copy(mood = 2)), listOf(own), zone).getValue(day).mood!!, 0.0)
        assertEquals("with another one it is the middle", 4.0, Inner.days(listOf(p), listOf(own, check(day, 3)), zone).getValue(day).mood!!, 0.0)
    }
    @Test fun `a check-in alone is a star, and centers come only from what was said`() {
        val e = YouJournalMath.chakraDirectEntry(day.toEpochDay(), ChakraCenter.Heart, 5, 1); val f = Inner.days(emptyList(), listOf(e), zone); assertEquals(setOf(ChakraCenter.Heart), f.getValue(day).centers.keys); assertEquals(0, f.getValue(day).level)
        val s = SkyMap.stars(emptyList(), YearMonth.from(day), zone, f).single(); assertEquals(20, s.day); assertEquals(5.0, s.centers.getValue(ChakraCenter.Heart), 0.0); assertTrue(Inner.days(listOf(page(1, day, null)), emptyList(), zone).isEmpty())
        assertEquals(mapOf(ChakraCenter.Heart to 5.0), Inner.month(f, YearMonth.from(day))); assertTrue(Inner.month(f, YearMonth.of(2026, 4)).isEmpty())
    }
    @Test fun `what goes with better days needs enough of them`() {
        fun l(n: Int) = (0 until n).map { i -> page(i + 1L, day.minusDays(i.toLong()), if (i % 3 == 0) 5 else 3, if (i % 3 == 0) "out #walks" else "in", "Home") }
        fun lifts(p: List<JournalPage>) = Inner.lifts(p, Inner.days(p, emptyList(), zone), zone, day)
        assertEquals(emptyList<Lift>(), lifts(l(9))); val x = lifts(l(12)).single(); assertEquals("Better on days with #walks: 5.0, other days 3.0 (4 of 12 days)", x.text)
        val c = (0 until 12).map { i -> check(day.minusDays(i.toLong()), if (i < 4) 2 else 4, practice = if (i < 4) "Swim" else null) }; assertFalse(Inner.lifts(emptyList(), Inner.days(emptyList(), c, zone), zone, day).single().up)
    }
    @Test fun `the store takes it and gives it back`() {
        val s = YouJournalStore(tmp.newFile().also { it.delete() }, InMemoryAesGcmCipher()); assertEquals(JournalWriteResult.Ok, s.upsert(Inner.check(page(3, day, 3), zone)!!)); val e = s.read().entries.single(); assertEquals(CheckInMode.Journal, e.mode); assertEquals("Okay", YouJournalMath.entrySummary(e))
        assertEquals("changing it isn't a second one", JournalWriteResult.Ok, s.upsert(Inner.check(page(3, day, 4), zone)!!)); assertEquals(4, s.read().entries.single().emotional); assertEquals(JournalWriteResult.Ok, s.delete("page-3")); assertEquals(JournalWriteResult.Ok, s.delete("page-3")); assertTrue(s.read().entries.isEmpty())
    }
    @Test fun `seven centers, two breaths each`() {
        assertEquals(140f, Rise.LONG); assertEquals(Rise.At(0, 0f, true, 4, 0), Rise.at(0f)); assertEquals(1f, Rise.at(4f).breath, 0.001f); assertFalse(Rise.at(4.1f).inward); assertEquals(6, Rise.at(4.01f).left); assertEquals(1, Rise.at(20.1f).step); assertEquals(6, Rise.at(500f).step)
        assertEquals(listOf("root", "crown"), listOf(Inner.RISING.first().id, Inner.RISING.last().id)); var last = 0f; for (i in 0 until 140 * 200) { val v = Rise.sound(i / 200.0); assertTrue(abs(v) < 0.45f) }
        // Silent where the note changes, so it can't click.
        for (n in 1..6) { last = maxOf(last, abs(Rise.sound(n * 20.0 - 0.001)), abs(Rise.sound(n * 20.0 + 0.001))) }; assertTrue("$last", last < 0.001f)
    }
    @Test fun `asking and finding`() { val p = VoiceParser(emptyList()); listOf("breathe with me", "balance my chakras", "guided breathing", "start a breathing exercise", "align my seven chakras").forEach { assertEquals(it, Say.Rise, p.parse(it)) }; listOf("open chakra", "breathe life into this photo", "dear diary, I could breathe today").forEach { assertNotEquals(it, Say.Rise, p.parse(it)) }
        assertEquals(ChakraCenter.ThirdEye, Inner.find("center:third_eye")); assertNull(Inner.find("rise")); assertNull(Inner.find(null)); ChakraCenter.entries.forEach { c -> assertEquals(3, (0..2).map { Inner.question(c, day, it) }.toSet().size) } }
}
