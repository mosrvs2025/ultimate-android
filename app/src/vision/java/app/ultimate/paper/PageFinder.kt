package app.ultimate.paper

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** A point as a share of the picture, 0 to 1 each way. */
data class Spot(val x: Float, val y: Float)

/** The four corners of a sheet, from the top left, clockwise. */
data class Quad(val a: Spot, val b: Spot, val c: Spot, val d: Spot) {
    val corners get() = listOf(a, b, c, d)
    fun with(i: Int, s: Spot) = corners.toMutableList().also { it[i] = Spot(s.x.coerceIn(0f, 1f), s.y.coerceIn(0f, 1f)) }.let { Quad(it[0], it[1], it[2], it[3]) }
    /** The largest any corner is away from [o]'s: how much it moved. */
    fun far(o: Quad) = corners.zip(o.corners).maxOf { (p, q) -> hypot(p.x - q.x, p.y - q.y) }
    /** How large the sheet is laid flat, in the pixels of a [w] x [h] picture. */
    fun flat(w: Int, h: Int): Pair<Int, Int> {
        fun side(p: Spot, q: Spot) = hypot((p.x - q.x) * w, (p.y - q.y) * h)
        return max(side(a, b), side(d, c)).roundToInt().coerceAtLeast(8) to max(side(a, d), side(b, c)).roundToInt().coerceAtLeast(8)
    }
    /** Whether going round it always turns the same way; anything else can't be a sheet. */
    val sound: Boolean get() { val p = corners; return (0..3).all { i -> val u = p[i]; val v = p[(i + 1) % 4]; val w = p[(i + 2) % 4]; (v.x - u.x) * (w.y - v.y) - (v.y - u.y) * (w.x - v.x) > 0.0005f } }
    companion object { val WHOLE = Quad(Spot(0f, 0f), Spot(1f, 0f), Spot(1f, 1f), Spot(0f, 1f)) }
}

/**
 * Finds a sheet of paper in a grey picture, on the phone, without a model: strong straight edges first, then the four of them that
 * together have the most edge under them. Null when nothing looks like a sheet; then the whole picture is used, or you drag the corners.
 */
object PageFinder {
    private class Line(val ang: Double, val rho: Double) { val nx = cos(ang); val ny = sin(ang) }
    private const val STEPS = 120

    /** [grey] is [w] x [h], a byte a pixel. Best at 200 to 400 on the long side. */
    fun find(grey: ByteArray, w: Int, h: Int): Quad? {
        if (w < 40 || h < 40) return null
        val soft = blur(grey, w, h); val mag = FloatArray(w * h); val dir = FloatArray(w * h); var top = 0f
        for (y in 1 until h - 1) for (x in 1 until w - 1) { val i = y * w + x
            val gx = soft[i + 1 - w] + 2 * soft[i + 1] + soft[i + 1 + w] - soft[i - 1 - w] - 2 * soft[i - 1] - soft[i - 1 + w]
            val gy = soft[i + w - 1] + 2 * soft[i + w] + soft[i + w + 1] - soft[i - w - 1] - 2 * soft[i - w] - soft[i - w + 1]
            mag[i] = hypot(gx, gy); dir[i] = atan2(gy, gx); top = max(top, mag[i]) }
        if (top < 24f) return null
        // Edges are what stands out in this picture, bright or dim: the strongest eighth.
        val sorted = mag.filter { it > 4f }.sorted(); if (sorted.isEmpty()) return null
        val least = max(sorted[(sorted.size * 0.80).toInt()] * 0.8f, 14f)
        val lines = lines(mag, dir, w, h, least); if (lines.size < 4) return null
        val flat = lines.filter { abs(sin(it.ang)) >= 0.70 }.take(11); val up = lines.filter { abs(cos(it.ang)) > 0.70 }.take(11)
        var best: Quad? = null; var score = 0.0
        for (i in flat.indices) for (j in i + 1 until flat.size) for (k in up.indices) for (l in k + 1 until up.size) {
            val q = quad(flat[i], flat[j], up[k], up[l], w, h) ?: continue
            val big = area(q); if (big < 0.10) continue
            val sides = side(q, mag, dir, w, h, least) ?: continue
            // A line of text is an edge as well, so the larger one wins when both hold.
            val s = sides * Math.pow(big, 0.35); if (s > score) { score = s; best = q }
        }
        return best
    }

    /** The straight edges, strongest first. Every edge pixel votes only for the lines that run along it. */
    private fun lines(mag: FloatArray, dir: FloatArray, w: Int, h: Int, least: Float): List<Line> {
        val off = hypot(w.toDouble(), h.toDouble()); val n = (off * 2).toInt() + 3; val votes = Array(STEPS) { FloatArray(n) }
        val co = DoubleArray(STEPS) { cos(it * PI / STEPS) }; val si = DoubleArray(STEPS) { sin(it * PI / STEPS) }
        for (y in 1 until h - 1) for (x in 1 until w - 1) { val m = mag[y * w + x]; if (m < least) continue
            val t = ((dir[y * w + x] + 2 * PI) % PI) / PI * STEPS
            for (o in -3..3) { val a = Math.floorMod(t.roundToInt() + o, STEPS); votes[a][(x * co[a] + y * si[a] + off).roundToInt()] += min(m, least * 3) } }
        val out = ArrayList<Line>(); val taken = ArrayList<Pair<Int, Int>>(); val far = max(4, min(w, h) / 40)
        val peaks = ArrayList<Triple<Float, Int, Int>>(); val floor = least * min(w, h) * 0.16f
        for (a in 0 until STEPS) for (r in 2 until n - 2) { val v = votes[a][r - 1] + votes[a][r] + votes[a][r + 1]; if (v > floor) peaks += Triple(v, a, r) }
        for ((_, a, r) in peaks.sortedByDescending { it.first }) {
            if (taken.any { (b, s) -> val d = abs(a - b); val turned = d > STEPS / 2; min(d, STEPS - d) <= 5 && abs((if (turned) (2 * off - r).toInt() else r) - s) <= far }) continue
            taken += a to r; out += Line(a * PI / STEPS, r - off); if (out.size >= 26) break
        }
        return out
    }

    private fun meet(p: Line, q: Line): Pair<Double, Double>? { val d = p.nx * q.ny - p.ny * q.nx; if (abs(d) < 0.35) return null; return (p.rho * q.ny - q.rho * p.ny) / d to (q.rho * p.nx - p.rho * q.nx) / d }
    private fun quad(f1: Line, f2: Line, u1: Line, u2: Line, w: Int, h: Int): Quad? {
        fun y(l: Line) = (l.rho - w / 2.0 * l.nx) / l.ny; fun x(l: Line) = (l.rho - h / 2.0 * l.ny) / l.nx
        val (top, low) = if (y(f1) < y(f2)) f1 to f2 else f2 to f1; val (left, right) = if (x(u1) < x(u2)) u1 to u2 else u2 to u1
        if (y(low) - y(top) < h * 0.18 || x(right) - x(left) < w * 0.18) return null
        val c = listOf(meet(top, left), meet(top, right), meet(low, right), meet(low, left)).map { p -> if (p == null || p.first < -w * 0.04 || p.second < -h * 0.04 || p.first > w * 1.04 || p.second > h * 1.04) return null else Spot((p.first / w).toFloat().coerceIn(0f, 1f), (p.second / h).toFloat().coerceIn(0f, 1f)) }
        return Quad(c[0], c[1], c[2], c[3]).takeIf { it.sound }
    }
    private fun area(q: Quad): Double { val p = q.corners; return abs((0..3).sumOf { i -> val u = p[i]; val v = p[(i + 1) % 4]; (u.x * v.y - v.x * u.y).toDouble() }) / 2 }

    /** How much of the outline really has an edge under it that runs along it, 0 to 1; null when one side has next to none. */
    private fun side(q: Quad, mag: FloatArray, dir: FloatArray, w: Int, h: Int, least: Float): Double? {
        var all = 0.0; val p = q.corners
        for (i in 0..3) { val x0 = p[i].x * (w - 1); val y0 = p[i].y * (h - 1); val x1 = p[(i + 1) % 4].x * (w - 1); val y1 = p[(i + 1) % 4].y * (h - 1)
            val long = hypot(x1 - x0, y1 - y0); val n = max(12, (long / 4).toInt()); val nx = -(y1 - y0) / long; val ny = (x1 - x0) / long; var hit = 0; var inward = 0
            for (k in 0 until n) { val t = (k + 0.5f) / n; val cx = x0 + (x1 - x0) * t; val cy = y0 + (y1 - y0) * t; var on = false; var into = false
                for (o in -2..2) { val x = (cx + nx * o).roundToInt(); val y = (cy + ny * o).roundToInt(); if (x < 1 || y < 1 || x > w - 2 || y > h - 2) continue; val j = y * w + x
                    if (mag[j] >= least * 0.7f) { val along = cos(dir[j]) * nx + sin(dir[j]) * ny; if (abs(along) > 0.90f) { on = true; if (along > 0) into = true } } }
                if (on) hit++; if (into) inward++ }
            val share = hit.toDouble() / n; if (share < 0.38) return null
            // The same way round everywhere: paper is brighter than what it lies on, or darker, but not both.
            all += share * (0.7 + 0.3 * max(inward, hit - inward) / max(hit, 1)) }
        return (all / 4).takeIf { it > 0.5 }
    }

    private fun blur(g: ByteArray, w: Int, h: Int): FloatArray { val t = FloatArray(w * h); val o = FloatArray(w * h); fun v(i: Int) = (g[i].toInt() and 255).toFloat()
        for (y in 0 until h) for (x in 0 until w) { val i = y * w + x; t[i] = (v(if (x > 0) i - 1 else i) + 2 * v(i) + v(if (x < w - 1) i + 1 else i)) / 4 }
        for (y in 0 until h) for (x in 0 until w) { val i = y * w + x; o[i] = (t[if (y > 0) i - w else i] + 2 * t[i] + t[if (y < h - 1) i + w else i]) / 4 }
        return o }
}

/** Decides when the camera may press the button itself: the same sheet, held still. Times in ms. */
class Steady(private val hold: Long = 900) {
    private var last: Quad? = null; private var since = 0L; private var away = true
    /** How far along the wait is, 0 to 1. At 1 it takes the picture, once; the next one needs a new page or a moved phone. */
    fun see(q: Quad?, now: Long): Float {
        val l = last; if (q == null) { last = null; away = true; return 0f }
        if (l == null || q.far(l) > 0.035f) { last = q; since = now; if (l == null || q.far(l) > 0.12f) away = true; return 0f }
        if (!away) return 0f
        return ((now - since).toFloat() / hold).coerceIn(0f, 1f)
    }
    fun took() { away = false; since = Long.MAX_VALUE / 2 }
}

enum class Look(val label: String) { Clean("Clean"), Photo("As it is"), Grey("Grey"), Ink("Black and white") }

/** Makes a photographed page look like a page: takes out the shadow and the yellow light. Works in place on ARGB pixels. */
object PageCleaner {
    private const val CELL = 24
    fun clean(px: IntArray, w: Int, h: Int, look: Look) {
        if (look == Look.Photo) return
        val cw = (w + CELL - 1) / CELL; val ch = (h + CELL - 1) / CELL; val paper = Array(3) { FloatArray(cw * ch) }; val hist = IntArray(256)
        // What the bare paper looks like in each patch: nearly the brightest that is there.
        for (cy in 0 until ch) for (cx in 0 until cw) for (c in 0..2) { hist.fill(0); var n = 0; val sh = 16 - 8 * c
            for (y in cy * CELL until min(h, (cy + 1) * CELL) step 2) for (x in cx * CELL until min(w, (cx + 1) * CELL) step 2) { hist[(px[y * w + x] shr sh) and 255]++; n++ }
            var left = n / 10; var v = 255; while (v > 0 && left - hist[v] >= 0) { left -= hist[v]; v-- }; paper[c][cy * cw + cx] = v.toFloat() }
        // A patch that is all ink or a picture takes the light of its neighbours.
        for (c in 0..2) { val top = paper[c].sorted().let { it[(it.size * 0.8).toInt().coerceAtMost(it.size - 1)] }; repeat(3) { val s = paper[c].clone()
            for (y in 0 until ch) for (x in 0 until cw) { var sum = 0f; var n = 0; var m = 0f; for (dy in -1..1) for (dx in -1..1) { val X = x + dx; val Y = y + dy; if (X in 0 until cw && Y in 0 until ch) { val v = s[Y * cw + X]; sum += v; n++; m = max(m, v) } }
                val own = s[y * cw + x]; paper[c][y * cw + x] = if (own < m * 0.72f) m * 0.94f else sum / n } }
            for (i in paper[c].indices) paper[c][i] = max(paper[c][i], top * 0.30f).coerceAtLeast(24f) }
        val f = FloatArray(3)
        for (y in 0 until h) { val gy = ((y + 0.5f) / CELL - 0.5f).coerceIn(0f, ch - 1f); val y0 = gy.toInt(); val y1 = min(ch - 1, y0 + 1); val ty = gy - y0
            for (x in 0 until w) { val gx = ((x + 0.5f) / CELL - 0.5f).coerceIn(0f, cw - 1f); val x0 = gx.toInt(); val x1 = min(cw - 1, x0 + 1); val tx = gx - x0; val p = px[y * w + x]
                for (c in 0..2) { val g = paper[c]; val light = (g[y0 * cw + x0] * (1 - tx) + g[y0 * cw + x1] * tx) * (1 - ty) + (g[y1 * cw + x0] * (1 - tx) + g[y1 * cw + x1] * tx) * ty; f[c] = ((p shr (16 - 8 * c)) and 255) / light }
                px[y * w + x] = when (look) {
                    Look.Clean -> rgb(curve(f[0]), curve(f[1]), curve(f[2]))
                    Look.Grey -> curve(f[0] * 0.3f + f[1] * 0.59f + f[2] * 0.11f).let { rgb(it, it, it) }
                    else -> (((f[0] * 0.3f + f[1] * 0.59f + f[2] * 0.11f) - 0.60f) / 0.16f).coerceIn(0f, 1f).let { rgb(it, it, it) }
                } } }
    }
    /** Paper becomes white, ink a bit darker, and what is in between keeps its order. */
    private fun curve(v: Float): Float { val t = ((v - 0.10f) / 0.80f).coerceIn(0f, 1f); return t * (1.25f - 0.25f * t) .coerceAtMost(1f).let { if (it.isNaN()) 0f else it } }
    private fun rgb(r: Float, g: Float, b: Float) = (255 shl 24) or ((r.coerceIn(0f, 1f) * 255).toInt() shl 16) or ((g.coerceIn(0f, 1f) * 255).toInt() shl 8) or (b.coerceIn(0f, 1f) * 255).toInt()
}
