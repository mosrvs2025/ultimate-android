package app.ultimate.launcher

import app.ultimate.drive.Trip
import app.ultimate.schedule.CalEvent
import app.ultimate.schedule.ScheduleMath
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs

/*
 * The home that adapts: it notices the car, earphones, the first look of the morning and the end of the day, and sets itself up for it. Plain rules on
 * what the phone already knows, always with the reason, and one tap puts everything back. All of this file is pure, so it is tested without a phone.
 */

enum class SceneKind(val label: String, val sub: String) {
    Car("In the car", "The dial turns to Drive, maps and music come first in the dock, and your favourites get bigger."),
    Buds("Earphones in", "What you last played, ready to carry on."),
    Morning("Morning", "Your sleep, your first event and when you usually drive off."),
    Evening("Winding down", "Home goes dim and calm, with tomorrow at a glance."),
    ;

    companion object {
        /** Stored by name; "-" is none, so switching everything off is kept. */
        fun encode(s: Set<SceneKind>) = if (s.isEmpty()) "-" else entries.filter { it in s }.joinToString(",") { it.name }
        fun decode(text: String): Set<SceneKind> = text.split(',').mapNotNull { n -> entries.firstOrNull { it.name == n.trim() } }.toSet()
    }
}

/** What a line's button does. */
internal enum class SceneDo { Play, OpenApp, Month, Alarm }
internal enum class SceneIcon { Sleep, Event, Leave, Alarm, Battery, Music }
/** One tile: what it is and a word about it. [button] says what a tap does. */
internal data class SceneLine(val icon: SceneIcon, val title: String, val sub: String = "", val does: SceneDo? = null, val button: String = "", val arg: String = "")

/** [key] is this one occasion (this drive, this evening), so undoing it never hides the next one. */
internal data class Scene(val kind: SceneKind, val key: String, val title: String, val because: String, val lines: List<SceneLine> = emptyList(), val dockFirst: List<String> = emptyList(),
    /** Apps to start from the card with one tap, as buttons: music, then maps. */
    val quick: List<SceneLine> = emptyList(),
    /** Its card is put away; what it did to home stays. */ val away: Boolean = false) {
    /** The dial's card this turns to. */
    val dial get() = when (kind) { SceneKind.Car -> SideFace.Drive; SceneKind.Morning -> SideFace.Next; else -> null }
    val grow get() = if (kind == SceneKind.Car) 1.18f else 1f
    val dim get() = if (kind == SceneKind.Evening) 1f else 0f
}

/** The last thing played: [live] when its player is still there and can carry on by itself. */
internal data class LastPlayed(val title: String, val artist: String, val pkg: String, val app: String, val live: Boolean)

internal data class SceneFacts(
    val now: Long, val zone: ZoneId, val h24: Boolean = false,
    /** Since when you've been in the car, and the car's name (null when it is the speed that told). */
    val driveSince: Long? = null, val carName: String? = null, val maps: String? = null, val music: String? = null,
    /** What the car card offers: music apps, then maps (package and name). */
    val carMusic: List<Pair<String, String>> = emptyList(), val carMaps: Pair<String, String>? = null,
    /** Since when earphones have been in, and their name; [played] once something has played on them. */
    val budsSince: Long? = null, val budsName: String? = null, val played: Boolean = false, val last: LastPlayed? = null,
    /** The first look of the day after a long rest: when it was, and the last look before it. */
    val wokeAt: Long? = null, val lastLook: Long? = null,
    val sleepMin: Long? = null, val usual: UsualDrive? = null,
    /** Null without calendar access. */
    val events: List<CalEvent>? = null,
    val alarm: Long? = null, val battery: Int? = null, val charging: Boolean = false,
)

/** What you undid, put away or keep small. Undoing two of a kind in a row switches that kind off; letting one run its course starts the count again. */
internal data class SceneMemory(val undone: List<String> = emptyList(), val strikes: Map<SceneKind, Int> = emptyMap(), val seen: Map<SceneKind, String> = emptyMap(),
    /** Put away for this once: that is no vote against it. */ val away: List<String> = emptyList(), /** The kinds whose card you fold up. */ val small: Set<SceneKind> = emptySet()) {
    fun shown(s: Scene): SceneMemory {
        val before = seen[s.kind]
        if (before == s.key) return this
        return copy(seen = seen + (s.kind to s.key), strikes = if (before != null && before !in undone) strikes - s.kind else strikes)
    }

    fun putAway(s: Scene) = if (s.key in away) this else copy(away = (away + s.key).takeLast(KEEP))
    fun fold(k: SceneKind, small: Boolean) = copy(small = if (small) this.small + k else this.small - k)

    /** The memory after undoing [s], and whether that was the last straw. */
    fun undo(s: Scene): Pair<SceneMemory, Boolean> {
        if (s.key in undone) return this to false
        val n = (strikes[s.kind] ?: 0) + 1; val stop = n >= STRIKES
        return copy(undone = (undone + s.key).takeLast(KEEP), strikes = if (stop) strikes - s.kind else strikes + (s.kind to n)) to stop
    }

    fun encode() = listOf(undone.joinToString(","), strikes.entries.joinToString(",") { "${it.key.name}=${it.value}" }, seen.entries.joinToString(",") { "${it.key.name}=${it.value}" }, away.joinToString(","), small.joinToString(",") { it.name }).joinToString("|")

    companion object {
        const val STRIKES = 2; const val KEEP = 40
        fun decode(text: String?): SceneMemory {
            val p = text.orEmpty().split('|')
            fun pairs(i: Int) = p.getOrElse(i) { "" }.split(',').mapNotNull { r -> val k = SceneKind.entries.firstOrNull { it.name == r.substringBefore('=') }; if (k == null || '=' !in r) null else k to r.substringAfter('=') }
            return SceneMemory(p[0].split(',').filter { it.isNotBlank() }, pairs(1).mapNotNull { (k, v) -> v.toIntOrNull()?.let { k to it } }.toMap(), pairs(2).toMap(),
                p.getOrElse(3) { "" }.split(',').filter { it.isNotBlank() }, p.getOrElse(4) { "" }.split(',').mapNotNull { n -> SceneKind.entries.firstOrNull { it.name == n } }.toSet())
        }
    }
}

/** When you usually drive off in the morning and how long that drive takes, from the trips Drive kept. Times in minutes. */
internal data class UsualDrive(val leaveMin: Int, val takesMin: Int) {
    companion object {
        const val DAYS = 4

        /** Null unless you left at about the same time on at least [DAYS] mornings of this sort (weekday or weekend) in the last six weeks. */
        fun find(trips: List<Trip>, now: Long, zone: ZoneId): UsualDrive? {
            fun at(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone)
            fun rest(d: DayOfWeek) = d == DayOfWeek.SATURDAY || d == DayOfWeek.SUNDAY
            val today = at(now).toLocalDate()
            val firsts = trips.filter { t -> val z = at(t.startMs); z.toLocalDate() < today && z.toLocalDate() >= today.minusDays(42) && z.hour in 4..11 && rest(z.dayOfWeek) == rest(today.dayOfWeek) }
                .groupBy { at(it.startMs).toLocalDate() }.map { (_, l) -> l.minBy { it.startMs } }
            if (firsts.size < DAYS) return null
            fun minute(t: Trip) = at(t.startMs).let { it.hour * 60 + it.minute }
            val mid = firsts.map(::minute).sorted().let { it[it.size / 2] }
            val near = firsts.filter { abs(minute(it) - mid) <= 25 }
            if (near.size < DAYS || near.size * 10 < firsts.size * 6) return null
            return UsualDrive(near.map(::minute).average().toInt(), near.map { ((it.endMs - it.startMs) / 60_000).toInt() }.sorted().let { it[it.size / 2] }.coerceAtLeast(1))
        }
    }
}

/** The first look of the day: home was last seen at least [REST] ago, and it is morning. Kept from then on, once a day. */
internal object FirstLook {
    const val REST = 3 * 3_600_000L
    /** A glance before this hour may have been the middle of the night: sleeping on afterwards starts the morning again. */
    private const val EARLY = 6
    private const val AGAIN = 90 * 60_000L
    fun woke(lastLook: Long?, now: Long, before: Long?, zone: ZoneId): Long? {
        fun day(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
        fun hour(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).hour
        if (before != null && day(before) == day(now)) return if (hour(before) < EARLY && lastLook != null && now - lastLook >= AGAIN && hour(now) in EARLY - 1..11) now else before
        return now.takeIf { lastLook != null && now - lastLook >= REST && Instant.ofEpochMilli(now).atZone(zone).hour in 4..11 }
    }
}

internal object HomeScenes {
    const val BUDS_MS = 10 * 60_000L
    const val MORNING_MS = 150 * 60_000L
    /** How long before an alarm the evening begins: a night's sleep and a little time to get there. */
    private const val BEFORE_ALARM = 9 * 60

    /** Put away, the evening, the morning and the earphones are over for this once. In the car only the card goes: the bigger apps and the dial stay. */
    fun pick(f: SceneFacts, on: Set<SceneKind>, memory: SceneMemory = SceneMemory()): Scene? =
        listOf(::car, ::buds, ::morning, ::evening).firstNotNullOfOrNull { make -> make(f)?.takeIf { it.kind in on && it.key !in memory.undone && (it.kind == SceneKind.Car || it.key !in memory.away) } }?.let { if (it.key in memory.away) it.copy(away = true) else it }

    private fun car(f: SceneFacts): Scene? = f.driveSince?.let { since ->
        Scene(SceneKind.Car, "car:$since", "Set up for the car", f.carName?.let { "Because $it connected" } ?: "Because you're moving at driving speed", dockFirst = (listOfNotNull(f.maps, f.music) + f.carMusic.map { it.first }).distinct(),
            quick = f.carMusic.map { (pkg, name) -> SceneLine(SceneIcon.Music, name, does = SceneDo.Play, arg = pkg) } + listOfNotNull(f.carMaps).map { (pkg, name) -> SceneLine(SceneIcon.Leave, name, does = SceneDo.OpenApp, arg = pkg) })
    }

    private fun buds(f: SceneFacts): Scene? {
        val since = f.budsSince ?: return null; val last = f.last ?: return null
        if (f.played || f.now - since !in 0..BUDS_MS) return null
        return Scene(SceneKind.Buds, "buds:$since", "Carry on listening?", "Because ${f.budsName?.takeIf { it.isNotBlank() } ?: "your earphones"} connected", listOf(
            SceneLine(SceneIcon.Music, last.title.ifBlank { last.app }, listOf(last.artist, last.app).filter { it.isNotBlank() && it != last.title.ifBlank { last.app } }.distinct().joinToString(" · "),
                if (last.live) SceneDo.Play else SceneDo.OpenApp, if (last.live) "Play" else "Open", last.pkg)), dockFirst = listOf(last.pkg))
    }

    private fun morning(f: SceneFacts): Scene? {
        val woke = f.wokeAt ?: return null
        if (f.now - woke !in 0..MORNING_MS) return null
        val z = Instant.ofEpochMilli(f.now).atZone(f.zone); val minute = z.hour * 60 + z.minute
        val lines = buildList {
            f.sleepMin?.takeIf { it > 0 }?.let { add(SceneLine(SceneIcon.Sleep, span(it), "Slept")) }
            f.events?.let { e -> ScheduleMath.upcoming(e.filter { !it.allDay }, f.now, f.zone, 1).firstOrNull()?.let { add(event(it, f)) } }
            f.usual?.takeIf { it.leaveMin >= minute - 5 }?.let { u ->
                val at = (u.leaveMin + 2) / 5 * 5
                add(SceneLine(SceneIcon.Leave, clock(z.toLocalDate().atTime(at / 60, at % 60).atZone(f.zone).toInstant().toEpochMilli(), f), "You usually leave, ${span(u.takesMin.toLong())} drive"))
            }
        }
        // With nothing to say it stays out of the way.
        if (lines.isEmpty()) return null
        return Scene(SceneKind.Morning, "morning:$woke", "Good morning", f.lastLook?.let { "Because it's your first look since ${clock(it, f)}" } ?: "Because it's your first look today", lines)
    }

    private fun evening(f: SceneFacts): Scene? {
        val z = Instant.ofEpochMilli(f.now).atZone(f.zone); val m = z.hour * 60 + z.minute
        if (m in 4 * 60 until 20 * 60) return null
        // Minutes counted on past midnight, so one evening is one stretch.
        val at = if (m < 4 * 60) m + 1440 else m
        val alarmIn = f.alarm?.let { (it - f.now) / 60_000 }?.takeIf { it in 1..14 * 60 }
        val from = alarmIn?.let { (at + it.toInt() - BEFORE_ALARM).coerceIn(20 * 60, 23 * 60 + 30) } ?: (22 * 60)
        if (at < from) return null
        val evening = if (m < 4 * 60) z.toLocalDate().minusDays(1) else z.toLocalDate()
        val byAlarm = alarmIn != null && from < 22 * 60
        val lines = buildList {
            f.events?.let { e ->
                val first = ScheduleMath.onDay(e, evening.plusDays(1), f.zone).firstOrNull { !it.allDay && it.startMs > f.now }
                add(first?.let { event(it, f) } ?: SceneLine(SceneIcon.Event, "Nothing on", "Tomorrow", SceneDo.Month, "Open the month"))
            }
            add(if (alarmIn != null) SceneLine(SceneIcon.Alarm, clock(f.alarm, f), "Alarm, in ${span(alarmIn)}", SceneDo.Alarm, "Change the alarm") else SceneLine(SceneIcon.Alarm, "No alarm", "Tap to set one", SceneDo.Alarm, "Set an alarm"))
            if (f.battery != null && f.battery < 40 && !f.charging) add(SceneLine(SceneIcon.Battery, "${f.battery}%", "Charge it tonight"))
        }
        return Scene(SceneKind.Evening, "evening:$evening", "Winding down", if (byAlarm) "Because your alarm is at ${clock(f.alarm!!, f)}" else "Because it's late", lines)
    }

    private fun event(e: CalEvent, f: SceneFacts) = SceneLine(SceneIcon.Event, e.title.ifBlank { "Busy" }, (if (e.startMs <= f.now) "Until ${clock(e.endMs, f)}" else "${if (day(e.startMs, f) != day(f.now, f)) "Tomorrow at" else "At"} ${clock(e.startMs, f)}") +
        e.location.lines().first().trim().takeIf { it.isNotEmpty() && "://" !in it }?.let { " · $it" }.orEmpty(), SceneDo.Month, "Open the month")
    private fun day(ms: Long, f: SceneFacts) = Instant.ofEpochMilli(ms).atZone(f.zone).toLocalDate()
    private fun clock(ms: Long, f: SceneFacts) = ScheduleMath.time(ms, f.zone, f.h24)
    private fun span(min: Long) = when { min < 60 -> "$min min"; min % 60 == 0L -> "${min / 60} h"; else -> "${min / 60} h ${min % 60} min" }

    /** The dock's learned apps with the scene's ones first. Your own pinned apps stay exactly where you put them, and one you took out stays out. */
    fun dock(first: List<String>, learned: List<String>, pinned: List<String>, hidden: Set<String>): List<String> {
        val lead = first.filter { it !in pinned && it !in hidden }
        return lead + learned.filter { it !in lead }
    }

    /** How much bigger the favourites get: as much as asked, but never so much that one no longer fits. [rows] of [row] dp in [room] dp. */
    fun grow(want: Float, rows: Int, row: Float, room: Float): Float = if (rows <= 0 || want <= 1f) 1f else (room / (rows * row)).coerceIn(1f, want)
}
