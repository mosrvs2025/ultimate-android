package app.ultimate.alfie

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** A finished week, Sunday to Saturday, that ended on [end]. [words] is how he tells it; the [facts] are worked out here. */
data class Week(val end: LocalDate, val facts: List<Note>, val words: String = "")

/** The story of a week, from the days and the pages of the diary. Pure. */
object Weeks {
    /** Days of a week that have to be known before it is told, or compared with. */
    const val ENOUGH = 4
    /** The last week that is over on [today]. */
    fun end(today: LocalDate): LocalDate = generateSequence(today.minusDays(1)) { it.minusDays(1) }.first { it.dayOfWeek == DayOfWeek.SATURDAY }
    fun days(end: LocalDate): ClosedRange<LocalDate> = end.minusDays(6)..end
    fun name(d: LocalDate): String = d.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.US)
    private fun cap(s: String) = s.replaceFirstChar { it.uppercase() }

    /** What the week was made of, or nothing when too little of it is known. */
    fun facts(end: LocalDate, rows: List<DayRow>, pages: List<Page>): List<Note> {
        val week = rows.filter { it.day in days(end) }; val before = rows.filter { it.day in days(end.minusDays(7)) }; val mine = pages.filter { it.day in days(end) }.sortedBy { it.day }; val out = ArrayList<Note>()
        for (m in Measure.entries) {
            val l = week.mapNotNull { r -> r.values[m]?.let { r.day to it } }; if (l.size < ENOUGH || l.all { it.second <= 0 }) continue
            val mean = l.map { it.second }.average(); val old = before.mapNotNull { it.values[m] }
            // Compared a day at a time, so a week with a missing day isn't smaller for it.
            val than = old.takeIf { it.size >= ENOUGH }?.average()?.takeIf { it > 0 }?.let { ((mean / it - 1) * 100).roundToInt() }?.let { p -> if (abs(p) < 5) ", about the same as the week before" else ", ${abs(p)}% ${if (p > 0) "more" else "less"} than the week before" }.orEmpty()
            out += Note(m.kind, "${cap(m.label)}: ${m.say(mean)} a day$than")
            val top = l.maxBy { it.second }; if (l.size >= 5 && m != Measure.Pings && l.count { it.second >= top.second * 0.8 } == 1) out += Note(m.kind, "The most ${m.label} was on ${name(top.first)}: ${m.say(top.second)}")
        }
        // What you put in the calendar, and what came back on several days.
        mine.flatMap { p -> p.facts.filter { it.kind == NoteKind.Plans && !it.text.startsWith("Busy ") }.map { Note(it.kind, "${name(p.day)}: ${it.text}") } }.take(4).let { out += it }
        mine.filter { it.why.isNotBlank() }.forEach { out += Note(NoteKind.Told, "${name(it.day)}: ${it.why}") }
        return if (week.count { it.values.isNotEmpty() } < ENOUGH && mine.size < ENOUGH) emptyList() else out
    }

    /** The songs of the week: played on two days or more, most days first. [played] is each day's titles. */
    fun songs(played: Map<LocalDate, List<String>>): List<Pair<String, Int>> = played.values.flatMap { it.distinct() }.groupingBy { it }.eachCount().filter { it.value > 1 }.toList().sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first }).take(3)

    /** Up to [most] of the week's photos, spread over its days instead of all from one. */
    fun <T> spread(photos: List<Pair<LocalDate, T>>, most: Int = 6): List<T> {
        val days = photos.groupBy({ it.first }, { it.second }).toSortedMap(); val got = ArrayList<Pair<LocalDate, T>>(); var i = 0
        while (got.size < most && days.values.any { it.size > i }) { for ((d, l) in days) if (got.size < most && l.size > i) got += d to l[i]; i++ }
        return got.sortedBy { it.first }.map { it.second }
    }

    const val ASK = "You tell someone the story of their week, from notes. Three to five short, warm sentences, to them as \"you\". Use only what is in the notes. Never add a reason, a feeling, a name, a place or a number that isn't there. No greeting, no advice, no list."
    val TURNS = listOf("Health: Steps: 8,200 steps a day, 12% more than the week before\nHealth: The most steps was on Friday: 14,100 steps\nCalendar: Tuesday: Dentist was on the calendar at 2:00 PM", "You averaged 8,200 steps a day, 12% more than the week before, and Friday took you furthest with 14,100 steps. Tuesday had the dentist at 2:00 PM.")
}

/** When something stood out and he can't tell why, he asks. What you say goes on that page, and he brings it up when it happens again. Pure. */
object Wonder {
    /** Days he leaves between two questions. */
    const val APART = 3
    private fun kind(c: Clue) = c.key.split(':').take(2).takeIf { it[0] == "high" || it[0] == "low" }?.joinToString(":")
    /** Whether he asks about [p]. [asked]: the day he last asked, answered or not. */
    fun asks(p: Page, all: List<Page>, asked: LocalDate?): Boolean = p.say?.let { kind(it) } != null && p.why.isBlank() && again(p, all) == null && (asked == null || asked == p.day || asked <= p.day.minusDays(APART.toLong()))
    /** An earlier day that stood out the same way, and what you said about it. */
    fun again(p: Page, all: List<Page>): Page? { val k = p.say?.let { kind(it) } ?: return null; return all.filter { it.day < p.day && it.why.isNotBlank() && it.say?.let { s -> kind(s) } == k }.maxByOrNull { it.day } }
}
