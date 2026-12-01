package app.ultimate.battery

import app.ultimate.tune.BatterySample
import org.json.JSONArray
import org.json.JSONObject

/**
 * Pure rules for Ultimate's one shared battery sample log (used by Tune, Timeline and the Home battery card).
 *
 * Samples are opportunistic: they are taken only when something Ultimate already does runs (the home screen comes back,
 * Tune or Timeline is opened, the charger is plugged or unplugged while Ultimate's process is alive, the Rules service is
 * already watching the battery). There is no foreground service, wakelock, alarm or periodic worker behind them, so a phone
 * left alone in Doze simply has no samples for that time, and the UI shows that as a gap.
 */
object BatteryLog {
    /** At most one sample every 5 minutes, unless the charging state or the boot changed (those are never thrown away). */
    const val THROTTLE_MS = 5L * 60_000L
    /** Samples older than 7 days are dropped. */
    const val MAX_AGE_MS = 7L * 24L * 3_600_000L
    /** Hard cap on the number of samples kept (7 days at one every 5 minutes is 2016, so this is only a safety net). */
    const val MAX_SAMPLES = 3000
    /** A sample more than this far "in the future" of a new one means the clock was moved back; those are dropped. */
    const val CLOCK_SLACK_MS = 60_000L

    enum class Decision { Accepted, Throttled, Invalid }

    /** Whether [sample] would be kept, given what is already in the log. */
    fun decide(existing: List<BatterySample>, sample: BatterySample): Decision {
        if (sample.atMs <= 0L || sample.levelPct !in 0..100) return Decision.Invalid
        val last = existing.filter { it.atMs <= sample.atMs + CLOCK_SLACK_MS }.maxByOrNull { it.atMs } ?: return Decision.Accepted
        val stateChanged = last.charging != sample.charging || last.boot != sample.boot
        if (stateChanged) return Decision.Accepted
        return if (kotlin.math.abs(sample.atMs - last.atMs) < THROTTLE_MS) Decision.Throttled else Decision.Accepted
    }

    /**
     * Re-times the samples of [sample]'s boot from elapsed realtime, anchored on [sample]'s wall clock: inside one boot,
     * `atMs = sample.atMs - (sample.elapsedMs - it.elapsedMs)`. With an unchanged clock this changes nothing; after the clock
     * is set back or forward (or corrected by the network) the boot's history moves with it, so order, durations and the
     * throttle stay right and no reading is dropped as "from the future". Samples without a boot counter or elapsed time
     * (older ones, or phones that do not report them) are left exactly as they were.
     */
    fun reanchor(existing: List<BatterySample>, sample: BatterySample): List<BatterySample> {
        val boot = sample.boot ?: return existing
        val el = sample.elapsedMs ?: return existing
        return existing.map { s ->
            val e = s.elapsedMs
            if (s.boot == boot && e != null && e <= el) s.copy(atMs = sample.atMs - (el - e)) else s
        }.sortedBy { it.atMs }
    }

    /** The log after offering [sample]: throttled or invalid samples change nothing except retention trimming. */
    fun append(existing: List<BatterySample>, sample: BatterySample): Pair<List<BatterySample>, Decision> {
        val anchored = reanchor(existing, sample)
        val decision = decide(anchored, sample)
        val base = if (decision == Decision.Accepted) anchored.filter { it.atMs <= sample.atMs + CLOCK_SLACK_MS } + sample else existing
        return trim(base, base.maxOfOrNull { it.atMs } ?: 0L) to decision
    }

    /** Keeps the last [MAX_AGE_MS] before [nowMs] and at most [MAX_SAMPLES], oldest first. */
    fun trim(samples: List<BatterySample>, nowMs: Long): List<BatterySample> =
        samples.filter { it.atMs >= nowMs - MAX_AGE_MS }.sortedBy { it.atMs }.takeLast(MAX_SAMPLES)

    /**
     * Compact JSON rows: [atMs, level, charging 0/1, boot or -1, source, elapsedMs, plugged, tempDeciC, chargeCounterUah,
     * interactive, powerSave], with JSON null for anything not reported. The first five columns are the 2.47.0 format, so
     * 2.47.0 files read as-is (new columns null) and 2.47.0 can still read a 2.47.1 file (it ignores the extra columns).
     */
    fun encode(samples: List<BatterySample>): String = JSONArray().apply {
        samples.forEach { s ->
            put(JSONArray().put(s.atMs).put(s.levelPct).put(if (s.charging) 1 else 0).put(s.boot ?: -1).put(s.source)
                .put(s.elapsedMs ?: JSONObject.NULL).put(s.plugged ?: JSONObject.NULL).put(s.tempDeciC ?: JSONObject.NULL)
                .put(s.chargeCounterUah ?: JSONObject.NULL).put(s.interactive ?: JSONObject.NULL).put(s.powerSave ?: JSONObject.NULL))
        }
    }.toString()

    /** Reads [encode]'s rows (and 2.47.0's shorter ones); a corrupt file reads as empty, a corrupt row is skipped, a corrupt
     *  optional column reads as null. Never crashes the caller. */
    fun decode(raw: String?): List<BatterySample> {
        if (raw.isNullOrBlank()) return emptyList()
        val a = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return (0 until a.length()).mapNotNull { i ->
            runCatching {
                val r = a.getJSONArray(i)
                val boot = r.optInt(3, -1)
                fun long(c: Int) = if (r.length() > c && !r.isNull(c)) runCatching { r.getLong(c) }.getOrNull() else null
                fun bool(c: Int) = if (r.length() > c && !r.isNull(c)) runCatching { r.getBoolean(c) }.getOrNull() else null
                BatterySample(
                    r.getLong(0), r.getInt(1), r.get(2).let { it == true || it == 1 }, boot.takeIf { it >= 0 }, r.optString(4, ""),
                    elapsedMs = long(5)?.takeIf { it >= 0 }, plugged = long(6)?.toInt()?.takeIf { it >= 0 }, tempDeciC = long(7)?.toInt(),
                    chargeCounterUah = long(8)?.takeIf { it > 0 }, interactive = bool(9), powerSave = bool(10),
                )
            }.getOrNull()?.takeIf { it.levelPct in 0..100 && it.atMs > 0 }
        }.sortedBy { it.atMs }
    }
}
