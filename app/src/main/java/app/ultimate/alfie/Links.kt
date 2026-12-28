package app.ultimate.alfie

import java.time.LocalDate
import kotlin.math.exp
import kotlin.math.ln

/** [cause] goes with [effect] on the same day, or the day before it when [before]. [with] and [without]: how often the effect was there on days with and without the cause. */
data class Link(val cause: String, val effect: String, val before: Boolean, val with: Double, val without: Double, val chance: Double, val days: Int)
/** One thing on the way back from what you asked about: it really was there, [ago] days before. */
data class Trace(val thing: String, val ago: Int, val link: Link)

/**
 * The web between the things in your days, as memory works: what keeps happening together gets linked, and asking about one thing wakes up what it is linked to.
 * Links are looked for only around what is asked, and have to beat chance more clearly the more things there are to compare, or a month with sixty songs in it
 * always has one that "makes you tired". It says what goes together, never that one causes the other. Pure. The idea was tried with scripts/brain/web.py.
 */
object Links {
    const val FEW = 5
    /** A gap smaller than this isn't worth saying, however sure it is. */ private const val GAP = 0.25
    /** Of the links it keeps, about this share may be chance. */ private const val WRONG = 0.10

    fun low(m: Measure) = "less ${m.label}"
    fun high(m: Measure) = "more ${m.label}"

    /** Whether each thing was there on a day; a day where it wasn't recorded has no answer. A measure counts as more or less in the outer thirds of your own days. */
    class Web(days: List<DayRow>) {
        val by = days.associateBy { it.day }
        private val cuts = Measure.entries.mapNotNull { m -> days.mapNotNull { it.values[m] }.sorted().takeIf { it.size >= 3 * FEW && it.first() < it.last() }?.let { v -> m to (v[v.size / 3] to v[v.size - 1 - v.size / 3]) } }.toMap()
        private val tagged = days.filter { it.tags.isNotEmpty() }.mapTo(HashSet()) { it.day }
        val things: List<String> = cuts.keys.flatMap { listOf(low(it), high(it)) } +
            days.flatMap { it.tags }.groupingBy { it }.eachCount().filter { it.value >= FEW && tagged.size - it.value >= FEW }.keys.sorted()
        fun measured(thing: String) = cuts.keys.any { thing == low(it) || thing == high(it) }
        fun on(thing: String, d: LocalDate): Boolean? {
            val row = by[d] ?: return null
            for ((m, c) in cuts) { if (thing == low(m)) return row.values[m]?.let { it < c.first }; if (thing == high(m)) return row.values[m]?.let { it > c.second } }
            return if (d in tagged) thing in row.tags else null
        }
    }

    /** What goes with [effect], surest first. */
    fun to(web: Web, effect: String): List<Link> {
        val all = ArrayList<Link>()
        for (cause in web.things) for (before in listOf(false, true)) {
            if (cause == effect || opposite(cause, effect)) continue
            var both = 0; var with = 0; var hit = 0; var n = 0
            for (d in web.by.keys) { val e = web.on(effect, d) ?: continue; val c = web.on(cause, if (before) d.minusDays(1) else d) ?: continue; n++; if (e) hit++; if (c) { with++; if (e) both++ } }
            if (with < FEW || n - with < FEW) continue
            all += Link(cause, effect, before, both.toDouble() / with, (hit - both).toDouble() / (n - with), chance(both, with, hit, n), n)
        }
        // The more things were compared, the surer each has to be (Benjamini and Hochberg).
        val sorted = all.sortedBy { it.chance }; val last = sorted.indices.lastOrNull { sorted[it].chance <= WRONG * (it + 1) / sorted.size } ?: return emptyList()
        return sorted.take(last + 1).filter { it.with - it.without >= GAP }
    }

    /** From [effect] on [day] back along the links, only to what really was there. The same day comes before the day before it, or a step in between is skipped. The first is what came first. */
    fun back(web: Web, effect: String, day: LocalDate, most: Int = 3): List<Trace> {
        val out = ArrayList<Trace>(); var at = effect; var ago = 0; val seen = hashSetOf(effect)
        while (out.size < most) {
            val l = to(web, at).filter { it.cause !in seen && web.on(it.cause, day.minusDays(ago + if (it.before) 1L else 0L)) == true }.minWithOrNull(compareBy({ it.before }, { it.chance })) ?: break
            if (l.before) ago++; out += Trace(l.cause, ago, l); seen += l.cause; at = l.cause
            // Something you did or had on is where it ends: what "led to" a shift is only chance.
            if (!web.measured(at)) break
        }
        return out.reversed()
    }

    private fun opposite(a: String, b: String) = a.startsWith("less ") && b == "more " + a.drop(5) || a.startsWith("more ") && b == "less " + a.drop(5)

    /** How rarely [both] or more would come up if the two had nothing to do with each other (Fisher's exact test). */
    fun chance(both: Int, with: Int, hit: Int, n: Int): Double {
        val lf = DoubleArray(n + 1).also { for (i in 1..n) it[i] = it[i - 1] + ln(i.toDouble()) }; fun pick(a: Int, b: Int) = lf[a] - lf[b] - lf[a - b]
        return (both..minOf(with, hit)).filter { with - it <= n - hit }.sumOf { exp(pick(hit, it) + pick(n - hit, with - it) - pick(n, with)) }.coerceAtMost(1.0)
    }
}
