package app.ultimate.alfie

import android.content.Context
import android.util.AtomicFile
import java.io.File
import java.time.LocalDate
import org.json.JSONArray
import org.json.JSONObject

/** What one record said about one day. */
data class Piece(val values: Map<Measure, Double> = emptyMap(), val tags: Set<String> = emptySet()) { val empty get() = values.isEmpty() && tags.isEmpty() }

/**
 * Your days, kept for longer than the phone does: its records go back a month, and some only a week. Only when you ask for it, one short line per day,
 * in a file only this app can open. It is in no backup and goes nowhere. The rules are pure.
 */
object DayBook {
    const val MOST = 400
    /** Every record still knows this many finished days in full, so those are taken as they are now: what you deleted is gone here too. */ private const val SURE = 6L

    fun pieces(r: DayRow): Map<NoteKind, Piece> = (r.values.keys.map { it.kind } + r.by.keys).distinct().associateWith { k -> Piece(r.values.filterKeys { it.kind == k }, r.by[k].orEmpty()) }.filterValues { !it.empty }
    fun row(d: LocalDate, p: Map<NoteKind, Piece>, seen: Set<NoteKind>): DayRow? { val l = p.filterKeys { it in seen }; if (l.isEmpty()) return null
        return DayRow(d, l.values.flatMap { it.values.entries }.associate { it.key to it.value }, l.values.flatMapTo(HashSet()) { it.tags }, l.mapValues { it.value.tags }.filterValues { it.isNotEmpty() }) }

    /** [old] with what the records say now. Older days are only filled in, never changed: a record that has begun to forget would empty them. [read] are the records that could be read this time. */
    fun settle(old: Map<LocalDate, Map<NoteKind, Piece>>, now: List<DayRow>, today: LocalDate, read: Set<NoteKind>): Map<LocalDate, Map<NoteKind, Piece>> {
        val fresh = now.filter { it.day < today }.associate { it.day to pieces(it) }
        return (old.keys + fresh.keys).filter { it >= today.minusDays(MOST.toLong()) }.sorted().associateWith { d -> val o = old[d].orEmpty(); val f = fresh[d].orEmpty()
            if (d >= today.minusDays(SURE)) o.filterKeys { it !in read } + f else f + o }.filterValues { it.isNotEmpty() }
    }

    fun text(l: Map<LocalDate, Map<NoteKind, Piece>>): String = JSONObject().apply { l.forEach { (d, p) -> put(d.toString(), JSONObject().apply { p.forEach { (k, x) -> put(k.name, JSONObject().put("v", JSONObject().apply { x.values.forEach { (m, v) -> put(m.name, v) } }).put("t", JSONArray(x.tags.sorted().take(80)))) } }) } }.toString()
    fun parse(t: String): Map<LocalDate, Map<NoteKind, Piece>> { val o = JSONObject(t); return o.keys().asSequence().mapNotNull { d -> runCatching { val p = o.getJSONObject(d); LocalDate.parse(d) to p.keys().asSequence().mapNotNull { k -> val kind = NoteKind.entries.firstOrNull { it.name == k } ?: return@mapNotNull null; val x = p.getJSONObject(k); val v = x.getJSONObject("v"); val a = x.getJSONArray("t")
        kind to Piece(Measure.entries.filter { v.has(it.name) }.associateWith { v.getDouble(it.name) }, (0 until a.length()).mapTo(HashSet()) { a.getString(it) }) }.toMap() }.getOrNull() }.toMap() }

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("links", Context.MODE_PRIVATE)
    private fun file(c: Context) = AtomicFile(File(c.applicationContext.noBackupFilesDir, "days.json"))
    fun on(c: Context) = prefs(c).getBoolean("keep", false)
    /** Whether yesterday is still to be written down. */
    fun due(c: Context) = on(c) && prefs(c).getLong("until", 0) < LocalDate.now().toEpochDay() - 1
    /** Switching it off throws away what was kept. */
    @Synchronized fun set(c: Context, on: Boolean) { prefs(c).edit().putBoolean("keep", on).remove("until").apply(); if (!on) file(c).delete(); DaysReader.again(); DiaryStore.replan(c) }
    @Synchronized internal fun keep(c: Context, now: List<DayRow>, today: LocalDate, read: Set<NoteKind>, seen: Set<NoteKind>): List<DayRow> {
        if (!on(c)) return now
        // A file that is there but can't be read is left alone rather than written over.
        val old = if (file(c).baseFile.exists()) runCatching { parse(String(file(c).readFully())) }.getOrNull() ?: return now else emptyMap()
        val l = settle(old, now, today, read)
        if (l != old) { val f = file(c); val o = runCatching { f.startWrite() }.getOrNull(); if (o != null) try { o.write(text(l).toByteArray()); f.finishWrite(o) } catch (_: Exception) { f.failWrite(o) } }
        prefs(c).edit().putLong("until", today.toEpochDay() - 1).apply()
        return l.mapNotNull { (d, p) -> row(d, p, seen) }
    }
}
