package app.ultimate.battery

import app.ultimate.tune.BatterySample

/** One drawable stretch of the 24 h line: consecutive samples close enough together (and one boot) to join. */
data class TimelineRun(val points: List<BatterySample>)

/** Why there is no line for a stretch of time. */
enum class GapReason(val words: String) {
    /** No samples: the phone sat idle (Doze) or nothing opened Ultimate. Ultimate does not wake the phone to measure. */
    NoReadings("no readings (phone idle or Ultimate not opened)"),
    /** The phone restarted in between. */
    Reboot("phone restarted"),
}

data class TimelineGap(val startMs: Long, val endMs: Long, val reason: GapReason)

/** The last 24 hours (or any window) of battery readings, ready to draw: runs, charging bands and honest gaps. */
data class BatteryDay(
    val fromMs: Long,
    val toMs: Long,
    val runs: List<TimelineRun>,
    val bands: List<ChargeSpan>,
    val gaps: List<TimelineGap>,
    val sampleCount: Int,
) {
    /** Share of the window covered by drawable runs (0..1); a single isolated sample covers nothing. */
    val coverage: Float get() = if (toMs <= fromMs) 0f else (runs.sumOf { it.points.last().atMs - it.points.first().atMs }.toFloat() / (toMs - fromMs)).coerceIn(0f, 1f)
}

object BatteryTimeline {
    const val DAY_MS = 24L * 3_600_000L
    /** Charging readings further apart than this are not merged into one charging band (the time between is unknown). */
    const val MAX_JOIN_MS = 45L * 60_000L
    /** On the 24 h chart, readings up to 90 min apart are joined by a line; further apart, the time between is a gap. */
    const val DAY_LINE_JOIN_MS = 90L * 60_000L
    /** On the 7-day chart (where a pixel is ~15 min), readings up to 6 h apart are joined. */
    const val WEEK_LINE_JOIN_MS = 6L * 3_600_000L

    /** The line-join limit for a window: 90 min for a day, 6 h for longer windows. */
    fun lineJoinMs(windowMs: Long) = if (windowMs > DAY_MS) WEEK_LINE_JOIN_MS else DAY_LINE_JOIN_MS

    /**
     * Builds the window [nowMs - windowMs, nowMs]. Charging bands come from [charges] (ChargeLog sessions) merged with runs of
     * charging samples. Lines are never drawn across a gap longer than [lineJoinMs] or across a reboot.
     */
    fun build(samples: List<BatterySample>, charges: List<ChargeSpan>, nowMs: Long, windowMs: Long = DAY_MS): BatteryDay {
        val from = nowMs - windowMs
        val join = lineJoinMs(windowMs)
        val inWin = samples.filter { it.atMs in from..nowMs }.sortedBy { it.atMs }
        val runs = mutableListOf<TimelineRun>()
        val gaps = mutableListOf<TimelineGap>()
        var cur = mutableListOf<BatterySample>()
        for (s in inWin) {
            val prev = cur.lastOrNull()
            if (prev != null) {
                val rebooted = prev.boot != s.boot
                val far = s.atMs - prev.atMs > join
                if (rebooted || far) {
                    runs += TimelineRun(cur); cur = mutableListOf()
                    gaps += TimelineGap(prev.atMs, s.atMs, if (rebooted) GapReason.Reboot else GapReason.NoReadings)
                }
            }
            cur.add(s)
        }
        if (cur.isNotEmpty()) runs += TimelineRun(cur)
        // Leading and trailing stretches without readings are gaps too, so an empty morning is not drawn as flat.
        val first = inWin.firstOrNull(); val last = inWin.lastOrNull()
        if (first == null) gaps += TimelineGap(from, nowMs, GapReason.NoReadings)
        else {
            if (first.atMs - from > join) gaps.add(0, TimelineGap(from, first.atMs, GapReason.NoReadings))
            if (nowMs - last!!.atMs > join) gaps += TimelineGap(last.atMs, nowMs, GapReason.NoReadings)
        }
        return BatteryDay(from, nowMs, runs, chargingBands(inWin, charges, from, nowMs), gaps, inWin.size)
    }

    /** ChargeLog sessions plus stretches of consecutive charging samples, clipped to the window and merged where they overlap. */
    fun chargingBands(samples: List<BatterySample>, charges: List<ChargeSpan>, fromMs: Long, toMs: Long): List<ChargeSpan> {
        val fromSamples = mutableListOf<ChargeSpan>()
        var start: BatterySample? = null; var lastCharging: BatterySample? = null
        for (s in samples.sortedBy { it.atMs }) {
            if (s.charging) {
                if (start == null || (lastCharging != null && (s.atMs - lastCharging.atMs > MAX_JOIN_MS || s.boot != lastCharging.boot))) {
                    if (start != null) fromSamples += ChargeSpan(start.atMs, lastCharging!!.atMs, inferred = true)
                    start = s
                }
                lastCharging = s
            } else if (start != null) {
                fromSamples += ChargeSpan(start.atMs, lastCharging!!.atMs, inferred = true); start = null; lastCharging = null
            }
        }
        if (start != null) fromSamples += ChargeSpan(start.atMs, lastCharging!!.atMs, inferred = true)
        val all = (charges + fromSamples).mapNotNull { c ->
            val s = maxOf(c.startMs, fromMs); val e = minOf(c.endMs, toMs)
            if (e < s) null else ChargeSpan(s, e, c.inferred)
        }.sortedBy { it.startMs }
        val merged = mutableListOf<ChargeSpan>()
        for (c in all) {
            val last = merged.lastOrNull()
            if (last != null && c.startMs <= last.endMs) merged[merged.lastIndex] = ChargeSpan(last.startMs, maxOf(last.endMs, c.endMs), last.inferred && c.inferred)
            else merged += c
        }
        return merged
    }
}
