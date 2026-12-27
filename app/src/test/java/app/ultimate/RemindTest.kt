package app.ultimate

import app.ultimate.orb.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime

class RemindTest {
    // A Wednesday, 2:30 in the afternoon.
    private val now = LocalDateTime.of(2026, 3, 11, 14, 30)
    private fun read(s: String) = RemindWhen.read(s, now).let { "${it.text}|${it.at}|${it.again}" }

    @Test fun times() = """
        to call mom at 5|call mom|2026-03-11T17:00|Once
        at 5 to call mom|call mom|2026-03-11T17:00|Once
        to call mom at 2|call mom|2026-03-12T02:00|Once
        to call mom at 5:45 pm|call mom|2026-03-11T17:45|Once
        in 20 minutes to check the oven|check the oven|2026-03-11T14:50|Once
        to check the oven in 1 hour and 15 minutes|check the oven|2026-03-11T15:45|Once
        tomorrow to take out the trash|take out the trash|2026-03-12T09:00|Once
        to take out the trash tomorrow at 7|take out the trash|2026-03-12T07:00|Once
        tomorrow at 3 to pick up sam|pick up sam|2026-03-12T15:00|Once
        to stretch tomorrow morning|stretch|2026-03-12T08:00|Once
        tonight to charge the watch|charge the watch|2026-03-11T20:00|Once
        to lock up tonight at 10|lock up|2026-03-11T22:00|Once
        on friday to pay rent|pay rent|2026-03-13T09:00|Once
        to call the shop on wednesday at 10 am|call the shop|2026-03-18T10:00|Once
        to take my pills every day at 9 am|take my pills|2026-03-12T09:00|Daily
        every morning to drink water|drink water|2026-03-12T08:00|Daily
        every weekday at 8 am to clock in|clock in|2026-03-12T08:00|Workdays
        every monday at 6 pm to do laundry|do laundry|2026-03-16T18:00|Weekly
        to eat at noon|eat|2026-03-12T12:00|Once
        to sleep at midnight|sleep|2026-03-12T00:00|Once
        to buy milk later|buy milk|2026-03-11T16:30|Once
        to buy 2 tickets|buy 2 tickets|null|Once
        to meet at 12 main street|meet at 12 main street|null|Once
    """.trimIndent().lines().forEach { l -> val (say, want) = l.trim().split("|", limit = 2); assertEquals(say, want, read(say)) }

    @Test fun workdaysSkipTheWeekendAndDaysDoNotDrift() {
        val fri = LocalDateTime.of(2026, 3, 13, 8, 0)
        assertEquals(LocalDateTime.of(2026, 3, 16, 8, 0), RemindWhen.next(fri, Again.Workdays, fri.plusMinutes(1)))
        assertEquals(LocalDateTime.of(2026, 3, 21, 8, 0), RemindWhen.next(fri, Again.Daily, LocalDateTime.of(2026, 3, 20, 12, 0)))
        assertNull(RemindWhen.next(fri, Again.Once, fri))
    }

    private val t0 = 1_800_000_000_000L; private val MIN = 60_000L
    @org.junit.Test fun `it tells you who liked your stuff, once`() {
        val f = day(14).copy(cheer = "5 people liked your video on TikTok."); val t = Thoughts.pick(f, ThoughtMemory(), Chatty.Some)!!
        org.junit.Assert.assertEquals(ThoughtKind.Cheer, t.kind); org.junit.Assert.assertEquals("5 people liked your video on TikTok.", t.text)
        // Said already, or you asked for quiet.
        org.junit.Assert.assertNotEquals(ThoughtKind.Cheer, Thoughts.pick(f, ThoughtMemory(said = listOf(t.key)), Chatty.Some)?.kind); org.junit.Assert.assertNull(Thoughts.pick(f, ThoughtMemory(), Chatty.Quiet))
    }
    private fun day(h: Int) = DayFacts(t0, "2026-03-11", h)
    private fun pick(f: DayFacts, m: ThoughtMemory = ThoughtMemory(), c: Chatty = Chatty.Some) = Thoughts.pick(f, m, c)

    @Test fun saysNothingWithoutAReason() { assertNull(pick(day(12))); assertNull(pick(day(21))); assertNull(pick(day(2).copy(battery = 5))) }
    @Test fun aMeetingDoesNotWaitItsTurn() {
        val f = day(12).copy(event = Happening(1, "Standup", t0 + 20 * MIN, "3 PM", "5 Oak St")); val m = ThoughtMemory(lastAt = t0 - MIN, day = f.date, today = 4)
        val t = pick(f, m)!!; assertEquals("Standup in 20 minutes", t.text); assertEquals("Directions", t.choices[0].label)
        assertNull(pick(f, m.said(t, f))); assertNull(pick(f, m, Chatty.Quiet))
    }
    @Test fun keepsItsDistance() {
        val f = day(14); assertEquals(ThoughtKind.HowAreYou, pick(f)!!.kind)
        assertNull(pick(f, ThoughtMemory(lastAt = t0 - 80 * MIN))); assertNotNull(pick(f, ThoughtMemory(lastAt = t0 - 80 * MIN), Chatty.Lots))
        assertNull(pick(f, ThoughtMemory(day = f.date, today = 4))); assertNotNull(pick(f, ThoughtMemory(day = "2026-03-10", today = 4)))
    }
    @Test fun closedThreeTimesItRests() {
        val f = day(14); var m = ThoughtMemory(); repeat(3) { m = m.closed(ThoughtKind.HowAreYou, t0) }
        assertNull(pick(f, m)); assertNotNull(pick(f.copy(now = t0 + 8 * 86_400_000L), m))
        var n = ThoughtMemory(); repeat(2) { n = n.closed(ThoughtKind.HowAreYou, t0) }; n = n.liked(ThoughtKind.HowAreYou).closed(ThoughtKind.HowAreYou, t0); assertNotNull(pick(f, n))
    }
    @Test fun alarmOnlyWhenNoneComesFirst() {
        val f = day(21).copy(firstTomorrow = Happening(2, "Dentist", t0 + 600 * MIN, "8 AM"))
        assertEquals(ThoughtKind.Evening, pick(f)!!.kind); assertNull(pick(f.copy(alarmAt = t0 + 500 * MIN))); assertNotNull(pick(f.copy(alarmAt = t0 + 700 * MIN)))
    }
    @Test fun asksTwiceAboutAReminderEvenWhenQuiet() {
        val r = Reminder(9, "Call mom", t0, rang = t0 - 50 * MIN); val f = day(12)
        assertNotNull(pick(f.copy(waiting = r), c = Chatty.Quiet)); assertNull(pick(f.copy(waiting = r.copy(rang = t0 - 10 * MIN)))); assertNull(pick(f.copy(waiting = r.copy(nags = 2, rang = t0 - 500 * MIN))))
    }
    @Test fun morningClaimsAnEmptyDayOnlyWhenItCanSeeTheCalendar() { assertEquals("Good morning!", pick(day(8))!!.text); assertTrue("Nothing on" in pick(day(8).copy(calendar = true))!!.text) }

    @Test fun whatHeNoticedAtNight() {
        val f = DayFacts(1_800_000_000_000L, "2027-01-15", 8, noticed = "2027-01-14" to "Sleep has been below your usual 7 h 0 min for 4 days in a row.")
        val m = ThoughtMemory(said = listOf("morning:2027-01-15")); val t = Thoughts.pick(f, m, Chatty.Lots)!!
        assertEquals(ThoughtKind.Noticed, t.kind); assertEquals(ThoughtDo.Diary, t.choices.first().what); assertEquals("2027-01-14", t.choices.first().arg)
        assertTrue("once", Thoughts.pick(f, m.copy(said = m.said + t.key), Chatty.Lots)?.kind != ThoughtKind.Noticed); assertTrue("not in the afternoon", Thoughts.pick(f.copy(hour = 15), m, Chatty.Lots)?.kind != ThoughtKind.Noticed)
    }
    @Test fun heAsksWhyAndTellsTheWeek() {
        val f = DayFacts(1_800_000_000_000L, "2027-01-15", 8, noticed = "2027-01-14" to "Yesterday stood out."); val m = ThoughtMemory(said = listOf("morning:2027-01-15"))
        assertEquals("Yesterday stood out. Do you know why?", Thoughts.pick(f.copy(wonders = true), m, Chatty.Lots)!!.text); assertEquals("Yesterday stood out.", Thoughts.pick(f, m, Chatty.Lots)!!.text)
        val w = Thoughts.pick(f.copy(noticed = null, week = "2027-01-09"), m, Chatty.Lots)!!; assertEquals("week:2027-01-09", w.choices.first().arg); assertNotEquals(w.key, Thoughts.pick(f.copy(noticed = null, week = "2027-01-09"), m.copy(said = m.said + w.key), Chatty.Lots)?.key)
    }
}
