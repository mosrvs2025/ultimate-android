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
