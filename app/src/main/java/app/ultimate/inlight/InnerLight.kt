package app.ultimate.inlight

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sqrt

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

    /** Asked once, on one page, then again after [ASK_AGAIN_DAYS]. If one is true it never flashes; everything else stays. */
    val ever = listOf(
        "A seizure, ever, or epilepsy",
        "A parent, brother, sister or child with epilepsy or trouble with flashing light",
        "Migraines, or flashing light once made you feel ill",
        "Passed out without knowing why, or a head injury in the last year",
        "Psychosis, or seeing or hearing things that weren't there",
        "Pregnant",
        "A heart condition, a pacemaker or an eye disease",
        "Medicine that can make seizures more likely, or one just changed or stopped. Not sure? Then it counts",
        "Under 18")
    /** Said every time, right above the button that starts it. */
    const val NOW = "Only lying or sitting down, rested, sober and feeling well. Never in water or while driving."
    fun mayFlash(yes: List<Boolean?>, askedDaysAgo: Long) = yes.size == ever.size && yes.all { it == false } && askedDaysAgo in 0..ASK_AGAIN_DAYS
}

/** A stretch of a session. [from] and [to] flashes a second, or 0 for none: then the light only swells slowly with the breath. */
data class LightPart(val seconds: Int, val from: Double, val to: Double, val strength: Double, val say: String? = null)

data class LightPlan(val name: String, val parts: List<LightPart>) { val seconds get() = parts.sumOf { it.seconds }
    data class At(val part: Int, val hz: Double, val strength: Double)
    /** What the light does [t] seconds in, or null when it is over. It never comes or goes suddenly. */
    fun at(t: Double): At? { if (t < 0) return null; var s = 0.0; parts.forEachIndexed { i, p -> if (t < s + p.seconds) { val into = t - s; val q = into / p.seconds; val soft = minOf(1.0, into / EASE, (p.seconds - into) / EASE)
        return At(i, if (p.from == 0.0) 0.0 else LightRules.hz(p.from + (p.to - p.from) * q), p.strength.coerceIn(0.0, 1.0) * soft.coerceAtLeast(0.0)) }; s += p.seconds }; return null }

    /** The same session, longer or shorter. */
    fun lasting(seconds: Int): LightPlan { val goal = seconds.coerceIn(60, LightRules.MOST_S); if (goal == this.seconds) return this; val f = goal.toDouble() / this.seconds
        val l = parts.map { it.copy(seconds = (it.seconds * f).roundToInt().coerceAtLeast(10)) }.toMutableList(); val over = l.sumOf { it.seconds } - goal; val big = l.indices.maxBy { l[it].seconds }
        l[big] = l[big].copy(seconds = (l[big].seconds - over).coerceAtLeast(10)); return copy(parts = l) }
    val flashes get() = parts.any { it.from > 0 }

    companion object { const val EASE = 5.0
        /** The first time: a minute, weak, so you find out how it is. */
        val first = LightPlan("First look", listOf(LightPart(12, 0.0, 0.0, 0.3, "Close your eyes, and keep them closed."), LightPart(36, 10.0, 10.0, 0.35, "Here it comes. Just look at what shows up."), LightPart(12, 0.0, 0.0, 0.3, "And back.")))
        /** Every speed twice, in an order that leaves out the order's own effect. You tap when it gets strong. */
        fun finder() = LightPlan("Find my speed", listOf(LightPart(15, 0.0, 0.0, 0.5, "Close your eyes. Tap the screen whenever it gets strong.")) + listOf(10.0, 8.0, 12.0, 9.0, 11.0).let { it + it.reversed() }.flatMap { listOf(LightPart(20, it, it, 0.5), LightPart(5, 0.0, 0.0, 0.3)) } + LightPart(15, 0.0, 0.0, 0.4, "Slowly back."))
    } }

/**
 * Runs the light. Each flash is timed from when the last one really came on, not from a plan on paper: phones need time to switch their flashlight, some
 * a lot, and then the rhythm stays even and can never be faster than [LightRules.FASTEST]. A phone that can't keep up gets a slower rhythm, and one that
 * can't do that either gets the slow light. It never just stops.
 */
class LightRun(private val plan: LightPlan, private val set: (Double) -> Unit, private val now: () -> Double, private val until: (Double) -> Unit, private val going: () -> Boolean, private val saw: (Double, Double) -> Unit = { _, _ -> }) {
    val pace = Pace()
    fun run() { var on = Double.NaN; var dim = false; var early = 0.0; var late = 0.0
        while (going()) { val t = now(); val a = plan.at(t) ?: return
            if (a.hz == 0.0 || !pace.flashes) { if (!on.isNaN()) { until(on + 1 / LightRules.FASTEST); on = Double.NaN; dim = true; continue }; dim = true; set(a.strength * (0.12 + 0.88 * Breath.full(t))); until(t + 0.05); continue }
            // Between breathing and flashing it is dark for as long as between two flashes.
            if (dim) { dim = false; set(0.0); until(now() + 1 / LightRules.FASTEST); continue }
            val hz = minOf(a.hz, pace.most); if (!on.isNaN()) { until(maxOf(on + 1 / hz - early, on + 1 / LightRules.FASTEST)); if (!going()) return }
            val asked = now(); set(a.strength * (0.7 + 0.3 * Breath.full(t))); val lit = now(); early += (lit - asked - early) * 0.2
            if (!on.isNaN()) { val gap = lit - on; pace.gap(gap, 1 / hz); if (gap > 0) saw(1 / gap, gap.coerceAtMost(0.5)) }; on = lit
            until(maxOf(lit + 0.008, lit + LightRules.ON / hz - late)); val out = now(); set(0.0); late += (now() - out - late) * 0.2 } } }

/** How well this phone keeps the rhythm, and what follows from it. */
class Pace { private val off = ArrayDeque<Double>()
    /** The fastest it does evenly, found while it runs. */ var most = LightRules.FASTEST; private set
    /** False when even the slowest is a mess: then the light only breathes. */ var flashes = true; private set
    fun gap(got: Double, want: Double) { if (!got.isFinite() || got <= 0) return; off += abs(got - want) / want; if (off.size < 30) return; val p = off.sorted()[off.size * 8 / 10]; val hz = 1 / want
        if (p <= 0.22) { repeat(10) { off.removeFirst() }; return }
        off.clear(); if (hz > LightRules.SLOWEST + 0.05) most = maxOf(LightRules.SLOWEST, hz - 1) else if (p > 0.4) flashes = false } }

/** Whether the phone is still where it was: a hand that moves a little is fine. Turning it away, dropping it or a long hard shaking isn't. */
class Held { private var low: DoubleArray? = null; private var home: DoubleArray? = null; private var was = 0.0; private var turned = 0.0; private var falling = 0.0; private var shaking = 0.0
    /** One reading of gravity at [t] seconds. True when it has to stop. */
    fun feel(x: Double, y: Double, z: Double, t: Double): Boolean { val v = doubleArrayOf(x, y, z); val dt = (t - was).coerceIn(0.0, 0.2); was = t; val g = len(v); val l = low ?: v.copyOf().also { low = it }
        val k = 1 - exp(-dt / 0.25); for (i in 0..2) l[i] += (v[i] - l[i]) * k
        falling = if (g < 2.5) falling + dt else 0.0; shaking += (abs(g - 9.81) - shaking) * (1 - exp(-dt / 1.2)); if (falling > 0.18 || shaking > 6) return true
        // The first seconds are for finding a good place, and slowly sinking into the pillow counts as staying.
        if (t < 3) return false; val h = home ?: l.copyOf().also { home = it }; val c = (0..2).sumOf { l[it] * h[it] } / (len(l) * len(h)).coerceAtLeast(0.01)
        if (acos(c.coerceIn(-1.0, 1.0)) > 1.25) turned += dt else { turned = 0.0; val q = 1 - exp(-dt / 20); for (i in 0..2) h[i] += (l[i] - h[i]) * q }
        return turned > 0.8 }
    private fun len(a: DoubleArray) = sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]) }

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
