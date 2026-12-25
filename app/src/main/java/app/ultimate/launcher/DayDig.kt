package app.ultimate.launcher

import app.ultimate.schedule.ScheduleMath
import app.ultimate.tune.BatterySample
import java.time.Instant
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** A place you named, and how often you were seen there at each hour of the day. */
data class UsualPlace(val name: String, val hours: List<Int>)

/** Where you usually are at an hour, from what Places counted. Pure. */
object UsualHours {
    /** The places at [hour], most likely first, each with its share. Empty when too little was seen to say. */
    fun at(places: List<UsualPlace>, hour: Int): List<Pair<String, Float>> {
        val seen = places.filter { it.hours.size == 24 }.map { it.name to it.hours[Math.floorMod(hour, 24)] }.groupBy({ it.first }, { it.second }).mapValues { it.value.sum() }.filter { it.value > 0 }
        val all = seen.values.sum(); if (all < 5) return emptyList()
        return seen.entries.sortedByDescending { it.value }.map { it.key to it.value / all.toFloat() }
    }
    fun line(places: List<UsualPlace>, hour: Int): String? = at(places, hour).firstOrNull()?.takeIf { it.second >= 0.6f }?.let { "usually at ${it.first}" }
}

/** Other days under the finger: while the clock is slid, down digs into the days before and up looks ahead. Pure. */
internal object DayDig {
    const val PAST = -28; const val AHEAD = 7
    private const val FIRST = 60f; private const val STEP = 22f; private const val DAY = 86_400_000L
    /** Which day a finger [dp] below where it came down is on. The first day takes a real pull, so a wobbly slide stays on today. */
    fun days(dp: Float, from: Int = 0): Int = (from + if (abs(dp) < FIRST) 0 else (1 + ((abs(dp) - FIRST) / STEP).toInt()) * if (dp > 0) -1 else 1).coerceIn(PAST, AHEAD)

    fun date(now: Long, zone: ZoneId, days: Int) = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().plusDays(days.toLong())
    fun span(now: Long, zone: ZoneId, days: Int): LongRange = if (days == 0) DayRide.span(now, zone) else date(now, zone, days).let { it.atStartOfDay(zone).toInstant().toEpochMilli()..it.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 60_000L }
    /** The same time of day, [by] days on. */
    fun shift(ms: Long, zone: ZoneId, by: Int): Long = Instant.ofEpochMilli(ms).atZone(zone).plusDays(by.toLong()).toInstant().toEpochMilli()
    fun daysTo(ms: Long, now: Long, zone: ZoneId): Int = (Instant.ofEpochMilli(ms).atZone(zone).toLocalDate().toEpochDay() - date(now, zone, 0).toEpochDay()).toInt()
    fun name(now: Long, zone: ZoneId, days: Int, l: Locale = Locale.getDefault(), weekday: TextStyle = TextStyle.FULL): String = when (days) { 0 -> "Today"; -1 -> "Yesterday"; 1 -> "Tomorrow"
        else -> date(now, zone, days).let { "${it.dayOfWeek.getDisplayName(weekday, l)} ${it.dayOfMonth} ${it.month.getDisplayName(TextStyle.SHORT, l)}" } }

    /** What the phone was, or will be, like at that moment: its charge and where you usually are. Only what was measured, or follows from it. */
    fun then(f: DayFacts, at: Long): String? {
        val hour = Instant.ofEpochMilli(at).atZone(f.zone).hour
        return listOfNotNull(battery(f, at), if (at > f.now) UsualHours.line(f.places, hour) else null).joinToString(" \u00b7 ").replaceFirstChar { it.uppercase() }.takeIf { it.isNotEmpty() }
    }
    fun battery(f: DayFacts, at: Long): String? {
        if (at <= f.now) return f.battery.minByOrNull { abs(it.atMs - at) }?.takeIf { abs(it.atMs - at) <= 40 * 60_000L }?.let { "${it.levelPct}% battery" + if (it.charging) ", charging" else "" }
        val last = f.battery.maxByOrNull { it.atMs }?.takeIf { f.now - it.atMs < 30 * 60_000L && !it.charging } ?: return null
        // Further off than this, a charger will have come between.
        val rate = f.drain ?: return null; if (at - f.now > 12 * 3_600_000L || at - f.now < 10 * 60_000L) return null
        val left = last.levelPct - rate * (at - f.now) / 3_600_000f
        return if (left < 3) "battery empty by then, at this rate" else "about ${(left / 5).roundToInt().coerceAtLeast(1) * 5}% battery left"
    }
}

/** Every time the same thing happened: a song, a person, an event, a drive. [marks] are in order. */
internal data class Thread(val title: String, val kind: MarkKind, val marks: List<DayMark>) {
    /** The one at [at], or the nearest. */
    fun index(at: Long): Int = marks.indices.minByOrNull { abs(marks[it].at - at) } ?: 0
    fun step(at: Long, by: Int): DayMark? = marks.getOrNull(index(at) + by)
    fun near(f: Float): DayMark? { if (marks.isEmpty()) return null; val a = marks.first().at; val b = marks.last().at; val t = a + ((b - a) * f.coerceIn(0f, 1f)).toLong(); return marks.minByOrNull { abs(it.at - t) } }
    fun count(at: Long) = "${index(at) + 1} of ${marks.size}"
}
internal object Threads {
    fun title(m: DayMark) = when (m.kind) { MarkKind.Notice -> if (m.who.isNotBlank()) "${m.who}, ${m.app}" else m.app; MarkKind.Drive -> "Your drives"; MarkKind.Keep -> "Moments you kept"; MarkKind.Photo -> "Your photos"; else -> m.title }
    /** What happened at its own moment, not something that is only ever next. */
    fun can(m: DayMark) = m.kind != MarkKind.Alarm && m.kind != MarkKind.Leave
    fun same(a: DayMark, b: DayMark) = a.kind == b.kind && when (a.kind) { MarkKind.Notice -> a.arg == b.arg && (a.who.isBlank() || a.who == b.who); MarkKind.Drive, MarkKind.Keep, MarkKind.Photo -> true; else -> a.title.trim().equals(b.title.trim(), true) }
    fun of(m: DayMark, all: List<DayMark>) = Thread(title(m), m.kind, (all.filter { same(m, it) } + listOf(m).filter { x -> all.none { it.kind == x.kind && it.at == x.at } }).sortedBy { it.at })
    fun time(ms: Long, f: DayFacts?) = ScheduleMath.time(ms, f?.zone ?: ZoneId.systemDefault(), f?.h24 == true)
}

/** Three hours of an app's week. */
data class AppSlot(val at: Long, val notes: Int = 0, val openMs: Long = 0, val who: List<String> = emptyList())
/** An app's last seven days in pieces of three hours, oldest first. Pure. */
object AppWeekMath {
    const val PER_DAY = 8; const val DAYS = 7
    fun start(now: Long, zone: ZoneId): Long = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().minusDays(DAYS - 1L).atStartOfDay(zone).toInstant().toEpochMilli()
    fun build(now: Long, zone: ZoneId, notes: List<Pair<Long, String>>, open: List<LongRange>): List<AppSlot> {
        val first = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().minusDays(DAYS - 1L)
        val edges = (0 until DAYS * PER_DAY).map { first.plusDays((it / PER_DAY).toLong()).atTime(it % PER_DAY * 3, 0).atZone(zone).toInstant().toEpochMilli() } + first.plusDays(DAYS.toLong()).atStartOfDay(zone).toInstant().toEpochMilli()
        return (0 until DAYS * PER_DAY).map { i -> val a = edges[i]; val b = edges[i + 1]; val n = notes.filter { it.first in a until b }
            AppSlot(a, n.size, open.sumOf { (minOf(it.last, b) - maxOf(it.first, a)).coerceAtLeast(0) }, n.map { it.second.trim() }.filter { it.isNotEmpty() }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }) }
    }
    /** Open and close, in pairs; one still open runs to [now]. */
    fun sessions(events: List<Pair<Long, Boolean>>, now: Long): List<LongRange> { val out = ArrayList<LongRange>(); var on = 0L
        events.sortedBy { it.first }.forEach { (at, up) -> if (up) { if (on == 0L) on = at } else if (on > 0) { out += on..at; on = 0 } }; if (on > 0) out += on..now; return out }
    private fun hm(ms: Long): String { val m = ms / 60_000; return if (m < 60) "$m min" else "${m / 60} h ${m % 60} min" }
    fun say(notes: Int, openMs: Long, who: List<String>): String = listOfNotNull(if (openMs >= 60_000) "open ${hm(openMs)}" else if (openMs > 0) "open briefly" else null,
        if (notes > 0) (if (notes == 1) "1 notification" else "$notes notifications") + (if (who.isEmpty()) "" else ", ${who.take(2).joinToString(" and ")}") else null).joinToString(" \u00b7 ").replaceFirstChar { it.uppercase() }.ifEmpty { "Quiet" }
}
