package app.ultimate.launcher

import app.ultimate.drive.Trip
import app.ultimate.footprint.Played
import app.ultimate.inbox.Rec
import app.ultimate.schedule.CalEvent
import app.ultimate.schedule.ScheduleMath
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sign

internal enum class MarkKind { Event, Alarm, Leave, Drive, Played, Notice, Keep, Photo }

/** One thing that happened or will. [arg] is what a tap needs: the app's package, or the event's number. */
internal data class DayMark(val kind: MarkKind, val at: Long, val end: Long, val title: String, val sub: String, val arg: String = "",
    /** Who it was from, when it was one person, and in which app. */ val who: String = "", val app: String = "",
    /** What it said, shown only when its thread is pulled. */ val said: String = "")

/** What the phone knows about the day. [events] is null when Ultimate may not see the calendar. */
internal data class DayFacts(
    val now: Long, val zone: ZoneId, val h24: Boolean = false, val events: List<CalEvent>? = null, val alarm: Long? = null,
    val trips: List<Trip> = emptyList(), val played: List<Played> = emptyList(), val notices: List<Rec> = emptyList(), val labels: Map<String, String> = emptyMap(),
    val keeps: List<app.ultimate.keeps.Keepsake> = emptyList(), /** When, and where to find it. */ val photos: List<Pair<Long, String>> = emptyList(),
    val battery: List<app.ultimate.tune.BatterySample> = emptyList(), /** Percent an hour, as measured. */ val drain: Float? = null, val places: List<UsualPlace> = emptyList(),
)

/** Sliding the clock through the day: where the finger is in time, and what was or will be there. Pure. */
internal object DayRide {
    private const val MIN = 60_000L
    /** How close something has to be to count as "around then". */
    const val NEAR = 45 * MIN
    /** The clock settles on something this close by itself. */
    const val PULL = 10 * MIN
    private const val STEP = 5 * MIN

    /** From this morning's midnight (yesterday evening, when it is early) to tonight, or tomorrow noon from midday on. */
    fun span(now: Long, zone: ZoneId): LongRange {
        val z = Instant.ofEpochMilli(now).atZone(zone); val d = z.toLocalDate()
        fun at(day: java.time.LocalDate, h: Int) = day.atTime(h, 0).atZone(zone).toInstant().toEpochMilli()
        return minOf(at(d, 0), now - 6 * 60 * MIN)..(if (z.hour >= 12) at(d.plusDays(1), 12) else at(d.plusDays(1), 0))
    }

    /**
     * The time under a finger that came down at [x0] with the clock at [base] and is now at [x], on a screen [width] wide. Right is later. Each side reaches
     * its end of the day before the finger runs out of screen, and it moves gently at first.
     */
    fun at(x: Float, x0: Float, width: Float, base: Long, span: LongRange): Long {
        val d = x - x0
        val room = (if (d >= 0) width - x0 else x0) * 0.88f
        val f = (abs(d) / room.coerceAtLeast(1f)).coerceIn(0f, 1f).pow(1.35f)
        val whole = if (d >= 0) span.last - base else base - span.first
        return (base + (sign(d) * f * whole).toLong()).coerceIn(span.first, span.last)
    }

    /** [raw] on something nearby, or on five minutes. A notification is too common to settle on. */
    fun settle(raw: Long, marks: List<DayMark>, now: Long): Long {
        if (abs(raw - now) < PULL / 2) return now
        return marks.filter { it.kind != MarkKind.Notice }.minByOrNull { abs(it.at - raw) }?.at?.takeIf { abs(it - raw) <= PULL } ?: (raw / STEP * STEP)
    }

    fun marks(f: DayFacts, span: LongRange = span(f.now, f.zone)): List<DayMark> {
        fun time(ms: Long) = ScheduleMath.time(ms, f.zone, f.h24)
        val out = ArrayList<DayMark>()
        f.events.orEmpty().filter { !it.allDay }.forEach { e ->
            out += DayMark(MarkKind.Event, e.startMs, e.endMs, e.title.ifBlank { "Busy" }, listOf("${time(e.startMs)} – ${time(e.endMs)}", e.location.lines().first().trim().takeIf { "://" !in it }.orEmpty()).filter { it.isNotEmpty() }.joinToString(" · "), "${e.id}")
        }
        f.alarm?.let { out += DayMark(MarkKind.Alarm, it, it, "Alarm", time(it)) }
        // When you usually drive off: today's if it is still to come, and tomorrow's.
        val today = Instant.ofEpochMilli(f.now).atZone(f.zone).toLocalDate()
        for (day in listOf(today, today.plusDays(1))) UsualDrive.find(f.trips, day.atTime(6, 0).atZone(f.zone).toInstant().toEpochMilli(), f.zone)?.let { u ->
            val m = (u.leaveMin + 2) / 5 * 5
            val at = day.atTime(m / 60, m % 60).atZone(f.zone).toInstant().toEpochMilli()
            if (at > f.now) out += DayMark(MarkKind.Leave, at, at, "You usually leave", "${time(at)}, ${ScheduleMath.until(u.takesMin * MIN)} drive")
        }
        f.trips.forEach { out += DayMark(MarkKind.Drive, it.startMs, it.endMs, "Drive, ${ScheduleMath.until(it.endMs - it.startMs)}", "${time(it.startMs)} – ${time(it.endMs)}") }
        f.played.filter { it.title.isNotBlank() }.forEach { p ->
            out += DayMark(MarkKind.Played, p.startedAt, p.startedAt + p.ms, p.title, listOf(time(p.startedAt), p.artist, f.labels[p.pkg].orEmpty()).filter { it.isNotBlank() }.distinct().joinToString(" · "), p.pkg)
        }
        // A busy chat is one line, not twenty: an app's notifications less than half an hour apart belong together.
        f.notices.groupBy { it.pkg }.values.forEach { list ->
            var run = ArrayList<Rec>()
            fun close() {
                if (run.isEmpty()) return
                val names = run.mapNotNull { r -> (r.who ?: r.title).trim().takeIf { it.isNotEmpty() } }.distinct()
                out += DayMark(MarkKind.Notice, run.first().at, run.last().at, run.first().app + if (run.size > 1) ", ${run.size} notifications" else "", listOf(time(run.first().at), names.take(2).joinToString(", ") + if (names.size > 2) " and ${names.size - 2} more" else "").filter { it.isNotEmpty() }.joinToString(" · "), run.first().pkg, names.singleOrNull().orEmpty(), run.first().app, run.last().text.trim().take(400))
                run = ArrayList()
            }
            list.sortedBy { it.at }.forEach { r -> if (run.isNotEmpty() && r.at - run.last().at > 30 * MIN) close(); run += r }
            close()
        }
        f.keeps.forEach { k -> out += DayMark(MarkKind.Keep, k.at, k.at, k.note.ifBlank { "A moment you kept" }, listOf(time(k.at), k.place, k.song.orEmpty()).filter { it.isNotBlank() }.joinToString(" \u00b7 "), "${k.at}") }
        // Photos taken within half an hour of each other are one line, with the first to look at.
        f.photos.sortedBy { it.first }.fold(ArrayList<ArrayList<Pair<Long, String>>>()) { all, p -> if (all.isNotEmpty() && p.first - all.last().last().first <= 30 * MIN) all.last() += p else all += arrayListOf(p); all }
            .forEach { l -> out += DayMark(MarkKind.Photo, l.first().first, l.last().first, if (l.size == 1) "A photo" else "${l.size} photos", time(l.first().first), l.first().second) }
        return out.filter { it.end >= span.first && it.at <= span.last }.sortedBy { it.at }
    }

    /** What was going on around [at], closest first when there is more than fits, shown in order. Notifications only fill what is left. */
    fun near(marks: List<DayMark>, at: Long, most: Int = 4): List<DayMark> {
        fun away(m: DayMark) = when { at in m.at..m.end -> 0L; at < m.at -> m.at - at; else -> at - m.end }
        return marks.filter { away(it) <= NEAR }.sortedWith(compareBy({ it.kind == MarkKind.Notice }, ::away)).take(most).sortedBy { it.at }
    }

    /** With nothing around [at], the next thing further the same way: later in the future, earlier in the past. */
    fun beyond(marks: List<DayMark>, at: Long, now: Long): DayMark? = when {
        at > now -> marks.filter { it.at > at }.minByOrNull { it.at }
        at < now -> marks.filter { it.at < at }.maxByOrNull { it.at }
        else -> null
    }

    fun headline(at: Long, now: Long, zone: ZoneId): String {
        if (abs(at - now) < MIN) return "Now"
        val off = DayDig.daysTo(at, now, zone); if (off !in -1..1) return DayDig.name(now, zone, off, weekday = java.time.format.TextStyle.SHORT) // Beside three buttons: the whole date is under the clock.
        fun day(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
        val name = when (day(at)) { day(now).plusDays(1) -> "Tomorrow, "; day(now).minusDays(1) -> "Yesterday, "; else -> "" }
        val s = name + if (at > now) "in ${ScheduleMath.until(at - now)}" else "${ScheduleMath.until(now - at)} ago"
        return s.replaceFirstChar { it.uppercase() }
    }

    /** How light it is outside at that hour, roughly: 0 at night, 1 by day; and how much of it is dawn or dusk. */
    fun light(at: Long, zone: ZoneId): Pair<Float, Float> {
        val z = Instant.ofEpochMilli(at).atZone(zone); val h = z.hour + z.minute / 60f
        fun ramp(a: Float, b: Float) = ((h - a) / (b - a)).coerceIn(0f, 1f)
        fun bump(c: Float) = (1 - abs(h - c) / 1.75f).coerceIn(0f, 1f)
        return minOf(ramp(5.5f, 8f), 1 - ramp(17.5f, 20f)) to maxOf(bump(6.75f), bump(18.75f))
    }
}
