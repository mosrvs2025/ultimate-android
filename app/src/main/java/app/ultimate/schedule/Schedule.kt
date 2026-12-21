package app.ultimate.schedule

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/*
 * Your day from the phone's own calendar (whatever syncs to it: Samsung Calendar, Google Calendar, Outlook, a shift app that writes
 * to the calendar). Read on the phone only, never stored or sent anywhere. The launcher never asks for the permission; the Schedule
 * page does, when you tap.
 */

/** One event (an occurrence of a repeating one counts on its own). Times in epoch ms; all-day events run midnight to midnight UTC. */
data class CalEvent(
    val id: Long,
    val title: String,
    val startMs: Long,
    val endMs: Long,
    val allDay: Boolean,
    val calendarId: Long,
    val calendar: String,
    val color: Int = 0,
    val location: String = "",
)

/** A calendar on the phone, for choosing which one holds your work. */
data class CalInfo(val id: Long, val name: String, val account: String, val color: Int)

/** What counts as work: titles containing one of [words], or anything in [calendars]. */
data class WorkRule(val words: List<String> = DEFAULT_WORDS, val calendars: Set<Long> = emptySet()) {
    companion object {
        val DEFAULT_WORDS = listOf("work", "shift")
    }
}

/** Pure parts: which event is work, what the card says. Tested without a phone. */
object ScheduleMath {
    fun isWork(e: CalEvent, rule: WorkRule): Boolean {
        if (e.calendarId in rule.calendars) return true
        val t = e.title.lowercase(Locale.ROOT)
        // Whole words only, so "Homework" or "Networking" is not work.
        return rule.words.any { w -> w.isNotBlank() && Regex("\\b${Regex.escape(w.lowercase(Locale.ROOT).trim())}\\b").containsMatchIn(t) }
    }

    /** The events that touch [day] (all-day ones by their date), soonest first. */
    fun onDay(events: List<CalEvent>, day: LocalDate, zone: ZoneId): List<CalEvent> {
        val from = day.atStartOfDay(zone).toInstant().toEpochMilli()
        val to = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return events.filter { e ->
            if (e.allDay) {
                // All-day events are stored in UTC: compare dates, not instants.
                val s = Instant.ofEpochMilli(e.startMs).atZone(ZoneId.of("UTC")).toLocalDate()
                val en = Instant.ofEpochMilli(e.endMs).atZone(ZoneId.of("UTC")).toLocalDate()
                !day.isBefore(s) && day.isBefore(maxOf(en, s.plusDays(1)))
            } else e.endMs > from && e.startMs < to
        }.sortedWith(compareBy<CalEvent>({ !it.allDay }, { it.startMs }))
    }

    sealed interface Headline {
        val title: String
        val detail: String
        /** Work today, before it starts. */
        data class WorkLater(override val title: String, override val detail: String) : Headline
        data class AtWork(override val title: String, override val detail: String) : Headline
        data class WorkDone(override val title: String, override val detail: String) : Headline
        /** No work today; what's next instead (or nothing). */
        data class Free(override val title: String, override val detail: String) : Headline
    }

    /**
     * What the card says first, at [nowMs]: your work hours today and how long until they start or end; with no work today, the next
     * thing on the calendar, and tomorrow's work if there is some.
     */
    fun headline(events: List<CalEvent>, rule: WorkRule, nowMs: Long, zone: ZoneId, h24: Boolean): Headline {
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        val todays = onDay(events, today, zone)
        val work = todays.filter { !it.allDay && isWork(it, rule) }
        val tomorrowWork = onDay(events, today.plusDays(1), zone).firstOrNull { !it.allDay && isWork(it, rule) }
        if (work.isNotEmpty()) {
            val start = work.minOf { it.startMs }; val end = work.maxOf { it.endMs }
            val hours = "${time(start, zone, h24)} \u2013 ${time(end, zone, h24)}"
            return when {
                nowMs < start -> Headline.WorkLater("Work $hours", "starts in ${until(start - nowMs)}")
                nowMs < end -> Headline.AtWork("At work until ${time(end, zone, h24)}", "${until(end - nowMs)} to go \u00b7 started ${time(start, zone, h24)}")
                else -> Headline.WorkDone("Work done for today", tomorrowWork?.let { "Tomorrow ${time(it.startMs, zone, h24)} \u2013 ${time(it.endMs, zone, h24)}" } ?: "Nothing for work tomorrow")
            }
        }
        val next = todays.firstOrNull { !it.allDay && it.endMs > nowMs }
        val tomorrowLine = tomorrowWork?.let { "Work tomorrow ${time(it.startMs, zone, h24)} \u2013 ${time(it.endMs, zone, h24)}" }
        return when {
            next != null -> Headline.Free(
                if (next.startMs <= nowMs) "Now: ${next.title.ifBlank { "Busy" }}" else "${time(next.startMs, zone, h24)} ${next.title.ifBlank { "Busy" }}",
                tomorrowLine ?: if (next.startMs > nowMs) "in ${until(next.startMs - nowMs)} \u00b7 no work today" else "until ${time(next.endMs, zone, h24)} \u00b7 no work today",
            )
            else -> Headline.Free("No work today", tomorrowLine ?: "Nothing else on your calendar today")
        }
    }

    /** The rest of today after the headline, at most [n]: what's still to come, work first in time order. */
    fun upcoming(events: List<CalEvent>, nowMs: Long, zone: ZoneId, n: Int = 3): List<CalEvent> {
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        return onDay(events, today, zone).filter { it.allDay || it.endMs > nowMs }.take(n)
    }

    fun time(ms: Long, zone: ZoneId, h24: Boolean): String =
        Instant.ofEpochMilli(ms).atZone(zone).format(DateTimeFormatter.ofPattern(if (h24) "HH:mm" else "h:mm a", Locale.US))
            .replace(":00 ", " ").let { if (h24) it else it.replace(" AM", " am").replace(" PM", " pm") }

    /** "5 min", "2 h 10 min", "3 h". */
    fun until(ms: Long): String {
        val m = ((ms + 59_999) / 60_000).coerceAtLeast(1)
        return when {
            m < 60 -> "$m min"
            m % 60 == 0L -> "${m / 60} h"
            else -> "${m / 60} h ${m % 60} min"
        }
    }

    fun encodeRule(r: WorkRule): String = r.words.joinToString(",") + "|" + r.calendars.joinToString(",")
    fun decodeRule(s: String?): WorkRule {
        if (s.isNullOrBlank()) return WorkRule()
        val (w, c) = s.split('|', limit = 2).let { it[0] to it.getOrElse(1) { "" } }
        return WorkRule(w.split(',').map { it.trim() }.filter { it.isNotEmpty() }, c.split(',').mapNotNull { it.trim().toLongOrNull() }.toSet())
    }
}

/** Reads the phone's calendar. Returns null without permission. */
object ScheduleReader {
    fun allowed(ctx: Context) = ctx.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    /** Events from the start of today to the end of tomorrow. */
    fun events(ctx: Context, nowMs: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): List<CalEvent>? {
        if (!allowed(ctx)) return null
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        // A day of slack either side so all-day events (stored in UTC) are not missed.
        val from = today.minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val to = today.plusDays(3).atStartOfDay(zone).toInstant().toEpochMilli()
        return between(ctx, from, to)
    }

    /** Everything between two moments, soonest first; null without calendar access. */
    fun between(ctx: Context, from: Long, to: Long): List<CalEvent>? {
        if (!allowed(ctx)) return null
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also { android.content.ContentUris.appendId(it, from); android.content.ContentUris.appendId(it, to) }.build()
        val cols = arrayOf(
            CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.CALENDAR_ID, CalendarContract.Instances.CALENDAR_DISPLAY_NAME,
            CalendarContract.Instances.DISPLAY_COLOR, CalendarContract.Instances.EVENT_LOCATION, CalendarContract.Instances.STATUS,
            CalendarContract.Instances.SELF_ATTENDEE_STATUS, CalendarContract.Instances.VISIBLE,
        )
        val out = ArrayList<CalEvent>()
        runCatching {
            ctx.contentResolver.query(uri, cols, null, null, "${CalendarContract.Instances.BEGIN} ASC")?.use { c ->
                while (c.moveToNext()) {
                    // Skip cancelled events, ones you declined, and calendars hidden in the calendar app.
                    if (c.getInt(9) == CalendarContract.Instances.STATUS_CANCELED) continue
                    if (c.getInt(10) == CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED) continue
                    if (c.getInt(11) == 0) continue
                    out += CalEvent(c.getLong(0), c.getString(1).orEmpty(), c.getLong(2), c.getLong(3), c.getInt(4) == 1, c.getLong(5), c.getString(6).orEmpty(), c.getInt(7), c.getString(8).orEmpty())
                }
            }
        }
        return out
    }

    fun calendars(ctx: Context): List<CalInfo> {
        if (!allowed(ctx)) return emptyList()
        val out = ArrayList<CalInfo>()
        runCatching {
            ctx.contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                arrayOf(CalendarContract.Calendars._ID, CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, CalendarContract.Calendars.ACCOUNT_NAME, CalendarContract.Calendars.CALENDAR_COLOR, CalendarContract.Calendars.VISIBLE),
                null, null, null,
            )?.use { c -> while (c.moveToNext()) if (c.getInt(4) != 0) out += CalInfo(c.getLong(0), c.getString(1).orEmpty(), c.getString(2).orEmpty(), c.getInt(3)) }
        }
        return out.sortedBy { it.name.lowercase() }
    }
}

/** Which events count as work, kept in the app's private preferences. */
object ScheduleSettings {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("schedule", Context.MODE_PRIVATE)
    fun rule(ctx: Context): WorkRule = ScheduleMath.decodeRule(prefs(ctx).getString("rule", null))
    fun setRule(ctx: Context, r: WorkRule) { prefs(ctx).edit().putString("rule", ScheduleMath.encodeRule(r)).apply() }
}
