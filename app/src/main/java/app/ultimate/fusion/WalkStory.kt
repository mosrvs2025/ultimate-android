package app.ultimate.fusion

import java.util.Locale
import kotlin.math.roundToLong

/** A recording in words a person would use: the whole time on your feet, also the part only the watch saw. Pure. */
object WalkStory {
    /** [steps] and [metres] with the watch's part in them; [guessed] when some of the metres come from its steps alone. */
    data class Told(val title: String, val steps: Long?, val metres: Double?, val guessed: Boolean, val note: String?)

    /** Two ways it can be known: what the phone recorded, and what the watch counted before that. */
    fun of(seconds: Double, metres: Double?, steps: Double?, running: Boolean, earlySeconds: Double, earlySteps: Long?, place: String?): Told {
        val before = earlySteps?.takeIf { it > 0 && earlySeconds >= 20 }; val here = steps?.roundToLong()
        val all = if (here == null && before == null) null else (here ?: 0) + (before ?: 0)
        // How long this person's steps were just now, or an ordinary step when there is too little to tell.
        val step = if (metres != null && here != null && here >= 40 && metres > 15) (metres / here).coerceIn(0.35, 1.3) else 0.7
        val total = if (before == null) metres else (metres ?: 0.0) + before * step
        val min = (seconds / 60).roundToLong(); val time = when { seconds < 90 -> "${seconds.roundToLong()} seconds"; min < 60 -> "$min minutes"; else -> "${min / 60} h ${min % 60} min" }
        return Told("$time ${if (running) "running" else "on foot"}${place?.let { " at $it" }.orEmpty()}", all, total, before != null,
            before?.let { "${"%,d".format(Locale.US, it)} of the steps were counted by your watch before the phone joined in, so that part of the distance is estimated and isn't on the map." })
    }

    /** What is left of a recording that was cut off: when it began and how long it is, from the first and last times in the log. [born] is when its folder was made. */
    fun rescue(lines: Sequence<String>, born: Long): Pair<Long, Double>? {
        var first = 0L; var last = 0L; var early = 0.0
        for (l in lines) {
            if (l.contains("\"type\":\"early\"")) Regex("\"seconds\":(\\d+)").find(l)?.let { early = it.groupValues[1].toDouble() }
            val i = l.indexOf("\"t\":"); if (i < 0) continue; var j = i + 4; var t = 0L; while (j < l.length && l[j] in '0'..'9' && j - i < 23) { t = t * 10 + (l[j] - '0'); j++ }
            if (t <= 0) continue; if (first == 0L) first = t; if (t > last) last = t
        }
        val s = (last - first) / 1e9; return if (first == 0L || s < 15 || s > 86_400) null else born - (early * 1000).toLong() to s + early
    }
}
