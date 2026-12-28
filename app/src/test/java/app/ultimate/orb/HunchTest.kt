package app.ultimate.orb

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class HunchTest {
    private val z = ZoneId.of("America/Los_Angeles")
    /** A Wednesday. */ private val today = LocalDate.of(2027, 3, 24)
    private fun at(d: LocalDate, h: Int, m: Int = 0) = d.atTime(h, m).atZone(z).toInstant().toEpochMilli()
    private fun look(d: LocalDate, h: Int, battery: Int? = 60, loud: Boolean = true, alarm: Long? = null, charging: Boolean = false) = Glimpse(at(d, h, 10), battery, charging, loud, alarm)
    private fun days(n: Int, f: (LocalDate) -> List<Glimpse>): List<DayMark> { var l = emptyList<DayMark>(); for (i in n downTo 1) f(today.minusDays(i.toLong())).forEach { l = Hunch.note(l, it, z) }; return l }
    private fun tell(l: List<DayMark>, g: Glimpse) = Hunch.tell(Hunch.note(l, g, z), g, z, false)

    @Test fun `a night without the alarm it always has`() {
        val l = days(14) { d -> listOf(look(d, 21, alarm = if (d.plusDays(1).dayOfWeek.value >= 6) null else at(d.plusDays(1), 6, 30))) }
        val t = tell(l, look(today, 21))!!; assertEquals("No alarm for tomorrow. You had one on 10 of the last 10 nights like this, mostly around 6:30 AM.", t.text)
        assertEquals(ThoughtDo.Alarm, t.choices[0].what); assertEquals(at(today.plusDays(1), 6, 30), t.choices[0].arg.toLong())
        assertNull("it is set", tell(l, look(today, 21, alarm = at(today.plusDays(1), 7)))); assertNull("too early to say", tell(l, look(today, 18)))
        assertNull("Friday nights never had one", tell(l, look(today.plusDays(2), 21))); assertNotNull("an alarm for the day after doesn't wake you tomorrow", tell(l, look(today, 21, alarm = at(today.plusDays(2), 7))))
    }
    @Test fun `a weekday of its own`() {
        // Free on Thursdays, so on Wednesday night there is never one; every other weekday there is.
        val l = days(40) { d -> listOf(look(d, 21, alarm = if (d.dayOfWeek == today.dayOfWeek) null else at(d.plusDays(1), 5))) }
        assertNull(tell(l, look(today, 21))); assertEquals("No alarm for tomorrow. You had one on the last 5 Thursday nights, mostly around 5:00 AM.", tell(l, look(today.plusDays(1), 21))!!.text)
    }
    @Test fun `it knows nothing yet, so it says nothing`() { val l = days(5) { listOf(look(it, 21, alarm = at(it.plusDays(1), 6))) }; assertNull(tell(l, look(today, 21))); assertNull(tell(emptyList(), look(today, 15, 30, loud = false))) }
    @Test fun `a battery that is much lower than at this hour`() {
        val l = days(12) { d -> listOf(look(d, 15, 60 + d.dayOfMonth % 5)) }
        val t = tell(l, look(today, 15, 34))!!; assertTrue(t.text, t.text.startsWith("I'm at 34%. Around this time I'm usually at 62%.")); assertEquals("tune", t.choices[0].arg)
        assertNull("a bit lower is nothing", tell(l, look(today, 15, 48))); assertNull("on the charger", tell(l, look(today, 15, 34, charging = true))); assertNull("an hour nobody knows", tell(l, look(today, 11, 34))); assertNull("he says that anyway", tell(l, look(today, 15, 19)))
        val wild = days(12) { d -> listOf(look(d, 15, if (d.dayOfMonth % 3 == 0) 30 else 75)) }; assertNull("it is often that low", tell(wild, look(today, 15, 34)))
    }
    @Test fun `the sound still off`() {
        val l = days(10) { d -> (8..18).map { h -> look(d, h) } }; var t = l; for (h in 13..14) t = Hunch.note(t, look(today, h, loud = false), z)
        assertEquals(ThoughtDo.Sound, tell(t, look(today, 15, loud = false))!!.choices[0].what); assertNull("only just", tell(Hunch.note(l, look(today, 14), z), look(today, 15, loud = false))); assertNull(tell(t, look(today, 15)))
        val quiet = days(10) { d -> (8..18).map { h -> look(d, h, loud = false) } }; assertNull("someone who never has it on", tell(quiet, look(today, 15, loud = false)))
    }
    @Test fun `kept and read back, and old days go`() { val l = days(60) { listOf(look(it, 9), look(it, 21, alarm = at(it.plusDays(1), 6, 5))) }; assertTrue(l.size <= Hunch.KEEP + 1); assertEquals(l, Hunch.read(Hunch.write(l))); assertEquals(365, l.last().alarm); assertEquals(emptyList<DayMark>(), Hunch.read("junk\nmore\tjunk")) }
    @Test fun `it goes with the others`() {
        val h = Thought(ThoughtKind.Hunch, "hunch:x", "Different"); val f = DayFacts(at(today, 15), today.toString(), 15, hunch = h)
        assertEquals(h, Thoughts.pick(f, ThoughtMemory(), Chatty.Some)); assertNull(Thoughts.pick(f, ThoughtMemory(), Chatty.Quiet)); assertNotEquals(h, Thoughts.pick(f, ThoughtMemory(said = listOf("hunch:x")), Chatty.Some))
        // The calendar knows when tomorrow starts: that line instead, not both.
        val g = f.copy(hour = 21, firstTomorrow = Happening(1, "Dentist", at(today.plusDays(1), 9), "9:00 AM")); assertEquals(ThoughtKind.Evening, Thoughts.pick(g, ThoughtMemory(), Chatty.Some)!!.kind)
    }
}
