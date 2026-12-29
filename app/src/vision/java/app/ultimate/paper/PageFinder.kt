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
        var fw = max(side(a, b), side(d, c)); var fh = max(side(a, d), side(b, c)); val r = if (this == WHOLE) null else shape(w, h)
        if (r != null && r / (fh / fw) in 0.7f..1.43f) { if (fh / fw < r) fh = fw * r else fw = fh / r }
        return fw.roundToInt().coerceAtLeast(8) to fh.roundToInt().coerceAtLeast(8)
    }
    /**
     * The sheet's real height over its width, worked out from how it leans: a page seen from an angle looks shorter than it is. It takes
     * the lens of a phone's main camera. Close to letter, A4 or legal it is taken to be that. Null when it can't be told.
     */
    fun shape(w: Int, h: Int): Float? {
        val f = 0.75 * max(w, h); fun x(s: Spot) = (s.x - 0.5) * w / f
            fun y(s: Spot) = (s.y - 0.5) * h / f
        val sx = x(a) - x(b) + x(c) - x(d); val sy = y(a) - y(b) + y(c) - y(d); val dx1 = x(b) - x(c); val dx2 = x(d) - x(c); val dy1 = y(b) - y(c); val dy2 = y(d) - y(c); val det = dx1 * dy2 - dx2 * dy1; if (abs(det) < 1e-9) return null
        val g = (sx * dy2 - dx2 * sy) / det; val k = (dx1 * sy - sx * dy1) / det
        fun long(p: Double, q: Double, z: Double) = Math.sqrt(p * p + q * q + z * z)
        val r = long(x(d) - x(a) + k * x(d), y(d) - y(a) + k * y(d), k) / long(x(b) - x(a) + g * x(b), y(b) - y(a) + g * y(b), g); if (r.isNaN() || r <= 0) return null
        for (s in doubleArrayOf(11 / 8.5, 297 / 210.0, 14 / 8.5)) { if (abs(r / s - 1) < 0.04) return s.toFloat(); if (abs(r * s - 1) < 0.04) return (1 / s).toFloat() }
        return r.toFloat()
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
        val soft = blur(FloatArray(w * h) { (grey[it].toInt() and 255).toFloat() }, w, h)
        // Fine lines, like letters and the grain of wood, fade here; the edge of a sheet doesn't.
        var far = soft; repeat(4) { far = blur(far, w, h) }
        val mag = FloatArray(w * h); val dir = FloatArray(w * h); var top = 0f
        for (y in 1 until h - 1) for (x in 1 until w - 1) { val i = y * w + x
            val gx = far[i + 1 - w] + 2 * far[i + 1] + far[i + 1 + w] - far[i - 1 - w] - 2 * far[i - 1] - far[i - 1 + w]
            val gy = far[i + w - 1] + 2 * far[i + w] + far[i + w + 1] - far[i - w - 1] - 2 * far[i - w] - far[i - w + 1]
            mag[i] = hypot(gx, gy); dir[i] = atan2(gy, gx); top = max(top, mag[i]) }
        if (top < 14f) return null
        // Edges are what stands out in this picture, bright or dim: the strongest eighth.
        val sorted = mag.filter { it > 2f }.sorted(); if (sorted.isEmpty()) return null
        val least = max(sorted[(sorted.size * 0.80).toInt()] * 0.8f, 8f)
        val lines = lines(mag, dir, w, h, least); if (lines.size < 4) return null
        val flat = lines.filter { abs(sin(it.ang)) >= 0.70 }.take(16); val up = lines.filter { abs(cos(it.ang)) > 0.70 }.take(16)
        var best: Quad? = null; var score = 0.0
        for (i in flat.indices) for (j in i + 1 until flat.size) for (k in up.indices) for (l in k + 1 until up.size) {
            val q = quad(flat[i], flat[j], up[k], up[l], w, h) ?: continue
            val big = area(q); if (big < 0.06) continue
            val sides = side(q, soft, w, h) ?: continue
            // A block of text has edges as well, so the larger one wins when both hold.
            val s = sides * Math.pow(big, 0.2); if (s > score) { score = s; best = q }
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
        val peaks = ArrayList<Triple<Float, Int, Int>>(); val floor = least * min(w, h) * 0.09f
        for (a in 0 until STEPS) for (r in 2 until n - 2) { val v = votes[a][r - 1] + votes[a][r] + votes[a][r + 1]; if (v > floor) peaks += Triple(v, a, r) }
        for ((_, a, r) in peaks.sortedByDescending { it.first }) {
            if (taken.any { (b, s) -> val d = abs(a - b); val turned = d > STEPS / 2; min(d, STEPS - d) <= 5 && abs((if (turned) (2 * off - r).toInt() else r) - s) <= far }) continue
            taken += a to r; out += Line(a * PI / STEPS, r - off); if (out.size >= 40) break
        }
        return out
    }

    private fun meet(p: Line, q: Line): Pair<Double, Double>? { val d = p.nx * q.ny - p.ny * q.nx; if (abs(d) < 0.35) return null; return (p.rho * q.ny - q.rho * p.ny) / d to (q.rho * p.nx - p.rho * q.nx) / d }
    private fun quad(f1: Line, f2: Line, u1: Line, u2: Line, w: Int, h: Int): Quad? {
        fun y(l: Line) = (l.rho - w / 2.0 * l.nx) / l.ny
        fun x(l: Line) = (l.rho - h / 2.0 * l.ny) / l.nx
        val (top, low) = if (y(f1) < y(f2)) f1 to f2 else f2 to f1; val (left, right) = if (x(u1) < x(u2)) u1 to u2 else u2 to u1
        if (y(low) - y(top) < h * 0.11 || x(right) - x(left) < w * 0.11) return null
        val c = listOf(meet(top, left), meet(top, right), meet(low, right), meet(low, left)).map { p -> if (p == null || p.first < -w * 0.04 || p.second < -h * 0.04 || p.first > w * 1.04 || p.second > h * 1.04) return null else Spot((p.first / w).toFloat().coerceIn(0f, 1f), (p.second / h).toFloat().coerceIn(0f, 1f)) }
        return Quad(c[0], c[1], c[2], c[3]).takeIf { it.sound }
    }
    private fun area(q: Quad): Double { val p = q.corners; return abs((0..3).sumOf { i -> val u = p[i]; val v = p[(i + 1) % 4]; (u.x * v.y - v.x * u.y).toDouble() }) / 2 }

    /**
     * How well the outline parts a sheet from what it lies on, 0 to 1. All the way round, the inside is brighter than the outside (or
     * darker, for a dark sheet). A pen or the grain of a table is the same on both sides, so it can't be a side. Null when one side isn't one.
     */
    private fun side(q: Quad, soft: FloatArray, w: Int, h: Int): Double? {
        val p = q.corners; val up = FloatArray(4); val down = FloatArray(4); val step = FloatArray(4)
        for (i in 0..3) { val x0 = p[i].x * (w - 1); val y0 = p[i].y * (h - 1); val x1 = p[(i + 1) % 4].x * (w - 1); val y1 = p[(i + 1) % 4].y * (h - 1)
            val long = hypot(x1 - x0, y1 - y0); if (long < 12f) return null; val nx = -(y1 - y0) / long; val ny = (x1 - x0) / long; var u = 0; var d = 0; var sum = 0f; val n = 28
            for (k in 0 until n) { val t = (k + 0.5f) / n; val cx = x0 + (x1 - x0) * t; val cy = y0 + (y1 - y0) * t
                fun at(o: Float) = soft[(cy + ny * o).roundToInt().coerceIn(0, h - 1) * w + (cx + nx * o).roundToInt().coerceIn(0, w - 1)]
                val v = at(4f) - at(-4f); if (v > 9f) u++ else if (v < -9f) d++; sum += v }
            up[i] = u.toFloat() / n; down[i] = d.toFloat() / n; step[i] = abs(sum) / n
            if (max(up[i], down[i]) < 0.6f) return null }
        val m = if (up.min() >= down.min()) up else down; if (m.min() < 0.6f) return null
        // As strong all round as it can be, so a side isn't drawn along something fainter beside the real one.
        val strong = step.fold(1.0) { a, v -> a * min(1f, v / 60f) }
        return m.fold(1.0) { a, v -> a * v } * Math.pow(strong, 0.25)
    }

    /**
     * Puts the sides of a rough [q] exactly on the edges of the sheet, in a larger picture than it was found in: along each side, the
     * strongest edge within [reach] pixels, a straight line through those, and the corners where the lines meet. A side it can't see stays.
     */
    fun sharpen(q: Quad, grey: ByteArray, w: Int, h: Int, reach: Int = max(6, max(w, h) / 45)): Quad {
        fun v(x: Float, y: Float): Float { val xi = x.toInt().coerceIn(0, w - 2); val yi = y.toInt().coerceIn(0, h - 2); val fx = (x - xi).coerceIn(0f, 1f); val fy = (y - yi).coerceIn(0f, 1f); val i = yi * w + xi
            fun g(i: Int) = (grey[i].toInt() and 255).toFloat()
            return (g(i) * (1 - fx) + g(i + 1) * fx) * (1 - fy) + (g(i + w) * (1 - fx) + g(i + w + 1) * fx) * fy }
        val p = q.corners; val lines = ArrayList<Line>()
        for (s in 0..3) { val x0 = p[s].x * w; val y0 = p[s].y * h; val x1 = p[(s + 1) % 4].x * w; val y1 = p[(s + 1) % 4].y * h; val long = hypot(x1 - x0, y1 - y0); val nx = -(y1 - y0) / long; val ny = (x1 - x0) / long; val n = (long / 6).toInt().coerceIn(20, 160)
            val at = FloatArray(n); val off = FloatArray(n); val big = FloatArray(n)
            for (k in 0 until n) { val t = 0.04f + 0.92f * k / (n - 1); val cx = x0 + (x1 - x0) * t; val cy = y0 + (y1 - y0) * t; at[k] = t - 0.5f; var o = -reach.toFloat()
                while (o <= reach) { val d = abs(v(cx + nx * (o + 1.5f), cy + ny * (o + 1.5f)) - v(cx + nx * (o - 1.5f), cy + ny * (o - 1.5f))); if (d > big[k]) { big[k] = d; off[k] = o }; o += 0.5f } }
            // A line through most of them; those far from it (a shadow, a letter, a finger) lose their say.
            val say = FloatArray(n) { if (big[it] > 12f) 1f else 0f }; var a = 0f; var b = 0f
            repeat(6) { round -> var sw = 0f; var st = 0f; var so = 0f; var tt = 0f; var to = 0f; for (k in 0 until n) { val g = say[k]; sw += g; st += g * at[k]; so += g * off[k]; tt += g * at[k] * at[k]; to += g * at[k] * off[k] }
                val det = sw * tt - st * st; if (sw < 6f || det < 1e-4f) { a = Float.NaN; return@repeat }; b = (sw * to - st * so) / det; a = (so - b * st) / sw; val near = max(1.2f, reach / (1.5f + round)); for (k in 0 until n) say[k] = if (big[k] <= 12f) 0f else 1f / (1f + ((off[k] - a - b * at[k]) / near).let { it * it * it * it }) }
            if (a.isNaN() || say.count { it > 0.5f } < n * 0.4) { a = 0f; b = 0f }
            // A hair inside the sheet, so nothing of the table comes along.
            val e0 = a - b / 2 + 0.8f; val e1 = a + b / 2 + 0.8f; val ax = x0 + nx * e0; val ay = y0 + ny * e0; val bx = x1 + nx * e1; val by = y1 + ny * e1; val g = atan2((bx - ax).toDouble(), -(by - ay).toDouble()); lines += Line(g, ax * cos(g) + ay * sin(g)) }
        val c = listOf(3 to 0, 0 to 1, 1 to 2, 2 to 3).map { (i, j) -> val m = meet(lines[i], lines[j]) ?: return q; Spot((m.first / w).toFloat().coerceIn(0f, 1f), (m.second / h).toFloat().coerceIn(0f, 1f)) }
        return Quad(c[0], c[1], c[2], c[3]).takeIf { it.sound && it.far(q) < 0.06f } ?: q
    }

    private fun blur(g: FloatArray, w: Int, h: Int): FloatArray { val t = FloatArray(w * h); val o = FloatArray(w * h)
        for (y in 0 until h) for (x in 0 until w) { val i = y * w + x; t[i] = (g[if (x > 0) i - 1 else i] + 2 * g[i] + g[if (x < w - 1) i + 1 else i]) / 4 }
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
