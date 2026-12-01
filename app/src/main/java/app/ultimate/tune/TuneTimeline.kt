package app.ultimate.tune

import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

/**
 * Pure Kotlin battery drain math, 24 h / 7 d timeline builder, screen-on/off/overnight attribution,
 * and 7-day ChargeLog charging-habits analysis.
 *
 * Zero Android framework dependencies so every calculation and edge case is unit-tested on the JVM.
 */
object TuneTimeline {
    const val MIN_DRAIN_WINDOW_MS = 30L * 60_000L
    const val MIN_NONZERO_DROP_PCT = 2
    const val MAX_DRAIN_WINDOW_MS = 48L * 3_600_000L
    const val MIN_OVERNIGHT_MS = 3L * 3_600_000L
    const val DAY_MS = 24L * 3_600_000L
    const val WEEK_MS = 7L * DAY_MS

    private const val SCREEN_COVERAGE_THRESHOLD = 0.85
    private const val SCREEN_ON_CONFIDENCE = 0.80
    private const val SCREEN_OFF_CONFIDENCE = 0.85
    private const val OVERNIGHT_COVERAGE_THRESHOLD = 0.80

    internal data class EligibleInterval(
        val start: BatterySample,
        val end: BatterySample,
        val durationMs: Long,
        val dropPct: Int,
        val contiguousWithPrev: Boolean,
    )

    internal data class ScreenInterval(
        val startMs: Long,
        val endMs: Long,
        val interactive: Boolean,
    )

    /**
     * Extracts clean discharging intervals between consecutive ordered samples.
     *
     * Strictly excludes:
     * - charging or plugged samples (including paused charge protection)
     * - samples with uncertain charging state ([BatterySample.definiteChargingState] == null)
     * - reboots (via [BatterySample.bootCount] or [BatterySample.elapsedRealtimeMs] reset)
     * - intervals where level increased (unobserved charging)
     * - intervals overlapped by any recorded [ChargeSession]
     */
    internal fun extractEligibleIntervals(
        samples: List<BatterySample>,
        chargeSessions: List<ChargeSession> = emptyList(),
        windowStartMs: Long? = null,
        windowEndMs: Long? = null,
    ): List<EligibleInterval> {
        val ordered = TuneCodec.orderSamples(samples)
        if (ordered.size < 2) return emptyList()

        val filtered = ordered.filter { s ->
            val afterStart = windowStartMs == null || s.wallTimeMs >= windowStartMs
            val beforeEnd = windowEndMs == null || s.wallTimeMs <= windowEndMs
            afterStart && beforeEnd
        }
        if (filtered.size < 2) return emptyList()

        val validSessions = chargeSessions.filter { it.endMs > it.startMs }
        val result = mutableListOf<EligibleInterval>()
        var prevEndIdx = -1

        for (i in 0 until filtered.size - 1) {
            val a = filtered[i]
            val b = filtered[i + 1]
            if (a.definiteChargingState != false || b.definiteChargingState != false) continue
            val durationMs = TuneCodec.intraBootDurationMs(a, b) ?: continue
            if (b.levelPercent > a.levelPercent) continue

            val wallLo = minOf(a.wallTimeMs, b.wallTimeMs)
            val wallHi = maxOf(a.wallTimeMs, b.wallTimeMs)
            if (wallHi > wallLo && validSessions.any { it.startMs < wallHi && it.endMs > wallLo }) {
                continue
            }

            result += EligibleInterval(
                start = a,
                end = b,
                durationMs = durationMs,
                dropPct = a.levelPercent - b.levelPercent,
                contiguousWithPrev = (prevEndIdx == i),
            )
            prevEndIdx = i + 1
        }
        return result
    }

    /**
     * Aggregates eligible discharging intervals as **total loss / total eligible time** (never an average of rates).
     *
     * Rules:
     * - Requires total eligible time >= 30 minutes ([MIN_DRAIN_WINDOW_MS]).
     * - Nonzero discharge rate requires total drop >= 2 percentage points ([MIN_NONZERO_DROP_PCT]).
     * - Zero drop over a qualifying >= 30 min window is valid and flagged `resolutionLimited = true`.
     * - A 1 percentage point drop is resolution-limited / below threshold and returns `null` rather than a noisy rate.
     */
    internal fun aggregateIntervals(intervals: List<EligibleInterval>): DrainEstimate? {
        if (intervals.isEmpty()) return null
        val totalMs = intervals.sumOf { it.durationMs }
        if (totalMs < MIN_DRAIN_WINDOW_MS) return null
        val totalLoss = intervals.sumOf { it.dropPct }

        val lastRunStart = run {
            var idx = intervals.lastIndex
            while (idx > 0 && intervals[idx].contiguousWithPrev) idx--
            intervals[idx].start.levelPercent
        }
        val lastRunEnd = intervals.last().end.levelPercent

        if (totalLoss == 0) {
            return DrainEstimate(
                pctPerHour = 0f,
                windowMinutes = totalMs / 60_000L,
                startPct = lastRunStart,
                endPct = lastRunEnd,
                totalDropPct = 0,
                resolutionLimited = true,
                eligibleIntervals = intervals.size,
            )
        }
        if (totalLoss < MIN_NONZERO_DROP_PCT) return null

        val hours = totalMs / 3_600_000.0
        val rate = (totalLoss / hours).toFloat()
        return DrainEstimate(
            pctPerHour = rate,
            windowMinutes = totalMs / 60_000L,
            startPct = lastRunStart,
            endPct = lastRunEnd,
            totalDropPct = totalLoss,
            resolutionLimited = false,
            eligibleIntervals = intervals.size,
        )
    }

    /**
     * Estimates unplugged drain (%/hr) across eligible discharging intervals within [maxWindowMs] of the latest sample.
     */
    fun estimateDrainPctPerHour(
        samples: List<BatterySample>,
        chargeSessions: List<ChargeSession> = emptyList(),
        maxWindowMs: Long = MAX_DRAIN_WINDOW_MS,
    ): DrainEstimate? {
        val ordered = TuneCodec.orderSamples(samples)
        if (ordered.size < 2) return null
        val latestWall = ordered.maxOf { it.wallTimeMs }
        val cutoff = latestWall - maxWindowMs
        // Keep samples within maxWindowMs by wall time (or within maxWindowMs by elapsed time in the latest boot).
        val latest = ordered.last()
        val recent = ordered.filter { s ->
            val sameBootRecent = !TuneCodec.isRebootBetween(s, latest) &&
                s.elapsedRealtimeMs != null &&
                latest.elapsedRealtimeMs != null &&
                (latest.elapsedRealtimeMs - s.elapsedRealtimeMs) in 0L..maxWindowMs
            sameBootRecent || s.wallTimeMs >= cutoff
        }
        val intervals = extractEligibleIntervals(recent, chargeSessions)
        return aggregateIntervals(intervals)
    }

    /**
     * Builds a pure, drawable 24 h or 7 d battery timeline with honest charging bands and visible gaps.
     * Never interpolates across gaps, reboots, or missing history.
     */
    fun buildTimeline(
        samples: List<BatterySample>,
        chargeSessions: List<ChargeSession> = emptyList(),
        nowMs: Long,
        range: TimelineRange = TimelineRange.Last24h,
    ): BatteryTimeline {
        val windowEndMs = nowMs
        val windowStartMs = nowMs - range.durationMs
        val spanDouble = range.durationMs.toDouble().coerceAtLeast(1.0)
        fun xOf(wallMs: Long): Float = ((wallMs - windowStartMs).toDouble() / spanDouble).toFloat().coerceIn(0f, 1f)

        val inWindow = TuneCodec.orderSamples(samples)
            .filter { it.wallTimeMs in windowStartMs..windowEndMs }

        val points = inWindow.map { s ->
            TimelinePoint(
                wallTimeMs = s.wallTimeMs,
                xFraction = xOf(s.wallTimeMs),
                levelPercent = s.levelPercent,
                charging = s.definiteChargingState == true,
                interactive = s.interactive,
                source = s.source,
            )
        }

        // Build charging bands from ChargeLog sessions plus contiguous charging sample runs.
        val rawBands = mutableListOf<ChargingBand>()
        chargeSessions.forEach { cs ->
            if (cs.endMs > windowStartMs && cs.startMs < windowEndMs && cs.endMs > cs.startMs) {
                val s = cs.startMs.coerceAtLeast(windowStartMs)
                val e = cs.endMs.coerceAtMost(windowEndMs)
                if (e > s) {
                    rawBands += ChargingBand(s, e, xOf(s), xOf(e), cs.fromPercent, cs.toPercent)
                }
            }
        }

        // Also include charging runs visible directly in battery samples (even if ChargeLog missed plug-in).
        var chargeRunStart: BatterySample? = null
        var chargeRunEnd: BatterySample? = null
        fun flushChargeRun() {
            val s = chargeRunStart
            val e = chargeRunEnd
            if (s != null && e != null && e.wallTimeMs > s.wallTimeMs) {
                rawBands += ChargingBand(
                    startMs = s.wallTimeMs,
                    endMs = e.wallTimeMs,
                    startX = xOf(s.wallTimeMs),
                    endX = xOf(e.wallTimeMs),
                    startLevel = s.levelPercent,
                    endLevel = e.levelPercent,
                )
            }
            chargeRunStart = null
            chargeRunEnd = null
        }
        inWindow.forEachIndexed { idx, s ->
            val prev = if (idx > 0) inWindow[idx - 1] else null
            val broken = prev != null && (
                TuneCodec.isRebootBetween(prev, s) ||
                    ((TuneCodec.intraBootDurationMs(prev, s) ?: (s.wallTimeMs - prev.wallTimeMs)) > range.gapThresholdMs)
                )
            if (broken) flushChargeRun()
            if (s.definiteChargingState == true) {
                if (chargeRunStart == null) chargeRunStart = s
                chargeRunEnd = s
            } else {
                flushChargeRun()
            }
        }
        flushChargeRun()

        val chargingBands = mergeBands(rawBands, windowStartMs, spanDouble)

        // Build continuous polyline segments & explicit gaps (never interpolate across gaps or reboots).
        val segments = mutableListOf<TimelineSegment>()
        val gaps = mutableListOf<TimelineGap>()

        if (inWindow.isNotEmpty()) {
            val firstWall = inWindow.first().wallTimeMs
            if (firstWall - windowStartMs > range.gapThresholdMs) {
                gaps += TimelineGap(windowStartMs, firstWall, 0f, xOf(firstWall), GapReason.MissingData)
            }

            var currentPoints = mutableListOf(points.first())
            var currentCharging = points.first().charging

            for (i in 1 until inWindow.size) {
                val prevSample = inWindow[i - 1]
                val curSample = inWindow[i]
                val curPoint = points[i]
                val reboot = TuneCodec.isRebootBetween(prevSample, curSample)
                val gapDuration = if (reboot) {
                    (curSample.wallTimeMs - prevSample.wallTimeMs).coerceAtLeast(0L)
                } else {
                    TuneCodec.intraBootDurationMs(prevSample, curSample)
                        ?: (curSample.wallTimeMs - prevSample.wallTimeMs).coerceAtLeast(0L)
                }

                when {
                    reboot -> {
                        segments += TimelineSegment(currentPoints.toList(), currentCharging)
                        if (curSample.wallTimeMs > prevSample.wallTimeMs) {
                            gaps += TimelineGap(
                                startMs = prevSample.wallTimeMs,
                                endMs = curSample.wallTimeMs,
                                startX = xOf(prevSample.wallTimeMs),
                                endX = xOf(curSample.wallTimeMs),
                                reason = GapReason.Reboot,
                            )
                        }
                        currentPoints = mutableListOf(curPoint)
                        currentCharging = curPoint.charging
                    }
                    gapDuration > range.gapThresholdMs -> {
                        segments += TimelineSegment(currentPoints.toList(), currentCharging)
                        if (curSample.wallTimeMs > prevSample.wallTimeMs) {
                            gaps += TimelineGap(
                                startMs = prevSample.wallTimeMs,
                                endMs = curSample.wallTimeMs,
                                startX = xOf(prevSample.wallTimeMs),
                                endX = xOf(curSample.wallTimeMs),
                                reason = GapReason.MissingData,
                            )
                        }
                        currentPoints = mutableListOf(curPoint)
                        currentCharging = curPoint.charging
                    }
                    curPoint.charging != currentCharging -> {
                        segments += TimelineSegment(currentPoints.toList(), currentCharging)
                        currentPoints = mutableListOf(curPoint)
                        currentCharging = curPoint.charging
                    }
                    else -> {
                        currentPoints += curPoint
                    }
                }
            }
            if (currentPoints.isNotEmpty()) {
                segments += TimelineSegment(currentPoints.toList(), currentCharging)
            }

            val lastWall = inWindow.last().wallTimeMs
            if (windowEndMs - lastWall > range.gapThresholdMs) {
                gaps += TimelineGap(lastWall, windowEndMs, xOf(lastWall), 1f, GapReason.MissingData)
            }
        }

        val totalGapMs = gaps.sumOf { (it.endMs - it.startMs).coerceAtLeast(0L) }
        val coverage = if (inWindow.size < 2) {
            0f
        } else {
            (1.0 - (totalGapMs.toDouble() / spanDouble)).toFloat().coerceIn(0f, 1f)
        }

        val windowDrain = aggregateIntervals(
            extractEligibleIntervals(inWindow, chargeSessions, windowStartMs, windowEndMs),
        )

        return BatteryTimeline(
            range = range,
            windowStartMs = windowStartMs,
            windowEndMs = windowEndMs,
            points = points,
            segments = segments,
            chargingBands = chargingBands,
            gaps = gaps,
            observedCoverageFraction = coverage,
            drainEstimate = windowDrain,
            minLevel = points.minOfOrNull { it.levelPercent },
            maxLevel = points.maxOfOrNull { it.levelPercent },
            sampleCount = points.size,
        )
    }

    private fun mergeBands(
        raw: List<ChargingBand>,
        windowStartMs: Long,
        spanDouble: Double,
    ): List<ChargingBand> {
        if (raw.isEmpty()) return emptyList()
        val sorted = raw.sortedBy { it.startMs }
        val merged = mutableListOf<ChargingBand>()
        for (band in sorted) {
            val prev = merged.lastOrNull()
            if (prev != null && band.startMs <= prev.endMs + 60_000L) {
                val endMs = maxOf(prev.endMs, band.endMs)
                merged[merged.lastIndex] = ChargingBand(
                    startMs = prev.startMs,
                    endMs = endMs,
                    startX = ((prev.startMs - windowStartMs).toDouble() / spanDouble).toFloat().coerceIn(0f, 1f),
                    endX = ((endMs - windowStartMs).toDouble() / spanDouble).toFloat().coerceIn(0f, 1f),
                    startLevel = prev.startLevel ?: band.startLevel,
                    endLevel = if (band.endMs >= prev.endMs) band.endLevel ?: prev.endLevel else prev.endLevel,
                )
            } else {
                merged += band
            }
        }
        return merged
    }

    /**
     * Correlates [BatterySample]s with `UsageStatsManager` `SCREEN_INTERACTIVE` / `SCREEN_NON_INTERACTIVE`
     * events to separate screen-on drain, screen-off (idle) drain, and overnight loss.
     *
     * Never guesses when Usage Access is off, screen events are missing, or an interval mixes screen-on and screen-off.
     */
    fun analyseDrainBreakdown(
        samples: List<BatterySample>,
        chargeSessions: List<ChargeSession>,
        screenEvents: List<ScreenStateEvent>,
        usageAccess: Boolean,
        nowMs: Long,
        timeZone: TimeZone = TimeZone.getDefault(),
    ): DrainBreakdown {
        val windowStart24h = nowMs - DAY_MS
        val eligible24h = extractEligibleIntervals(samples, chargeSessions, windowStart24h, nowMs)

        if (!usageAccess) {
            return DrainBreakdown(
                screenOn = null,
                screenOff = null,
                overnight = OvernightResult.Unavailable("Usage Access is off — allow Usage Access to verify screen-on vs screen-off and overnight drain."),
                unclassifiedMinutes = eligible24h.sumOf { it.durationMs } / 60_000L,
                coverage = DataCoverage.Insufficient,
                note = "Allow Usage Access so Tune can read Android's screen-on/off events locally.",
            )
        }

        val screenIntervals = buildScreenIntervals(screenEvents, nowMs)
        if (screenIntervals.isEmpty()) {
            val overnightCheck = detectOvernight(samples, chargeSessions, screenIntervals, nowMs, timeZone)
            return DrainBreakdown(
                screenOn = null,
                screenOff = null,
                overnight = overnightCheck,
                unclassifiedMinutes = eligible24h.sumOf { it.durationMs } / 60_000L,
                coverage = DataCoverage.Insufficient,
                note = "No screen interactive/idle events reported by Android yet.",
            )
        }

        val onIntervals = mutableListOf<EligibleInterval>()
        val offIntervals = mutableListOf<EligibleInterval>()
        var unclassifiedMs = 0L

        for (iv in eligible24h) {
            val wallLo = minOf(iv.start.wallTimeMs, iv.end.wallTimeMs)
            val wallHi = maxOf(iv.start.wallTimeMs, iv.end.wallTimeMs)
            val wallSpan = wallHi - wallLo
            if (wallSpan <= 0L) {
                unclassifiedMs += iv.durationMs
                continue
            }
            val (onMs, offMs) = overlapScreenState(screenIntervals, wallLo, wallHi)
            val knownMs = onMs + offMs
            val knownCoverage = knownMs.toDouble() / wallSpan.toDouble()
            if (knownCoverage < SCREEN_COVERAGE_THRESHOLD || knownMs <= 0L) {
                unclassifiedMs += iv.durationMs
                continue
            }
            val onShare = onMs.toDouble() / knownMs.toDouble()
            val offShare = offMs.toDouble() / knownMs.toDouble()
            when {
                onShare >= SCREEN_ON_CONFIDENCE -> onIntervals += iv
                offShare >= SCREEN_OFF_CONFIDENCE -> offIntervals += iv
                else -> unclassifiedMs += iv.durationMs
            }
        }

        val screenOnEstimate = aggregateIntervals(onIntervals)
        val screenOffEstimate = aggregateIntervals(offIntervals)
        val overnight = detectOvernight(samples, chargeSessions, screenIntervals, nowMs, timeZone)

        val totalEligibleMs = eligible24h.sumOf { it.durationMs }
        val classifiedMs = onIntervals.sumOf { it.durationMs } + offIntervals.sumOf { it.durationMs }
        val coverage = when {
            totalEligibleMs < MIN_DRAIN_WINDOW_MS && overnight !is OvernightResult.Measured -> DataCoverage.Insufficient
            classifiedMs >= totalEligibleMs * 0.70 && (screenOnEstimate != null || screenOffEstimate != null) -> DataCoverage.Good
            classifiedMs > 0L || overnight is OvernightResult.Measured -> DataCoverage.Partial
            else -> DataCoverage.Insufficient
        }

        val note = when (coverage) {
            DataCoverage.Good -> "Classified strictly from intervals with ≥ 85% screen-state evidence."
            DataCoverage.Partial -> "Data coverage is partial — mixed or unmonitored stretches are left unclassified."
            DataCoverage.Insufficient -> "Not enough confident screen-on/off battery intervals yet (needs ≥ 30 min & ≥ 2% change, or a clean flat window)."
        }

        return DrainBreakdown(
            screenOn = screenOnEstimate,
            screenOff = screenOffEstimate,
            overnight = overnight,
            unclassifiedMinutes = unclassifiedMs / 60_000L,
            coverage = coverage,
            note = note,
        )
    }

    internal fun buildScreenIntervals(events: List<ScreenStateEvent>, nowMs: Long): List<ScreenInterval> {
        val sorted = events.filter { it.wallTimeMs in 1L..nowMs }.sortedBy { it.wallTimeMs }
        if (sorted.isEmpty()) return emptyList()
        val out = mutableListOf<ScreenInterval>()
        for (i in sorted.indices) {
            val cur = sorted[i]
            val endMs = if (i + 1 < sorted.size) sorted[i + 1].wallTimeMs else nowMs
            if (endMs > cur.wallTimeMs) {
                out += ScreenInterval(cur.wallTimeMs, endMs, cur.interactive)
            }
        }
        return out
    }

    internal fun overlapScreenState(
        screenIntervals: List<ScreenInterval>,
        startMs: Long,
        endMs: Long,
    ): Pair<Long, Long> {
        var onMs = 0L
        var offMs = 0L
        for (si in screenIntervals) {
            if (si.endMs <= startMs) continue
            if (si.startMs >= endMs) break
            val lo = maxOf(si.startMs, startMs)
            val hi = minOf(si.endMs, endMs)
            val overlap = (hi - lo).coerceAtLeast(0L)
            if (si.interactive) onMs += overlap else offMs += overlap
        }
        return onMs to offMs
    }

    private fun nightWindow(nowMs: Long, timeZone: TimeZone): Pair<Long, Long> {
        val cal = Calendar.getInstance(timeZone).apply { timeInMillis = nowMs }
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        // Target the most recent night window (22:00 .. 09:00 local).
        val endCal = Calendar.getInstance(timeZone).apply {
            timeInMillis = nowMs
            if (hour < 6) {
                // If it's 02:00, check whether tonight since 22:00 already has >= 3h; if < 01:00, look at prior night.
                if (hour < 1) add(Calendar.DAY_OF_YEAR, -1)
            }
            set(Calendar.HOUR_OF_DAY, 9)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val startCal = (endCal.clone() as Calendar).apply {
            add(Calendar.DAY_OF_YEAR, -1)
            set(Calendar.HOUR_OF_DAY, 22)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val endMs = minOf(endCal.timeInMillis, nowMs)
        return startCal.timeInMillis to endMs
    }

    private fun detectOvernight(
        samples: List<BatterySample>,
        chargeSessions: List<ChargeSession>,
        screenIntervals: List<ScreenInterval>,
        nowMs: Long,
        timeZone: TimeZone,
    ): OvernightResult {
        val (nightStartMs, nightEndMs) = nightWindow(nowMs, timeZone)
        if (nightEndMs - nightStartMs < MIN_OVERNIGHT_MS) {
            return OvernightResult.Unavailable("Waiting for a full overnight window (≥ 3 h unplugged).")
        }

        // Check eligible unplugged intervals overlapping the night window (allow 1h margin for pre-sleep/wake samples).
        val marginMs = 60L * 60_000L
        val nightEligible = extractEligibleIntervals(
            samples = samples,
            chargeSessions = chargeSessions,
            windowStartMs = nightStartMs - marginMs,
            windowEndMs = nightEndMs + marginMs,
        ).filter { iv ->
            val lo = minOf(iv.start.wallTimeMs, iv.end.wallTimeMs)
            val hi = maxOf(iv.start.wallTimeMs, iv.end.wallTimeMs)
            val overlap = (minOf(hi, nightEndMs) - maxOf(lo, nightStartMs)).coerceAtLeast(0L)
            overlap >= iv.durationMs / 2L
        }

        val totalUnpluggedNightMs = nightEligible.sumOf { it.durationMs }
        if (totalUnpluggedNightMs < MIN_OVERNIGHT_MS) {
            // Check whether the user was plugged in overnight instead.
            val chargedMs = chargeSessions.sumOf { cs ->
                val lo = maxOf(cs.startMs, nightStartMs)
                val hi = minOf(cs.endMs, nightEndMs)
                (hi - lo).coerceAtLeast(0L)
            }
            val ordered = TuneCodec.orderSamples(samples).filter { it.wallTimeMs in nightStartMs..nightEndMs }
            val hadChargingSamples = ordered.count { it.definiteChargingState == true } >= 2
            return if (chargedMs >= 2L * 3_600_000L || hadChargingSamples) {
                OvernightResult.ChargedOvernight("Plugged in overnight — no unplugged overnight loss to measure.")
            } else {
                OvernightResult.Unavailable("Not enough unplugged overnight history yet (needs ≥ 3 h off charger overnight).")
            }
        }

        if (screenIntervals.isEmpty()) {
            return OvernightResult.Unavailable("Screen-state history is unavailable for last night — cannot confirm the phone stayed idle.")
        }

        // Filter to intervals individually confirmed as screen-off (so morning active use after waking does not invalidate sleep).
        var sawPartialCoverage = false
        var sawActiveScreen = false
        val idleNightIntervals = mutableListOf<EligibleInterval>()
        var prevIncludedEnd: BatterySample? = null
        for (iv in nightEligible) {
            val lo = minOf(iv.start.wallTimeMs, iv.end.wallTimeMs)
            val hi = maxOf(iv.start.wallTimeMs, iv.end.wallTimeMs)
            val span = (hi - lo).coerceAtLeast(1L)
            val (onMs, offMs) = overlapScreenState(screenIntervals, lo, hi)
            val knownMs = onMs + offMs
            val cov = knownMs.toDouble() / span.toDouble()
            if (cov < OVERNIGHT_COVERAGE_THRESHOLD || knownMs <= 0L) {
                sawPartialCoverage = true
                prevIncludedEnd = null
                continue
            }
            val offShare = offMs.toDouble() / knownMs.toDouble()
            if (offShare < SCREEN_OFF_CONFIDENCE) {
                sawActiveScreen = true
                prevIncludedEnd = null
                continue
            }
            val contiguous = prevIncludedEnd != null && prevIncludedEnd == iv.start
            idleNightIntervals += iv.copy(contiguousWithPrev = contiguous)
            prevIncludedEnd = iv.end
        }

        // Group confirmed idle intervals into contiguous runs and pick the longest run >= 3 h.
        val runs = mutableListOf<MutableList<EligibleInterval>>()
        for (iv in idleNightIntervals) {
            if (runs.isEmpty() || !iv.contiguousWithPrev) {
                runs += mutableListOf(iv)
            } else {
                runs.last() += iv
            }
        }
        val bestRun = runs.maxByOrNull { run -> run.sumOf { it.durationMs } }
        val bestDurationMs = bestRun?.sumOf { it.durationMs } ?: 0L

        if (bestRun == null || bestDurationMs < MIN_OVERNIGHT_MS) {
            return when {
                sawPartialCoverage -> OvernightResult.Unavailable("Screen-state coverage was partial overnight — idle drain not assumed.")
                sawActiveScreen -> OvernightResult.Unavailable("Phone was actively used during last night — not a clean idle overnight window.")
                else -> OvernightResult.Unavailable("Not enough continuous idle overnight history yet (needs ≥ 3 h screen-off).")
            }
        }

        val runStartWall = bestRun.first().start.wallTimeMs
        val runEndWall = bestRun.last().end.wallTimeMs
        val dropPct = bestRun.sumOf { it.dropPct }
        val hours = bestDurationMs / 3_600_000.0
        val resolutionLimited = dropPct < MIN_NONZERO_DROP_PCT
        val rate = if (resolutionLimited) 0f else (dropPct / hours).toFloat()

        return OvernightResult.Measured(
            dropPct = dropPct,
            durationMs = bestDurationMs,
            pctPerHour = rate,
            startPct = bestRun.first().start.levelPercent,
            endPct = bestRun.last().end.levelPercent,
            startWallMs = runStartWall,
            endWallMs = runEndWall,
            resolutionLimited = resolutionLimited,
        )
    }

    /**
     * Stretch item 10: 7-day ChargeLog-based charging habits analysis.
     * Kept strictly separate from daily endurance as long-term battery health guidance.
     * Never reads undocumented OEM charge-protection keys.
     */
    fun analyseChargingHabits(
        chargeSessions: List<ChargeSession>,
        samples: List<BatterySample>,
        nowMs: Long,
        batteryProtectionReviewed: Boolean,
        timeZone: TimeZone = TimeZone.getDefault(),
    ): ChargingHabitsSummary {
        val cutoff = nowMs - WEEK_MS
        val recent = chargeSessions.filter { it.endMs >= cutoff && it.endMs > it.startMs }
        val longevityNote = "Long-term battery health: an 80–85% charge limit slows cell wear over years — it does not add runtime today."

        if (recent.isEmpty()) {
            return ChargingHabitsSummary(
                sessionCount7d = 0,
                overnightFullCount7d = 0,
                longSitAtFullCount7d = 0,
                chargedToFullCount7d = 0,
                averagePlugInPct = null,
                headline = "No charging sessions recorded in the last 7 days",
                detail = "Charge sessions are recorded while Ultimate's process is alive (launcher, app, or Rules). Plug in while Ultimate is running to start tracking habits.",
                longevityNote = longevityNote,
                batteryProtectionReviewed = batteryProtectionReviewed,
            )
        }

        var overnightFull = 0
        var longSitAtFull = 0
        var chargedToFull = 0
        val plugInLevels = mutableListOf<Int>()
        val orderedSamples = TuneCodec.orderSamples(samples)

        for (cs in recent) {
            val durMs = cs.endMs - cs.startMs
            cs.fromPercent?.takeIf { it in 0..100 }?.let { plugInLevels += it }

            val maxSamplePctInSession = orderedSamples
                .filter { it.wallTimeMs in cs.startMs..cs.endMs }
                .maxOfOrNull { it.levelPercent }
            val reachedFull = (cs.toPercent != null && cs.toPercent >= 95) ||
                (maxSamplePctInSession != null && maxSamplePctInSession >= 98)

            if (reachedFull) chargedToFull++

            val startCal = Calendar.getInstance(timeZone).apply { timeInMillis = cs.startMs }
            val endCal = Calendar.getInstance(timeZone).apply { timeInMillis = cs.endMs }
            val startHour = startCal.get(Calendar.HOUR_OF_DAY)
            val crossedMidnight = startCal.get(Calendar.DAY_OF_YEAR) != endCal.get(Calendar.DAY_OF_YEAR) ||
                startCal.get(Calendar.YEAR) != endCal.get(Calendar.YEAR)
            val isOvernight = (startHour >= 20 || startHour <= 4 || crossedMidnight) && durMs >= 4L * 3_600_000L

            if (isOvernight && reachedFull) overnightFull++

            // Long sit at full: either >= 4 h session reaching >= 95%, or samples showing >= 2 h at >= 98% while charging.
            val fullSamples = orderedSamples.filter {
                it.wallTimeMs in cs.startMs..cs.endMs && it.definiteChargingState == true && it.levelPercent >= 98
            }
            val fullSpanMs = if (fullSamples.size >= 2) {
                fullSamples.last().wallTimeMs - fullSamples.first().wallTimeMs
            } else {
                0L
            }
            if ((reachedFull && durMs >= 4L * 3_600_000L) || fullSpanMs >= 2L * 3_600_000L) {
                longSitAtFull++
            }
        }

        val avgPlugIn = if (plugInLevels.isNotEmpty()) plugInLevels.average().roundToInt() else null

        val headline = when {
            overnightFull >= 2 -> "$overnightFull overnight 100% charges in the last 7 days"
            longSitAtFull >= 2 -> "$longSitAtFull long sessions at full charge in the last 7 days"
            chargedToFull > 0 -> "$chargedToFull of ${recent.size} charge session${if (recent.size == 1) "" else "s"} reached ~100%"
            else -> "${recent.size} charge session${if (recent.size == 1) "" else "s"} observed in the last 7 days"
        }

        val detailParts = buildList {
            add("${recent.size} session${if (recent.size == 1) "" else "s"} observed")
            if (overnightFull > 0) add("$overnightFull overnight at ~100%")
            if (longSitAtFull > 0) add("$longSitAtFull long sit${if (longSitAtFull == 1) "" else "s"} near full")
            if (avgPlugIn != null) add("avg plug-in $avgPlugIn%")
        }

        return ChargingHabitsSummary(
            sessionCount7d = recent.size,
            overnightFullCount7d = overnightFull,
            longSitAtFullCount7d = longSitAtFull,
            chargedToFullCount7d = chargedToFull,
            averagePlugInPct = avgPlugIn,
            headline = headline,
            detail = detailParts.joinToString(" · "),
            longevityNote = longevityNote,
            batteryProtectionReviewed = batteryProtectionReviewed,
        )
    }

    /** Formats a wall-clock timestamp into a short 24-hour label (`HH:mm`) or weekday label (`Mon`) for chart axes. */
    fun formatAxisLabel(wallTimeMs: Long, range: TimelineRange, timeZone: TimeZone = TimeZone.getDefault()): String {
        val cal = Calendar.getInstance(timeZone).apply { timeInMillis = wallTimeMs }
        return when (range) {
            TimelineRange.Last24h -> String.format(
                Locale.US,
                "%02d:%02d",
                cal.get(Calendar.HOUR_OF_DAY),
                cal.get(Calendar.MINUTE),
            )
            TimelineRange.Last7d -> when (cal.get(Calendar.DAY_OF_WEEK)) {
                Calendar.SUNDAY -> "Sun"
                Calendar.MONDAY -> "Mon"
                Calendar.TUESDAY -> "Tue"
                Calendar.WEDNESDAY -> "Wed"
                Calendar.THURSDAY -> "Thu"
                Calendar.FRIDAY -> "Fri"
                else -> "Sat"
            }
        }
    }
}
