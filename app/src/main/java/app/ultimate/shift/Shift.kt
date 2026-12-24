package app.ultimate.shift

import java.time.ZoneId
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
data class Shift(val start: Long, val end: Long? = null, val until: Long? = null, val turns: List<Turn> = emptyList(), val minutes: List<Int> = emptyList(), val said: Set<String> = emptySet(), val askedAt: Long = 0, /** What each hour is for, by when it begins: a job, or "" for nothing. */ val plan: Map<Long, String> = emptyMap()) {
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
    fun pick(s: Shift, now: Long, jobs: List<Job>, learned: Map<String, Float>, miles: Boolean, /** You said what this hour is for, so the pace asks nothing. */ settled: Boolean = false): Remark? {
        // One thing at a time.
        if (now - s.askedAt < 3 * ShiftMath.MIN) return null
        fun fresh(r: Remark?) = r?.takeIf { it.key !in s.said }
        s.until?.let { u -> if (u - now in 1..60 * ShiftMath.MIN && u - s.start > 3 * 60 * ShiftMath.MIN) fresh(Remark("last", if (u - now > 50 * ShiftMath.MIN) "Last hour! ${ShiftMath.num(s.steps)} steps so far." else "${ShiftMath.time(u - now)} to go. ${ShiftMath.num(s.steps)} steps so far."))?.let { return it } }
        val k = s.steps / 5000; if (k > 0) fresh(Remark("steps:$k", "${ShiftMath.num(k * 5000)} steps this shift! That's around ${ShiftMath.far(k * 5000, miles)}."))?.let { return it }
        if (now - s.askedAt < GAP || now - s.start < 10 * ShiftMath.MIN || now - (s.turns.lastOrNull()?.from ?: 0) < 12 * ShiftMath.MIN) return null
        val p = ShiftMath.pace(s, now, 10); val on = jobs.firstOrNull { it.name.equals(s.job, true) }; val g = ShiftMath.guess(p, jobs, learned)
        if (!settled && p >= 55f && g != null && !g.name.equals(s.job, true) && (on == null || on.rest || ShiftMath.usual(on, learned) < p * 0.55f)) {
            val since = ShiftMath.since(s, now); val rest = jobs.filter { !it.rest && it != g && it != on }.take(1)
            return Remark("move:${now / ShiftMath.GAPS}", "You're moving! ${ShiftMath.num(ShiftMath.steps(s, now - 10 * ShiftMath.MIN, now))} steps in 10 minutes. Are you on ${g.name}?", (listOf(g) + rest).map { it.name to job(it, since) } + ("Just busy" to "no"), true)
        }
        val pause = jobs.firstOrNull { it.rest }
        if (!settled && on != null && !on.rest && pause != null && ShiftMath.usual(on, learned) >= 25f && ShiftMath.pace(s, now, 12) < 5f)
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

/** Work handed out by the hour: sweeps from 7 to 8, carts from 8 to 9. */
object Hours {
    const val H = 60 * ShiftMath.MIN
    /** When the clock hour around [now] began. */
    fun of(now: Long, zone: ZoneId = ZoneId.systemDefault()): Long = java.time.Instant.ofEpochMilli(now).atZone(zone).truncatedTo(java.time.temporal.ChronoUnit.HOURS).toInstant().toEpochMilli()
    /** The whole hours of a shift. With no end known, up to the one after [now]. */
    fun all(s: Shift, now: Long, zone: ZoneId = ZoneId.systemDefault()): List<Long> {
        val first = of(s.start, zone).let { if (s.start - it <= 15 * ShiftMath.MIN) it else it + H }; val last = maxOf(s.until ?: 0, if (s.until == null) of(now, zone) + 2 * H else 0)
        return generateSequence(first) { it + H }.takeWhile { it + 40 * ShiftMath.MIN <= last }.take(16).toList()
    }
    private fun n(at: Long, zone: ZoneId, h24: Boolean) = java.time.Instant.ofEpochMilli(at).atZone(zone).hour.let { if (h24) it else (it + 11) % 12 + 1 }
    fun label(h: Long, zone: ZoneId, h24: Boolean) = "${n(h, zone, h24)} to ${n(h + H, zone, h24)}"

    /** Hour [h] was for [job], "" for nothing. Answered late, it still counts from the top of the hour; a break told of since then stays. */
    fun set(s: Shift, h: Long, job: String, now: Long): Shift {
        val p = s.copy(plan = s.plan + (h to job)); if (h > now) return p
        val at = maxOf(h, s.start); val j = job.ifBlank { null }; val later = s.turns.filter { it.from > at }; val current = now < h + H
        val after = when { current && later.isNotEmpty() && later.last().job != j -> later + Turn(now, j); !current && later.isEmpty() -> listOf(Turn(h + H, s.job)); else -> later }
        return p.copy(turns = s.turns.filter { it.from < at } + Turn(at, j) + after)
    }
    /** A new hour: on to what was planned for it, or to nothing said yet. What you had last hour isn't taken for granted. */
    fun turn(s: Shift, now: Long, zone: ZoneId = ZoneId.systemDefault()): Shift { val h = of(now, zone); val k = "turn:$h"
        if (k in s.said || h !in all(s, now, zone)) return s; val t = s.copy(said = s.said + k)
        return if ((s.turns.lastOrNull()?.from ?: 0) >= h || s.start > h) t else ShiftMath.on(t, s.plan[h]?.ifBlank { null }, h) }

    /** The question at the top of the hour, or a word on what was planned. Once each hour, and not when the hour is nearly over. */
    fun ask(s: Shift, now: Long, jobs: List<Job>, zone: ZoneId, h24: Boolean): Remark? {
        val h = of(now, zone); val k = "hour:$h"; if (k in s.said || h !in all(s, now, zone) || now - h > 40 * ShiftMath.MIN) return null
        val planned = s.plan[h]; val at = n(h, zone, h24); val till = n(h + H, zone, h24)
        if (planned != null) return if (planned.isBlank() || s.plan[h - H].equals(planned, true) || now - h > 10 * ShiftMath.MIN) null else Remark(k, "It's $at! You have ${planned.lowercase(Locale.ROOT)} till $till")
        val two = recent(s, jobs).take(2)
        return Remark(k, "It's ${label(h, zone, h24)}: ${two.joinToString(", ") { it.name.lowercase(Locale.ROOT) }} or nothing?", two.map { it.name to say(h, it.name) } + ("Nothing" to say(h, "")), true)
    }
    /** The ones you had most lately first, breaks aside. */
    fun recent(s: Shift, jobs: List<Job>): List<Job> { val last = s.plan.entries.sortedByDescending { it.key }.map { it.value.lowercase(Locale.ROOT) }.distinct(); val list = jobs.filter { !it.rest }; val two = list.sortedBy { j -> last.indexOf(j.name.lowercase(Locale.ROOT)).let { if (it < 0) 99 else it } }.take(2)
        // Always in the same order, so the buttons don't jump about.
        return list.filter { it in two } + list.filter { it !in two } }
    fun say(h: Long, job: String) = "hour|$h|$job"
    /** The hour of the shift someone means by "7". */
    fun named(s: Shift, n: Int, now: Long, zone: ZoneId): Long? = generateSequence(of(s.start, zone)) { it + H }.take(12).filter { it + H > now || it >= of(s.start, zone) }.firstOrNull { (java.time.Instant.ofEpochMilli(it).atZone(zone).hour - n) % 12 == 0 }
}

/** The hours you usually work, in minutes of the day, and on which days (1 is Monday). */
data class Usual(val from: Int, val to: Int, val days: Set<Int> = (1..7).toSet()) {
    /** The one that is on around [now] or comes next today, or null. One past midnight belongs to the day it began. */
    fun around(now: Long, zone: ZoneId): Pair<Long, Long>? { val today = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return listOf(today.minusDays(1), today).filter { it.dayOfWeek.value in days }.map { d -> fun at(x: java.time.LocalDate, m: Int) = x.atTime(m / 60, m % 60).atZone(zone).toInstant().toEpochMilli(); at(d, from) to at(if (to <= from) d.plusDays(1) else d, to) }.firstOrNull { it.second > now } }
    /** When the next one starts. */
    fun next(now: Long, zone: ZoneId): Long? { val today = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate(); return (0L..7L).map { today.plusDays(it) }.filter { it.dayOfWeek.value in days }.map { it.atTime(from / 60, from % 60).atZone(zone).toInstant().toEpochMilli() }.firstOrNull { it > now } }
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
