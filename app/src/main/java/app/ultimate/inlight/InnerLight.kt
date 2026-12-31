package app.ultimate.inlight

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt

/**
 * What the light may do. Flashing light can set off a seizure, also in people who never had one, and closed eyes don't protect from it. So these hold
 * whatever a session, a song or a setting asks for. They follow Schwartzman and others, PLoS One 2026, where it gives a rule, and are stricter where it
 * leaves one open. No speed is safe for everybody: staying under [FASTEST] only keeps out of the range where most sensitive people react, 15 to 20 a second.
 */
object LightRules {
    const val SLOWEST = 7.0; const val FASTEST = 12.0
    /** The part of each flash the light is on. */ const val ON = 0.3
    const val FIRST_S = 60; const val MOST_S = 600
    /** After this many days the health questions are asked again. */ const val ASK_AGAIN_DAYS = 90L
    fun hz(x: Double) = if (x.isFinite()) x.coerceIn(SLOWEST, FASTEST) else SLOWEST

    /** Asked once, then again after [ASK_AGAIN_DAYS]. One yes and it never flashes; the slow light and the sound stay. */
    val ever = listOf(
        "Have you ever had a seizure or been told you have epilepsy?",
        "Does a parent, brother, sister or child of yours have epilepsy or react to flashing light?",
        "Do you get migraines, or has flashing light ever made you feel ill?",
        "Have you passed out without knowing why, or had a head injury in the last year?",
        "Have you had psychosis, or seen or heard things that weren't there?",
        "Are you pregnant?",
        "Do you have a heart condition, a pacemaker or an eye disease?",
        "Do you take medicine that can make seizures more likely, or did you just change or stop one? If you aren't sure, answer yes and ask your doctor.",
        "Are you under 18?")
    /** Asked every time. Each has to be true. */
    val now = listOf("I slept enough last night", "No alcohol or drugs today", "I'm sitting or lying down, not in water, and not driving", "I feel well")
    fun mayFlash(yes: List<Boolean?>, askedDaysAgo: Long) = yes.size == ever.size && yes.all { it == false } && askedDaysAgo in 0..ASK_AGAIN_DAYS
    fun ready(now: List<Boolean>) = now.size == this.now.size && now.all { it }
}

/** A stretch of a session. [from] and [to] flashes a second, or 0 for none: then the light only swells slowly with the breath. */
data class LightPart(val seconds: Int, val from: Double, val to: Double, val strength: Double, val say: String? = null)

data class LightPlan(val name: String, val parts: List<LightPart>) { val seconds get() = parts.sumOf { it.seconds }
    data class At(val part: Int, val hz: Double, val strength: Double)
    /** What the light does [t] seconds in, or null when it is over. It never comes or goes suddenly. */
    fun at(t: Double): At? { if (t < 0) return null; var s = 0.0; parts.forEachIndexed { i, p -> if (t < s + p.seconds) { val into = t - s; val q = into / p.seconds; val soft = minOf(1.0, into / EASE, (p.seconds - into) / EASE)
        return At(i, if (p.from == 0.0) 0.0 else LightRules.hz(p.from + (p.to - p.from) * q), p.strength.coerceIn(0.0, 1.0) * soft.coerceAtLeast(0.0)) }; s += p.seconds }; return null }

    companion object { const val EASE = 5.0
        /** The first time: a minute, weak, so you find out how it is. */
        val first = LightPlan("First look", listOf(LightPart(15, 0.0, 0.0, 0.3, "Breathe in as it gets brighter"), LightPart(30, 10.0, 10.0, 0.3, "Keep your eyes closed"), LightPart(15, 0.0, 0.0, 0.3, "And back")))
        /** Every speed twice, in an order that leaves out the order's own effect. You tap when it gets strong. */
        fun finder() = LightPlan("Find my speed", listOf(LightPart(15, 0.0, 0.0, 0.5, "Tap whenever it gets strong")) + listOf(10.0, 8.0, 12.0, 9.0, 11.0).let { it + it.reversed() }.flatMap { listOf(LightPart(20, it, it, 0.5), LightPart(5, 0.0, 0.0, 0.3)) } + LightPart(15, 0.0, 0.0, 0.4, "Slowly back"))
        fun calm(best: Double) = LightPlan("Drift", listOf(LightPart(45, 0.0, 0.0, 0.5, "Breathe with the light"), LightPart(100, 9.0, 8.0, 0.4), LightPart(30, 0.0, 0.0, 0.4), LightPart(100, 8.0, best, 0.45), LightPart(60, 0.0, 0.0, 0.4, "Slowly back")))
        fun deep(best: Double) = LightPlan("Dive", listOf(LightPart(30, 0.0, 0.0, 0.5, "Breathe with the light"), LightPart(90, best - 1.5, best, 0.6), LightPart(25, 0.0, 0.0, 0.3), LightPart(120, best, best, 0.8), LightPart(25, 0.0, 0.0, 0.3), LightPart(100, best, best + 1.5, 0.8), LightPart(60, 0.0, 0.0, 0.4, "Slowly back")))
        /** No flashing at all: for everybody, and for whoever may not have the rest. */
        val still = LightPlan("Slow light", listOf(LightPart(300, 0.0, 0.0, 0.6, "Breathe in as it gets brighter"))) } }

/** Slow breathing, six a minute: in for four seconds, out for six. */
object Breath { const val S = 10.0; private const val IN = 4.0
    /** 0 empty, 1 full. */ fun full(t: Double): Double { val x = ((t % S) + S) % S; return if (x < IN) (1 - cos(PI * x / IN)) / 2 else (1 + cos(PI * (x - IN) / (S - IN))) / 2 } }

/** Says when the light goes on and off. Speeds glide without a flash that comes too early: it counts turns, not seconds. */
class Flasher(private val plan: LightPlan) { private var turn = 0.0; private var was = 0.0
    /** The light at [t] seconds: 0 off, up to 1. Ask again and again with a growing [t]. */
    fun light(t: Double): Double { val a = plan.at(t) ?: return 0.0; val step = (t - was).coerceIn(0.0, 0.5); was = t; if (a.hz == 0.0) { turn = 0.0; return a.strength * (0.12 + 0.88 * Breath.full(t)) }
        turn = (turn + step * a.hz) % 1.0; return if (turn < LightRules.ON) a.strength * (0.7 + 0.3 * Breath.full(t)) else 0.0 }
    /** Seconds from [t] until it has to change. */
    fun next(t: Double): Double { val a = plan.at(t) ?: return 0.0; return if (a.hz == 0.0) 0.05 else ((if (turn < LightRules.ON) LightRules.ON else 1.0) - turn) / a.hz } }

/** Which speed is strongest for you, from when you tapped. Nobody's best is known beforehand; most people's is near ten. */
class LightTaste(private val secs: DoubleArray = DoubleArray(BINS), private val taps: DoubleArray = DoubleArray(BINS)) {
    fun saw(hz: Double, seconds: Double) { bin(hz)?.let { secs[it] += seconds } }
    /** Only one counts within three seconds: tapping fast isn't seeing more. */ private var last = -9.0
    fun tap(hz: Double, t: Double) { if (t - last < 3 && t >= last) return; last = t; bin(hz)?.let { taps[it] += 1.0 } }
    private fun bin(hz: Double) = if (hz < LightRules.SLOWEST) null else (hz - LightRules.SLOWEST).roundToInt().coerceIn(0, BINS - 1)
    /** Seconds with flashes so far. */ val seen get() = secs.sum()
    /** Tried enough, at different speeds, to say anything. Until then it is ten. */ val known get() = seen >= 150 && taps.sum() >= 5 && secs.count { it >= TRIED } >= 3
    /** Neighbouring speeds count a little too, and what was hardly tried is pulled towards ten a second. */
    val best: Double get() { if (!known) return 10.0; val all = (taps.sum() + 1) / (seen + 20); val score = DoubleArray(BINS) { i -> var a = 0.0; var b = 0.0; for (j in 0 until BINS) { val w = exp(-(i - j) * (i - j) / 0.9); a += w * taps[j]; b += w * secs[j] }; val prior = all * (1 + 0.25 * exp(-abs(i + LightRules.SLOWEST - 10) / 1.5)); (a + 25 * prior) / (b + 25) }; return LightRules.SLOWEST + score.indices.filter { secs[it] >= TRIED }.maxBy { score[it] } }
    fun save() = (secs + taps).joinToString(",") { "%.1f".format(java.util.Locale.US, it) }
    companion object { const val BINS = 6; private const val TRIED = 15.0
        fun of(s: String?): LightTaste { val n = s?.split(',')?.mapNotNull { it.toDoubleOrNull()?.takeIf { v -> v.isFinite() && v >= 0 } }; return if (n?.size == BINS * 2) LightTaste(n.take(BINS).toDoubleArray(), n.drop(BINS).toDoubleArray()) else LightTaste() }
        /** The speed near [best] that falls together with every beat of a song, so light and music are one. Null when none is allowed. */
        fun onBeat(bpm: Double, best: Double): Double? = if (bpm !in 40.0..240.0) null else (1..18).map { it * bpm / 60 }.filter { it in LightRules.SLOWEST..LightRules.FASTEST }.minByOrNull { abs(it - best) } } }

/** Whether this phone keeps the rhythm. A phone that can't doesn't give patterns, so it says so. */
class LightTiming { private val late = ArrayList<Double>(); fun add(ms: Double) { if (late.size < 4_000) late += abs(ms) }
    /** 90 of 100 changes came closer than this many ms. */ val off: Double get() = if (late.isEmpty()) 0.0 else late.sorted()[(late.size * 0.9).toInt().coerceAtMost(late.size - 1)]
    val good get() = late.size < 40 || off < 12.0 }
