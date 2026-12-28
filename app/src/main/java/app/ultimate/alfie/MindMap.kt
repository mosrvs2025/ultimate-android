package app.ultimate.alfie

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** Where each thing hangs in the picture of what goes with what: what is measured near the middle, the rest around it, close to what it is linked to. From -1 to 1. Pure. */
object MindMap {
    data class Dot(val thing: String, val x: Float, val y: Float, val measured: Boolean)
    fun place(links: List<Link>, measured: (String) -> Boolean): List<Dot> {
        val all = links.flatMap { listOf(it.effect, it.cause) }.distinct(); val inner = all.filter(measured); val outer = all - inner.toSet()
        val mid = inner.mapIndexed { i, t -> val a = -PI / 2 + 2 * PI * i / inner.size; val r = if (inner.size == 1) 0.0 else 0.42; Dot(t, (cos(a) * r).toFloat(), (sin(a) * r).toFloat(), true) }
        val by = mid.associateBy { it.thing }
        val want = outer.map { t -> val l = links.mapNotNull { if (it.cause == t) by[it.effect] else if (it.effect == t) by[it.cause] else null }; val x = l.sumOf { it.x.toDouble() }; val y = l.sumOf { it.y.toDouble() }; t to if (hypot(x, y) < 0.01) 0.0 else atan2(y, x) }.sortedBy { it.second }
        // Spread evenly in that order, turned to where they want to be, so no two names lie on each other.
        val step = 2 * PI / maxOf(want.size, 5); val turn = want.mapIndexed { i, (_, a) -> a - i * step }.let { if (it.isEmpty()) 0.0 else atan2(it.sumOf(::sin), it.sumOf(::cos)) }
        return mid + want.mapIndexed { i, (t, _) -> val a = turn + i * step; Dot(t, (cos(a) * 0.86).toFloat(), (sin(a) * 0.86).toFloat(), false) }
    }
    fun near(l: List<Dot>, x: Float, y: Float, reach: Float) = l.minByOrNull { hypot(it.x - x, it.y - y) }?.takeIf { hypot(it.x - x, it.y - y) <= reach }
    fun say(l: Link) = "${l.effect.replaceFirstChar { it.uppercase() }} ${if (l.before) "the day after" else "on days with"} ${l.cause}: ${Math.round(l.with * 100)}% of the time, ${Math.round(l.without * 100)}% otherwise"
}
