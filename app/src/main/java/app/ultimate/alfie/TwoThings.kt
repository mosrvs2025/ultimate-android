package app.ultimate.alfie

import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.math.abs
import kotlin.random.Random

/** Something that has one number for each day. [more] and [less] are how he says it went up or down. */
enum class Measure(val label: String, val unit: String, val kind: NoteKind, val more: String, val less: String, val words: String) {
    Sleep("sleep", "h", NoteKind.Body, "sleep more", "sleep less", "sleep|slept|rest"),
    Steps("steps", "steps", NoteKind.Body, "walk more", "walk less", "steps?|walk|active"),
    Screen("screen time", "min", NoteKind.Phone, "use your phone more", "use your phone less", "screen|phone|scroll"),
    Pings("notifications", "notifications", NoteKind.Phone, "get more notifications", "get fewer notifications", "notifications?|pings?"),
    Music("music and videos", "min", NoteKind.Music, "play more music and videos", "play less music and videos", "music|songs?|listen|videos?|watch"),
    Focus("focus", "min", NoteKind.Making, "focus longer", "focus less", "focus|concentrate|get things done"),
    Photos("photos", "photos", NoteKind.Making, "take more photos", "take fewer photos", "photos?|pictures?|shoot"),
    Driving("driving", "min", NoteKind.Road, "drive more", "drive less", "driv\\w*|road|car");
    fun say(v: Double) = if (unit == "h") "${v.toInt()} h ${((v - v.toInt()) * 60).toInt()} min" else "${"%,d".format(java.util.Locale.US, Math.round(v))} $unit"
}

/** One finished day: what was measured, and what was in it (people, artists, apps, places and calendar entries, in lower case). A measure that wasn't recorded is missing, never 0. */
data class DayRow(val day: LocalDate, val values: Map<Measure, Double>, val tags: Set<String> = emptySet())

/** What splits the days in two. */
sealed interface Split {
    data class High(val m: Measure) : Split
    data class Low(val m: Measure) : Split
    data class Has(val tag: String) : Split
    data object Weekend : Split
    data class On(val d: DayOfWeek) : Split
}
/** [m], on the days that [split] fits against the days it doesn't. [next]: on the day after instead. */
data class Two(val m: Measure, val split: Split, val next: Boolean = false)
enum class Verdict { More, Less, Same, TooFew }
data class Told(val verdict: Verdict, val text: String, val with: Int, val without: Int)

/**
 * Answers a question about two things at once from the days on the phone. His brain only says which two are meant; the comparing is done here,
 * because it compares numbers badly and must not find a pattern that isn't there. Pure.
 */
object TwoThings {
    const val FEW = 5
    private fun List<Double>.middle() = sorted().let { if (it.size % 2 == 1) it[it.size / 2] else (it[it.size / 2 - 1] + it[it.size / 2]) / 2 }

    fun answer(q: Two, days: List<DayRow>): Told {
        val by = days.associateBy { it.day }; val mid = when (val s = q.split) { is Split.High -> s.m; is Split.Low -> s.m; else -> null }?.let { m -> days.mapNotNull { it.values[m] }.takeIf { it.isNotEmpty() }?.middle() }
        fun fits(d: DayRow): Boolean? = when (val s = q.split) {
            is Split.High -> d.values[s.m]?.let { it > mid!! }; is Split.Low -> d.values[s.m]?.let { it < mid!! }
            is Split.Has -> d.tags.any { it == s.tag.lowercase() || Regex("\\b${Regex.escape(s.tag.lowercase())}\\b").containsMatchIn(it) }
            Split.Weekend -> d.day.dayOfWeek >= DayOfWeek.SATURDAY; is Split.On -> d.day.dayOfWeek == s.d
        }
        val a = ArrayList<Double>(); val b = ArrayList<Double>()
        for (d in days) { val v = (if (q.next) by[d.day.plusDays(1)] else d)?.values?.get(q.m) ?: continue; when (fits(d)) { true -> a += v; false -> b += v; null -> {} } }
        val when_ = name(q.split) + if (q.next) ", the day after," else ""
        if (a.size < FEW || b.size < FEW) return Told(Verdict.TooFew, "I can't tell yet: only ${minOf(a.size, b.size)} days to go on for one side, and I want at least $FEW.", a.size, b.size)
        val x = a.average(); val y = b.average(); val gap = abs(x - y)
        if (gap < 0.05 * maxOf(abs(x), abs(y)) || chance(a, b, gap) > 0.05) return Told(Verdict.Same, "No real difference: about ${q.m.say(x)} $when_ and ${q.m.say(y)} otherwise. It could be chance.", a.size, b.size)
        val more = x > y
        return Told(if (more) Verdict.More else Verdict.Less, "You ${if (more) q.m.more else q.m.less} $when_: about ${q.m.say(x)} against ${q.m.say(y)}, over ${a.size} and ${b.size} days. That doesn't prove one causes the other.", a.size, b.size)
    }

    /** How often a gap this big comes up when the same days are dealt out at random. Always the same for the same days. */
    private fun chance(a: List<Double>, b: List<Double>, gap: Double): Double {
        val all = (a + b).toDoubleArray(); val r = Random(7); var hit = 0; val sum = all.sum()
        repeat(2_000) { for (i in 0 until a.size) { val j = r.nextInt(i, all.size); val t = all[i]; all[i] = all[j]; all[j] = t }
            var s = 0.0; for (i in a.indices) s += all[i]; if (abs(s / a.size - (sum - s) / b.size) >= gap - 1e-9) hit++ }
        return hit / 2_000.0
    }
    private fun name(s: Split) = when (s) {
        is Split.High -> "on days with more ${s.m.label}"; is Split.Low -> "on days with less ${s.m.label}"; is Split.Has -> "on days with ${s.tag}"
        Split.Weekend -> "on weekends"; is Split.On -> "on ${s.d.name.lowercase().replaceFirstChar { it.uppercase() }}s"
    }

    /** Reads his short answer, like `sleep | more steps | same`. Null when it names something that isn't measured or was never seen, so nothing is made up. */
    fun read(raw: String, tags: Set<String>): Two? {
        val p = raw.lineSequence().map { it.trim().lowercase() }.firstOrNull { '|' in it }?.split('|')?.map { it.trim() } ?: return null; if (p.size < 2) return null
        fun measure(t: String) = Measure.entries.firstOrNull { it.label == t || it.name.lowercase() == t } ?: Measure.entries.firstOrNull { Regex(it.words).matches(t) }
        val m = measure(p[0]) ?: return null; val s = p[1]
        val split: Split = when {
            s == "weekend" || s == "weekends" -> Split.Weekend
            s.startsWith("more ") && measure(s.drop(5)) != null -> Split.High(measure(s.drop(5))!!)
            s.startsWith("less ") && measure(s.drop(5)) != null -> Split.Low(measure(s.drop(5))!!)
            else -> DayOfWeek.entries.firstOrNull { it.name.lowercase() == s.removeSuffix("s") }?.let { Split.On(it) }
                ?: s.replace(Regex("^(?:with|after|at|on|using|the)\\s+(?:(?:a|an|the|my)\\s+)?"), "").trim().takeIf { w -> w.length > 1 && tags.any { Regex("\\b${Regex.escape(w)}\\b").containsMatchIn(it) } }?.let { Split.Has(it) } ?: return null
        }
        if (split is Split.High && split.m == m && p.getOrNull(2) != "next" || split is Split.Low && split.m == m && p.getOrNull(2) != "next") return null
        return Two(m, split, p.getOrNull(2) == "next")
    }
}
