package app.ultimate.core

import app.ultimate.launcher.ClockText
import app.ultimate.launcher.PulseTime
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale
import java.util.TimeZone

/** The launcher's date must come from the real clock, not from when the home screen was first shown (it showed TUE 8 DEC on Wed 9 Dec). */
class WallClockTest {
    private val la = ZoneId.of("America/Los_Angeles")
    private fun ms(y: Int, mo: Int, d: Int, h: Int, mi: Int, s: Int = 0) = ZonedDateTime.of(y, mo, d, h, mi, s, 0, la).toInstant().toEpochMilli()

    @Test fun pulseUsesTheWallClockNotWhenHomeOpened() {
        // Home first drawn Tuesday evening; the animation clock then sat paused overnight. Wednesday 8:06:54 must read as Wednesday.
        val homeOpened = ms(2026, 12, 8, 21, 30)
        val wall = ms(2026, 12, 9, 8, 6, 54)
        val live = PulseTime.live(now = homeOpened, wall = wall)
        assertEquals(wall, live)
        assertEquals("WED · 9 DEC", ClockText.format("EEE · d MMM", live, Locale.UK, TimeZone.getTimeZone(la)).uppercase())
        assertEquals("8:06", ClockText.time(live, app.ultimate.launcher.ClockStyle.H12, false, Locale.US, TimeZone.getTimeZone(la)))
    }

    @Test fun pulseNeverShowsEarlierThanTheMinuteOnTheBigDigits() {
        val minute = ms(2026, 12, 9, 8, 7)
        assertEquals(minute, PulseTime.live(now = minute, wall = minute - 300))
    }

    @Test fun epochDayFollowsTheLocalDateAcrossMidnight() {
        assertEquals(LocalDate.of(2026, 12, 8).toEpochDay(), WallClock.epochDay(ms(2026, 12, 8, 23, 59, 59), la))
        assertEquals(LocalDate.of(2026, 12, 9).toEpochDay(), WallClock.epochDay(ms(2026, 12, 9, 0, 0, 0), la))
        // Same instant, other side of the date line: the local day is what counts.
        assertEquals(LocalDate.of(2026, 12, 10).toEpochDay(), WallClock.epochDay(ms(2026, 12, 9, 23, 0), ZoneId.of("Pacific/Auckland")))
    }

    @Test fun nextTickLandsJustAfterTheMinute() {
        val t = ms(2026, 12, 9, 8, 6, 54)
        val wait = WallClock.untilNextMinute(t)
        assertEquals(ms(2026, 12, 9, 8, 7) + 50, t + wait)
        assertEquals(60_050L, WallClock.untilNextMinute(ms(2026, 12, 9, 8, 7)))
    }
}
