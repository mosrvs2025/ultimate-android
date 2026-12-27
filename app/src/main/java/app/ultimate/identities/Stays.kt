package app.ultimate.identities

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

/**
 * One time you were at a place. Kept under the place's code, never its name, so forgetting the place leaves nothing readable. [out] is when something else
 * than the place was first noticed (0 while you are there), and [drove] whether that was the car.
 */
data class Stay(val place: String, val from: Long, val to: Long, val out: Long = 0, val drove: Boolean = false) {
    /** Still there, as far as anyone knows. */
    val open get() = out == 0L
    val ms get() = to - from
}

/** When you came and went. Pure: a look at a time in, a tidy list out, oldest first. */
object Stays {
    const val KEEP_DAYS = 90L
    private const val MIN = 60_000L; private const val HOUR = 60 * MIN; private const val DAY = 24 * HOUR
    /** Shorter than this and it was passing by, or a mix-up. */
    const val PASSING = 5 * MIN
    /** A phone lying still at night is hardly looked at, so a long silence between two looks at the same place is one stay. */
    const val SILENCE = 9 * HOUR
    /** A walk around the building, or a moment without signal. */
    const val POPPED_OUT = 45 * MIN
    /** The car next to you isn't a drive. */
    const val IN_THE_CAR = 10 * MIN

    /** What one look at [at] adds. [place] is null when it wasn't a place: walking, driving ([car]), or not known. */
    fun note(all: List<Stay>, place: String?, at: Long, car: Boolean = false): List<Stay> {
        val last = all.lastOrNull(); if (last != null && at < last.to) return all
        if (place == null) return if (last == null || at - last.to > SILENCE && last.open) all else if (last.open) all.dropLast(1) + last.copy(out = at, drove = car) else if (car && !last.drove) all.dropLast(1) + last.copy(drove = true) else all
        if (last == null) return listOf(Stay(place, at, at))
        if (last.place == place) return if (same(last, at)) all.dropLast(1) + last.back(at) else all + Stay(place, at, at)
        // A moment somewhere else in the middle of a stay was a mix-up.
        if (last.ms < PASSING) { val rest = all.dropLast(1); val before = rest.lastOrNull(); return if (before != null && before.place == place && at - before.to <= POPPED_OUT && same(before, at)) rest.dropLast(1) + before.back(at) else rest + Stay(place, at, at) }
        return (if (last.open) all.dropLast(1) + last.copy(out = at) else all) + Stay(place, at, at)
    }
    private fun same(s: Stay, at: Long) = if (s.open) at - s.to <= SILENCE else at - s.out <= if (s.drove) IN_THE_CAR else POPPED_OUT
    private fun Stay.back(at: Long) = copy(to = at, out = 0, drove = false)

    /** Stops counting, because nobody is looking any more. */
    fun close(all: List<Stay>): List<Stay> { val l = all.lastOrNull() ?: return all; return if (l.open) all.dropLast(1) + l.copy(out = l.to, drove = true) else all }
    /** It was [to] all along, not [from]: you said so. */
    fun fix(all: List<Stay>, from: String?, to: String): List<Stay> { val l = all.lastOrNull() ?: return all; return if (l.open && l.place == from && from != to) all.dropLast(1) + l.copy(place = to) else all }
    fun join(all: List<Stay>, from: String, into: String): List<Stay> = all.map { if (it.place == from) it.copy(place = into) else it }
    fun forget(all: List<Stay>, place: String) = all.filter { it.place != place }
    fun prune(all: List<Stay>, now: Long) = if (all.isNotEmpty() && all[0].to < now - KEEP_DAYS * DAY) all.filter { it.to >= now - KEEP_DAYS * DAY } else all

    /** The place you are at now. Asleep, it is the one you fell asleep at. */
    fun at(all: List<Stay>, now: IdentityId): String? = if (now.kind == IdentityKind.Sleeping) all.lastOrNull()?.takeIf { it.open }?.place else now.placeId
    fun here(all: List<Stay>, place: String?): Stay? = all.lastOrNull()?.takeIf { it.open && it.place == place }

    /** The stays in [day], cut off at its edges, without what was only passing by. */
    fun day(all: List<Stay>, day: LocalDate, zone: ZoneId): List<Stay> {
        val a = day.atStartOfDay(zone).toInstant().toEpochMilli(); val b = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return all.filter { it.to > a && it.from < b && (it.ms >= PASSING || it.open) }.map { it.copy(from = maxOf(it.from, a), to = minOf(it.to, b)) }
    }

    private fun minute(ms: Long, z: ZoneId) = Instant.ofEpochMilli(ms).atZone(z).let { it.hour * 60 + it.minute }
    private fun weekend(ms: Long, z: ZoneId) = Instant.ofEpochMilli(ms).atZone(z).dayOfWeek.let { it == DayOfWeek.SATURDAY || it == DayOfWeek.SUNDAY }
    /** Minutes between two times of day, the short way round. */
    private fun apart(a: Int, b: Int) = abs(a - b).let { minOf(it, 1440 - it) }
    /** Earlier stays like [now]: the same place, begun at about the same time, on the same kind of day. The end of each has to be known. */
    fun like(all: List<Stay>, now: Stay, z: ZoneId) = all.filter { it.to < now.from && it.place == now.place && !it.open && it.ms >= 20 * MIN && it.ms < DAY && weekend(it.from, z) == weekend(now.from, z) && apart(minute(it.from, z), minute(now.from, z)) <= 90 }

    /** When you usually leave after coming at about this time, as a moment today, or null when it differs too much or was seen fewer than four times. */
    fun leaves(all: List<Stay>, now: Stay, z: ZoneId): Long? {
        val l = like(all, now, z).takeLast(12); if (l.size < 4) return null; val start = minute(now.from, z)
        // Leaving is a time of day more than a length, so it is counted from when this stay began.
        val at = l.map { s -> val d = minute(s.from, z) - start; (if (d > 720) d - 1440 else if (d < -720) d + 1440 else d) * MIN + s.ms }.sorted()
        val mid = at[at.size / 2]; if (at.count { abs(it - mid) <= 45 * MIN } * 3 < at.size * 2) return null
        val t = now.from + mid; return (t + 7 * MIN + 30_000) / (15 * MIN) * (15 * MIN)
    }

    /** Where you usually go from here, when it is nearly always the same. */
    fun next(all: List<Stay>, now: Stay, z: ZoneId): String? {
        val same = like(all, now, z).toSet(); val after = all.zipWithNext().filter { (a, b) -> a in same && b.place != a.place && b.from - a.to < 3 * HOUR }.map { it.second.place }.takeLast(12); if (after.size < 4) return null
        return after.groupingBy { it }.eachCount().maxBy { it.value }.takeIf { it.value * 4 >= after.size * 3 }?.key
    }
    /** The time before this one. */
    fun before(all: List<Stay>, now: Stay) = all.lastOrNull { it.place == now.place && it.to <= now.from && it !== now && it.ms >= PASSING }
    /** How long at [place] in the seven days up to [now]. */
    fun week(all: List<Stay>, place: String, now: Long): Long = all.filter { it.place == place && it.to > now - 7 * DAY }.sumOf { it.to - maxOf(it.from, now - 7 * DAY) }
}

object StaysText {
    fun write(all: List<Stay>) = all.joinToString("\n") { "${it.place}\t${it.from}\t${it.to}\t${it.out}\t${if (it.drove) 1 else 0}" }
    /** A line that can't be read is left out, not the rest with it. */
    fun read(text: String): List<Stay> = text.lineSequence().mapNotNull { l -> val p = l.split('\t'); if (p.size != 5 || p[0].isEmpty()) null else runCatching { Stay(p[0], p[1].toLong(), p[2].toLong(), p[3].toLong(), p[4] == "1") }.getOrNull()?.takeIf { it.to >= it.from } }.sortedBy { it.from }.toList()
}

/** Kept in one small file on this phone, only after you said yes. */
class StaysStore(private val c: android.content.Context) {
    private val file = java.io.File(c.filesDir, "stays.txt"); private val prefs = c.getSharedPreferences("stays", android.content.Context.MODE_PRIVATE)
    var on: Boolean get() = prefs.getBoolean("on", false); set(v) { prefs.edit().putBoolean("on", v).apply() }
    @Synchronized fun load(): List<Stay> = runCatching { if (file.exists()) StaysText.read(file.readText()) else emptyList() }.getOrDefault(emptyList())
    @Synchronized fun save(all: List<Stay>) { runCatching { if (all.isEmpty()) file.delete() else { val t = java.io.File(file.path + ".tmp"); t.writeText(StaysText.write(all)); if (!t.renameTo(file)) { file.writeText(StaysText.write(all)); t.delete() } } } }
}

/** The same facts in words. [clock] says a time the way the phone is set. */
object StaysWords {
    fun long(ms: Long): String { val m = ms / 60_000; return if (m < 1) "less than a minute" else if (m < 60) "$m min" else if (m % 60 == 0L) "${m / 60} h" else "${m / 60} h ${m % 60} min" }
    private fun day(ms: Long, now: Long, z: ZoneId): String { val a = Instant.ofEpochMilli(ms).atZone(z).toLocalDate(); val b = Instant.ofEpochMilli(now).atZone(z).toLocalDate(); val n = java.time.temporal.ChronoUnit.DAYS.between(a, b)
        return when { n == 0L -> "today"; n == 1L -> "yesterday"; n < 7 -> "on ${a.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.getDefault())}"; else -> "$n days ago" } }
    fun since(s: Stay, now: Long, z: ZoneId, clock: (Long) -> String) = "Here since ${clock(s.from)}" + if (Instant.ofEpochMilli(s.from).atZone(z).toLocalDate() == Instant.ofEpochMilli(now).atZone(z).toLocalDate()) "" else " ${day(s.from, now, z)}"
    /** What else is worth knowing about being here, only what there is enough to say. [name] is null for a place without a name. */
    fun more(all: List<Stay>, s: Stay, now: Long, z: ZoneId, clock: (Long) -> String, name: (String) -> String?): List<String> = buildList {
        Stays.leaves(all, s, z)?.let { t -> val to = Stays.next(all, s, z)?.let(name)
            add(if (t > now) "You usually leave around ${clock(t)}" + (if (to == null) "" else ", then $to") else "You've usually left by ${clock(t)}") }
        Stays.before(all, s)?.let { b -> add("Last time: ${day(b.from, now, z)}, for ${long(b.ms)}") }
        val w = Stays.week(all, s.place, now); if (w > s.ms + 60 * 60_000L) add("${Math.round(w / 3_600_000.0)} h here in the last seven days")
    }
    /** A day for Alfie. Places without a name are left out. */
    fun told(day: List<Stay>, clock: (Long) -> String, name: (String) -> String?): List<String> = day.mapNotNull { s -> name(s.place)?.let { n -> if (s.open) "at $n since ${clock(s.from)}, still there" else "at $n from ${clock(s.from)} to ${clock(s.to)} (${long(s.ms)})" } }.take(6)
}
