package app.ultimate.launcher

import app.ultimate.footprint.Played
import app.ultimate.inbox.Rec
import app.ultimate.keeps.Keepsake
import app.ultimate.tune.BatterySample
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

@OptIn(ExperimentalCoroutinesApi::class)
class DayDigTest {
    private val z = ZoneId.systemDefault(); private val date = LocalDate.of(2026, 12, 23)
    private fun at(h: Int, m: Int = 0, d: Long = 0) = date.plusDays(d).atTime(h, m).atZone(z).toInstant().toEpochMilli()
    private fun power(h: Int, pct: Int, charging: Boolean = false) = BatterySample(at(h), pct, charging)

    @Test fun `a wobbly slide stays on today, a pull goes a day at a time`() {
        assertEquals(0, DayDig.days(50f)); assertEquals(0, DayDig.days(-50f)); assertEquals(-1, DayDig.days(61f)); assertEquals(-2, DayDig.days(84f)); assertEquals(1, DayDig.days(-61f)); assertEquals(-28, DayDig.days(5_000f)); assertEquals(7, DayDig.days(-5_000f)); assertEquals(-4, DayDig.days(61f, -3))
    }
    @Test fun `another day is the whole of it, at the same time of day`() {
        val s = DayDig.span(at(15), z, -3); assertEquals(at(0, 0, -3), s.first); assertEquals(at(23, 59, -3), s.last); assertEquals(DayRide.span(at(15), z), DayDig.span(at(15), z, 0)); assertEquals(at(18, 20, -3), DayDig.shift(at(18, 20), z, -3)); assertEquals(-3, DayDig.daysTo(at(1, 0, -3), at(23), z))
        val london = ZoneId.of("Europe/London"); val spring = LocalDate.of(2026, 3, 30).atTime(9, 0).atZone(london); assertEquals("clocks going forward don't move nine o'clock", 9, java.time.Instant.ofEpochMilli(DayDig.shift(spring.toInstant().toEpochMilli(), london, -2)).atZone(london).hour)
    }
    @Test fun `days have names`() { assertEquals("Yesterday", DayDig.name(at(15), z, -1)); assertEquals("Friday 18 Dec", DayDig.name(at(15), z, -5, Locale.UK)) }

    @Test fun `the battery then is what was read near it`() { val f = DayFacts(at(15), z, battery = listOf(power(9, 82), power(12, 60, true))); assertEquals("82% battery", DayDig.battery(f, at(9, 20))); assertEquals("60% battery, charging", DayDig.battery(f, at(12))); assertNull(DayDig.battery(f, at(10, 30))) }
    @Test fun `ahead it is only said from a measured rate, near enough, off the charger`() {
        val f = DayFacts(at(15), z, battery = listOf(power(15, 60)), drain = 8f); assertEquals("about 35% battery left", DayDig.battery(f, at(18))); assertEquals("battery empty by then, at this rate", DayDig.battery(f, at(22, 40)))
        assertNull(DayDig.battery(f.copy(drain = null), at(18))); assertNull(DayDig.battery(f.copy(battery = listOf(power(15, 60, true))), at(18))); assertNull(DayDig.battery(f, at(9, 0, 1))); assertNull("an old reading is not now", DayDig.battery(f.copy(battery = listOf(power(13, 60))), at(18)))
    }
    @Test fun `where you usually are needs enough to go on`() {
        fun p(n: String, c: Int) = UsualPlace(n, List(24) { if (it == 18) c else 0 })
        assertEquals("usually at Home", UsualHours.line(listOf(p("Home", 9), p("Gym", 2)), 18)); assertNull(UsualHours.line(listOf(p("Home", 3), p("Gym", 3)), 18)); assertNull(UsualHours.line(listOf(p("Home", 4)), 18)); assertEquals(emptyList<Any>(), UsualHours.at(listOf(p("Home", 9)), 3))
        assertEquals("two places of one name count together", 1, UsualHours.at(listOf(p("Home", 9), p("Home", 9)), 18).size)
        assertEquals("Usually at Home", DayDig.then(DayFacts(at(15), z, places = listOf(p("Home", 9))), at(18))); assertNull("the past isn't guessed", DayDig.then(DayFacts(at(20), z, places = listOf(p("Home", 9))), at(18)))
    }

    private fun rec(who: String, h: Int, d: Long, said: String) = Rec("m", "Messages", at(h, 0, d), who, said)
    private val chat = DayFacts(at(15), z, notices = listOf(rec("Ana", 9, 0, "Lunch?"), rec("Ana", 20, -4, "Home safe"), rec("Sam", 11, -2, "ok"), rec("Ana", 8, -9, "Happy birthday")), played = listOf(Played("s", "Song", "Band", at(10, 0, -1), 60_000), Played("s", "song", "Band", at(10), 60_000)),
        keeps = listOf(Keepsake(at(13), "Snow", "the park")), photos = listOf(at(12) to "a", at(12, 10) to "b", at(14) to "c"))
    private val wide = at(0, 0, -28)..at(15)

    @Test fun `a thread is one person, or one song, in order, with what was said`() {
        val all = DayRide.marks(chat, wide); val ana = all.last { it.who == "Ana" }; val t = Threads.of(ana, all); assertEquals(listOf("Happy birthday", "Home safe", "Lunch?"), t.marks.map { it.said }); assertEquals("Ana, Messages", t.title); assertEquals("3 of 3", t.count(ana.at)); assertEquals("Home safe", t.step(ana.at, -1)!!.said); assertNull(t.step(ana.at, 1))
        assertEquals(2, Threads.of(all.first { it.kind == MarkKind.Played }, all).marks.size); assertFalse(Threads.can(DayMark(MarkKind.Alarm, 1, 1, "Alarm", "")))
        assertEquals(t.marks.first(), t.near(0f)); assertEquals(t.marks.last(), t.near(1f))
    }
    @Test fun `photos close together are one line, and moments have their words`() { val m = DayRide.marks(chat); assertEquals(listOf("2 photos", "A photo"), m.filter { it.kind == MarkKind.Photo }.map { it.title }); assertEquals("Snow", m.single { it.kind == MarkKind.Keep }.title) }

    @Test fun `sliding down shows that day, comes back, and reads each day once`() = runTest {
        val read = ArrayList<Long>(); val day = DayTravel(this, { at(15) }, { m, _ -> DayRide.marks(chat, wide).filter { it.kind == m.kind } }) { _, s -> read += s.first; chat }; day.motion = false
        day.hold(); advanceUntilIdle(); assertEquals(0, day.days); assertTrue(day.day(-4)); assertTrue(day.busy); advanceUntilIdle(); assertFalse(day.busy); assertEquals(at(15, 0, -4), day.at); assertEquals(listOf("Home safe"), day.marks.map { it.said }.filter { it.isNotEmpty() })
        assertFalse(day.day(-4)); day.day(-3); day.day(-2); day.day(-4); advanceUntilIdle(); assertEquals("days only crossed aren't read", 2, read.size)
        day.letGo(); advanceTimeBy(DayTravel.LONG - 500); assertTrue(day.on); advanceUntilIdle(); assertFalse(day.on); assertEquals(0, day.days); assertEquals(at(15), day.at)
    }
    @Test fun `pulling a line follows it to another day`() = runTest {
        val day = DayTravel(this, { at(15) }, { m, _ -> DayRide.marks(chat, wide).filter { it.kind == m.kind } }) { _, _ -> chat }; day.motion = false; day.hold(); advanceUntilIdle()
        val ana = day.marks.first { it.who == "Ana" }; day.pull(ana, -1); advanceUntilIdle(); assertEquals(-4, day.days); assertEquals(at(20, 0, -4), day.at); assertEquals("2 of 3", day.thread!!.count(day.at))
        day.letThreadGo(); assertNull(day.thread); val snow = DayRide.marks(chat).single { it.kind == MarkKind.Keep }; day.pull(snow, 1); advanceUntilIdle(); assertNull(day.thread); assertNotNull(day.only); day.stop(); advanceUntilIdle()
    }

    @Test fun `an app's week adds up`() {
        val now = at(15); val w = AppWeekMath.build(now, z, listOf(at(9) to "Ana", at(9, 30) to "Ana", at(10) to "Sam", at(2, 0, -6) to "", at(1, 0, -8) to "old"), listOf(at(8, 30)..at(9, 30), at(14, 50)..now))
        assertEquals(56, w.size); assertEquals(4, w.sumOf { it.notes }); assertEquals(70 * 60_000L, w.sumOf { it.openMs }); assertEquals(listOf("Ana", "Sam"), w.first { it.at == at(9) }.who); assertEquals(30 * 60_000L, w.first { it.at == at(6) }.openMs)
        assertEquals("Open 1 h 10 min \u00b7 4 notifications", AppWeekMath.say(4, 70 * 60_000L, emptyList())); assertEquals("1 notification, Ana", AppWeekMath.say(1, 0, listOf("Ana"))); assertEquals("Quiet", AppWeekMath.say(0, 0, emptyList()))
        assertEquals(listOf(5L..9L, 20L..30L), AppWeekMath.sessions(listOf(5L to true, 6L to true, 9L to false, 10L to false, 20L to true), 30))
    }
}
