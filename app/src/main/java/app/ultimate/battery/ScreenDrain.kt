package app.ultimate.battery

import app.ultimate.tune.BatterySample
import java.time.Instant
import java.time.ZoneId

/** One UsageStats screen event: SCREEN_INTERACTIVE (true) or SCREEN_NON_INTERACTIVE (false), API 28+. */
data class ScreenEvent(val atMs: Long, val interactive: Boolean)

/** One time the screen was off, and what the readings around it allow us to say. */
data class ScreenOffSpell(val startMs: Long, val endMs: Long, val result: DrainResult, val why: String? = null) {
    val durationMs get() = endMs - startMs
}

/** Screen-off drain over the window, plus the longest overnight spell. */
data class ScreenOffSummary(
    val spells: List<ScreenOffSpell>,
    /** All spells' measured drop over all their measured time (only spells whose readings qualified). */
    val combined: DrainResult,
    /** The longest screen-off spell of at least [ScreenDrain.MIN_OVERNIGHT_MS] overlapping midnight to 6 am, if any. */
    val overnight: ScreenOffSpell?,
    val totalOffMs: Long,
    val measuredOffMs: Long,
)

/**
 * Attributes drain to screen-off time using Android's own screen events (UsageStatsManager SCREEN_INTERACTIVE /
 * SCREEN_NON_INTERACTIVE, API 28+, readable with the Usage Access Tune already uses; no new permission).
 *
 * Because Ultimate never wakes the phone, a spell is measured from the last reading taken just before the screen went off to
 * the first reading taken just after it came back on (each within [EDGE_TOLERANCE_MS]); both are usually taken when the
 * home screen is shown, so up to that tolerance of screen-on time is included at each edge. Spells crossing charging or a
 * reboot are left unmeasured, and the 30 min / 2 pp rule of [BatteryDrain] applies to every number.
 */
object ScreenDrain {
    const val EDGE_TOLERANCE_MS = 10L * 60_000L
    const val MIN_OVERNIGHT_MS = 3L * 3_600_000L

    /** Turns events into screen-off spells inside [fromMs, toMs]; a spell still running at [toMs] is cut there. */
    fun offSpells(events: List<ScreenEvent>, fromMs: Long, toMs: Long): List<Pair<Long, Long>> {
        val out = mutableListOf<Pair<Long, Long>>()
        var offAt: Long? = null
        for (e in events.sortedBy { it.atMs }) {
            if (!e.interactive) { if (offAt == null) offAt = e.atMs }
            else { offAt?.let { if (e.atMs > it) out += it to e.atMs }; offAt = null }
        }
        offAt?.let { if (toMs > it) out += it to toMs }
        return out.mapNotNull { (s, e) -> val a = maxOf(s, fromMs); val b = minOf(e, toMs); if (b > a) a to b else null }
    }

    /** Measures one spell from the readings around it. */
    fun measure(startMs: Long, endMs: Long, samples: List<BatterySample>, charges: List<ChargeSpan>): ScreenOffSpell {
        val before = samples.filter { it.atMs in (startMs - EDGE_TOLERANCE_MS)..(startMs + EDGE_TOLERANCE_MS) && it.atMs < endMs }.minByOrNull { kotlin.math.abs(it.atMs - startMs) }
        val after = samples.filter { it.atMs in (endMs - EDGE_TOLERANCE_MS)..(endMs + EDGE_TOLERANCE_MS) && it.atMs > startMs }.minByOrNull { kotlin.math.abs(it.atMs - endMs) }
        if (before == null || after == null || after.atMs <= before.atMs) return ScreenOffSpell(startMs, endMs, DrainResult.Unavailable, "no reading near when the screen went off or came back on")
        val inside = samples.filter { it.atMs in before.atMs..after.atMs }
        if (inside.any { it.charging } || charges.any { it.startMs < after.atMs && it.endMs > before.atMs }) return ScreenOffSpell(startMs, endMs, DrainResult.Unavailable, "charging during this time")
        if (inside.zipWithNext().any { (a, b) -> a.boot != b.boot }) return ScreenOffSpell(startMs, endMs, DrainResult.Unavailable, "the phone restarted")
        if (after.levelPct > before.levelPct + BatteryDrain.JITTER_PP) return ScreenOffSpell(startMs, endMs, DrainResult.Unavailable, "battery went up, so it was charged")
        return ScreenOffSpell(startMs, endMs, BatteryDrain.between(before, after))
    }

    fun summarise(
        events: List<ScreenEvent>,
        samples: List<BatterySample>,
        charges: List<ChargeSpan>,
        fromMs: Long,
        toMs: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): ScreenOffSummary {
        val sorted = samples.sortedBy { it.atMs }
        val spells = offSpells(events, fromMs, toMs).map { (s, e) -> measure(s, e, sorted, charges) }
        val measured = spells.filter { it.result !is DrainResult.Unavailable }
        val windows = measured.sumOf { r -> (r.result as? DrainResult.Rate)?.windowMs ?: (r.result as DrainResult.TooLittleChange).windowMs }
        val drops = measured.sumOf { r -> (r.result as? DrainResult.Rate)?.dropPp ?: (r.result as DrainResult.TooLittleChange).dropPp }
        val combined = when {
            measured.isEmpty() || windows <= 0L -> DrainResult.Unavailable
            windows < BatteryDrain.MIN_WINDOW_MS || drops < BatteryDrain.MIN_DROP_PP -> DrainResult.TooLittleChange(windows, drops)
            else -> DrainResult.Rate((drops / (windows / 3_600_000.0)).toFloat(), measured.first().startMs, measured.last().endMs, drops, 0)
        }
        val overnight = spells.filter { it.durationMs >= MIN_OVERNIGHT_MS && overlapsSmallHours(it.startMs, it.endMs, zone) }.maxByOrNull { it.durationMs }
        return ScreenOffSummary(spells, combined, overnight, spells.sumOf { it.durationMs }, measured.sumOf { it.durationMs })
    }

    /** Whether [startMs, endMs] overlaps midnight to 6 am local time on any day it touches. */
    fun overlapsSmallHours(startMs: Long, endMs: Long, zone: ZoneId): Boolean {
        var day = Instant.ofEpochMilli(startMs).atZone(zone).toLocalDate()
        val lastDay = Instant.ofEpochMilli(endMs).atZone(zone).toLocalDate()
        while (!day.isAfter(lastDay)) {
            val a = day.atStartOfDay(zone).toInstant().toEpochMilli(); val b = day.atTime(6, 0).atZone(zone).toInstant().toEpochMilli()
            if (startMs < b && endMs > a) return true
            day = day.plusDays(1)
        }
        return false
    }
}
