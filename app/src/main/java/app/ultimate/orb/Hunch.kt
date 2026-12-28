package app.ultimate.orb

import android.app.AlarmManager
import android.content.Context
import android.media.AudioManager
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * One day in a few small numbers. [alarm] is the minute the next morning's alarm was set for that evening, -1 when none was, null when nobody looked.
 * [power] is the battery at each hour and [loud] whether the sound was on (1) or off (0); -1 where nobody looked.
 */
data class DayMark(val day: LocalDate, val alarm: Int? = null, val power: List<Int> = NONE, val loud: List<Int> = NONE) { companion object { val NONE = List(24) { -1 } } }
/** One look at the phone. [alarm]: when the next alarm goes off, if there is one. */
data class Glimpse(val at: Long, val battery: Int?, val charging: Boolean, val loud: Boolean, val alarm: Long?)

/**
 * He knows how your days usually go, and only speaks when this one is different: no alarm on a night that has one, a battery that is far lower than at
 * this hour, the sound still off. What is as always he keeps to himself. All counting, no guessing: every line says what it rests on. Pure.
 */
object Hunch {
    const val KEEP = 45L
    /** Days that have to be known, and how many of them have to agree. */ const val KNOWN = 8; const val SURE = 0.85
    private fun List<Int>.mid() = sorted()[size / 2]

    fun note(all: List<DayMark>, g: Glimpse, z: ZoneId): List<DayMark> {
        val t = Instant.ofEpochMilli(g.at).atZone(z); val day = t.toLocalDate(); val h = t.hour; val old = all.firstOrNull { it.day == day } ?: DayMark(day)
        fun List<Int>.with(v: Int) = toMutableList().also { it[h] = v }
        val new = old.copy(alarm = if (h >= 20) morning(g, day, z) ?: -1 else old.alarm, power = g.battery?.let { old.power.with(it) } ?: old.power, loud = old.loud.with(if (g.loud) 1 else 0))
        return if (new == old && old in all) all else (all.filter { it.day != day && it.day >= day.minusDays(KEEP) } + new).sortedBy { it.day }
    }
    /** The alarm that goes off the next morning, in minutes of the day. */
    private fun morning(g: Glimpse, day: LocalDate, z: ZoneId): Int? = g.alarm?.let { Instant.ofEpochMilli(it).atZone(z) }?.takeIf { it.toLocalDate() == day.plusDays(1) && it.hour in 3..11 }?.let { it.hour * 60 + it.minute }
    /** Nights before a weekend day are another kind. */
    private fun off(d: LocalDate) = d.plusDays(1).dayOfWeek.let { it == DayOfWeek.SATURDAY || it == DayOfWeek.SUNDAY }

    fun tell(all: List<DayMark>, g: Glimpse, z: ZoneId, h24: Boolean): Thought? {
        val t = Instant.ofEpochMilli(g.at).atZone(z); val day = t.toLocalDate(); val h = t.hour; val past = all.filter { it.day < day }.sortedByDescending { it.day }
        if (h in 20..22 && morning(g, day, z) == null) alarm(past, day, z, h24)?.let { return it }
        if (h in 9..20) battery(past, day, h, g)?.let { return it }
        if (h in 9..20 && !g.loud) sound(past, all.firstOrNull { it.day == day }, day, h)?.let { return it }
        return null
    }

    /** The same weekday counts first; when that is too few nights, nights of this kind. */
    private fun alarm(past: List<DayMark>, day: LocalDate, z: ZoneId, h24: Boolean): Thought? {
        val known = past.filter { it.alarm != null }; val same = known.filter { it.day.dayOfWeek == day.dayOfWeek }.take(6); val kind = known.filter { off(it.day) == off(day) }.take(12)
        val l = if (same.size >= 4) same.takeIf { l -> l.all { it.alarm!! >= 0 } } else kind.takeIf { l -> l.size >= KNOWN && l.count { it.alarm!! >= 0 } >= l.size * SURE }
        val set = l?.mapNotNull { m -> m.alarm?.takeIf { it >= 0 } } ?: return null; val at = day.plusDays(1).atStartOfDay(z).plusMinutes(set.mid().toLong())
        val nights = if (l === same) "the last ${set.size} ${name(day)} nights" else "${set.size} of the last ${l.size} nights like this"
        val time = java.time.format.DateTimeFormatter.ofPattern(if (h24) "H:mm" else "h:mm a", java.util.Locale.US).format(at)
        return Thought(ThoughtKind.Hunch, "hunch:alarm:$day", "No alarm for tomorrow. You had one on $nights, mostly around $time.", listOf(Choice("Set one", ThoughtDo.Alarm, "${at.toInstant().toEpochMilli()}"), Choice("I'm good", ThoughtDo.Close)))
    }
    private fun name(d: LocalDate) = d.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.US)

    private fun battery(past: List<DayMark>, day: LocalDate, h: Int, g: Glimpse): Thought? {
        // At 20% he says so anyway.
        val now = g.battery?.takeIf { it in 21..60 && !g.charging } ?: return null; val l = past.map { it.power[h] }.filter { it >= 0 }.take(21); if (l.size < KNOWN) return null
        val mid = l.mid(); if (mid - now < 20 || l.count { it <= now } > l.size * (1 - SURE)) return null
        return Thought(ThoughtKind.Hunch, "hunch:power:$day", "I'm at $now%. Around this time I'm usually at $mid%. You may want a charger today.", listOf(Choice("What used it?", ThoughtDo.Try, "tune"), Choice("Got it", ThoughtDo.Close)), Mood.Tired)
    }

    /** Off since a while, at an hour when it is nearly always on. */
    private fun sound(past: List<DayMark>, today: DayMark?, day: LocalDate, h: Int): Thought? {
        val l = past.map { it.loud[h] }.filter { it >= 0 }.take(14); if (l.size < KNOWN || l.count { it == 1 } < l.size * SURE) return null
        if (today == null || today.loud.subList(0, h).takeLast(3).filter { it >= 0 }.let { it.size < 2 || it.any { x -> x == 1 } }) return null
        return Thought(ThoughtKind.Hunch, "hunch:sound:$day", "The sound is still off. Around this time you usually have it on.", listOf(Choice("Turn it on", ThoughtDo.Sound), Choice("Leave it", ThoughtDo.Close)))
    }

    fun write(l: List<DayMark>) = l.joinToString("\n") { "${it.day}\t${it.alarm ?: ""}\t${it.power.joinToString(",")}\t${it.loud.joinToString(",")}" }
    fun read(s: String): List<DayMark> = s.split('\n').mapNotNull { r -> runCatching { r.split('\t').let { p -> fun hours(x: String) = x.split(',').map { it.toInt() }.also { require(it.size == 24) }
        DayMark(LocalDate.parse(p[0]), p[1].ifEmpty { null }?.toInt(), hours(p[2]), hours(p[3])) } }.getOrNull() }
}

/** The marks, on this phone only and in no backup. Turning it off throws them away. */
object HunchStore {
    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("hunch", Context.MODE_PRIVATE)
    private fun file(c: Context) = java.io.File(c.applicationContext.noBackupFilesDir, "hunch.txt")
    private var all: List<DayMark>? = null
    fun on(c: Context) = prefs(c).getBoolean("on", true)
    @Synchronized fun set(c: Context, on: Boolean) { prefs(c).edit().putBoolean("on", on).apply(); if (!on) { all = emptyList(); file(c).delete() } }

    /** A look, about once a minute while the phone is awake; written only when something changed. */
    @Synchronized fun look(c: Context, g: Glimpse) {
        if (!on(c)) return; val was = all ?: runCatching { Hunch.read(file(c).readText()) }.getOrDefault(emptyList()); val now = Hunch.note(was, g, ZoneId.systemDefault()); all = now
        if (now != was) runCatching { val t = java.io.File(file(c).path + ".new"); t.writeText(Hunch.write(now)); t.renameTo(file(c)) }
    }
    @Synchronized fun tell(c: Context, g: Glimpse): Thought? = if (on(c)) Hunch.tell(all.orEmpty(), g, ZoneId.systemDefault(), android.text.format.DateFormat.is24HourFormat(c)) else null

    fun glimpse(c: Context, battery: Int?, charging: Boolean) = Glimpse(System.currentTimeMillis(), battery, charging, c.getSystemService(AudioManager::class.java).ringerMode == AudioManager.RINGER_MODE_NORMAL,
        runCatching { c.getSystemService(AlarmManager::class.java).nextAlarmClock?.triggerTime }.getOrNull())
}
