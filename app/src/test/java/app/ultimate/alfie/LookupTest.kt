package app.ultimate.alfie

import app.ultimate.ask.AskWhen
import app.ultimate.weather.Air
import app.ultimate.weather.Hour
import app.ultimate.weather.Weather
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What he looks up before he answers. All days are made up. */
class LookupTest {
    private val zone = ZoneId.of("America/Denver"); private val today = LocalDate.of(2026, 6, 10) // a Wednesday
    private fun ms(d: LocalDate, h: Int) = d.atTime(h, 0).atZone(zone).toInstant().toEpochMilli(); private val now = ms(today, 15)
    private fun labels(q: String) = Lookup.windows(q, now, zone).map { it.label }
    private fun ask(q: String, days: List<DayRow>) = Lookup.numbers(q, Lookup.windows(q, now, zone), days, zone) { true }.map { it.text }
    private val days = (1L..20L).map { a -> val d = today.minusDays(a); DayRow(d, mapOf(Measure.Steps to if (a == 1L) 9_120.0 else if (a == 5L) 4_300.0 else 6_000.0, Measure.Sleep to 7.0)) }.reversed() + DayRow(today, mapOf(Measure.Sleep to 5.2))

    @Test fun `two days in one question are both looked at`() {
        assertEquals(listOf("yesterday", "on Friday"), labels("Did I walk more yesterday than Friday?")); assertEquals(listOf("last week", "this week"), labels("Did I sleep better last week or this week?")); assertEquals(emptyList<String>(), labels("What do you know about me?"))
        assertEquals(listOf("Steps: 9,120 steps yesterday, 4,300 steps on Friday. That is more yesterday than on Friday"), ask("Did I walk more yesterday than Friday?", days))
        assertEquals("the days run up to the phone, never him", listOf("Steps: 4,300 steps on Friday, 9,120 steps yesterday. That is less on Friday than yesterday"), ask("Did I take more steps Friday than yesterday?", days))
    }
    @Test fun `Friday is ahead when it is about what comes`() {
        fun day(q: String) = Lookup.windows(q, now, zone).single().from
        assertEquals(ms(today.plusDays(2), 0), day("Is Friday a good day to see Leo?")); assertEquals(ms(today.minusDays(5), 0), day("How was Friday, did I walk a lot?")); assertEquals(ms(today.plusDays(2), 0), day("Can I sleep in on Friday?"))
    }
    @Test fun `a plain number is said by the phone`() {
        fun lead(q: String) = Lookup.lead(q, days, now, zone) { true }?.first
        assertEquals("You took 9,120 steps yesterday, more than your usual 6,000 steps.", lead("How many steps did I take yesterday?")); assertEquals("You slept 5 hours 12 minutes last night, less than your usual 7 hours.", lead("How long did I sleep last night?"))
        assertEquals("You took 9,120 steps yesterday and 4,300 steps on Friday, so more yesterday.", lead("Did I walk more yesterday than Friday?")); assertEquals("You slept 7 hours a night last week, about your usual.", lead("How much did I sleep last week?"))
        for (q in listOf("Why did I sleep so badly last night?", "How long was I at the library yesterday?", "How much did I walk with Leo yesterday?", "How many photos of Leo did I take yesterday?", "What did I do yesterday?", "How many steps did I take?", "How much was I on my phone yesterday?", "How is my sleep?")) assertEquals(q, null, lead(q))
        val today = days.dropLast(1) + DayRow(today, mapOf(Measure.Steps to 2_000.0, Measure.Screen to 95.0)); assertEquals("You took 2,000 steps today so far.", Lookup.lead("How many steps did I take today?", today, now, zone) { true }?.first); assertEquals("You were on your phone for 1 hour 35 minutes today so far.", Lookup.lead("how much was I on my phone today", today, now, zone) { true }?.first)
        assertEquals("what is switched off stays out", null, Lookup.lead("How many steps did I take yesterday?", days, now, zone) { it != NoteKind.Body })
    }
    @Test fun `last night is the night you woke up from`() { assertEquals(listOf("Sleep: 5 h 12 min last night, less than your usual 7 h 0 min"), ask("How did I sleep last night?", days)); assertEquals(emptyList<String>(), ask("How did I sleep last night?", days.dropLast(1))) }
    @Test fun `the sky only when it matters`() { listOf("Do I need to leave early tomorrow?", "Should I wear a jacket tonight?", "Can I bike to work tomorrow?").forEach { assertTrue(it, Lookup.sky(it)) }; listOf("What did I listen to yesterday?", "Who texted me today?").forEach { assertTrue(it, !Lookup.sky(it)) } }
    @Test fun `when it rains tomorrow`() {
        val t = today.plusDays(1); val w = Weather(now, 20.0, null, Air.Clear, 0, null, (0..23).map { h -> Hour(ms(t, h), 5.0 + h / 2, if (h in 8..11) Air.Rain else Air.Cloudy, if (h in 8..11) 80 else 5, 90, null) }, emptyList())
        fun say(q: String) = Lookup.weather(w, Lookup.windows(q, now, zone).single(), now, zone, true, false)?.text
        assertEquals("Tomorrow: 41\u00B0 to 61\u00B0, rain from 8 AM to 12 PM", say("Do I need a coat tomorrow?")); assertEquals("not that far ahead", null, say("Do I need a coat next Friday?"))
        assertEquals(null, Lookup.weather(w, AskWhen(now, now + 3_600_000, "now"), now, zone, true, false))
    }
    @Test fun `plans come with the free hours and the rain`() {
        val t = today.plusDays(1); fun e(n: String, a: Long, b: Long) = app.ultimate.schedule.CalEvent(1, n, a, b, false, 1, "")
        val w = Weather(now, 20.0, null, Air.Clear, 0, null, (0..23).map { h -> Hour(ms(t, h), 9.0, if (h in 8..11) Air.Rain else Air.Cloudy, if (h in 8..11) 80 else 5, 90, null) }, emptyList())
        val at = Lookup.windows("Do I need to leave early tomorrow?", now, zone).single(); val l = listOf(e("Work", ms(t, 14), ms(t, 22) + 1_800_000), e("Dentist", ms(t, 9), ms(t, 10)))
        assertEquals("Tomorrow: Dentist, 9 AM to 10 AM; Work, 2 PM to 10:30 PM. Free before 9 AM, 10 AM to 2 PM. It is wet when Dentist starts, it is dry when Work starts", Lookup.plans(l, at, w, now, zone, false).text)
        assertEquals("Tomorrow: Work, 2 PM to 10:30 PM. Free before 2 PM", Lookup.plans(l.take(1), at, null, now, zone, false).text); assertEquals("Tomorrow: nothing on the calendar", Lookup.plans(emptyList(), at, w, now, zone, false).text)
        val tonight = Lookup.windows("Am I free tonight?", now, zone).single(); assertEquals("Tonight: Dinner, 6 PM to 8 PM. Free after 8 PM", Lookup.plans(listOf(e("Dinner", ms(today, 18), ms(today, 20))), tonight, null, now, zone, false).text)
    }
}
