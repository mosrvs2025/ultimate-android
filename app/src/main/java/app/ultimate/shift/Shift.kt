package app.ultimate.shift

import java.util.Locale

/*
 * A shift at work: when, what you were on, and your steps by the minute. Everything is counted by the phone's own step counter and kept on the
 * phone. What you were on is only ever what you said; the phone may ask, and never decides it for you.
 */

/** Something you do at work. [pace] is a first idea of its steps a minute, until your own shifts say better. */
data class Job(val name: String, val pace: Float = 45f) {
    val rest get() = name.equals(BREAK, true)
    companion object {
        const val BREAK = "Break"
        val STARTERS = listOf(Job("Carts", 85f), Job("Sweeps", 45f), Job(BREAK, 3f))
        private fun plain(s: String) = s.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9 ]"), " ").trim().split(Regex("\\s+")).joinToString(" ") { it.removeSuffix("s") }
        /** The job someone means by [said], or null. */
        fun match(said: String, jobs: List<Job>): Job? { val p = plain(said); return if (p.isEmpty()) null else jobs.firstOrNull { plain(it.name) == p } ?: if (p in setOf("lunch", "my lunch", "my break", "a break", "lunch break", "my lunch break")) jobs.firstOrNull { it.rest } else null }
    }
}

/** From this moment on you were on [job]; null is "at work", nothing said. */
data class Turn(val from: Long, val job: String?)
/** One stretch on one job, with its steps. */
data class Span(val job: String?, val from: Long, val to: Long, val steps: Int) { val minutes get() = (to - from) / 60_000f; val pace get() = if (minutes < 1f) 0f else steps / minutes }

/** [minutes] holds the steps of each minute since [start]. [until] is when the calendar says it ends. [said] is what was already brought up, [askedAt] when. */
data class Shift(val start: Long, val end: Long? = null, val until: Long? = null, val turns: List<Turn> = emptyList(), val minutes: List<Int> = emptyList(), val said: Set<String> = emptySet(), val askedAt: Long = 0) {
    val steps get() = minutes.sum()
    val job get() = turns.lastOrNull()?.job
    fun lasted(now: Long) = ((end ?: now) - start).coerceAtLeast(0)
}

object ShiftMath {
    const val MIN = 60_000L
    /** A shift nobody ended is over after this long. */
    const val LONGEST = 16 * 60 * MIN
    /** One question of a kind in each of these. */
    const val GAPS = 30 * MIN

    /** Spreads [steps] taken between [from] and [to] over those minutes. Android hands them over in lumps. */
    fun add(s: Shift, from: Long, to: Long, steps: Int): Shift {
        if (steps <= 0 || to < s.start) return s
        val a = ((maxOf(from, s.start) - s.start) / MIN).toInt(); val b = ((to - s.start) / MIN).toInt().coerceAtLeast(a); if (b >= LONGEST / MIN) return s
        // What was walked before the shift began isn't part of it.
        val n = if (from < s.start && to > from) (steps * (to - s.start) / (to - from)).toInt() else steps
        val out = ArrayList(s.minutes); while (out.size <= b) out += 0
        val wide = b - a + 1; for (i in a..b) out[i] += n / wide + if (i - a < n % wide) 1 else 0
        return s.copy(minutes = out)
    }
    fun steps(s: Shift, from: Long, to: Long): Int { val a = ((from - s.start) / MIN).toInt().coerceAtLeast(0); val b = ((to - s.start + MIN - 1) / MIN).toInt().coerceAtMost(s.minutes.size); return if (b <= a) 0 else s.minutes.subList(a, b).sum() }
    /** Steps a minute over the last [n] minutes. */
    fun pace(s: Shift, now: Long, n: Int): Float { val m = minOf(n.toLong(), (now - s.start) / MIN); return if (m < 1) 0f else steps(s, now - m * MIN, now) / m.toFloat() }

    fun on(s: Shift, job: String?, at: Long): Shift {
        val t = at.coerceAtLeast(s.start); if (s.job.equals(job, true)) return s
        return s.copy(turns = s.turns.filter { it.from < t } + Turn(t, job))
    }
    fun spans(s: Shift, now: Long): List<Span> {
        val last = s.end ?: now; val at = (if (s.turns.firstOrNull()?.from == s.start) emptyList() else listOf(Turn(s.start, null))) + s.turns
        return at.mapIndexedNotNull { i, t -> val to = at.getOrNull(i + 1)?.from ?: last; if (to <= t.from) null else Span(t.job, t.from, to, 0) }
            .let { l -> // Each minute belongs to one stretch, so they add up to the whole.
                val n = IntArray(l.size); s.minutes.forEachIndexed { i, v -> val t = s.start + i * MIN; val k = l.indexOfLast { it.from <= t }.coerceAtLeast(0); if (n.isNotEmpty()) n[k] += v }; l.mapIndexed { i, x -> x.copy(steps = n[i]) } }
    }
    /** Time and steps for each job, the longest first. */
    fun byJob(s: Shift, now: Long): List<Pair<String?, Span>> = spans(s, now).groupBy { it.job?.lowercase(Locale.ROOT) }.values.map { l -> l.first().job to Span(l.first().job, 0, l.sumOf { it.to - it.from }, l.sumOf { it.steps }) }.sortedByDescending { it.second.to }
    /** The 60 minutes with the most steps: when they began, and how many. */
    fun busiest(s: Shift): Pair<Long, Int>? { val m = s.minutes; if (m.size < 60) return null; var sum = m.subList(0, 60).sum(); var best = sum; var at = 0; for (i in 60 until m.size) { sum += m[i] - m[i - 60]; if (sum > best) { best = sum; at = i - 59 } }; return if (best == 0) null else s.start + at * MIN to best }

    /** Your own steps a minute on each job (lower case), from at least 20 minutes of it. */
    fun learned(all: List<Shift>, now: Long): Map<String, Float> = all.flatMap { spans(it, now) }.filter { it.job != null }.groupBy { it.job!!.lowercase(Locale.ROOT) }.mapNotNull { (j, l) -> val m = l.sumOf { it.minutes.toDouble() }; if (m < 20) null else j to (l.sumOf { it.steps } / m).toFloat() }.toMap()
    fun usual(j: Job, learned: Map<String, Float>) = learned[j.name.lowercase(Locale.ROOT)] ?: j.pace
    /** The job this pace is most like, breaks aside. */
    fun guess(pace: Float, jobs: List<Job>, learned: Map<String, Float>): Job? = jobs.filter { !it.rest }.minByOrNull { kotlin.math.abs(kotlin.math.ln((usual(it, learned) + 3f) / (pace + 3f))) }
    /** When the walking that is going on now began, no earlier than the last change of job and an hour ago. */
    fun since(s: Shift, now: Long): Long {
        val floor = maxOf(s.turns.lastOrNull()?.from ?: s.start, now - 60 * MIN); var t = now
        while (t - 5 * MIN >= floor && steps(s, t - 5 * MIN, t) >= 5 * 35) t -= 5 * MIN
        return t.coerceAtLeast(s.start)
    }

    /** A rough distance: about 2,250 steps to a mile. */
    fun far(steps: Int, miles: Boolean): String = String.format(Locale.US, "%.1f", steps / 2250f * if (miles) 1f else 1.609f) + if (miles) " mi" else " km"
    fun milesHere(l: Locale = Locale.getDefault()) = l.country in setOf("US", "GB", "LR", "MM")
    fun num(n: Int): String = String.format(Locale.US, "%,d", n)
    fun time(ms: Long): String { val m = ms / MIN; return if (m < 60) "$m min" else if (m % 60 == 0L) "${m / 60} h" else "${m / 60} h ${m % 60} min" }

    /** Moves the start, keeping every step at the time it was taken. */
    fun startAt(s: Shift, at: Long, now: Long): Shift {
        val t = at.coerceIn(now - LONGEST + MIN, now); val d = ((s.start - t) / MIN).toInt(); if (d == 0) return s
        return s.copy(start = s.start - d * MIN, minutes = if (d > 0) List(d) { 0 } + s.minutes else s.minutes.drop(-d), turns = s.turns.map { it.copy(from = it.from.coerceAtLeast(s.start - d * MIN)) }.let { l -> l.filterIndexed { i, x -> l.getOrNull(i + 1)?.from != x.from } })
    }
}

/** What there is to say at work. [act] of a choice is for [Shifts.act]. */
data class Remark(val key: String, val text: String, val choices: List<Pair<String, String>> = emptyList(), /** Asks something, and waits its turn. */ val asks: Boolean = false)

object ShiftTalk {
    const val GAP = 25 * ShiftMath.MIN

    fun job(j: Job, since: Long) = "job|$since|${j.name}"

    /** The one thing worth saying now, or null. Every line rests on the steps, the clock or your calendar. */
    fun pick(s: Shift, now: Long, jobs: List<Job>, learned: Map<String, Float>, miles: Boolean): Remark? {
        fun fresh(r: Remark?) = r?.takeIf { it.key !in s.said }
        s.until?.let { u -> if (u - now in 1..60 * ShiftMath.MIN && u - s.start > 3 * 60 * ShiftMath.MIN) fresh(Remark("last", if (u - now > 50 * ShiftMath.MIN) "Last hour! ${ShiftMath.num(s.steps)} steps so far." else "${ShiftMath.time(u - now)} to go. ${ShiftMath.num(s.steps)} steps so far."))?.let { return it } }
        val k = s.steps / 5000; if (k > 0) fresh(Remark("steps:$k", "${ShiftMath.num(k * 5000)} steps this shift! That's around ${ShiftMath.far(k * 5000, miles)}."))?.let { return it }
        if (now - s.askedAt < GAP || now - s.start < 10 * ShiftMath.MIN || now - (s.turns.lastOrNull()?.from ?: 0) < 12 * ShiftMath.MIN) return null
        val p = ShiftMath.pace(s, now, 10); val on = jobs.firstOrNull { it.name.equals(s.job, true) }; val g = ShiftMath.guess(p, jobs, learned)
        if (p >= 55f && g != null && !g.name.equals(s.job, true) && (on == null || on.rest || ShiftMath.usual(on, learned) < p * 0.55f)) {
            val since = ShiftMath.since(s, now); val rest = jobs.filter { !it.rest && it != g && it != on }.take(1)
            return Remark("move:${now / ShiftMath.GAPS}", "You're moving! ${ShiftMath.num(ShiftMath.steps(s, now - 10 * ShiftMath.MIN, now))} steps in 10 minutes. Are you on ${g.name}?", (listOf(g) + rest).map { it.name to job(it, since) } + ("Just busy" to "no"), true)
        }
        val pause = jobs.firstOrNull { it.rest }
        if (on != null && !on.rest && pause != null && ShiftMath.usual(on, learned) >= 25f && ShiftMath.pace(s, now, 12) < 5f)
            return Remark("still:${now / ShiftMath.GAPS}", "Quiet for a while. Taking a break?", listOf("On a break" to job(pause, now - 12 * ShiftMath.MIN), "Still on ${on.name}" to "no"), true)
        // Three hours on your feet with no break told of.
        val lastRest = ShiftMath.spans(s, now).lastOrNull { j -> jobs.any { it.rest && it.name.equals(j.job, true) } }?.to ?: s.start
        if (now - lastRest >= 180 * ShiftMath.MIN && ShiftMath.steps(s, now - 180 * ShiftMath.MIN, now) >= 180 * 20) return fresh(Remark("water:${lastRest / ShiftMath.MIN}", "Three hours without a break, and ${ShiftMath.num(ShiftMath.steps(s, now - 180 * ShiftMath.MIN, now))} steps. Get some water?", if (pause == null) emptyList() else listOf("On a break" to job(pause, now), "Later" to "no"), true))
        return null
    }

    /** How it went, once it is over. [before] are earlier shifts. */
    fun recap(s: Shift, before: List<Shift>, miles: Boolean): String {
        val end = s.end ?: return ""; val top = ShiftMath.byJob(s, end).firstOrNull { it.first != null && !it.first.equals(Job.BREAK, true) }
        val best = before.isNotEmpty() && s.steps > before.maxOf { it.steps } && before.size >= 3
        return "${ShiftMath.time(s.lasted(end))}, ${ShiftMath.num(s.steps)} steps, around ${ShiftMath.far(s.steps, miles)}." + (top?.let { " Mostly ${it.first}." } ?: "") + if (best) " Your most steps in a shift yet!" else ""
    }
}

/** Whether a shift should begin or end, from where you are and what the calendar says. */
object ShiftSensing {
    enum class Do { Begin, AskBegin, End, AskEnd }
    /** [here] is whether you are at the place you marked as work; null when it can't be known. [from]..[to] is work on the calendar around now. */
    fun decide(now: Long, s: Shift?, here: Boolean?, awaySince: Long?, from: Long?, to: Long?, declined: Boolean): Do? {
        if (s == null) { val due = from != null && to != null && now in from - 20 * ShiftMath.MIN until to - 10 * ShiftMath.MIN
            return if (declined || here == false) null else if (here == true && due) Do.Begin else if (here == true || due && now >= from!!) Do.AskBegin else null }
        if (now - s.start > ShiftMath.LONGEST) return Do.End
        if (here == false && awaySince != null && now - awaySince >= 12 * ShiftMath.MIN) return Do.End
        return if (here == null && s.until != null && now - s.until in 10 * ShiftMath.MIN..180 * ShiftMath.MIN && "over" !in s.said) Do.AskEnd else null
    }
}
