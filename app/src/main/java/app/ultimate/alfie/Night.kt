package app.ultimate.alfie

import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs

/** One thing worked out from your days. [key] is this one finding, so he never says it twice; [weight] is how much it is worth saying. */
data class Clue(val key: String, val text: String, val kinds: List<NoteKind>, val weight: Float)

/**
 * A page of his diary: what happened, worked out from your records, and [words], how he tells it. [mine]: you rewrote it, so he leaves it alone.
 * [say] is the one thing for the morning, or null when nothing stood out. [why] is what you said it came from.
 */
data class Page(val day: LocalDate, val facts: List<Note>, val words: String = "", val mine: Boolean = false, val say: Clue? = null, val why: String = "")

/** What he makes of your days at night. All the counting and comparing is done here; his brain only puts it into words, and those are checked. Pure. */
object Night {
    /** So many days have to be known before "usual" means anything. */
    const val KNOWN = 10
    private fun List<Double>.middle() = sorted().let { if (it.size % 2 == 1) it[it.size / 2] else (it[it.size / 2 - 1] + it[it.size / 2]) / 2 }
    private fun cap(s: String) = s.replaceFirstChar { it.uppercase() }

    /** What stood out about [day], strongest first. */
    fun clues(day: LocalDate, rows: List<DayRow>): List<Clue> {
        val now = rows.firstOrNull { it.day == day } ?: return emptyList(); val before = rows.filter { it.day < day && it.day >= day.minusDays(30) }; val out = ArrayList<Clue>()
        for ((m, v) in now.values) {
            val l = before.mapNotNull { it.values[m] }; if (l.size < KNOWN) continue
            val mid = l.middle(); val gap = abs(v - mid); if (gap < least(m)) continue
            val over = l.count { it < v }; val under = l.count { it > v }
            // Beyond nine of ten of your days, and not by a hair.
            if (over >= l.size * 0.9 && gap >= mid * 0.2) out += Clue("high:$m:$day", "${cap(m.label)}: ${m.say(v)}, more than on ${among(over, l.size)}.", listOf(m.kind), 1f + over.toFloat() / l.size)
            else if (under >= l.size * 0.9 && gap >= mid * 0.2) out += Clue("low:$m:$day", "${cap(m.label)}: ${m.say(v)}, less than on ${among(under, l.size)}.", listOf(m.kind), 1f + under.toFloat() / l.size)
            // Several days the same way.
            fun run(side: (Double) -> Boolean): Int { var n = 0; var d = day; while (true) { val x = rows.firstOrNull { it.day == d }?.values?.get(m) ?: break; if (!side(x)) break; n++; d = d.minusDays(1) }; return n }
            val up = run { it > mid + least(m) / 2 }; val down = run { it < mid - least(m) / 2 }; val n = maxOf(up, down)
            if (n in 4..14) out += Clue("run:$m:${if (up > down) "up" else "down"}:${day.minusDays(n - 1L)}", "${cap(m.label)} has been ${if (up > down) "above" else "below"} your usual ${m.say(mid)} for $n days in a row.", listOf(m.kind), 2f + n * 0.05f)
        }
        return out.sortedByDescending { it.weight }
    }
    private fun among(n: Int, of: Int) = if (n == of) "any of the $of days before" else "$n of the $of days before"
    /** A smaller difference than this is nothing to bring up. */
    private fun least(m: Measure) = when (m) { Measure.Sleep -> 0.75; Measure.Steps -> 1_500.0; Measure.Screen, Measure.Music -> 30.0; Measure.Pings -> 20.0; Measure.Focus -> 20.0; Measure.Photos -> 5.0; Measure.Driving -> 20.0 }

    /** The links worth looking for. Only a few, because the more you look for, the more you find by chance. */
    private val PAIRS = listOf(Two(Measure.Sleep, Split.High(Measure.Steps), true), Two(Measure.Sleep, Split.High(Measure.Screen), true), Two(Measure.Steps, Split.High(Measure.Sleep)), Two(Measure.Screen, Split.Low(Measure.Sleep)), Two(Measure.Focus, Split.High(Measure.Sleep)), Two(Measure.Focus, Split.High(Measure.Pings)))
    /** Two things that go together. Much surer than for a question you ask, since nobody asked for this one. */
    fun links(rows: List<DayRow>): List<Clue> = PAIRS.mapNotNull { q -> val t = TwoThings.answer(q, rows, 0.005, 8); if (t.verdict == Verdict.More || t.verdict == Verdict.Less) Clue("link:${q.m}:${q.split}:${q.next}:${t.verdict}", t.text, TwoTalk.kinds(q), 3f) else null }

    /** The one thing for the morning: the strongest he hasn't [said]. Often there is none, and then he says nothing. */
    fun pick(day: LocalDate, rows: List<DayRow>, said: Collection<String>): Clue? = (links(rows) + clues(day, rows)).filter { it.key !in said }.maxByOrNull { it.weight }

    const val ASK = "You write one page of a diary for someone, from notes about their day. Two to four short, warm sentences, to them as \"you\". Use only what is in the notes. Never add a reason, a feeling, a name, a place or a number that isn't there. No greeting, no advice, no list."
    val TURNS = listOf("Steps: 11,200 steps\nCalendar: Dentist was on the calendar at 2:00 PM\nMusic: played Harvest Moon by Neil Young", "You covered 11,200 steps, with the dentist at 2:00 PM somewhere in the middle. Harvest Moon by Neil Young was playing.")
    fun ask(facts: List<Note>) = facts.joinToString("\n") { "${it.kind.label}: ${it.text}" }

    /** His words, or null when there is something in them that isn't in the [facts]: a number, or a name. Then the facts are shown as they are. */
    fun checked(raw: String?, facts: List<Note>): String? {
        val t = raw?.trim()?.replace(Regex("\\s+"), " ")?.trim('"')?.takeIf { it.length in 20..700 } ?: return null; val all = ask(facts).lowercase(Locale.ROOT)
        val had = NUMBER.findAll(all).map { it.value.replace(",", "").trimEnd('.') }.toSet()
        if (NUMBER.findAll(t).any { it.value.replace(",", "").trimEnd('.') !in had }) return null
        // A capital that doesn't begin a sentence is a name, a day or a title.
        if (NAME.findAll(t).any { val w = it.groupValues[1]; w.lowercase(Locale.ROOT) !in all && w !in FREE }) return null
        if (COUNT.findAll(t).any { it.value.lowercase(Locale.ROOT) !in all }) return null
        return t
    }
    private val NUMBER = Regex("\\d[\\d,.]*"); private val NAME = Regex("(?<![.!?\u201c\"] )(?<!^)(?<=[ (\u201c\"])(\\p{Lu}[\\p{L}'’]+)"); private val FREE = setOf("I", "You", "Your", "I'm")
    private val COUNT = Regex("\\b(?:three|four|five|six|seven|eight|nine|ten|eleven|twelve|dozens?|hundreds?|thousands?)\\b", RegexOption.IGNORE_CASE)

    /** What he says in the morning. Asked "why?", the page has what it rests on. */
    fun morning(p: Page): String? = p.say?.let { c -> if (c.key.startsWith("link:")) "I noticed something. ${c.text}" else if (c.key.startsWith("run:")) c.text else "Yesterday stood out. ${c.text}" }
}

/** The pages, newest first. Pure; [DiaryStore] keeps them, on the phone only. */
object Diary {
    const val MOST = 800
    /** One you rewrote is never written over, and one you threw away doesn't come back. */
    fun put(all: List<Page>, p: Page, gone: Set<LocalDate> = emptySet()): List<Page> = if (p.day in gone || all.any { it.day == p.day && it.mine } && !p.mine) all else (all.filter { it.day != p.day } + p).sortedByDescending { it.day }.take(MOST)
    fun text(p: Page) = p.words.ifBlank { p.facts.joinToString("\n") { it.text } }
    fun find(all: List<Page>, words: String): List<Page> { val w = words.lowercase(Locale.ROOT).split(Regex("\\s+")).filter { it.isNotBlank() }; if (w.isEmpty()) return all; return all.filter { p -> val t = (text(p) + "\n" + p.why + "\n" + p.facts.joinToString("\n") { it.text }).lowercase(Locale.ROOT); w.all { it in t } } }
}
