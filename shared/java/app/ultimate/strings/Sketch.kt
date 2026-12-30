package app.ultimate.strings

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** What a drawn shape turns into. */
enum class Shape(val label: String, val draw: String, val hint: String) {
    Line("String", "a line", "Draw a line and it's a string. Longer is lower."),
    Drum("Drum", "a circle", "Draw a circle and it's a drum. Bigger is deeper."),
    Keys("Piano", "a box", "Draw a box and it fills with keys. Wider has more of them."),
    Bell("Bell", "a triangle", "Draw a triangle and it's a bell. Smaller is brighter."),
    Bars("Marimba", "a zigzag", "Draw a zigzag. Every stroke is a wooden bar."),
    Song("Singer", "a curve", "Draw a curve, then trace it with a finger and it sings. Higher up is higher.")
}

/** One drawn instrument that isn't a single string. Its tidy outline is all there is to it; the rest follows from that. */
class AirThing(val id: Int, val shape: Shape, points: List<Spot>) {
    var points = points; internal set
    /** The notes in it, one for each key or bar. */ var hz = emptyList<Float>(); internal set
    val centre get() = Spot((points.minOf { it.x } + points.maxOf { it.x }) / 2, (points.minOf { it.y } + points.maxOf { it.y }) / 2)
    val wide get() = points.maxOf { it.x } - points.minOf { it.x }
    val high get() = points.maxOf { it.y } - points.minOf { it.y }
    val radius get() = (wide + high) / 4
    /** Keys lie side by side along the longer side. */ val along get() = wide >= high
    val keys get() = if (shape == Shape.Keys) Math.round(maxOf(wide, high) / 0.085f).coerceIn(3, 10) else 0

    fun inside(p: Spot): Boolean = when (shape) {
        Shape.Drum -> { val c = centre; val x = (p.x - c.x) / (wide / 2).coerceAtLeast(0.01f); val y = (p.y - c.y) / (high / 2).coerceAtLeast(0.01f); x * x + y * y <= 1 }
        Shape.Keys, Shape.Bell -> { var on = false; var j = points.size - 1; for (i in points.indices) { val a = points[i]; val b = points[j]; if ((a.y > p.y) != (b.y > p.y) && p.x < (b.x - a.x) * (p.y - a.y) / (b.y - a.y) + a.x) on = !on; j = i }; on }
        else -> false }
    /** Which key [p] is on, or -1. */
    fun key(p: Spot): Int { if (shape != Shape.Keys || !inside(p)) return -1; val c = centre; val f = if (along) (p.x - c.x) / wide + 0.5f else 0.5f - (p.y - c.y) / high; return (f * keys).toInt().coerceIn(0, keys - 1) }
    /** The corners of key [i]: left, top, right, bottom. */
    fun keyBox(i: Int): FloatArray { val c = centre; val l = c.x - wide / 2; val t = c.y - high / 2; return if (along) floatArrayOf(l + wide * i / keys, t, l + wide * (i + 1) / keys, t + high) else floatArrayOf(l, t + high * (keys - 1 - i) / keys, l + wide, t + high * (keys - i) / keys) }
    /** The nearest place on the drawn line, and how far off it is. */
    fun near(p: Spot): Pair<Spot, Float> { var best = points[0]; var d = Float.MAX_VALUE; for (i in 0 until points.size - 1) { val q = nearest(p, points[i], points[i + 1]); val x = q.to(p); if (x < d) { d = x; best = q } }; return best to d }
    /** Can a pinch at [p] take hold of it? */
    fun holds(p: Spot) = when (shape) { Shape.Drum, Shape.Keys, Shape.Bell -> inside(p); else -> near(p).second < 0.05f }
    internal fun shift(x: Float, y: Float) { points = points.map { Spot(it.x + x, it.y + y) } }
    internal fun scale(k: Float) { val c = centre; points = points.map { Spot(c.x + (it.x - c.x) * k, c.y + (it.y - c.y) * k) } }

    companion object { fun nearest(p: Spot, a: Spot, b: Spot): Spot { val x = b.x - a.x; val y = b.y - a.y; val l = x * x + y * y; return if (l < 1e-9f) a else a.mix(b, (((p.x - a.x) * x + (p.y - a.y) * y) / l).coerceIn(0f, 1f)) } }
}

/** Reads what a hand drew: which shape it is meant to be, tidied up. A drawing in the air is never neat. Pure. */
object Sketch {
    data class Read(val shape: Shape, val points: List<Spot>)
    private const val N = 64
    const val SMALL = 0.1f

    fun length(p: List<Spot>): Float { var l = 0f; for (i in 1 until p.size) l += p[i - 1].to(p[i]); return l }
    /** [n] places at even distances along the way. */
    fun even(p: List<Spot>, n: Int = N): List<Spot> { val step = length(p) / (n - 1); if (step <= 0f) return List(n) { p[0] }; val out = ArrayList<Spot>(n); out += p[0]; var need = step; var was = p[0]; var i = 1
        while (i < p.size && out.size < n) { val d = was.to(p[i]); if (d >= need) { was = was.mix(p[i], need / d); out += was; need = step } else { need -= d; was = p[i]; i++ } }; while (out.size < n) out += p.last(); return out }
    private fun soft(p: List<Spot>) = List(p.size) { i -> if (i == 0 || i == p.size - 1) p[i] else Spot((p[i - 1].x + 2 * p[i].x + p[i + 1].x) / 4, (p[i - 1].y + 2 * p[i].y + p[i + 1].y) / 4) }

    /** What [drawn] is, or null when it's only a twitch. */
    fun read(drawn: List<Spot>): Read? { if (drawn.size < 2) return null; val long = length(drawn); val w = drawn.maxOf { it.x } - drawn.minOf { it.x }; val h = drawn.maxOf { it.y } - drawn.minOf { it.y }; val big = maxOf(w, h); if (big < SMALL || long < SMALL) return null
        val p = soft(even(drawn)); val a = p.first(); val b = p.last(); val chord = a.to(b)
        if (chord > 0.86f * long && p.all { AirThing.nearest(it, a, b).to(it) < 0.09f * chord }) return Read(Shape.Line, listOf(a, b))
        val corners = corners(p, 0.1f * big)
        // The ends of a round shape seldom meet: some stop short, some run past the start.
        val ring = ring(p, long)
        if (ring != null && turned(ring) > 3.6f) { val hull = hull(ring); val fill = area(hull) / boxed(hull).coerceAtLeast(1e-6f); val slim = minOf(w, h) / big
            if (slim > 0.22f) return when { turned(p) > 9.5f -> round(ring); fill < 0.655f -> Read(Shape.Bell, triangle(hull)); fill > 0.865f || slim < 0.45f -> box(ring); else -> round(ring) } }
        if (corners.size >= 4 && sharp(p, corners)) return Read(Shape.Bars, corners)
        return Read(Shape.Song, even(p, 40)) }

    private fun ring(p: List<Spot>, long: Float): List<Spot>? { var best = Float.MAX_VALUE; var from = 0; var to = 0; for (i in 0..p.size / 5) for (j in p.size * 4 / 5 until p.size) { val d = p[i].to(p[j]) + 0.02f * long * (i + p.size - 1 - j) / p.size; if (d < best) { best = d; from = i; to = j } }
        return if (p[from].to(p[to]) < 0.2f * long) p.subList(from, to + 1) else null }
    /** All turning added up with its sign, in radians: once round is about six. */
    private fun turned(p: List<Spot>): Float { val q = even(p, 24); var sum = 0f; for (i in 1 until q.size - 1) { var d = atan2(q[i + 1].y - q[i].y, q[i + 1].x - q[i].x) - atan2(q[i].y - q[i - 1].y, q[i].x - q[i - 1].x); while (d > PI) d -= 2 * PI.toFloat(); while (d < -PI) d += 2 * PI.toFloat(); sum += d }; return abs(sum) }
    private fun round(p: List<Spot>): Read { val x0 = p.minOf { it.x }; val x1 = p.maxOf { it.x }; val y0 = p.minOf { it.y }; val y1 = p.maxOf { it.y }; val r = (x1 - x0 + y1 - y0) / 4; return Read(Shape.Drum, circle(Spot((x0 + x1) / 2, (y0 + y1) / 2), r)) }
    fun circle(c: Spot, r: Float) = List(48) { val t = 2 * PI.toFloat() * it / 48; Spot(c.x + cos(t) * r, c.y + sin(t) * r) }
    private fun box(p: List<Spot>) = Read(Shape.Keys, rect(p.minOf { it.x }, p.minOf { it.y }, p.maxOf { it.x }, p.maxOf { it.y }))
    fun rect(l: Float, t: Float, r: Float, b: Float) = listOf(Spot(l, t), Spot(r, t), Spot(r, b), Spot(l, b))
    /** The three corners that hold the most between them. */
    private fun triangle(h: List<Spot>): List<Spot> { var best = -1f; var out = h.take(3); for (i in h.indices) for (j in i + 1 until h.size) for (k in j + 1 until h.size) { val t = listOf(h[i], h[j], h[k]); val s = area(t); if (s > best) { best = s; out = t } }; return out }

    /** The places where the way really bends: everything between two of them lies within [slack] of the straight line. */
    fun corners(p: List<Spot>, slack: Float): List<Spot> { val keep = BooleanArray(p.size); keep[0] = true; keep[p.size - 1] = true
        fun cut(a: Int, b: Int) { var far = 0f; var at = -1; for (i in a + 1 until b) { val d = AirThing.nearest(p[i], p[a], p[b]).to(p[i]); if (d > far) { far = d; at = i } }; if (at > 0 && far > slack) { keep[at] = true; cut(a, at); cut(at, b) } }
        cut(0, p.size - 1); return p.filterIndexed { i, _ -> keep[i] } }
    /** A zigzag turns back at once, a wave takes its time: nearly all of the turn has to happen right at the corner. */
    private fun sharp(p: List<Spot>, c: List<Spot>): Boolean { var ok = 0; for (k in 1 until c.size - 1) { val i = p.indexOf(c[k]); if (i < 4 || i > p.size - 5) return false; val near = bend(p[i - 4], p[i], p[i + 4]); val whole = bend(c[k - 1], c[k], c[k + 1]); if (whole > 1.1f && near > 1.35f) ok++ }; return ok == c.size - 2 }
    private fun bend(a: Spot, b: Spot, c: Spot): Float { var d = atan2(c.y - b.y, c.x - b.x) - atan2(b.y - a.y, b.x - a.x); while (d > PI) d -= 2 * PI.toFloat(); while (d < -PI) d += 2 * PI.toFloat(); return abs(d) }
    private fun area(p: List<Spot>): Float { var s = 0f; for (i in p.indices) { val q = p[(i + 1) % p.size]; s += p[i].x * q.y - q.x * p[i].y }; return abs(s) / 2 }
    private fun hull(p: List<Spot>): List<Spot> { val s = p.sortedWith(compareBy({ it.x }, { it.y })); fun half(q: List<Spot>): List<Spot> { val o = ArrayList<Spot>(); for (c in q) { while (o.size >= 2 && (o[o.size - 1].x - o[o.size - 2].x) * (c.y - o[o.size - 2].y) - (o[o.size - 1].y - o[o.size - 2].y) * (c.x - o[o.size - 2].x) <= 0) o.removeAt(o.size - 1); o += c }; return o.dropLast(1) }
        return half(s) + half(s.reversed()) }
    /** The area of the smallest box around it, turned any way: a circle fills 79 percent of it, a triangle half, a box all. */
    private fun boxed(h: List<Spot>): Float { var best = Float.MAX_VALUE; for (k in 0 until 30) { val t = k * PI.toFloat() / 60; val c = cos(t); val s = sin(t); val x = h.map { it.x * c + it.y * s }; val y = h.map { it.y * c - it.x * s }; best = minOf(best, (x.max() - x.min()) * (y.max() - y.min())) }; return best }

    /** A neat example of [s] round [c], for showing how it's drawn. */
    fun example(s: Shape, c: Spot, r: Float): List<Spot> = when (s) {
        Shape.Line -> even(listOf(Spot(c.x - r, c.y + r * 0.2f), Spot(c.x + r, c.y - r * 0.2f)))
        Shape.Drum -> List(N) { val t = 2 * PI.toFloat() * it / (N - 1) - PI.toFloat() / 2; Spot(c.x + cos(t) * r * 0.8f, c.y + sin(t) * r * 0.8f) }
        Shape.Keys -> rect(c.x - r, c.y - r * 0.5f, c.x + r, c.y + r * 0.5f).let { even(it + it[0]) }
        Shape.Bell -> listOf(Spot(c.x, c.y - r * 0.8f), Spot(c.x + r * 0.85f, c.y + r * 0.65f), Spot(c.x - r * 0.85f, c.y + r * 0.65f)).let { even(it + it[0]) }
        Shape.Bars -> even(List(6) { Spot(c.x - r + r * 2 * it / 5, c.y + if (it % 2 == 0) r * 0.6f else -r * 0.6f) })
        Shape.Song -> List(N) { val f = it / (N - 1f); Spot(c.x - r + 2 * r * f, c.y - sin(f * 2 * PI.toFloat()) * r * 0.5f) } }
}
