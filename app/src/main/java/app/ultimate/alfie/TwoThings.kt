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
    fun say(v: Double) = if (unit == "h") "${v.toInt()} h ${((v - v.toInt()) * 60).toInt()} min" else if (unit == "min" && v >= 59.5) Math.round(v).let { "${it / 60} h" + if (it % 60 > 0) " ${it % 60} min" else "" } else "${"%,d".format(java.util.Locale.US, Math.round(v))} $unit"
}

/** One finished day: what was measured, and what was in it (people, artists, apps, places and calendar entries, in lower case). A measure that wasn't recorded is missing, never 0. */
data class DayRow(val day: LocalDate, val values: Map<Measure, Double>, val tags: Set<String> = emptySet(), /** The same tags by the record they come from, when that is known. */ val by: Map<NoteKind, Set<String>> = emptyMap())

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

    /** [sure]: how rarely chance alone may do this; [few]: how many days of each kind it takes. */
    fun answer(q: Two, days: List<DayRow>, sure: Double = 0.05, few: Int = FEW): Told {
        val by = days.associateBy { it.day }; val mid = when (val s = q.split) { is Split.High -> s.m; is Split.Low -> s.m; else -> null }?.let { m -> days.mapNotNull { it.values[m] }.takeIf { it.isNotEmpty() }?.middle() }
        fun fits(d: DayRow): Boolean? = when (val s = q.split) {
            is Split.High -> d.values[s.m]?.let { it > mid!! }; is Split.Low -> d.values[s.m]?.let { it < mid!! }
            is Split.Has -> d.tags.any { it == s.tag.lowercase() || Regex("\\b${Regex.escape(s.tag.lowercase())}\\b").containsMatchIn(it) }
            Split.Weekend -> d.day.dayOfWeek >= DayOfWeek.SATURDAY; is Split.On -> d.day.dayOfWeek == s.d
        }
        val a = ArrayList<Double>(); val b = ArrayList<Double>()
        for (d in days) { val v = (if (q.next) by[d.day.plusDays(1)] else d)?.values?.get(q.m) ?: continue; when (fits(d)) { true -> a += v; false -> b += v; null -> {} } }
        val when_ = name(q.split) + if (q.next) ", the day after," else ""
        if (a.size < few || b.size < few) return Told(Verdict.TooFew, "I can't tell yet: only ${minOf(a.size, b.size)} days to go on for one side, and I want at least $few.", a.size, b.size)
        val x = a.average(); val y = b.average(); val gap = abs(x - y)
        if (gap < 0.05 * maxOf(abs(x), abs(y)) || chance(a, b, gap) > sure) return Told(Verdict.Same, "No real difference: about ${q.m.say(x)} $when_ and ${q.m.say(y)} otherwise. It could be chance.", a.size, b.size)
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

/** Puts the records of a month into rows. Before the first record of something it wasn't kept, so those days say nothing about it instead of "none". Pure. */
class DayRows(private val first: LocalDate, private val today: LocalDate) {
    private val values = HashMap<LocalDate, HashMap<Measure, Double>>(); private val tags = HashMap<LocalDate, HashMap<NoteKind, HashSet<String>>>()
    fun put(m: Measure, d: LocalDate, v: Double) { if (d >= first && d < today) values.getOrPut(d) { HashMap() }[m] = v }
    fun counted(m: Measure, all: List<Pair<LocalDate, Double>>) {
        val l = all.filter { it.first >= first && it.first < today }; val start = l.minOfOrNull { it.first } ?: return; val sum = l.groupBy({ it.first }, { it.second })
        // The first day may have begun halfway.
        var d = if (start == first) start else start.plusDays(1); while (d < today) { put(m, d, sum[d]?.sum() ?: 0.0); d = d.plusDays(1) }
    }
    fun tag(d: LocalDate, t: String, from: NoteKind) { if (t.isNotBlank() && d >= first && d < today) tags.getOrPut(d) { HashMap() }.getOrPut(from) { HashSet() } += t.trim().lowercase().take(60) }
    fun rows(): List<DayRow> = generateSequence(first) { it.plusDays(1) }.takeWhile { it < today }.map { d -> val t = tags[d].orEmpty(); DayRow(d, values[d].orEmpty(), t.values.flatMapTo(HashSet()) { it }, t) }.filter { it.values.isNotEmpty() || it.tags.isNotEmpty() }.toList()
}

/** What his brain is asked, to find which two things a question is about. Tried with scripts/brain/two.py. */
object TwoTalk {
    private val TURN = Regex("\\b(?:more|less|fewer|better|worse|longer|shorter|affects?|help|hurt|mess|after|when|whenever|on days|weekends?|(?:mon|tues|wednes|thurs|fri|satur|sun)days?)\\b", RegexOption.IGNORE_CASE)
    private val GOAL = Regex("\\b(?:enough|than (?:last|usual|before|yesterday)|lately|this (?:week|month)|last (?:night|week|month)|yesterday|today|tonight|tomorrow|what|who|where)\\b", RegexOption.IGNORE_CASE)
    private val YESNO = Regex("^(?:so |and |hey |ok |okay |but |well )*(?:do|does|did|am|is|are|how|will|would|has|have)\\b", RegexOption.IGNORE_CASE)
    /** Whether [said] compares two things about you. A plain "am I sleeping worse lately" does not. */
    fun asks(said: String): Boolean = said.trim().let { t -> Notes.mine(t) && t.length < 200 && YESNO.containsMatchIn(t) && TURN.containsMatchIn(t) && !GOAL.containsMatchIn(t) && Measure.entries.any { Regex("\\b(?:sleeping|walking|scrolling|${it.words})\\b", RegexOption.IGNORE_CASE).containsMatchIn(t) } }
    const val ASK = """Turn a question about someone's days into one line: measure | split | when.
measure is one of: sleep, steps, screen time, notifications, music and videos, focus, photos, driving.
split is one of: more <measure>, less <measure>, weekend, a weekday like monday, or with <a person, place, artist, app or event from the question>.
when is next if the question is about the day or night after, else same.
If the measure is not in the list, write: none."""
    val TURNS = listOf("Do I sleep better on days I walk more?", "sleep | more steps | same", "Am I on my phone more on Sundays?", "screen time | sunday | same", "Do I sleep worse the night after seeing Kim?", "sleep | with kim | next",
        "Does coffee make me happier?", "none", "Do I focus better when I listen to Daft Punk?", "focus | with daft punk | same")
    /** Which records an answer to [q] rests on. */
    fun kinds(q: Two): List<NoteKind> = listOfNotNull(q.m.kind, (q.split as? Split.High)?.m?.kind, (q.split as? Split.Low)?.m?.kind).distinct()
}
