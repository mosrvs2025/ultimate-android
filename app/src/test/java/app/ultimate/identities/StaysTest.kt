package app.ultimate.identities

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class StaysTest {
    private val z = ZoneId.of("America/Los_Angeles")
    /** Monday 5 January 2026 is day 0. */
    private fun t(day: Int, h: Int, m: Int = 0) = LocalDate.of(2026, 1, 5).plusDays(day.toLong()).atTime(h, m).atZone(z).toInstant().toEpochMilli()
    private fun clock(ms: Long) = java.time.Instant.ofEpochMilli(ms).atZone(z).toLocalTime().toString()
    private val names = mapOf("h" to "Home", "w" to "Work")
    /** Looks every quarter of an hour. */
    private fun List<Stay>.look(p: String?, from: Long, to: Long, car: Boolean = false): List<Stay> { var l = this; var a = from; while (a <= to) { l = Stays.note(l, p, a, car); a += 15 * 60_000 }; return l }
    private fun workday(all: List<Stay>, d: Int, late: Int = 0) = all.look("h", t(d, 6), t(d, 7, 30)).look(null, t(d, 7, 45), t(d, 7, 45), true).look("w", t(d, 8), t(d, 16, 30) + late * 60_000L).look(null, t(d, 17, 15), t(d, 17, 15), true).look("h", t(d, 17, 30), t(d, 23, 45))

    @Test fun aDayComesOutAsYouLivedIt() {
        val l = Stays.day(workday(emptyList(), 0), LocalDate.of(2026, 1, 5), z)
        assertEquals(listOf("h", "w", "h"), l.map { it.place }); assertEquals("08:00", clock(l[1].from)); assertEquals("16:30", clock(l[1].to))
    }
    @Test fun aQuietNightIsOneStayAndCountsForBothDays() {
        val l = emptyList<Stay>().look("h", t(0, 20), t(0, 23)).look("h", t(1, 7), t(1, 8)); assertEquals(1, l.size)
        val a = Stays.day(l, LocalDate.of(2026, 1, 5), z).single(); val b = Stays.day(l, LocalDate.of(2026, 1, 6), z).single(); assertEquals(a.to, b.from); assertEquals("00:00", clock(b.from))
        assertEquals(2, emptyList<Stay>().look("h", t(0, 8), t(0, 9)).look("h", t(0, 20), t(0, 21)).size)
    }
    @Test fun aWalkAroundTheBuildingIsNotLeavingButADriveIs() {
        val at = emptyList<Stay>().look("w", t(0, 8), t(0, 10))
        assertEquals(1, at.look(null, t(0, 10, 10), t(0, 10, 40)).look("w", t(0, 10, 50), t(0, 12)).size)
        assertEquals(2, at.look(null, t(0, 10, 10), t(0, 11, 40)).look("w", t(0, 11, 50), t(0, 12)).size)
        assertEquals(2, at.look(null, t(0, 10, 10), t(0, 10, 25), true).look("w", t(0, 10, 40), t(0, 12)).size)
        // Walked to the car first.
        assertEquals(2, at.look(null, t(0, 10, 5), t(0, 10, 5)).look(null, t(0, 10, 10), t(0, 10, 10), true).look("w", t(0, 10, 40), t(0, 12)).size)
    }
    @Test fun aMixUpInTheMiddleLeavesNoTrace() {
        val l = Stays.note(emptyList<Stay>().look("w", t(0, 8), t(0, 10)), "h", t(0, 10, 10)).look("w", t(0, 10, 20), t(0, 12)); assertEquals(1, l.size); assertEquals("08:00", clock(l[0].from)); assertTrue(l[0].open)
    }
    @Test fun turningItOffDoesNotCountTheTimeUntilItIsBackOn() {
        val l = Stays.close(emptyList<Stay>().look("h", t(0, 8), t(0, 10))); assertNull(Stays.here(l, "h")); assertEquals(2, l.look("h", t(0, 12), t(0, 13)).size); assertEquals("10:00", clock(l[0].to))
    }
    @Test fun itSaysWhenYouUsuallyLeaveOnlyOnceItKnows() {
        var l = emptyList<Stay>(); for (d in 0..2) l = workday(l, d); val third = workday(l, 3); val now = t(4, 12)
        fun today(b: List<Stay>) = b.look("h", t(4, 6), t(4, 7, 30)).look(null, t(4, 7, 45), t(4, 7, 45), true).look("w", t(4, 8, 15), now)
        assertNull(today(l).let { Stays.leaves(it, it.last(), z) })
        val all = today(third); val s = Stays.here(all, "w")!!; assertEquals("16:30", clock(Stays.leaves(all, s, z)!!)); assertEquals("h", Stays.next(all, s, z))
        val more = StaysWords.more(all, s, now, z, ::clock) { names[it] }
        assertEquals("You usually leave around 16:30, then Home", more[0]); assertEquals("Last time: yesterday, for 8 h 30 min", more[1]); assertEquals("38 h here in the last seven days", more[2])
        assertEquals("You've usually left by 16:30", StaysWords.more(all, s, t(4, 18), z, ::clock) { names[it] }[0])
    }
    @Test fun aTapTenMinutesBeforeYouUsuallyLeave() {
        var l = emptyList<Stay>(); for (d in 0..3) l = workday(l, d)
        val noon = t(4, 12); val all = l.look("h", t(4, 6), t(4, 7, 30)).look(null, t(4, 7, 45), t(4, 7, 45), true).look("w", t(4, 8, 15), noon)
        val n = LeaveSoon.next(all, noon, z)!!; assertEquals("16:20", clock(LeaveSoon.tapAt(n, noon)!!)); assertEquals("h", n.to)
        assertEquals("About time to go" to "You usually leave around 16:30, then Home.", LeaveSoon.words(n, ::clock) { names[it] })
        assertEquals("A place without a name isn't mentioned", "You usually leave around 16:30.", LeaveSoon.words(n, ::clock) { null }.second)
        // Late, but not too late; after that it keeps quiet.
        assertEquals("16:25", clock(LeaveSoon.tapAt(n, t(4, 16, 25))!!)); assertNull(LeaveSoon.tapAt(n, t(4, 16, 30))); assertNull(LeaveSoon.next(all, t(4, 16, 40), z))
        assertTrue(LeaveSoon.still(all, all.last().from, noon)); assertTrue("Left already", !LeaveSoon.still(all.look(null, t(4, 12, 15), t(4, 12, 15), true), all.last().from, t(4, 12, 20)))
        assertTrue("Not seen for hours", !LeaveSoon.still(all, all.last().from, t(4, 16, 20)))
        assertNull("Hours before", LeaveSoon.line(n, noon, ::clock)); assertEquals("You usually leave at 16:30", LeaveSoon.line(n, t(4, 15), ::clock))
        assertNull("Two days aren't a habit", LeaveSoon.next(workday(workday(emptyList(), 0), 1).look("w", t(2, 8), t(2, 9)), t(2, 9), z))
    }
    @Test fun theWatchHearsItInOneLine() {
        assertEquals("You usually leave at 16:30", app.ultimate.air.LeaveWire.read(app.ultimate.air.LeaveWire.write("You usually leave at 16:30")))
        assertEquals("", app.ultimate.air.LeaveWire.read(app.ultimate.air.LeaveWire.write(null))); assertNull(app.ultimate.air.LeaveWire.read("now:1"))
    }
    @Test fun daysThatDifferSayNothing() {
        var l = emptyList<Stay>(); listOf(0, 0, 180, 300).forEachIndexed { d, late -> l = l.look("w", t(d, 8), t(d, 12) + late * 60_000L).look(null, t(d, 18), t(d, 18), true) }
        l = l.look("w", t(4, 8), t(4, 9)); assertNull(Stays.leaves(l, l.last(), z))
    }
    @Test fun aWeekendIsNotAWorkday() { var l = emptyList<Stay>(); for (d in 0..4) l = workday(l, d); l = l.look("w", t(5, 8), t(5, 9)); assertNull(Stays.leaves(l, l.last(), z)) }
    @Test fun overnightEndsTheNextMorning() {
        var l = emptyList<Stay>(); for (d in 0..3) l = l.look("h", t(d, 18), t(d, 23)).look("h", t(d + 1, 7), t(d + 1, 7, 30)).look(null, t(d + 1, 7, 45), t(d + 1, 7, 45), true)
        l = l.look("h", t(4, 18, 15), t(4, 21)); assertEquals(ZonedDateTime.of(2026, 1, 10, 7, 30, 0, 0, z).toInstant().toEpochMilli(), Stays.leaves(l, l.last(), z))
    }
    @Test fun correctingJoiningAndForgettingReachIt() {
        val l = emptyList<Stay>().look("x", t(0, 8), t(0, 9)); assertEquals("w", Stays.fix(l, "x", "w").single().place); assertEquals("x", Stays.fix(l, null, "w").single().place)
        assertEquals("w", Stays.join(l, "x", "w").single().place); assertTrue(Stays.forget(l, "x").isEmpty()); assertTrue(Stays.prune(l, t(120, 0)).isEmpty())
    }
    @Test fun aBrokenLineDoesNotTakeTheRestWithIt() { val l = workday(emptyList(), 0); assertEquals(l, StaysText.read(StaysText.write(l))); assertEquals(l, StaysText.read("junk\nh\tx\t1\t2\t0\n" + StaysText.write(l))) }
    @Test fun alfieHearsNamesAndNeverAnUnnamedPlace() {
        val l = Stays.day(workday(emptyList(), 0) + Stay("unnamed", t(0, 23, 50), t(0, 23, 58), t(0, 23, 58)), LocalDate.of(2026, 1, 5), z)
        assertEquals(listOf("at Home from 06:00 to 07:30 (1 h 30 min)", "at Work from 08:00 to 16:30 (8 h 30 min)"), StaysWords.told(l, ::clock) { names[it] }.take(2)); assertEquals(3, StaysWords.told(l, ::clock) { names[it] }.size)
    }
    @Test fun asleepIsStillAtThePlace() { val l = emptyList<Stay>().look("h", t(0, 20), t(0, 23)); assertEquals("h", Stays.at(l, IdentityId.SLEEPING)); assertNull(Stays.at(l, IdentityId.UNKNOWN)) }
}
