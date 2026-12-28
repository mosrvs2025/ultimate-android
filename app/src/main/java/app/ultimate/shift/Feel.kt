package app.ultimate.shift

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * What work feels like from a pocket. You teach it by doing something for a minute; later it says which of those things a moment was most like.
 * It is always a guess: what is unlike everything it was taught stays unknown, and only what you said counts as said. Pure.
 */

/** One reading of the motion sensors, gravity included: metres a second squared, and radians a second. */
class Motion(val ax: Float, val ay: Float, val az: Float, val gx: Float, val gy: Float, val gz: Float)
/** One look at [Feel.WINDOW] readings, the same whichever way the phone lies in the pocket. [turned] is how far you turned, in degrees, left being more. */
class Look(val at: Long, val f: DoubleArray, val turned: Double)
/** What a stretch was most like; null is unknown. [sure] is 0 to 1. */
data class Felt(val what: String?, val from: Long, val to: Long, val sure: Double) { val seconds get() = (to - from) / 1000 }

object Feel {
    const val RATE = 50; const val WINDOW = 200; const val HOP = 100; const val HOP_MS = HOP * 1000L / RATE
    /** In order: up-and-down, sideways, rattle, turning, steadiness of the steps, how fast they come, how still. */
    private const val N = 7

    fun look(at: Long, m: List<Motion>): Look { val n = m.size; var x = 0.0; var y = 0.0; var z = 0.0; for (s in m) { x += s.ax; y += s.ay; z += s.az }; val g = sqrt(x * x + y * y + z * z).coerceAtLeast(1e-6); x /= g; y /= g; z /= g; val mean = g / n
        val up = DoubleArray(n); val side = DoubleArray(n); var turn = 0.0; var turning = 0.0
        for (i in 0 until n) { val s = m[i]; val u = s.ax * x + s.ay * y + s.az * z; up[i] = u - mean; val hx = s.ax - u * x; val hy = s.ay - u * y; val hz = s.az - u * z; side[i] = sqrt(hx * hx + hy * hy + hz * hz); val w = s.gx * x + s.gy * y + s.gz * z; turn += w / RATE; turning += w * w }
        fun rms(v: DoubleArray) = sqrt(v.sumOf { it * it } / v.size)
        // What changes from one reading to the next is a rattle: wheels on asphalt, not legs.
        val fast = DoubleArray(n - 2) { up[it] - 2 * up[it + 1] + up[it + 2] }; val e = up.sumOf { it * it }.coerceAtLeast(1e-9)
        var best = 0.0; var lag = 0; for (l in RATE * 2 / 7..RATE * 5 / 4) { var c = 0.0; for (i in 0 until n - l) c += up[i] * up[i + l]; c = c / e * n / (n - l); if (c > best + 0.02) { best = c; lag = l } }
        val v = rms(up); val steps = if (lag > 0 && best > 0.3 && v > 0.25) RATE.toDouble() / lag else 0.0
        return Look(at, doubleArrayOf(ln(v + 0.05), ln(rms(side) + 0.05), ln(rms(fast) + 0.02), ln(sqrt(turning / n) + 0.02), best.coerceIn(0.0, 1.0), steps, if (v < 0.12) 1.0 else 0.0), turn * 180 / PI) }

    /** Looks at everything in [m], one every [HOP]. */
    fun looks(from: Long, m: List<Motion>): List<Look> = (0..m.size - WINDOW step HOP).map { look(from + it * 1000L / RATE, m.subList(it, it + WINDOW)) }

    /** What was taught: the middle and the spread of each thing. */
    class Mind internal constructor(internal val names: List<String>, private val mid: List<DoubleArray>, private val wide: List<DoubleArray>) {
        /** How unlike each thing [l] is; about 1 is usual. */
        internal fun off(l: Look) = DoubleArray(names.size) { k -> sqrt((0 until N).sumOf { val d = (l.f[it] - mid[k][it]) / wide[k][it]; minOf(d * d, 25.0) } / N) }
    }
    /** At least 10 looks (20 seconds) are needed for a thing to count. */
    fun mind(taught: Map<String, List<Look>>): Mind? { val t = taught.filterValues { it.size >= 10 }; if (t.isEmpty()) return null
        fun mid(l: List<Look>) = DoubleArray(N) { i -> l.map { it.f[i] }.sorted()[l.size / 2] }
        val floor = doubleArrayOf(0.22, 0.22, 0.25, 0.4, 0.15, 0.25, 0.4)
        val m = t.values.map(::mid); val w = t.values.mapIndexed { k, l -> DoubleArray(N) { i -> maxOf(floor[i], 1.48 * l.map { abs(it.f[i] - m[k][i]) }.sorted()[l.size / 2]) } }
        return Mind(t.keys.toList(), m, w) }

    /** Unknown costs this much, so what is further from everything than this stays unknown. */
    private const val STRANGE = 2.3
    /** The likeliest story of a whole stretch: people don't change what they do every two seconds, so changing costs something. A hole in [looks] begins a new stretch. */
    fun story(looks: List<Look>, mind: Mind): List<Felt> { if (looks.isEmpty()) return emptyList(); val out = ArrayList<Felt>(); var a = 0; for (i in 1..looks.size) if (i == looks.size || looks[i].at - looks[i - 1].at > 3 * HOP_MS) { out += part(looks.subList(a, i), mind); a = i }; return out }
    private fun part(l: List<Look>, mind: Mind): List<Felt> { val k = mind.names.size + 1; val change = 7.0; val cost = l.map { x -> mind.off(x).let { o -> DoubleArray(k) { if (it < o.size) o[it] * o[it] else STRANGE * STRANGE } } }
        val sum = cost[0].copyOf(); val back = Array(l.size) { IntArray(k) }
        for (i in 1 until l.size) { val b = sum.indices.minByOrNull { sum[it] }!!; val was = sum.copyOf(); for (j in 0 until k) { if (was[j] <= was[b] + change) { sum[j] = was[j]; back[i][j] = j } else { sum[j] = was[b] + change; back[i][j] = b }; sum[j] += cost[i][j] } }
        val way = IntArray(l.size); way[l.size - 1] = sum.indices.minByOrNull { sum[it] }!!; for (i in l.size - 1 downTo 1) way[i - 1] = back[i][way[i]]
        val out = ArrayList<Felt>(); var a = 0; for (i in 1..l.size) if (i == l.size || way[i] != way[a]) { val w = way[a]; val sure = (a until i).map { x -> val mine = cost[x][w]; val next = cost[x].filterIndexed { q, _ -> q != w }.minOrNull() ?: 9.0; 1 / (1 + exp((mine - next) / 2)) }.average(); out += Felt(mind.names.getOrNull(w), l[a].at, if (i < l.size) l[i].at else l[i - 1].at + HOP_MS, sure); a = i }
        return out }

    /** How many times [what] was done: stretches of it of at least [least] seconds, where a stop shorter than [rest] seconds doesn't begin a new one. */
    fun runs(story: List<Felt>, what: String, least: Int = 20, rest: Int = 25): List<Felt> { val out = ArrayList<Felt>(); for (f in story) if (f.what == what) { val p = out.lastOrNull(); if (p != null && f.from - p.to < rest * 1000L) out[out.size - 1] = p.copy(to = f.to, sure = (p.sure * p.seconds + f.sure * f.seconds) / (p.seconds + f.seconds).coerceAtLeast(1)) else out += f }; return out.filter { it.seconds >= least } }
    /** How well it tells apart what it was taught: each part of the lessons judged by a mind that never saw it. 0 to 1 for each thing. */
    fun exam(taught: Map<String, List<Look>>): Map<String, Double> { val t = taught.filterValues { it.size >= 20 }; if (t.size < 2) return emptyMap(); val right = t.keys.associateWith { 0 }.toMutableMap()
        for (half in 0..1) { fun first(l: List<Look>) = l.take(l.size / 2)
            fun second(l: List<Look>) = l.drop(l.size / 2)
            val m = mind(t.mapValues { if (half == 0) first(it.value) else second(it.value) }) ?: return emptyMap(); for ((k, l) in t) right[k] = right[k]!! + (if (half == 0) second(l) else first(l)).count { x -> val o = m.off(x); val b = o.indices.minByOrNull { o[it] }!!; m.names[b] == k && o[b] < STRANGE } }
        return right.mapValues { it.value.toDouble() / t.getValue(it.key).size } }
}

/** Where you went, from steps and turns alone: right in shape, and wrong in scale and more and more in direction the longer it gets. */
object Path { data class Dot(val at: Long, val x: Double, val y: Double)
    fun of(looks: List<Look>, stride: Double = 0.72): List<Dot> { var x = 0.0; var y = 0.0; var a = 0.0; val out = ArrayList<Dot>(); for (l in looks) { a += l.turned / 2 * PI / 180; val d = l.f[5] * stride * Feel.HOP / Feel.RATE; x -= sin(a) * d; y += cos(a) * d; out += Dot(l.at, x, y) }; return out } }
