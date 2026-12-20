package app.ultimate.launcher

import kotlin.math.abs
import kotlin.math.pow

/**
 * The smart dock along the bottom of the home screen: the apps you actually open, most first. Pure, so the rules are tested.
 *
 * Each time an app was opened counts, fading with age (half of its weight every [HALF_LIFE_MS]), so a new habit shows up within a
 * day or two and an old one drifts away. An open at about this hour on another day counts extra, so the morning's apps lead in the
 * morning. Apps already on the home screen as favourites, hidden apps and Ultimate itself are left out: the dock is for the rest.
 */
object DockRank {
    const val HALF_LIFE_MS = 3L * 86_400_000L
    const val MAX = 12
    /** An app needs at least this much (about two recent opens) to earn a place. */
    const val MIN_SCORE = 1.5

    fun score(opens: List<Long>, now: Long, hour: Int): Double = opens.sumOf { at ->
        val age = (now - at).coerceAtLeast(0L)
        val w = 0.5.pow(age.toDouble() / HALF_LIFE_MS)
        val h = java.util.Calendar.getInstance().apply { timeInMillis = at }.get(java.util.Calendar.HOUR_OF_DAY)
        val near = minOf(abs(h - hour), 24 - abs(h - hour)) <= 1
        w * (if (near) 1.6 else 1.0)
    }

    /** [opens] is when each app was opened. Returns the dock, best first. */
    fun rank(opens: Map<String, List<Long>>, installed: Set<String>, exclude: Set<String>, now: Long, hour: Int, max: Int = MAX): List<String> =
        opens.asSequence()
            .filter { (pkg, _) -> pkg in installed && pkg !in exclude }
            .map { (pkg, at) -> pkg to score(at, now, hour) }
            .filter { it.second >= MIN_SCORE }
            .sortedWith(compareByDescending<Pair<String, Double>> { it.second }.thenBy { it.first })
            .take(max).map { it.first }.toList()

    /**
     * Opens from Android's usage events: [events] is (package, time) for each time an app came to the front, oldest first. Coming back
     * to the same app (a screen turned off and on, a notification shade pulled down) is not a new open.
     */
    fun opensFromEvents(events: List<Pair<String, Long>>, ignore: Set<String>): Map<String, List<Long>> {
        val out = HashMap<String, MutableList<Long>>()
        var last: String? = null
        for ((pkg, at) in events) {
            if (pkg in ignore) { last = null; continue }
            if (pkg != last) out.getOrPut(pkg) { ArrayList() } += at
            last = pkg
        }
        return out
    }

    /** The dock's own record of opens from the home screen, kept short: "pkg@time" entries, newest last, at most [keep]. */
    fun encodeLog(log: List<Pair<String, Long>>, keep: Int = 300): String = log.takeLast(keep).joinToString(",") { "${it.first}@${it.second}" }
    fun decodeLog(s: String?): List<Pair<String, Long>> = s.orEmpty().split(',').mapNotNull { e ->
        val i = e.lastIndexOf('@'); if (i <= 0) null else e.substring(i + 1).toLongOrNull()?.let { e.substring(0, i) to it }
    }
}

/**
 * The one live line under the date: the single most useful thing happening now, or nothing. Music playing beats charging, which
 * beats tonight's alarm. Pure; the caller reads the phone.
 */
object LiveLine {
    data class Playing(val title: String, val artist: String?, val playing: Boolean, val pkg: String)
    data class Charging(val pct: Int, val fullAtMs: Long?)

    sealed interface Line { val text: String }
    data class Music(override val text: String, val playing: Boolean, val pkg: String) : Line
    data class Power(override val text: String) : Line
    data class Alarm(override val text: String) : Line

    fun pick(playing: Playing?, charging: Charging?, alarmAtMs: Long?, nowMs: Long, hour: Int, time: (Long) -> String): Line? {
        if (playing != null && playing.title.isNotBlank()) {
            val who = playing.artist?.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
            return Music((if (playing.playing) "♪ " else "❚❚ ") + playing.title + who, playing.playing, playing.pkg)
        }
        if (charging != null) {
            if (charging.pct >= 100) return Power("Charged · 100%")
            val full = charging.fullAtMs?.takeIf { it > nowMs && it - nowMs < 12 * 3_600_000L }
            return Power("Charging · ${charging.pct}%" + (full?.let { " · full around ${time(it)}" } ?: ""))
        }
        // An alarm is worth a glance in the evening and the small hours, when it's the next thing that will happen.
        if (alarmAtMs != null && (hour >= 20 || hour < 5) && alarmAtMs - nowMs in 0L..14 * 3_600_000L) {
            val mins = (alarmAtMs - nowMs) / 60_000
            return Alarm("Alarm ${time(alarmAtMs)} · in ${mins / 60} h ${mins % 60} min")
        }
        return null
    }
}

/**
 * Your own part of the dock: the apps you put there, in the order you dragged them, ahead of the learned ones. Pure, so the rules
 * for a drop are tested.
 */
object DockOrder {
    const val MAX_PINNED = 12

    /**
     * The dock shows [pinned] then [smart]. An icon was dragged from [from] to [to] (indices in that combined row). Returns the new
     * pinned list: a pinned app moved within the pinned part is reordered; dragged past it, it's unpinned (and goes back to being
     * learned). A learned app dropped among the pinned ones, or right after them, is pinned there. Anything else changes nothing.
     */
    fun drop(pinned: List<String>, smart: List<String>, from: Int, to: Int): List<String> {
        val all = pinned + smart
        if (from !in all.indices || to !in all.indices || from == to) return pinned
        val moved = all.toMutableList().apply { add(to, removeAt(from)) }
        val x = all[from]
        return if (from < pinned.size) {
            if (to < pinned.size) moved.take(pinned.size) else pinned - x
        } else {
            if (to <= pinned.size) moved.take(pinned.size + 1).take(MAX_PINNED) else pinned
        }
    }

    /** Which slot a dragged icon is over: [dx] pixels from where it started, slots [slot] pixels apart, [size] icons in the row. */
    fun target(from: Int, dx: Float, slot: Float, size: Int): Int =
        if (size <= 0 || slot <= 0f) from else (from + kotlin.math.round(dx / slot).toInt()).coerceIn(0, size - 1)

    fun encode(pinned: List<String>): String = pinned.distinct().take(MAX_PINNED).joinToString(",")
    fun decode(s: String?): List<String> = s.orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(MAX_PINNED)
}

/** Where the song is: Android reports a position and when it was taken; while playing it has moved on since. Pure. */
object TrackTime {
    fun position(reported: Long, reportedAt: Long, speed: Float, playing: Boolean, now: Long, duration: Long): Long {
        val p = if (playing && reportedAt > 0) reported + ((now - reportedAt) * speed.coerceAtLeast(0f)).toLong() else reported
        return if (duration > 0) p.coerceIn(0L, duration) else p.coerceAtLeast(0L)
    }
    fun fraction(position: Long, duration: Long): Float = if (duration <= 0) 0f else (position.toFloat() / duration).coerceIn(0f, 1f)
    fun label(ms: Long): String { val s = (ms / 1000).coerceAtLeast(0); return "%d:%02d".format(s / 60, s % 60) }
}
