package app.ultimate.tune

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

/**
 * Pure JVM unit tests for Battery Intelligence v1:
 * - Shared repository retention (7 d), 3,000-sample cap, source tracking, dedup & throttle
 * - Drain math edge cases (30 min window, >= 2 pp change, zero-loss resolution-limited,
 *   charging/reboot/uncertain exclusion, clock jumps via elapsedRealtime, total loss / total time)
 * - 24 h and 7 d timelines with honest gaps & charging bands (zero interpolation)
 * - Screen-on / screen-off / overnight attribution (confident vs insufficient evidence)
 * - Fix Now state transitions (Verified only after re-measure, Suggested trade-offs, Reviewed unverified, dismiss)
 * - Per-app battery & Battery Protection fallback chains (never REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
 * - 7-day ChargeLog charging habits separated as lifetime battery health
 */
class TuneBatteryIntelligenceTest {
    private val utc = TimeZone.getTimeZone("UTC")
    private val min = 60_000L
    private val hour = 3_600_000L
    private val day = 24 * hour

    private fun utcMs(year: Int, month: Int, dayOfMonth: Int, h: Int, m: Int = 0): Long =
        Calendar.getInstance(utc).apply {
            clear()
            set(year, month - 1, dayOfMonth, h, m, 0)
        }.timeInMillis

    private val baseNow = utcMs(2026, 11, 20, 14, 0)

    private fun sample(
        wall: Long,
        pct: Int,
        charging: Boolean = false,
        elapsed: Long? = null,
        plugged: PluggedType? = if (charging) PluggedType.Ac else PluggedType.Unplugged,
        status: ChargingStatus = if (charging) ChargingStatus.Charging else ChargingStatus.Discharging,
        tempDeciC: Int? = 310,
        chargeCounterUah: Long? = null,
        interactive: Boolean? = null,
        powerSave: Boolean? = false,
        source: SampleSource = SampleSource.LauncherResume,
        bootCount: Int? = 7,
    ) = BatterySample(
        wallTimeMs = wall,
        levelPercent = pct,
        charging = charging,
        elapsedRealtimeMs = elapsed,
        pluggedType = plugged,
        chargingStatus = status,
        temperatureDeciC = tempDeciC,
        chargeCounterUah = chargeCounterUah,
        interactive = interactive,
        powerSaveMode = powerSave,
        source = source,
        bootCount = bootCount,
    )

    // ---- 1. Shared repository retention, cap, throttle, codec ----

    @Test fun repositoryEnforces7DayRetentionAnd3000SampleCapAndSourceTracking() {
        val expired = sample(baseNow - 7 * day - 1 * hour, 95, elapsed = 1 * hour, source = SampleSource.LauncherResume, bootCount = 1)
        val kept = sample(baseNow - 6 * day, 88, elapsed = 2 * hour, source = SampleSource.RulesCallback, bootCount = 2)
        val fresh = sample(baseNow, 72, elapsed = 5 * hour, chargeCounterUah = 3_420_000L, source = SampleSource.TuneRefresh, bootCount = 3)

        val result = TuneCodec.appendSampleWithResult(listOf(expired, kept), fresh)
        assertTrue(result.accepted)
        assertEquals(listOf(kept, fresh), result.samples)
        assertEquals(SampleSource.RulesCallback, result.samples[0].source)
        assertEquals(SampleSource.TuneRefresh, result.samples[1].source)
        assertNull("Unsupported chargeCounterUah stays null, never 0", result.samples[0].chargeCounterUah)
        assertEquals(3_420_000L, result.samples[1].chargeCounterUah)

        // Round-trip rich format + decode legacy 2.43.0 3-element array format.
        val roundTripped = TuneCodec.decodeSamples(TuneCodec.encodeSamples(result.samples))
        assertEquals(result.samples, roundTripped)
        val legacyJson = """[[${baseNow - hour},81,false],[${baseNow},79,true]]"""
        val decodedLegacy = TuneCodec.decodeSamples(legacyJson)
        assertEquals(2, decodedLegacy.size)
        assertEquals(81, decodedLegacy[0].levelPercent)
        assertEquals(SampleSource.Legacy, decodedLegacy[0].source)
        assertNull(decodedLegacy[0].chargeCounterUah)
        assertNull(decodedLegacy[0].temperatureDeciC)

        // 3,000-sample cap drops oldest samples beyond 3,000 while keeping the newest 3,000.
        val startWall = baseNow - 6 * day
        val existing3000 = (0 until 3_000).map { i ->
            sample(
                wall = startWall + i * 2 * min,
                pct = 100 - (i % 50),
                elapsed = (i + 1) * 2 * min,
                source = SampleSource.TuneRefresh,
                bootCount = 10,
            )
        }
        val extra = sample(
            wall = startWall + 3_000 * 2 * min + 10 * min,
            pct = 42,
            elapsed = 3_001 * 2 * min + 10 * min,
            source = SampleSource.LauncherResume,
            bootCount = 10,
        )
        val capped = TuneCodec.appendSampleWithResult(existing3000, extra)
        assertTrue(capped.accepted)
        assertEquals(TuneCodec.MAX_SAMPLE_COUNT, capped.samples.size)
        assertEquals(42, capped.samples.last().levelPercent)
        assertEquals(existing3000[1].wallTimeMs, capped.samples.first().wallTimeMs)
    }

    @Test fun throttleEnforces5MinOnLauncherAndRulesWhileAcceptingTransitionsAndTuneRefreshImmediately() {
        val t0 = baseNow - 30 * min
        val e0 = 10 * hour
        val first = sample(t0, 80, charging = false, elapsed = e0, source = SampleSource.LauncherResume)

        // Second LauncherResume 2 minutes later (even with level drop) is throttled -> accepted = false.
        val throttledLauncher = sample(t0 + 2 * min, 79, charging = false, elapsed = e0 + 2 * min, source = SampleSource.LauncherResume)
        val r1 = TuneCodec.appendSampleWithResult(listOf(first), throttledLauncher)
        assertFalse("Launcher resume within 5 min must be throttled", r1.accepted)
        assertEquals(listOf(first), r1.samples)

        // RulesCallback 3 minutes later with no charging change is also throttled.
        val throttledRules = sample(t0 + 3 * min, 79, charging = false, elapsed = e0 + 3 * min, source = SampleSource.RulesCallback)
        assertFalse(TuneCodec.appendSampleWithResult(listOf(first), throttledRules).accepted)

        // RulesCallback 3 minutes later WITH a charging transition is accepted immediately!
        val rulesPlug = sample(t0 + 3 * min, 79, charging = true, elapsed = e0 + 3 * min, source = SampleSource.RulesCallback)
        assertTrue("Charging transition on Rules callback must bypass 5-min throttle", TuneCodec.appendSampleWithResult(listOf(first), rulesPlug).accepted)

        // ChargeCallback 10 seconds later is accepted immediately!
        val chargeEdge = sample(t0 + 10_000L, 80, charging = true, elapsed = e0 + 10_000L, source = SampleSource.ChargeCallback)
        assertTrue("Charge callback must record immediately", TuneCodec.appendSampleWithResult(listOf(first), chargeEdge).accepted)

        // Explicit TuneRefresh 30 seconds later when level changed (or 2.5 min later even same level) is accepted immediately!
        val tuneChanged = sample(t0 + 30_000L, 79, charging = false, elapsed = e0 + 30_000L, source = SampleSource.TuneRefresh)
        assertTrue(TuneCodec.appendSampleWithResult(listOf(first), tuneChanged).accepted)
        val tuneAfter2m = sample(t0 + 3 * min, 80, charging = false, elapsed = e0 + 3 * min, source = SampleSource.TuneRefresh)
        assertTrue("Tune refresh is not blocked by 5-min launcher throttle", TuneCodec.appendSampleWithResult(listOf(first), tuneAfter2m).accepted)

        // LauncherResume at exactly +5 min is accepted!
        val launcherAt5m = sample(t0 + 5 * min, 79, charging = false, elapsed = e0 + 5 * min, source = SampleSource.LauncherResume)
        assertTrue(TuneCodec.appendSampleWithResult(listOf(first), launcherAt5m).accepted)
    }

    // ---- 2. Drain math edge cases ----

    @Test fun drainMathRejectsShortWindowsAndSub2ppDropsAndHandlesZeroLossHonesty() {
        // 29 minutes (< 30 min) with 5 pp drop -> null.
        val short29m = listOf(
            sample(baseNow - 29 * min, 80, elapsed = 1 * hour),
            sample(baseNow, 75, elapsed = 1 * hour + 29 * min),
        )
        assertNull("Window < 30 min must return null", TuneTimeline.estimateDrainPctPerHour(short29m))

        // 45 minutes with 1 pp drop (< 2 pp nonzero threshold) -> null.
        val drop1pp = listOf(
            sample(baseNow - 45 * min, 80, elapsed = 1 * hour),
            sample(baseNow, 79, elapsed = 1 * hour + 45 * min),
        )
        assertNull("Nonzero drop < 2 pp must not show noisy rate", TuneTimeline.estimateDrainPctPerHour(drop1pp))

        // 90 minutes with 0 pp drop -> valid zero-loss estimate marked resolutionLimited = true!
        val zeroLoss = listOf(
            sample(baseNow - 90 * min, 80, elapsed = 1 * hour),
            sample(baseNow, 80, elapsed = 2 * hour + 30 * min),
        )
        val zeroEst = TuneTimeline.estimateDrainPctPerHour(zeroLoss)
        assertNotNull("Zero loss over qualifying window is valid", zeroEst)
        assertEquals(0f, zeroEst!!.pctPerHour, 0.001f)
        assertTrue(zeroEst.resolutionLimited)
        assertEquals(90L, zeroEst.windowMinutes)

        // Exactly 30 minutes with 2 pp drop -> valid 4.0%/hr!
        val exactThreshold = listOf(
            sample(baseNow - 30 * min, 80, elapsed = 1 * hour),
            sample(baseNow, 78, elapsed = 1 * hour + 30 * min),
        )
        val thresholdEst = TuneTimeline.estimateDrainPctPerHour(exactThreshold)
        assertNotNull(thresholdEst)
        assertFalse(thresholdEst!!.resolutionLimited)
        assertEquals(4.0f, thresholdEst.pctPerHour, 0.01f)
    }

    @Test fun drainMathExcludesChargingRebootsUncertainAndUsesElapsedRealtimeAcrossClockJumps() {
        // Reboot in the middle (elapsedRealtime reset AND bootCount changed) -> interval excluded -> null.
        val acrossReboot = listOf(
            sample(baseNow - 2 * hour, 80, elapsed = 10 * hour, bootCount = 5),
            sample(baseNow, 70, elapsed = 15 * min, bootCount = 6),
        )
        assertNull("Must never compute drain across a reboot", TuneTimeline.estimateDrainPctPerHour(acrossReboot))

        // Reboot detected purely from elapsedRealtime reset even if bootCount is null.
        val elapsedResetOnly = listOf(
            sample(baseNow - 2 * hour, 80, elapsed = 10 * hour, bootCount = null),
            sample(baseNow, 70, elapsed = 15 * min, bootCount = null),
        )
        assertNull("Elapsed reset without bootCount still blocks reboot math", TuneTimeline.estimateDrainPctPerHour(elapsedResetOnly))

        // Uncertain charging state in the middle -> touching intervals excluded!
        val uncertain = listOf(
            sample(baseNow - 2 * hour, 85, elapsed = 1 * hour, status = ChargingStatus.Discharging),
            sample(baseNow - 1 * hour, 80, elapsed = 2 * hour, status = ChargingStatus.Unknown, plugged = null),
            sample(baseNow, 75, elapsed = 3 * hour, status = ChargingStatus.Discharging),
        )
        assertNull("Uncertain charging state must exclude adjacent intervals", TuneTimeline.estimateDrainPctPerHour(uncertain))

        // Paused AC charger (NotCharging + PluggedType.Ac) is treated as plugged/charging, NOT discharging!
        val pausedCharger = listOf(
            sample(baseNow - 2 * hour, 80, charging = false, elapsed = 1 * hour, plugged = PluggedType.Ac, status = ChargingStatus.NotCharging),
            sample(baseNow, 78, charging = false, elapsed = 3 * hour, plugged = PluggedType.Ac, status = ChargingStatus.NotCharging),
        )
        assertNull(TuneTimeline.estimateDrainPctPerHour(pausedCharger))

        // ChargeSession overlapping an unplugged pair (missed charging sample while killed) excludes that interval!
        val hiddenChargeSamples = listOf(
            sample(baseNow - 3 * hour, 70, elapsed = 1 * hour),
            sample(baseNow, 64, elapsed = 4 * hour),
        )
        val overlapSession = listOf(ChargeSession(baseNow - 2 * hour, baseNow - 1 * hour, 65, 80))
        assertNull("Overlapping ChargeLog session must exclude interval", TuneTimeline.estimateDrainPctPerHour(hiddenChargeSamples, overlapSession))

        // Backward wall-clock jump (-2h) within same boot: elapsedRealtime still gives exact 1h duration (6 pp / 1 h = 6.0%/hr)!
        val clockJumpBackward = listOf(
            sample(baseNow, 86, elapsed = 5 * hour, bootCount = 9),
            sample(baseNow - 2 * hour, 80, elapsed = 6 * hour, bootCount = 9),
        )
        val jumpEst = TuneTimeline.estimateDrainPctPerHour(clockJumpBackward)
        assertNotNull("Same-boot clock jump must still compute accurate elapsed duration", jumpEst)
        assertEquals(6.0f, jumpEst!!.pctPerHour, 0.01f)
        assertEquals(60L, jumpEst.windowMinutes)
    }

    @Test fun drainMathAggregatesTotalLossOverTotalEligibleTimeNotAverageOfRates() {
        // Stretch 1: 2 hours losing 8 pp (4.0%/hr)
        // Charging in between
        // Stretch 2: 1 hour losing 10 pp (10.0%/hr)
        // Average of rates would wrongly be 7.0%/hr. Total loss / total eligible time = 18 / 3 = 6.0%/hr!
        val samples = listOf(
            sample(baseNow - 6 * hour, 90, charging = false, elapsed = 1 * hour),
            sample(baseNow - 4 * hour, 82, charging = false, elapsed = 3 * hour),
            sample(baseNow - 3 * hour, 95, charging = true, elapsed = 4 * hour),
            sample(baseNow - 1 * hour, 90, charging = false, elapsed = 6 * hour),
            sample(baseNow, 80, charging = false, elapsed = 7 * hour),
        )
        val est = TuneTimeline.estimateDrainPctPerHour(samples)
        assertNotNull(est)
        assertEquals(6.0f, est!!.pctPerHour, 0.01f)
        assertEquals(180L, est.windowMinutes)
        assertEquals(18, est.totalDropPct)
    }

    // ---- 3. 24h & 7d timeline with honest gaps and charging bands ----

    @Test fun timelinePreservesGapsAndChargingBandsWithoutInterpolation() {
        // Morning stretch (22h..20h ago), 5h Doze gap, midday charging band, reboot, afternoon stretch.
        val samples = listOf(
            sample(baseNow - 22 * hour, 92, charging = false, elapsed = 1 * hour, bootCount = 1),
            sample(baseNow - 21 * hour, 88, charging = false, elapsed = 2 * hour, bootCount = 1),
            sample(baseNow - 20 * hour, 84, charging = false, elapsed = 3 * hour, bootCount = 1),
            // 5 hour gap (> 90 min threshold!)
            sample(baseNow - 15 * hour, 76, charging = false, elapsed = 8 * hour, bootCount = 1),
            sample(baseNow - 14 * hour, 72, charging = false, elapsed = 9 * hour, bootCount = 1),
            // Charging
            sample(baseNow - 13 * hour, 95, charging = true, elapsed = 10 * hour, bootCount = 1),
            // Reboot before next sample
            sample(baseNow - 12 * hour, 94, charging = false, elapsed = 10 * min, bootCount = 2),
            sample(baseNow - 11 * hour, 90, charging = false, elapsed = 70 * min, bootCount = 2),
        )
        val sessions = listOf(
            ChargeSession(baseNow - 14 * hour, baseNow - 12 * hour - 30 * min, 72, 95),
        )

        val tl = TuneTimeline.buildTimeline(samples, sessions, baseNow, TimelineRange.Last24h)
        assertTrue(tl.hasChartableHistory)
        assertEquals(8, tl.sampleCount)
        assertEquals(1, tl.chargingBands.size)
        // Must have a MissingData gap between -20h and -15h AND a Reboot gap between -13h and -12h (plus trailing gap to Now).
        assertTrue(tl.gaps.any { it.reason == GapReason.MissingData && it.startMs == baseNow - 20 * hour && it.endMs == baseNow - 15 * hour })
        assertTrue(tl.gaps.any { it.reason == GapReason.Reboot && it.startMs == baseNow - 13 * hour && it.endMs == baseNow - 12 * hour })
        // No segment may contain points from both sides of the 5h gap or both sides of the reboot!
        tl.segments.forEach { seg ->
            seg.points.zipWithNext().forEach { (p1, p2) ->
                assertTrue("Segment bridged a gap: ${p2.wallTimeMs - p1.wallTimeMs}", p2.wallTimeMs - p1.wallTimeMs <= TimelineRange.Last24h.gapThresholdMs)
            }
        }

        // Empty / single-sample timeline never invents points.
        val emptyTl = TuneTimeline.buildTimeline(emptyList(), emptyList(), baseNow, TimelineRange.Last24h)
        assertFalse(emptyTl.hasChartableHistory)
        assertTrue(emptyTl.points.isEmpty())
        assertTrue(emptyTl.segments.isEmpty())
        val singleTl = TuneTimeline.buildTimeline(listOf(samples.last()), emptyList(), baseNow, TimelineRange.Last24h)
        assertFalse(singleTl.hasChartableHistory)
        assertEquals(1, singleTl.points.size)

        // 7-day timeline retains older samples across the week.
        val weekSamples = listOf(
            sample(baseNow - 5 * day, 90, elapsed = 1 * hour, bootCount = 1),
            sample(baseNow - 5 * day + 2 * hour, 80, elapsed = 3 * hour, bootCount = 1),
            sample(baseNow - 2 * hour, 70, elapsed = 1 * hour, bootCount = 2),
            sample(baseNow, 64, elapsed = 3 * hour, bootCount = 2),
        )
        val tl7d = TuneTimeline.buildTimeline(weekSamples, emptyList(), baseNow, TimelineRange.Last7d)
        assertTrue(tl7d.hasChartableHistory)
        assertEquals(4, tl7d.sampleCount)
        assertTrue(tl7d.gaps.any { it.reason == GapReason.Reboot })
    }

    // ---- 4. Screen-off and overnight attribution ----

    @Test fun screenOffAndOvernightAttributionSeparatesConfidentFromInsufficientEvidence() {
        // Now is 14:00 UTC on Nov 20. Last night window: Nov 19 22:00 -> Nov 20 09:00 UTC.
        val nightStart = utcMs(2026, 11, 19, 23, 0)
        val wakeUp = utcMs(2026, 11, 20, 6, 30) // 7.5 h idle overnight: 86% -> 79% (7 pp, ~0.93%/hr)
        val morningEnd = utcMs(2026, 11, 20, 8, 30) // 2 h screen-on: 79% -> 63% (16 pp, 8.0%/hr)
        val mixedEnd = utcMs(2026, 11, 20, 10, 30) // 2 h mixed 50% on / 50% off -> must stay unclassified!

        val samples = listOf(
            sample(nightStart, 86, elapsed = 1 * hour, bootCount = 4),
            sample(wakeUp, 79, elapsed = 8 * hour + 30 * min, bootCount = 4),
            sample(morningEnd, 63, elapsed = 10 * hour + 30 * min, bootCount = 4),
            sample(mixedEnd, 55, elapsed = 12 * hour + 30 * min, bootCount = 4),
        )
        val events = listOf(
            ScreenStateEvent(nightStart - 5 * min, interactive = false), // screen off all night
            ScreenStateEvent(wakeUp, interactive = true), // screen on 06:30..08:30 and 08:30..09:30
            ScreenStateEvent(morningEnd + 1 * hour, interactive = false), // screen off 09:30..10:30 (mixed!)
        )

        val breakdown = TuneTimeline.analyseDrainBreakdown(
            samples = samples,
            chargeSessions = emptyList(),
            screenEvents = events,
            usageAccess = true,
            nowMs = baseNow,
            timeZone = utc,
        )
        assertNotNull("Confident screen-on rate should be measured", breakdown.screenOn)
        assertEquals(8.0f, breakdown.screenOn!!.pctPerHour, 0.05f)

        assertNotNull("Confident screen-off rate should be measured", breakdown.screenOff)
        assertEquals(7f / 7.5f, breakdown.screenOff!!.pctPerHour, 0.05f)

        assertEquals(120L, breakdown.unclassifiedMinutes)

        assertTrue("Expected measured overnight loss, got ${breakdown.overnight}", breakdown.overnight is OvernightResult.Measured)
        val ov = breakdown.overnight as OvernightResult.Measured
        assertEquals(7, ov.dropPct)
        assertEquals(86, ov.startPct)
        assertEquals(79, ov.endPct)
        assertFalse(ov.resolutionLimited)

        // With Usage Access OFF: must NOT guess screen-on, screen-off, or overnight!
        val noAccess = TuneTimeline.analyseDrainBreakdown(samples, emptyList(), events, usageAccess = false, nowMs = baseNow, timeZone = utc)
        assertNull(noAccess.screenOn)
        assertNull(noAccess.screenOff)
        assertTrue(noAccess.overnight is OvernightResult.Unavailable)
        assertEquals(DataCoverage.Insufficient, noAccess.coverage)

        // When phone was plugged in overnight -> ChargedOvernight.
        val chargedNight = TuneTimeline.analyseDrainBreakdown(
            samples = listOf(
                sample(nightStart, 25, charging = true, elapsed = 1 * hour),
                sample(wakeUp, 100, charging = true, elapsed = 8 * hour + 30 * min),
            ),
            chargeSessions = listOf(ChargeSession(nightStart, wakeUp, 25, 100)),
            screenEvents = events,
            usageAccess = true,
            nowMs = baseNow,
            timeZone = utc,
        )
        assertTrue(chargedNight.overnight is OvernightResult.ChargedOvernight)

        // When phone was actively used overnight (screen on most of night) -> NOT reported as idle overnight loss!
        val activeNightEvents = listOf(
            ScreenStateEvent(nightStart - 5 * min, interactive = true),
            ScreenStateEvent(wakeUp, interactive = false),
        )
        val activeNight = TuneTimeline.analyseDrainBreakdown(samples.take(2), emptyList(), activeNightEvents, usageAccess = true, nowMs = baseNow, timeZone = utc)
        assertTrue(activeNight.overnight is OvernightResult.Unavailable)
    }

    // ---- 5. Fix Now state transitions (Verified only after re-measure!) ----

    @Test fun fixNowGrantsVerifiedOnlyAfterRemeasureAndNeverFakesUnobservableToggles() {
        val baseInput = TuneInput(
            measuredAtMs = baseNow,
            usageAccess = true,
            selfStandbyBucket = StandbyBucket.Active,
            appUsage = listOf(
                AppUsageSample("com.chat.heavy", "ChatHeavy", false, 2 * min, 3 * hour, openCount24h = 1, serviceWakeups24h = 16),
            ),
            display = DisplayFacts(120f, listOf(60f, 120f), 5 * min, 220, false, 1f, 1f, 1f, false),
            thermal = ThermalChargingFacts(ThermalLevel.None, 0.2f, 96, 32f, 4100, 1_500_000, true, PluggedType.Ac, "Good", 120, powerSaveMode = false),
            storage = StorageFacts(128L shl 30, 50L shl 30, 25L shl 20, listOf(AppCacheEntry("com.chat.heavy", "ChatHeavy", 300L shl 20, 100L shl 20, 50L shl 20))),
            radios = RadioAndFootprint(true, false, true, false, emptyList()),
            batterySamples = listOf(
                sample(baseNow - 2 * hour, 70, charging = false, elapsed = 1 * hour),
                sample(baseNow - 1 * hour, 60, charging = false, elapsed = 2 * hour), // 10%/hr high drain!
            ),
            chargeSessions = listOf(ChargeSession(utcMs(2026, 11, 19, 23, 0), utcMs(2026, 11, 20, 7, 0), 22, 100)),
            timeZoneId = "UTC",
        )

        val initialReport = TuneEngine.analyse(baseInput)
        val byId = initialReport.fixNow.associateBy { it.id }

        // Storage cache is NOT critically low (39% free), so storage/cache items stay on Storage tab!
        assertFalse("Non-critical cache must stay on Storage tab", byId.keys.any { it.startsWith("storage-") })
        assertEquals(FixStatus.Suggested, byId.getValue(TuneFixNow.ID_BATTERY_SAVER).status)
        assertEquals(FixStatus.Suggested, byId.getValue(TuneFixNow.ID_DISPLAY_REFRESH).status)
        // Heavy background app carries warning about messaging/alarms/wearables/VPNs!
        val appFix = byId.getValue("${TuneFixNow.PREFIX_APP_DRAIN}com.chat.heavy")
        assertTrue(appFix.tradeOffNote!!.contains("messaging", ignoreCase = true))
        assertTrue(appFix.tradeOffNote!!.contains("alarms", ignoreCase = true))

        // Step 1: User taps Battery Saver and Refresh Rate -> attempted, NOT Verified yet!
        var mem = TuneFixNow.recordAttempt(initialReport.updatedFixNowMemory, TuneFixNow.ID_BATTERY_SAVER)
        mem = TuneFixNow.recordAttempt(mem, TuneFixNow.ID_DISPLAY_REFRESH)
        mem = TuneFixNow.recordAttempt(mem, "${TuneFixNow.PREFIX_APP_DRAIN}com.chat.heavy")

        // Step 2: User returns from Settings WITHOUT changing Battery Saver -> still Suggested (not granted on faith!).
        val noChangeReport = TuneEngine.analyse(baseInput.copy(fixNowMemory = mem))
        assertEquals(FixStatus.Suggested, noChangeReport.fixNow.first { it.id == TuneFixNow.ID_BATTERY_SAVER }.status)
        assertEquals(FixStatus.Suggested, noChangeReport.fixNow.first { it.id == TuneFixNow.ID_DISPLAY_REFRESH }.status)
        assertEquals(FixStatus.Suggested, noChangeReport.fixNow.first { it.id == "${TuneFixNow.PREFIX_APP_DRAIN}com.chat.heavy" }.status)

        // Step 3: User actually enables Battery Saver and switches display to 60 Hz, then re-measures -> Verified!
        val changedInput = baseInput.copy(
            thermal = baseInput.thermal.copy(powerSaveMode = true),
            display = baseInput.display.copy(refreshRateHz = 60f),
            fixNowMemory = noChangeReport.updatedFixNowMemory,
        )
        val verifiedReport = TuneEngine.analyse(changedInput)
        assertEquals(FixStatus.Verified, verifiedReport.fixNow.first { it.id == TuneFixNow.ID_BATTERY_SAVER }.status)
        assertEquals(FixStatus.Verified, verifiedReport.fixNow.first { it.id == TuneFixNow.ID_DISPLAY_REFRESH }.status)
        // Unobservable per-app restriction STILL cannot be Verified!
        assertEquals(FixStatus.Suggested, verifiedReport.fixNow.first { it.id == "${TuneFixNow.PREFIX_APP_DRAIN}com.chat.heavy" }.status)

        // Step 4: User marks Battery Protection & heavy app as Reviewed -> Reviewed (unverified), never Verified.
        var reviewedMem = TuneFixNow.markReviewed(verifiedReport.updatedFixNowMemory, TuneFixNow.ID_BATTERY_PROTECTION)
        reviewedMem = TuneFixNow.markReviewed(reviewedMem, "${TuneFixNow.PREFIX_APP_DRAIN}com.chat.heavy")
        val reviewedReport = TuneEngine.analyse(changedInput.copy(fixNowMemory = reviewedMem))
        assertEquals(FixStatus.Reviewed, reviewedReport.fixNow.first { it.id == "${TuneFixNow.PREFIX_APP_DRAIN}com.chat.heavy" }.status)
        assertTrue(reviewedReport.chargingHabits.batteryProtectionReviewed)

        // Step 5: User reverts Battery Saver back to OFF -> Verified is revoked!
        val revertedReport = TuneEngine.analyse(changedInput.copy(thermal = changedInput.thermal.copy(powerSaveMode = false), fixNowMemory = reviewedReport.updatedFixNowMemory))
        assertEquals(FixStatus.Suggested, revertedReport.fixNow.first { it.id == TuneFixNow.ID_BATTERY_SAVER }.status)

        // Step 6: Dismiss hides item and persists through JSON codec.
        val dismissedMem = TuneFixNow.dismiss(revertedReport.updatedFixNowMemory, TuneFixNow.ID_DISPLAY_TIMEOUT)
        assertEquals(dismissedMem, TuneCodec.decodeFixNowMemory(TuneCodec.encodeFixNowMemory(dismissedMem)))
        val afterDismiss = TuneEngine.analyse(baseInput.copy(fixNowMemory = dismissedMem))
        assertTrue(afterDismiss.fixNow.none { it.id == TuneFixNow.ID_DISPLAY_TIMEOUT })

        // Critically low storage (< 10%) DOES surface on Fix Now.
        val criticalStorage = baseInput.copy(storage = StorageFacts(128L shl 30, 8L shl 30, 1L shl 20, emptyList()))
        assertTrue(TuneEngine.analyse(criticalStorage).fixNow.any { it.id == TuneFixNow.ID_STORAGE_CRITICAL })
    }

    // ---- 6. Per-app battery & Battery Protection fallback chains ----

    @Test fun perAppBatteryAndProtectionChainsFollowOemSafeOrderWithoutIgnoreOptimizations() {
        val appBatteryChain = TuneIntents.candidates(TuneTarget.AppBattery("com.example.chat"))
        assertEquals(TuneIntents.ACTION_APP_BATTERY_SETTINGS, appBatteryChain[0].action)
        assertEquals("package:com.example.chat", appBatteryChain[0].dataUri)
        assertEquals("com.example.chat", appBatteryChain[0].extras[TuneIntents.EXTRA_APP_PACKAGE])
        assertEquals(TuneIntents.ACTION_APPLICATION_DETAILS_SETTINGS, appBatteryChain[1].action)
        assertEquals("package:com.example.chat", appBatteryChain[1].dataUri)
        assertEquals(TuneIntents.ACTION_SETTINGS, appBatteryChain.last().action)
        assertNotNull("Settings fallback carries short instructions", appBatteryChain.last().instructions)

        // Falls back gracefully to App info when APP_BATTERY_SETTINGS is absent (e.g. Samsung / older AOSP).
        val appInfoFallback = TuneIntents.pickFirstResolvable(TuneTarget.AppBattery("com.example.chat")) {
            it.action == TuneIntents.ACTION_APPLICATION_DETAILS_SETTINGS
        }
        assertNotNull(appInfoFallback)
        assertTrue(appInfoFallback!!.usedFallback)
        assertEquals(TuneIntents.ACTION_APPLICATION_DETAILS_SETTINGS, appInfoFallback.candidate.action)

        // Exhaustive check across ALL TuneTarget variants: zero REQUEST_IGNORE_BATTERY_OPTIMIZATIONS.
        val allTargets = listOf(
            TuneTarget.AppBattery("com.example.chat"),
            TuneTarget.AppDetails("com.example.chat"),
            TuneTarget.BatteryOptimizationList,
            TuneTarget.BatteryUsage,
            TuneTarget.BatterySaver,
            TuneTarget.AdaptiveBattery,
            TuneTarget.BatteryProtection,
            TuneTarget.DisplaySettings,
            TuneTarget.DeveloperOptions,
            TuneTarget.StorageManager,
            TuneTarget.UsageAccess,
            TuneTarget.WirelessSettings,
            TuneTarget.LocationSettings,
        )
        allTargets.forEach { target ->
            val chain = TuneIntents.candidates(target)
            assertTrue("Target $target needs >= 2 candidates", chain.size >= 2)
            assertEquals("Target $target must end with ACTION_SETTINGS", TuneIntents.ACTION_SETTINGS, chain.last().action)
            assertTrue(
                "Target $target must never reference REQUEST_IGNORE_BATTERY_OPTIMIZATIONS",
                chain.none { it.action.contains("REQUEST_IGNORE_BATTERY_OPTIMIZATIONS") },
            )
        }
    }

    // ---- 7. Stretch 10: 7-day ChargeLog charging habits ----

    @Test fun chargingHabitsSummarises7DaySessionsAndSeparatesLongevityFromDailyRuntime() {
        val sessions = listOf(
            // Older than 7 days -> excluded
            ChargeSession(baseNow - 10 * day, baseNow - 10 * day + 8 * hour, 15, 100),
            // Overnight 100% #1
            ChargeSession(utcMs(2026, 11, 18, 23, 0), utcMs(2026, 11, 19, 7, 0), 20, 100),
            // Overnight 100% #2
            ChargeSession(utcMs(2026, 11, 19, 22, 30), utcMs(2026, 11, 20, 6, 30), 30, 100),
            // Short daytime top-up to 80%
            ChargeSession(utcMs(2026, 11, 19, 13, 0), utcMs(2026, 11, 19, 13, 45), 40, 80),
        )
        val habits = TuneTimeline.analyseChargingHabits(
            chargeSessions = sessions,
            samples = emptyList(),
            nowMs = baseNow,
            batteryProtectionReviewed = false,
            timeZone = utc,
        )
        assertEquals(3, habits.sessionCount7d)
        assertEquals(2, habits.overnightFullCount7d)
        assertEquals(2, habits.longSitAtFullCount7d)
        assertEquals(2, habits.chargedToFullCount7d)
        assertEquals(30, habits.averagePlugInPct)
        assertTrue(habits.longevityNote.contains("does not add runtime today", ignoreCase = true))
        assertFalse(habits.batteryProtectionReviewed)

        // Empty history stays honest.
        val empty = TuneTimeline.analyseChargingHabits(emptyList(), emptyList(), baseNow, false, utc)
        assertEquals(0, empty.sessionCount7d)
        assertNull(empty.averagePlugInPct)
        assertTrue(empty.headline.contains("No charging sessions", ignoreCase = true))
    }
}
