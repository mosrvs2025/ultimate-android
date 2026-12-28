package app.ultimate.alfie

import java.time.LocalDate
import kotlin.math.exp
import kotlin.math.ln

/** [cause] goes with [effect] on the same day, or the day before it when [before]. [with] and [without]: how often the effect was there on days with and without the cause. */
data class Link(val cause: String, val effect: String, val before: Boolean, val with: Double, val without: Double, val chance: Double, val days: Int) { val key get() = "$cause>$effect" }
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
    class Web(days: List<DayRow>, /** Links you said aren't true, by [Link.key]. */ val wrong: Set<String> = emptySet()) {
        val by = days.associateBy { it.day }
        private val cuts = Measure.entries.mapNotNull { m -> days.mapNotNull { it.values[m] }.sorted().takeIf { it.size >= 3 * FEW && it.first() < it.last() }?.let { v -> m to (v[v.size / 3] to v[v.size - 1 - v.size / 3]) } }.toMap()
        private val lows = cuts.keys.associateBy { low(it) }; private val highs = cuts.keys.associateBy { high(it) }
        /** The first day each record named anything. Before it nothing was written down, which is not the same as nothing happened: Android forgets which apps you used after a week. */
        private val since = HashMap<NoteKind, LocalDate>().also { m -> days.forEach { d -> d.by.forEach { (k, t) -> if (t.isNotEmpty()) m.merge(k, d.day) { a, b -> minOf(a, b) } } } }
        private val sources = HashMap<String, HashSet<NoteKind>>().also { m -> days.forEach { d -> d.by.forEach { (k, t) -> t.forEach { m.getOrPut(it) { HashSet() } += k } } } }
        private val tagged = days.count { it.tags.isNotEmpty() }
        /** In a year of days something has to come up more often to be worth looking at. */
        private val few = maxOf(FEW, days.size / 40)
        val things: List<String> = lows.keys.toList() + highs.keys + days.flatMap { it.tags }.groupingBy { it }.eachCount().filter { it.value >= few && tagged - it.value >= few }.keys.sorted()
        fun measured(thing: String) = thing in lows || thing in highs
        fun on(thing: String, d: LocalDate): Boolean? {
            val row = by[d] ?: return null
            lows[thing]?.let { m -> return row.values[m]?.let { it < cuts.getValue(m).first } }; highs[thing]?.let { m -> return row.values[m]?.let { it > cuts.getValue(m).second } }
            if (thing in row.tags) return true
            return if (row.tags.isEmpty() || sources[thing]?.none { k -> since[k]?.let { it <= d } == true } == true) null else false
        }
        internal val order = days.map { it.day }.distinct().sorted(); internal val before = order.map { d -> order.binarySearch(d.minusDays(1)) }.toIntArray()
        private val columns = HashMap<String, ByteArray>()
        /** [thing] on every day of [order]: 1 there, 0 not there, -1 not known. Kept, so a year of days is quick to go through. */
        @Synchronized internal fun column(thing: String) = columns.getOrPut(thing) { ByteArray(order.size) { when (on(thing, order[it])) { null -> -1; true -> 1; else -> 0 } } }
    }

    /** What goes with [effect], surest first. */
    fun to(web: Web, effect: String): List<Link> {
        val all = ArrayList<Link>(); val e = web.column(effect)
        for (cause in web.things) for (before in listOf(false, true)) {
            if (cause == effect || opposite(cause, effect)) continue
            var both = 0; var with = 0; var hit = 0; var n = 0
            val c = web.column(cause)
            for (i in e.indices) { if (e[i] < 0) continue; val at = if (before) web.before[i] else i; if (at < 0 || c[at] < 0) continue; n++; if (e[i] > 0) hit++; if (c[at] > 0) { with++; if (e[i] > 0) both++ } }
            if (with < FEW || n - with < FEW) continue
            all += Link(cause, effect, before, both.toDouble() / with, (hit - both).toDouble() / (n - with), chance(both, with, hit, n), n)
        }
        // The more things were compared, the surer each has to be (Benjamini and Hochberg).
        val sorted = all.sortedBy { it.chance }; val last = sorted.indices.lastOrNull { sorted[it].chance <= WRONG * (it + 1) / sorted.size } ?: return emptyList()
        return sorted.take(last + 1).filter { it.with - it.without >= GAP && it.key !in web.wrong }
    }

    /** The clearest links between everything measured and what goes with it, one for each pair. */
    fun all(web: Web, most: Int = 16): List<Link> = web.things.filter { web.measured(it) }.flatMap { to(web, it) }.groupBy { setOf(it.cause, it.effect) }.map { (_, l) -> l.minBy { it.chance } }.sortedBy { it.chance }.take(most)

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

/** A guess at why: what he says, what it rests on, and the link it blames. */
data class Because(val words: String, val from: Note, val blamed: Link)

/** "Why am I so tired?" The phone walks back along the links and hands him the finished chain, because left to loose facts he skips a step. Pure. */
object Why {
    private val ASKS = Regex("\\bwhy\\b|\\bhow come\\b|\\bwhat(?:'s| is|s)? (?:making|made|keeps?|kept) me\\b", RegexOption.IGNORE_CASE)
    private val CUES = listOf(
        Regex("\\b(?:tired|sleepy|exhausted|drained|worn out|groggy|no energy|wiped)\\b|\\b(?:sleep|slept|sleeping)\\b.*\\b(?:bad|badly|less|little|poorly|terribl[ey]|worse)\\b|\\b(?:bad|badly|little|less|worse|poorly|not|\\w+n't)\\b.*\\b(?:sleep|slept|sleeping)\\b", RegexOption.IGNORE_CASE) to Links.low(Measure.Sleep),
        Regex("\\b(?:on|use|using|used) my phone\\b|\\bscreen time\\b|\\bscrolling\\b", RegexOption.IGNORE_CASE) to Links.high(Measure.Screen),
        Regex("\\b(?:walk(?:ed|ing)?|move|moved|steps)\\b.*\\b(?:less|little|so few|barely)\\b|\\b(?:less|little|few|barely)\\b.*\\b(?:walk(?:ed|ing)?|steps)\\b|\\blazy\\b", RegexOption.IGNORE_CASE) to Links.low(Measure.Steps),
        Regex("\\b(?:can't|cannot|not|\\w+n't)\\b.*\\b(?:focus|concentrate)\\w*\\b", RegexOption.IGNORE_CASE) to Links.low(Measure.Focus))

    /** What a why is about, as one of the things in a day; null when it isn't one, or isn't about you. */
    fun of(said: String): String? = if (!ASKS.containsMatchIn(said) || !Notes.mine(said)) null else CUES.firstOrNull { it.first.containsMatchIn(said) }?.second

    /** The night before counts for today; the rest of today isn't over, so that is about yesterday. */
    fun day(thing: String, said: String, today: LocalDate): LocalDate = if (thing == Links.low(Measure.Sleep) && !Regex("\\byesterday\\b", RegexOption.IGNORE_CASE).containsMatchIn(said)) today else today.minusDays(1)

    /** What he says, and what it rests on; null when that day wasn't out of the ordinary, or nothing goes with it. Said by the phone: tried with scripts/brain/why.py, his brain left steps out. */
    fun answer(said: String, days: List<DayRow>, today: LocalDate, wrong: Set<String> = emptySet()): Because? {
        val thing = of(said) ?: return null; val day = day(thing, said, today); val web = Links.Web(days, wrong); if (web.on(thing, day) != true) return null
        val back = Links.back(web, thing, day); if (back.isEmpty()) return null
        val m = Measure.entries.first { thing == Links.low(it) || thing == Links.high(it) }; val night = m == Measure.Sleep && day == today
        fun at(ago: Int) = when (day.minusDays(ago.toLong())) { today -> "today"; today.minusDays(1) -> "yesterday"; else -> "the day before" }
        fun on(t: Trace) = if (web.measured(t.thing) && t.ago == 0 && day == today) "last night" else at(t.ago)
        val had = "${m.say(web.by.getValue(day).values.getValue(m))} of ${m.label}"; val way = back.mapIndexed { i, t -> (if (i == 0) "" else "then ") + "${t.thing} ${on(t)}" }.joinToString(", ")
        val l = back.last().link
        return Because("Probably $way. That's how you got to $had ${if (night) "last night" else at(0)}, ${if (thing == Links.low(m)) "less" else "more"} than usual for you. It has gone together like that before, so it's a good guess, not proof.",
            Note(m.kind, "${m.label.replaceFirstChar { it.uppercase() }}: ${if (thing == Links.low(m)) "less" else "more"} on ${Math.round(l.with * 100)}% of days with ${l.cause}${if (l.before) " the day before" else ""}, ${Math.round(l.without * 100)}% of other days, over ${l.days} days"), back.first().link)
    }

    private val NO = Regex("^(?:(?:no|nope|nah)\\b[,. ]*)?(?:(?:that|it)(?:'s| is| was)? ?(?:not|wasn't|isn't|wrong)\\b.*|wrong|not (?:it|true|why|that))[.! ]*$|^(?:no|nope|nah)[.! ]*$", RegexOption.IGNORE_CASE)
    /** "No, that's not it", said right after a guess. */
    fun denies(said: String) = NO.matches(said.trim().replace('\u2019', '\''))
}
