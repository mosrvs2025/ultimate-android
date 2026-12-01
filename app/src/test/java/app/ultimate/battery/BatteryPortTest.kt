package app.ultimate.battery

import app.ultimate.home.TodayBattery
import app.ultimate.tune.BatterySample
import app.ultimate.tune.BatteryWords
import app.ultimate.tune.TuneIntents
import app.ultimate.tune.TuneTarget
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

/** 2.47.1: fuller sample format + migration, clock/time-zone safety, chart join rules, Fix Now dismiss, Battery Protection, fallback instructions, Today glance. */
class BatteryPortTest {
    private val now = 1_800_000_000_000L
    private val min = 60_000L
    private val hour = 60 * min

    private fun s(at: Long, level: Int, el: Long?, boot: Int? = 7, charging: Boolean = false) =
        BatterySample(at, level, charging, boot, "test", elapsedMs = el)

    // --- format + migration ---

    @Test fun a2470LogReadsAsIsWithNewReadingsUnavailable() {
        val legacy = """[[${now - hour},90,0,7,"home"],[$now,85,1,-1,"tune"]]"""
        val read = BatteryLog.decode(legacy)
        assertEquals(listOf(BatterySample(now - hour, 90, false, 7, "home"), BatterySample(now, 85, true, null, "tune")), read)
        read.forEach { r -> listOf(r.elapsedMs, r.plugged, r.tempDeciC, r.chargeCounterUah, r.interactive, r.powerSave).forEach { assertNull(it) } }
    }

    @Test fun fullSamplesRoundTripAndUnreportedValuesStayNullNeverZero() {
        val full = BatterySample(now, 64, false, 7, "home", elapsedMs = 5 * hour, plugged = 0, tempDeciC = 312, chargeCounterUah = 3_120_000L, interactive = true, powerSave = false)
        val sparse = BatterySample(now + 10 * min, 63, false, 7, "rules", elapsedMs = 5 * hour + 10 * min)
        assertEquals(listOf(full, sparse), BatteryLog.decode(BatteryLog.encode(listOf(full, sparse))))
        // 2.47.0 reads only the first five columns: they are unchanged.
        val row = JSONArray(BatteryLog.encode(listOf(full))).getJSONArray(0)
        assertEquals(now, row.getLong(0)); assertEquals(64, row.getInt(1)); assertEquals(0, row.getInt(2)); assertEquals(7, row.getInt(3)); assertEquals("home", row.getString(4))
        // A corrupt optional column reads as unavailable, the row is kept.
        val odd = BatteryLog.decode("""[[$now,50,0,7,"x","oops",null,"hot",-5,"maybe",null]]""").single()
        assertEquals(50, odd.levelPct); assertNull(odd.elapsedMs); assertNull(odd.tempDeciC); assertNull(odd.chargeCounterUah); assertNull(odd.interactive)
    }

    // --- clock and time-zone changes ---

    @Test fun clockSetBackKeepsReadingsInOrderWithRealSpacing() {
        val a = s(now, 80, el = 1_000 * min)
        val b = s(now + 30 * min, 78, el = 1_030 * min)
        // The clock is set back 2 h; 30 real minutes later the wall clock reads earlier than b.
        val c = s(now - 90 * min, 76, el = 1_060 * min)
        val (log, d) = BatteryLog.append(listOf(a, b), c)
        assertEquals(BatteryLog.Decision.Accepted, d)
        assertEquals(listOf(80, 78, 76), log.map { it.levelPct })
        assertEquals(listOf(30 * min, 30 * min), log.zipWithNext { x, y -> y.atMs - x.atMs })
        assertEquals(c.atMs, log.last().atMs)
    }

    @Test fun clockSetForwardDoesNotOpenAFakeGapOrDrain() {
        val a = s(now, 80, el = 1_000 * min)
        val jumped = s(now + 26 * hour, 79, el = 1_040 * min)
        val (log, _) = BatteryLog.append(listOf(a), jumped)
        assertEquals(40 * min, log[1].atMs - log[0].atMs)
        val day = BatteryTimeline.build(log, emptyList(), jumped.atMs)
        assertEquals("one joined run, no gap between the two readings", 1, day.runs.size)
    }

    @Test fun throttleFollowsRealTimeNotTheWallClock() {
        val a = s(now, 80, el = 1_000 * min)
        assertEquals(BatteryLog.Decision.Throttled, BatteryLog.append(listOf(a), s(now + 2 * hour, 80, el = 1_003 * min)).second)
    }

    @Test fun otherBootsAndOlderReadingsAreNeverMoved() {
        val oldBoot = s(now - hour, 90, el = 50 * min, boot = 6)
        val legacy = BatterySample(now - 30 * min, 88, false)
        val cur = s(now + 3 * hour, 85, el = 10 * min, boot = 7)
        val (log, _) = BatteryLog.append(listOf(oldBoot, legacy), cur)
        assertEquals(listOf(oldBoot, legacy, cur), log)
    }

    @Test fun timeZoneChangeOnlyChangesLabels() {
        val t = 1_795_000_000_000L
        assertNotEquals(BatteryWords.axisLabel(t, false, ZoneId.of("America/Los_Angeles")), BatteryWords.axisLabel(t, false, ZoneId.of("Asia/Tokyo")))
        assertEquals("11:06", BatteryWords.axisLabel(t, false, ZoneId.of("UTC")))
        assertEquals("Wed", BatteryWords.axisLabel(t, true, ZoneId.of("UTC")))
    }

    // --- chart join rules ---

    @Test fun hourlyReadingsAreJoinedOnTheDayChartButLongSilencesStayGaps() {
        val hourly = (0..4).map { s(now - (4 - it) * hour, 80 - it, null) }
        val day = BatteryTimeline.build(hourly, emptyList(), now)
        assertEquals(1, day.runs.size); assertTrue(day.gaps.all { it.startMs < hourly.first().atMs })
        val twoHours = listOf(s(now - 2 * hour - min, 80, null), s(now, 76, null))
        assertEquals(2, BatteryTimeline.build(twoHours, emptyList(), now).runs.size)
        // The 7-day view joins up to 6 h.
        assertEquals(1, BatteryTimeline.build(twoHours, emptyList(), now, BatteryInsightsBuilder.WEEK_MS).runs.size)
        val sevenHours = listOf(s(now - 7 * hour, 80, null), s(now, 60, null))
        assertEquals(2, BatteryTimeline.build(sevenHours, emptyList(), now, BatteryInsightsBuilder.WEEK_MS).runs.size)
    }

    @Test fun aRestartStillBreaksTheLineEvenWithinTheJoinWindow() {
        val day = BatteryTimeline.build(listOf(s(now - 30 * min, 80, null, boot = 6), s(now, 79, null, boot = 7)), emptyList(), now)
        assertEquals(2, day.runs.size)
        assertEquals(GapReason.Reboot, day.gaps.single { it.reason == GapReason.Reboot }.reason)
    }

    // --- Fix Now dismiss + Battery Protection ---

    private fun facts(timeout: Long = 600_000L) = FixFacts(false, timeout, true, 60f, null, 80, false, null, null)

    @Test fun dismissIsRememberedAcrossMeasurementsAndRestarts() {
        val (_, recs) = FixNow.evaluate(facts(), emptyMap(), now)
        val dismissed = FixNow.dismiss(recs, "screen_timeout", now + 1)
        val stored = FixNow.decode(FixNow.encode(dismissed))
        assertEquals(dismissed, stored)
        val (items, next) = FixNow.evaluate(facts(), stored, now + hour)
        assertTrue(items.single { it.id == "screen_timeout" }.dismissed)
        assertFalse(items.single { it.id == "adaptive_battery" }.dismissed)
        // Still tracked while hidden: fixing it verifies it, and it stays hidden.
        val fixed = FixNow.evaluate(facts(timeout = 30_000L), next, now + 2 * hour).first.single { it.id == "screen_timeout" }
        assertEquals(FixState.Verified, fixed.state); assertTrue(fixed.dismissed)
        // Show dismissed brings everything back without touching states.
        val restored = FixNow.restoreDismissed(next)
        assertTrue(FixNow.evaluate(facts(), restored, now + 3 * hour).first.none { it.dismissed })
        assertEquals(next.mapValues { it.value.state }, restored.mapValues { it.value.state })
    }

    @Test fun batteryProtectionIsReviewableNeverVerifiedAndOpensOnlySettingsPages() {
        val (items, recs) = FixNow.evaluate(facts(), emptyMap(), now)
        val bp = items.single { it.id == "battery_protection" }
        assertEquals(FixKind.Unreadable, bp.kind); assertEquals(TuneTarget.BatteryProtection, bp.target); assertTrue(bp.canMarkReviewed)
        assertTrue(bp.detail.contains("not today's runtime"))
        val reviewed = FixNow.markReviewed(FixNow.dismiss(recs, "battery_protection", now), "battery_protection", now + 1)
        val after = FixNow.evaluate(facts(), reviewed, now + 2).first.single { it.id == "battery_protection" }
        assertEquals(FixState.Reviewed, after.state); assertTrue("marking reviewed keeps a dismissal", after.dismissed)
        val chain = TuneIntents.candidates(TuneTarget.BatteryProtection)
        assertEquals(TuneIntents.ACTION_SETTINGS, chain.last().action)
        assertTrue(chain.all { it.instructions != null })
        assertTrue(chain.none { it.action.contains("REQUEST_IGNORE_BATTERY_OPTIMIZATIONS") || it.action.contains("protect", ignoreCase = true) })
    }

    // --- per-app chain: app battery page first, instructions on every fallback ---

    @Test fun appBatteryPageIsTriedFirstWithThePackageAndFallbacksSayWhatToTap() {
        val chain = TuneIntents.candidates(TuneTarget.AppBattery("com.example.chat", "samsung"))
        assertEquals(TuneIntents.ACTION_APP_BATTERY_SETTINGS, chain.first().action)
        assertEquals("package:com.example.chat", chain.first().dataUri)
        assertEquals(mapOf(TuneIntents.EXTRA_APP_PACKAGE to "com.example.chat"), chain.first().extras)
        assertTrue(chain.drop(1).all { !it.instructions.isNullOrBlank() })
    }

    // --- Today glance ---

    @Test fun todayBatteryGlanceOpensTuneOnlyWhenTheEditionHasIt() {
        assertTrue(TodayBattery.opensTune(setOf("tune", "storage")))
        assertFalse(TodayBattery.opensTune(setOf("storage")))
        assertEquals("tap for timeline & Tune", TodayBattery.detail(true, false))
        assertEquals("charging · tap for Tune", TodayBattery.detail(true, true))
        assertEquals("tap for what's using it", TodayBattery.detail(false, false))
        assertEquals("charging", TodayBattery.detail(false, true))
    }
}
