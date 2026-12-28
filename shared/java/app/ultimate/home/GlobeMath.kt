package app.ultimate.home

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/** Where every tool sits on the globe, and which one you touched. Pure. */
internal object GlobeMath {
    class Spot(val x: Float, val y: Float, val z: Float)

    /** Place [i] of [n], spread evenly over a ball of radius 1. */
    fun place(i: Int, n: Int): Spot {
        val y = 1f - 2f * (i + 0.5f) / n; val r = sqrt(1f - y * y); val a = i * 2.3999632f
        return Spot(cos(a) * r, y, sin(a) * r)
    }

    /** How the globe lies, as three rows of numbers. It can be pushed any way, so there is no up that it always keeps. */
    class Lie(val m: FloatArray) {
        fun of(s: Spot) = Spot(m[0] * s.x + m[1] * s.y + m[2] * s.z, m[3] * s.x + m[4] * s.y + m[5] * s.z, m[6] * s.x + m[7] * s.y + m[8] * s.z)
        /** Rolled under your finger by ([right], [down]), in radii: what faces you goes along with it. */
        fun roll(right: Float, down: Float): Lie {
            val c = cos(right); val s = sin(right); val e = cos(down); val f = sin(down); val o = FloatArray(9)
            for (i in 0..2) { val x = m[i]; val y = m[3 + i]; val z = m[6 + i]; val z1 = z * c - x * s; o[i] = x * c + z * s; o[3 + i] = y * e - z1 * f; o[6 + i] = y * f + z1 * e }
            // Thousands of small pushes later it still has to be a ball.
            fun dot(a: Int, b: Int) = o[a] * o[b] + o[a + 1] * o[b + 1] + o[a + 2] * o[b + 2]
            fun one(a: Int) { val l = sqrt(dot(a, a)); for (i in 0..2) o[a + i] /= l }
            one(0); val d = dot(0, 3); for (i in 0..2) o[3 + i] -= d * o[i]; one(3)
            o[6] = o[1] * o[5] - o[2] * o[4]; o[7] = o[2] * o[3] - o[0] * o[5]; o[8] = o[0] * o[4] - o[1] * o[3]
            return Lie(o)
        }
        /** Turned so that what is at [p] now comes [part] of the way to the front, the short way. */
        fun facing(p: Spot, part: Float = 1f): Lie {
            val far = sqrt(p.x * p.x + p.y * p.y); val a = kotlin.math.atan2(far, p.z) * part; if (a == 0f) return this
            val x = if (far < 1e-4f) 0f else p.y / far; val y = if (far < 1e-4f) 1f else -p.x / far; val c = cos(a); val s = sin(a); val o = FloatArray(9)
            for (i in 0..2) { val u = m[i]; val v = m[3 + i]; val w = m[6 + i]; val d = (x * u + y * v) * (1 - c); o[i] = u * c + y * w * s + x * d; o[3 + i] = v * c - x * w * s + y * d; o[6 + i] = w * c + (x * v - y * u) * s }
            return Lie(o)
        }
        companion object { val START = Lie(floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)).roll(0.6f, 0.3f) }
    }
    /** Left alone it turns this way, a bit slanted so that the top and the bottom come round too. */
    const val IDLE_RIGHT = 0.14f; const val IDLE_DOWN = 0.05f

    /** How big something at depth [z] looks: 1 at the front, smaller behind. */
    fun size(z: Float) = 0.62f + 0.38f * (z + 1f) / 2f
    fun shine(z: Float) = 0.18f + 0.82f * ((z + 0.55f) / 1.55f).coerceIn(0f, 1f)

    /** The tool under a touch at [x], [y] (in radii from the middle), the front one if they overlap; null when it hit none within [near]. */
    fun hit(spots: List<Spot>, x: Float, y: Float, near: Float): Int? = spots.indices.filter { spots[it].z > -0.1f }
        .map { it to (abs(spots[it].x - x) to abs(spots[it].y - y)) }.filter { (_, d) -> d.first < near && d.second < near }.maxByOrNull { (i, _) -> spots[i].z }?.first

    /** The tool that faces you. */
    fun facing(spots: List<Spot>): Int = spots.indices.maxByOrNull { spots[it].z } ?: 0
    fun slow(v: Float, dt: Float) = v * exp(-1.5f * dt)

    /** Which way and how far [p] still has to go to face you, as a roll to the right and down. */
    fun toFront(p: Spot): Pair<Float, Float> { val far = sqrt(p.x * p.x + p.y * p.y); val a = kotlin.math.atan2(far, p.z); return if (far < 1e-4f) (if (p.z > 0) 0f else a) to 0f else -p.x / far * a to p.y / far * a }

    /** A round trip past all [n] places in short steps, for a crown that goes from one to the next: the nearest one each time, then crossings undone. */
    fun tour(n: Int): List<Int> {
        if (n < 4) return (0 until n).toList()
        val at = List(n) { place(it, n) }; fun d(a: Int, b: Int) = -(at[a].x * at[b].x + at[a].y * at[b].y + at[a].z * at[b].z)
        val way = mutableListOf(0); val left = (1 until n).toMutableSet(); while (left.isNotEmpty()) { val next = left.minByOrNull { d(way.last(), it) }!!; way += next; left -= next }
        var better = true
        while (better) { better = false; for (i in 0 until n - 1) for (j in i + 2 until n) { val a = way[i]; val b = way[i + 1]; val c = way[j]; val e = way[(j + 1) % n]; if (e != a && d(a, c) + d(b, e) < d(a, b) + d(c, e) - 1e-5f) { way.subList(i + 1, j + 1).reverse(); better = true } } }
        return way
    }
}
