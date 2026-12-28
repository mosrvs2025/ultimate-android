package app.ultimate.alfie

import android.content.Context
import app.ultimate.BuildConfig
import app.ultimate.UltimateApp
import app.ultimate.drive.RoadStore
import app.ultimate.footprint.FootprintReaders
import app.ultimate.footprint.HealthConnectReader
import app.ultimate.schedule.ScheduleReader
import app.ultimate.screentime.ScreenTime
import app.ultimate.shift.Job
import app.ultimate.shift.Shifts
import app.ultimate.timeline.Source
import app.ultimate.timeline.TimelineReader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Android forgets screen time after about a week, so the minutes of each finished day are written down here. Only a number a day, on this phone. */
internal object ScreenDays {
    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("screen_days", Context.MODE_PRIVATE)
    private const val MOST = 120
    /** Adds the finished days that aren't in yet. Quick when there is nothing new. */
    fun note(c: Context, today: LocalDate = LocalDate.now()) {
        val p = prefs(c); if (p.getLong("until", 0) >= today.toEpochDay() - 1) return
        val zone = ZoneId.systemDefault(); val e = p.edit(); var any = false
        // The oldest day it still has may be cut off, so that one is left out.
        ScreenTime(c).days(8).map { (at, apps) -> Instant.ofEpochMilli(at + 43_200_000L).atZone(zone).toLocalDate() to apps.values.sum() }.dropWhile { it.second == 0L }.drop(1)
            .filter { it.first < today && it.second > 0 }.forEach { (d, ms) -> val k = "d${d.toEpochDay()}"; if (!p.contains(k)) { e.putInt(k, (ms / 60_000).toInt()) }; any = true }
        if (!any) return
        p.all.keys.filter { it.startsWith("d") }.sorted().dropLast(MOST).forEach { e.remove(it) }; e.putLong("until", today.toEpochDay() - 1).apply()
    }
    fun all(c: Context): Map<LocalDate, Double> = prefs(c).all.mapNotNull { (k, v) -> if (k.startsWith("d")) k.drop(1).toLongOrNull()?.let { LocalDate.ofEpochDay(it) to (v as Int).toDouble() } else null }.toMap()
}

/** The last month as one row for each finished day, for a question about two things at once. What is switched off for him, or locked, is left out. */
internal object DaysReader {
    private class Kept(val at: Long, val locked: Boolean, val seen: Set<NoteKind>, val rows: List<DayRow>, val today: DayRow?, val long: List<DayRow>)
    @Volatile private var kept: Kept? = null

    fun again() { kept = null }

    /** Every finished day he has: a month, or up to a year of them when you let him keep your days. */
    suspend fun long(c: Context): List<DayRow> = rows(c).let { l -> if (l.isEmpty()) l else kept?.long ?: l }
    /** Those days, and today with what is already certain about it: how you slept. */
    suspend fun untilNow(c: Context): List<DayRow> = long(c).let { l -> if (l.isEmpty()) l else l + listOfNotNull(kept?.today) }

    /** [alone]: he reads it for himself, at night, and nobody is shown it. Otherwise nothing while the phone is locked. */
    suspend fun rows(c: Context, alone: Boolean = false): List<DayRow> = withContext(Dispatchers.IO) {
        if (!alone && c.getSystemService(android.app.KeyguardManager::class.java)?.isKeyguardLocked == true) return@withContext emptyList()
        val app = c.applicationContext as UltimateApp; val now = System.currentTimeMillis(); val on = NoteKind.entries.filter { NotesReader.sees(app, it) }.toSet()
        kept?.takeIf { now - it.at in 0 until 600_000 && it.locked == app.youLock.locked && it.seen == on }?.rows ?: read(app, now, on).also { kept = it }.rows
    }

    private suspend fun read(app: UltimateApp, now: Long, on: Set<NoteKind>): Kept {
        if (!BuildConfig.HAS_FOOTPRINT || app.youLock.locked) return Kept(now, app.youLock.locked, on, emptyList(), null, emptyList())
        // What couldn't be read this time says nothing, instead of "nothing happened".
        val read = on.toMutableSet(); suspend fun quietly(vararg k: NoteKind, f: suspend () -> Unit) { try { f() } catch (e: CancellationException) { throw e } catch (_: Exception) { read -= k.toSet() } }
        var last: DayRow? = null; val zone = ZoneId.systemDefault(); val today = LocalDate.now(zone); val first = today.minusDays(30); val from = first.atStartOfDay(zone).toInstant().toEpochMilli(); val b = DayRows(first, today)
        fun day(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
        if (NoteKind.Body in on) quietly(NoteKind.Body) { if (!HealthConnectReader.available(app)) read -= NoteKind.Body else HealthConnectReader.days(app, 31).forEach { h -> val d = LocalDate.ofEpochDay(h.day); if (h.steps > 0) b.put(Measure.Steps, d, h.steps.toDouble()); if (h.sleepMs > 0 && d == today) last = DayRow(d, mapOf(Measure.Sleep to h.sleepMs / 3_600_000.0)); if (h.sleepMs > 0) b.put(Measure.Sleep, d, h.sleepMs / 3_600_000.0) } }
        if (NoteKind.Phone in on) { quietly(NoteKind.Phone) { ScreenDays.note(app, today) }; ScreenDays.all(app).forEach { (d, v) -> b.put(Measure.Screen, d, v) } }
        quietly(NoteKind.Phone, NoteKind.Music, NoteKind.Making, NoteKind.People) {
            val l = TimelineReader.read(app, from); fun of(s: Source) = l.filter { it.source == s }
            if (NoteKind.Phone in on) b.counted(Measure.Pings, of(Source.Notification).map { day(it.at) to 1.0 })
            if (NoteKind.Music in on) of(Source.Watched).let { w -> b.counted(Measure.Music, w.map { day(it.at) to (it.end - it.at) / 60_000.0 }); w.forEach { b.tag(day(it.at), it.title, NoteKind.Music); b.tag(day(it.at), it.detail, NoteKind.Music) } }
            if (NoteKind.Making in on) { b.counted(Measure.Photos, of(Source.Photo).map { day(it.at) to 1.0 }); of(Source.Focus).let { f -> b.counted(Measure.Focus, f.map { day(it.at) to (it.end - it.at) / 60_000.0 }); f.forEach { b.tag(day(it.at), it.title, NoteKind.Making) } } }
            if (NoteKind.People in on) NotesReader.wrote(l).forEach { b.tag(day(it.at), it.title, NoteKind.People) }
        }
        if (NoteKind.Phone in on) quietly(NoteKind.Phone) { ScreenTime(app).days(8).forEach { (at, apps) -> apps.filter { it.value > 300_000 }.keys.forEach { b.tag(day(at + 43_200_000L), FootprintReaders.label(app, it), NoteKind.Phone) } } }
        if (NoteKind.Road in on) quietly(NoteKind.Road) { b.counted(Measure.Driving, RoadStore.trips(app).filter { it.startMs >= from }.map { day(it.startMs) to it.durationMs / 60_000.0 }) }
        if (NoteKind.Plans in on) quietly(NoteKind.Plans) { val l = if (ScheduleReader.allowed(app)) ScheduleReader.between(app, from, now) else null; if (l == null) read -= NoteKind.Plans else l.forEach { b.tag(day(it.startMs), it.title, NoteKind.Plans) } }
        // Work you told him about, by the day it began: a late one is what the night after feels.
        if (NoteKind.Plans in on) quietly(NoteKind.Plans) { Shifts.get(app).past.value.filter { it.start >= from }.forEach { s -> val d = day(s.start); b.tag(d, "a shift", NoteKind.Plans); s.end?.let { e -> val t = Instant.ofEpochMilli(e).atZone(zone); if (t.toLocalDate() > d || t.hour >= 22) b.tag(d, "a late shift", NoteKind.Plans) }
            s.turns.mapNotNull { it.job }.distinct().filter { !it.equals(Job.BREAK, true) }.forEach { b.tag(d, it, NoteKind.Plans) } } }
        val rows = b.rows(); return Kept(now, app.youLock.locked, on, rows, last, DayBook.keep(app, rows, today, read, on))
    }
}
