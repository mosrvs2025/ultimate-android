package app.ultimate.battery

import app.ultimate.tune.BatterySample

/** An interval the phone spent on the charger, from ChargeLog or from charging samples. [inferred] = times bounded by samples. */
data class ChargeSpan(val startMs: Long, val endMs: Long, val inferred: Boolean = false)

/** What the drain math can honestly say about one stretch of time. */
sealed interface DrainResult {
    /** A real measured rate: at least 30 minutes and 2 percentage points, on battery, one boot. */
    data class Rate(val pctPerHour: Float, val startMs: Long, val endMs: Long, val startPct: Int, val endPct: Int) : DrainResult {
        val windowMs get() = endMs - startMs
        val dropPp get() = startPct - endPct
    }

    /** Readings exist but they span too little time or too little change for a rate (shown as such, never as 0 %/h). */
    data class TooLittleChange(val windowMs: Long, val dropPp: Int) : DrainResult

    /** Nothing usable: no readings, only charging, or a single reading. Shown as "unavailable". */
    data object Unavailable : DrainResult
}

/**
 * Drain math with the honesty rules in one place:
 * - a rate needs >= [MIN_WINDOW_MS] (30 min) and >= [MIN_DROP_PP] (2 percentage points), otherwise no number is shown;
 * - it is never computed across charging (a charging sample, a charge session, or the level going up) or across a reboot
 *   (the boot counter changing, or being unknown on one side);
 * - unreadable levels are never stored, so they can never become a 0.
 */
object BatteryDrain {
    const val MIN_WINDOW_MS = 30L * 60_000L
    const val MIN_DROP_PP = 2
    const val MAX_WINDOW_MS = 48L * 3_600_000L
    /** One percentage point of upward jitter is tolerated (fuel gauges re-estimate); more means it was charged. */
    const val JITTER_PP = 1

    /** True when nothing between [a] and [b] breaks a discharge: same boot, neither charging, no rise, no charge span between. */
    fun continuous(a: BatterySample, b: BatterySample, charges: List<ChargeSpan> = emptyList()): Boolean {
        if (a.charging || b.charging) return false
        if (a.boot != b.boot) return false
        if (b.levelPct > a.levelPct + JITTER_PP) return false
        val lo = minOf(a.atMs, b.atMs); val hi = maxOf(a.atMs, b.atMs)
        return charges.none { it.startMs < hi && it.endMs > lo }
    }

    /** Splits the (sorted) samples into discharge runs, each one boot, on battery, with no charging in between. */
    fun dischargeRuns(samples: List<BatterySample>, charges: List<ChargeSpan> = emptyList()): List<List<BatterySample>> {
        val runs = mutableListOf<MutableList<BatterySample>>()
        var cur: MutableList<BatterySample>? = null
        var peak = 0
        for (s in samples.sortedBy { it.atMs }) {
            if (s.charging) { cur = null; continue }
            val prev = cur?.lastOrNull()
            if (prev != null && continuous(prev, s, charges) && s.levelPct <= peak + JITTER_PP) {
                cur!!.add(s); peak = maxOf(peak, s.levelPct)
            } else {
                cur = mutableListOf(s); runs += cur; peak = s.levelPct
            }
        }
        return runs
    }

    /** The rate between two samples of one run, under the 30 min / 2 pp rule. */
    fun between(start: BatterySample, end: BatterySample): DrainResult {
        val window = end.atMs - start.atMs
        val drop = start.levelPct - end.levelPct
        if (window <= 0L) return DrainResult.Unavailable
        if (window < MIN_WINDOW_MS || drop < MIN_DROP_PP) return DrainResult.TooLittleChange(window, drop.coerceAtLeast(0))
        return DrainResult.Rate((drop / (window / 3_600_000.0)).toFloat(), start.atMs, end.atMs, start.levelPct, end.levelPct)
    }

    /**
     * The latest discharge: the run containing the newest unplugged sample, limited to [MAX_WINDOW_MS]. Its first and last
     * sample give the rate. Returns [DrainResult.Unavailable] when there is no such run of two samples.
     */
    fun latest(samples: List<BatterySample>, charges: List<ChargeSpan> = emptyList()): DrainResult {
        val run = dischargeRuns(samples, charges).lastOrNull() ?: return DrainResult.Unavailable
        val end = run.last()
        val start = run.firstOrNull { end.atMs - it.atMs <= MAX_WINDOW_MS } ?: return DrainResult.Unavailable
        if (start === end || start.atMs == end.atMs) return DrainResult.Unavailable
        return between(start, end)
    }

    /**
     * Sum of all discharge runs inside [fromMs, toMs]: total drop over total measured time. Each run must itself be one boot,
     * unplugged and uninterrupted; time between runs (charging, gaps across a reboot) is never counted.
     */
    fun overWindow(samples: List<BatterySample>, fromMs: Long, toMs: Long, charges: List<ChargeSpan> = emptyList()): DrainResult {
        val runs = dischargeRuns(samples.filter { it.atMs in fromMs..toMs }, charges).filter { it.size >= 2 }
        if (runs.isEmpty()) return DrainResult.Unavailable
        val window = runs.sumOf { it.last().atMs - it.first().atMs }
        val drop = runs.sumOf { (it.first().levelPct - it.last().levelPct).coerceAtLeast(0) }
        if (window <= 0L) return DrainResult.Unavailable
        if (window < MIN_WINDOW_MS || drop < MIN_DROP_PP) return DrainResult.TooLittleChange(window, drop)
        return DrainResult.Rate((drop / (window / 3_600_000.0)).toFloat(), runs.first().first().atMs, runs.last().last().atMs,
            runs.first().first().levelPct, runs.first().first().levelPct - drop)
    }

    /** Words for a result: "4.2 %/h over 2 h 10 min", "under 2 % over 40 min, too little to measure yet", "unavailable". */
    fun words(r: DrainResult): String = when (r) {
        is DrainResult.Rate -> "${String.format(java.util.Locale.US, "%.1f", r.pctPerHour)} %/h over ${span(r.windowMs)}"
        is DrainResult.TooLittleChange -> if (r.windowMs < MIN_WINDOW_MS) "only ${span(r.windowMs)} of readings so far, too short to measure"
            else "${r.dropPp} % over ${span(r.windowMs)}, too little change to measure yet"
        DrainResult.Unavailable -> "unavailable"
    }

    fun span(ms: Long): String {
        val m = (ms / 60_000L).coerceAtLeast(0)
        return when { m < 60 -> "$m min"; m % 60 == 0L -> "${m / 60} h"; else -> "${m / 60} h ${m % 60} min" }
    }
}
