package app.ultimate.battery

import app.ultimate.tune.BatterySample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

/** Drain math edge cases, the 24 h timeline (bands and honest gaps), and screen-off / overnight attribution. */
class BatteryDrainTest {
    private val now = 1_800_000_000_000L // 2027-01-15T08:00:00Z
    private val min = 60_000L
    private val hour = 60 * min
    private fun s(at: Long, level: Int, charging: Boolean = false, boot: Int? = 3) = BatterySample(at, level, charging, boot)

    // --- drain math ---

    @Test fun aRateNeedsThirtyMinutesAndTwoPoints() {
        val r = BatteryDrain.latest(listOf(s(now - hour, 80), s(now, 76)))
        assertTrue(r is DrainResult.Rate)
        assertEquals(4f, (r as DrainResult.Rate).pctPerHour, 0.01f)
        // 29 minutes, big drop: too short.
        assertTrue(BatteryDrain.latest(listOf(s(now - 29 * min, 80), s(now, 70))) is DrainResult.TooLittleChange)
        // Exactly 30 minutes and 2 points: allowed.
        assertEquals(4f, (BatteryDrain.latest(listOf(s(now - 30 * min, 80), s(now, 78))) as DrainResult.Rate).pctPerHour, 0.01f)
        // 6 hours, 1 point: too little change, never a "0.2 %/h" from one quantised step.
        val flat = BatteryDrain.latest(listOf(s(now - 6 * hour, 80), s(now, 79)))
        assertEquals(DrainResult.TooLittleChange(6 * hour, 1), flat)
        // No change at all is not "0 %/h" either.
        assertTrue(BatteryDrain.latest(listOf(s(now - 3 * hour, 80), s(now, 80))) is DrainResult.TooLittleChange)
    }

    @Test fun nothingUsableIsUnavailableNeverZero() {
        assertEquals(DrainResult.Unavailable, BatteryDrain.latest(emptyList()))
        assertEquals(DrainResult.Unavailable, BatteryDrain.latest(listOf(s(now, 80))))
        assertEquals(DrainResult.Unavailable, BatteryDrain.latest(listOf(s(now - hour, 50, true), s(now, 70, true))))
        assertEquals("unavailable", BatteryDrain.words(DrainResult.Unavailable))
    }

    @Test fun neverComputedAcrossCharging() {
        // Charging sample in the middle: only the stretch after it counts.
        val r = BatteryDrain.latest(listOf(s(now - 5 * hour, 90), s(now - 3 * hour, 40, true), s(now - hour, 88), s(now, 82)))
        assertEquals(6f, (r as DrainResult.Rate).pctPerHour, 0.01f)
        // Level jumps up with no charging sample seen (charged while not sampled): split there.
        val jump = BatteryDrain.latest(listOf(s(now - 5 * hour, 30), s(now - 2 * hour, 95), s(now, 91)))
        assertEquals(2f, (jump as DrainResult.Rate).pctPerHour, 0.01f)
        // A ChargeLog session between two unplugged samples breaks them even if the level happens to be lower.
        val withSession = BatteryDrain.latest(listOf(s(now - 4 * hour, 60), s(now, 55)), listOf(ChargeSpan(now - 3 * hour, now - 2 * hour)))
        assertEquals(DrainResult.Unavailable, withSession)
        // One point of upward jitter is tolerated.
        assertTrue(BatteryDrain.latest(listOf(s(now - 2 * hour, 80), s(now - hour, 81), s(now, 76))) is DrainResult.Rate)
    }

    @Test fun neverComputedAcrossReboot() {
        assertEquals(DrainResult.Unavailable, BatteryDrain.latest(listOf(s(now - 3 * hour, 90, boot = 3), s(now, 70, boot = 4))))
        // A known boot next to an unknown (pre-2.47) one is treated as a possible reboot too.
        assertEquals(DrainResult.Unavailable, BatteryDrain.latest(listOf(s(now - 3 * hour, 90, boot = null), s(now, 70, boot = 4))))
        // Two legacy samples without boot ids still measure (as before 2.47).
        assertTrue(BatteryDrain.latest(listOf(s(now - 3 * hour, 90, boot = null), s(now, 84, boot = null))) is DrainResult.Rate)
    }

    @Test fun overWindowSumsOnlyCleanRuns() {
        val list = listOf(s(now - 10 * hour, 100), s(now - 8 * hour, 90), s(now - 7 * hour, 60, true), s(now - 6 * hour, 95), s(now - 4 * hour, 85))
        val r = BatteryDrain.overWindow(list, now - 24 * hour, now) as DrainResult.Rate
        // 10 points over 2 h + 10 points over 2 h, charging hour excluded.
        assertEquals(5f, r.pctPerHour, 0.01f)
        assertEquals(DrainResult.Unavailable, BatteryDrain.overWindow(list, now - hour, now))
    }

    // --- 24 h timeline ---

    @Test fun timelineShowsGapsInsteadOfDrawingAcrossDozeOrReboots() {
        val list = listOf(
            s(now - 20 * hour, 90), s(now - 19 * hour - 30 * min, 89), // run 1
            s(now - 12 * hour, 70), s(now - 11 * hour - 20 * min, 68), // 7.5 h later: a Doze gap
            s(now - 11 * hour, 67, boot = 4), // reboot
            s(now - 30 * min, 40, boot = 4),
        )
        val d = BatteryTimeline.build(list, emptyList(), now)
        assertEquals(4, d.runs.size)
        assertEquals(listOf(GapReason.NoReadings, GapReason.NoReadings, GapReason.Reboot, GapReason.NoReadings), d.gaps.map { it.reason })
        assertEquals("leading empty stretch is a gap", now - 24 * hour, d.gaps.first().startMs)
        assertTrue(d.coverage < 0.1f)
    }

    @Test fun anEmptyDayIsOneGapNotAFlatLine() {
        val d = BatteryTimeline.build(emptyList(), emptyList(), now)
        assertEquals(0, d.runs.size)
        assertEquals(listOf(TimelineGap(now - 24 * hour, now, GapReason.NoReadings)), d.gaps)
        assertEquals(0f, d.coverage)
    }

    @Test fun chargingBandsMergeChargeLogAndChargingSamples() {
        val list = listOf(s(now - 6 * hour, 30), s(now - 5 * hour, 35, true), s(now - 4 * hour - 30 * min, 60, true), s(now - 3 * hour, 80))
        val log = listOf(ChargeSpan(now - 5 * hour - 10 * min, now - 3 * hour - 30 * min), ChargeSpan(now - 30 * hour, now - 23 * hour))
        val bands = BatteryTimeline.build(list, log, now).bands
        assertEquals(2, bands.size)
        assertEquals(ChargeSpan(now - 24 * hour, now - 23 * hour, false), bands[0]) // clipped to the window
        assertEquals(now - 5 * hour - 10 * min, bands[1].startMs)
        assertEquals(now - 3 * hour - 30 * min, bands[1].endMs)
        // Samples alone give an inferred band, from the first to the last charging reading.
        assertEquals(ChargeSpan(now - 5 * hour, now - 4 * hour - 30 * min, inferred = true), BatteryTimeline.chargingBands(list, emptyList(), now - 24 * hour, now).single())
        // Charging readings more than 45 min apart are not joined into one band (the time between is unknown).
        assertEquals(2, BatteryTimeline.chargingBands(listOf(s(now - 5 * hour, 35, true), s(now - 4 * hour, 60, true)), emptyList(), now - 24 * hour, now).size)
    }

    // --- screen-off attribution ---

    private val utc = ZoneOffset.UTC

    @Test fun screenOffSpellIsMeasuredFromReadingsAtItsEdges() {
        // Screen off 00:30 -> 06:30 UTC; readings at 00:25 (home, just before) and 06:33 (home, just after).
        val day = now - 8 * hour // 00:00 UTC
        val events = listOf(ScreenEvent(day + 30 * min, false), ScreenEvent(day + 6 * hour + 30 * min, true))
        val samples = listOf(s(day + 25 * min, 80), s(day + 6 * hour + 33 * min, 74))
        val sum = ScreenDrain.summarise(events, samples, emptyList(), now - 24 * hour, now, utc)
        val spell = sum.spells.single()
        val r = spell.result as DrainResult.Rate
        assertEquals(6, r.dropPp)
        assertEquals(6 * hour + 8 * min, r.windowMs)
        assertEquals(spell, sum.overnight)
        assertTrue(sum.combined is DrainResult.Rate)
        assertEquals(6 * hour, sum.totalOffMs)
    }

    @Test fun screenOffSpellsWithoutEdgeReadingsChargingOrRebootAreNotMeasured() {
        val day = now - 8 * hour
        val events = listOf(
            ScreenEvent(day, false), ScreenEvent(day + 2 * hour, true), // no reading near the edges
            ScreenEvent(day + 3 * hour, false), ScreenEvent(day + 5 * hour, true), // charging inside
            ScreenEvent(day + 6 * hour, false), ScreenEvent(day + 7 * hour, true), // reboot inside
        )
        val samples = listOf(
            s(day + 3 * hour - min, 70), s(day + 4 * hour, 72, true), s(day + 5 * hour + min, 90),
            s(day + 6 * hour - min, 90), s(day + 7 * hour + min, 88, boot = 9),
        )
        val sum = ScreenDrain.summarise(events, samples, emptyList(), now - 24 * hour, now, utc)
        assertEquals(3, sum.spells.size)
        assertTrue(sum.spells.all { it.result == DrainResult.Unavailable })
        assertEquals(listOf("no reading near when the screen went off or came back on", "charging during this time", "the phone restarted"), sum.spells.map { it.why })
        assertEquals(DrainResult.Unavailable, sum.combined)
        assertEquals(0L, sum.measuredOffMs)
    }

    @Test fun shortSpellsAddUpButStillObeyTheThirtyMinuteTwoPointRule() {
        val day = now - 8 * hour
        // Two 20-minute spells, each 1 point: combined 40 min, 2 points -> a rate.
        val events = listOf(ScreenEvent(day, false), ScreenEvent(day + 20 * min, true), ScreenEvent(day + hour, false), ScreenEvent(day + hour + 20 * min, true))
        val samples = listOf(s(day, 80), s(day + 20 * min, 79), s(day + hour, 79), s(day + hour + 20 * min, 78))
        val sum = ScreenDrain.summarise(events, samples, emptyList(), now - 24 * hour, now, utc)
        assertTrue(sum.spells.all { it.result is DrainResult.TooLittleChange })
        assertEquals(3f, (sum.combined as DrainResult.Rate).pctPerHour, 0.01f)
        assertEquals(null, sum.overnight)
    }

    @Test fun eventsAreTurnedIntoSpellsAndClippedToTheWindow() {
        val spells = ScreenDrain.offSpells(listOf(ScreenEvent(now - 30 * hour, false), ScreenEvent(now - 20 * hour, true), ScreenEvent(now - hour, false)), now - 24 * hour, now)
        assertEquals(listOf(now - 24 * hour to now - 20 * hour, now - hour to now), spells)
        assertTrue(ScreenDrain.overlapsSmallHours(now - 9 * hour, now - 7 * hour, utc)) // 23:00 -> 01:00
        assertTrue(!ScreenDrain.overlapsSmallHours(now, now + 4 * hour, utc)) // 08:00 -> 12:00
    }

    // --- charging habits (stretch) ---

    @Test fun chargingHabitsAdviseOnLongTermHealthSeparately() {
        val night = now - 8 * hour
        val sessions = (0 until 4).map { d -> Triple(ChargeSpan(night - d * 24 * hour - hour, night - d * 24 * hour + 6 * hour), 30, 100) }
        val h = BatteryInsightsBuilder.habits(sessions, utc)!!
        assertEquals(4, h.overnight)
        assertEquals(1f, h.toFullShare!!, 0f)
        assertTrue(h.advice.first().contains("charge limit"))
        assertEquals(null, BatteryInsightsBuilder.habits(sessions.take(2), utc))
        val unknown = BatteryInsightsBuilder.habits(sessions.map { Triple(it.first, -1, -1) }, utc)!!
        assertEquals(null, unknown.toFullShare)
        assertEquals(null, unknown.medianPlugInPct)
    }
}
