package app.ultimate.battery

import app.ultimate.tune.BatterySample
import java.time.Instant
import java.time.ZoneId

/** Long-term charging habits from ChargeLog, kept apart from daily runtime (they matter for battery health, not today's drain). */
data class ChargingHabits(
    val sessions: Int,
    val overnight: Int,
    /** Share of sessions with a known end level that ended at 95 % or more; null when no session has a known end level. */
    val toFullShare: Float?,
    val medianPlugInPct: Int?,
    val medianUnplugPct: Int?,
    val inferred: Int,
    val advice: List<String>,
)

/** Everything the battery cards show, built in one pure pass. */
data class BatteryInsights(
    val day: BatteryDay,
    val week: BatteryDay,
    val latest: DrainResult,
    val last24h: DrainResult,
    /** Null when Usage Access is off (screen events are unreadable); never an empty "0 %/h". */
    val screenOff: ScreenOffSummary?,
    val sampleCount: Int,
    val oldestMs: Long?,
    val habits: ChargingHabits?,
)

object BatteryInsightsBuilder {
    const val WEEK_MS = 7L * 24L * 3_600_000L

    fun build(
        samples: List<BatterySample>,
        charges: List<ChargeSpan>,
        screenEvents: List<ScreenEvent>?,
        nowMs: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        chargeLevels: List<Triple<ChargeSpan, Int, Int>> = emptyList(),
    ): BatteryInsights {
        val sorted = samples.sortedBy { it.atMs }
        val dayFrom = nowMs - BatteryTimeline.DAY_MS
        return BatteryInsights(
            day = BatteryTimeline.build(sorted, charges, nowMs),
            week = BatteryTimeline.build(sorted, charges, nowMs, WEEK_MS),
            latest = BatteryDrain.latest(sorted, charges),
            last24h = BatteryDrain.overWindow(sorted, dayFrom, nowMs, charges),
            screenOff = screenEvents?.let { ScreenDrain.summarise(it, sorted, charges, dayFrom, nowMs, zone) },
            sampleCount = sorted.size,
            oldestMs = sorted.firstOrNull()?.atMs,
            habits = habits(chargeLevels.filter { it.first.endMs >= nowMs - WEEK_MS }, zone),
        )
    }

    /**
     * Charging habits over sessions given as (span, level at plug-in, level at unplug); -1 = level unknown. Null with fewer
     * than 3 sessions, since a habit needs more than one or two charges.
     */
    fun habits(sessions: List<Triple<ChargeSpan, Int, Int>>, zone: ZoneId = ZoneId.systemDefault()): ChargingHabits? {
        if (sessions.size < 3) return null
        val overnight = sessions.count { (s, _, _) -> s.endMs - s.startMs >= 3 * 3_600_000L && ScreenDrain.overlapsSmallHours(s.startMs, s.endMs, zone) }
        val ends = sessions.map { it.third }.filter { it in 0..100 }
        val starts = sessions.map { it.second }.filter { it in 0..100 }
        val toFull = if (ends.isEmpty()) null else ends.count { it >= 95 }.toFloat() / ends.size
        val advice = buildList {
            if (toFull != null && toFull >= 0.5f && overnight >= 2) add("You often charge to full overnight. If your phone offers a charge limit (for example 80 %) or adaptive charging in its battery settings, it can ease long-term wear. Ultimate does not read or change that setting.")
            else if (toFull != null && toFull >= 0.5f) add("Most charges end at 95 % or more. Stopping around 80 % when you don't need a full day is gentler on the battery over months.")
            median(starts)?.takeIf { it <= 15 }?.let { add("You usually plug in at about $it %. Running very low often adds wear; topping up earlier is fine.") }
            if (isEmpty()) add("Nothing in these habits needs changing.")
        }
        return ChargingHabits(sessions.size, overnight, toFull, median(starts), median(ends), sessions.count { it.first.inferred }, advice)
    }

    private fun median(xs: List<Int>): Int? = xs.sorted().takeIf { it.isNotEmpty() }?.let { it[it.size / 2] }

    /** Hour of day in [zone], for chart labels. */
    fun hourOf(ms: Long, zone: ZoneId = ZoneId.systemDefault()): Int = Instant.ofEpochMilli(ms).atZone(zone).hour
}
