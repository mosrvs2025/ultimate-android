package app.ultimate.echo

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Seeing a dark room by turning round in it. Hold the phone out and turn once: the phone travels a circle, so the echo from each
 * wall gets shorter as you swing toward it and longer as you swing away. How far it swings is the same for every wall; when it is
 * shortest is the wall's direction. Adding up every echo along each possible swing (a synthetic aperture) lights up the walls.
 *
 * The floor, the ceiling, the phone's own sound and you stay equally far away all the way round, so they have no direction and are
 * taken away. What is left is measured: nothing is drawn where no echo came back. It is a picture of what sends sound back, not a
 * photograph: nearer than 80 cm your own body gets in the way, soft things are faint, and two things closer together than about 6 cm are one. Pure, so it is tested against made-up rooms.
 */
class DarkSight(private val nearM: Double = 0.8, private val farM: Double = 6.0) {
    private val bins = ((farM + 0.8) / Sonar.M_PER_SAMPLE).toInt().coerceAtMost(Sonar.PERIOD - 1) / STEP
    private val yaws = ArrayList<Double>()
    private val echoes = ArrayList<FloatArray>()
    private val around = BooleanArray(SECTORS)
    val frames get() = echoes.size
    /** How much of the circle you have been round, 0 to 1. */
    val turned get() = around.count { it } / SECTORS.toFloat()

    /** One chirp's complex profile, heard while the phone pointed at [yaw] (radians, clockwise or not, as long as it's always the same). */
    fun add(yaw: Double, re: DoubleArray, im: DoubleArray) {
        val n = re.size; var at = 0; var top = 0.0
        for (i in 0 until n) { val m = re[i] * re[i] + im[i] * im[i]; if (m > top) { top = m; at = i } }
        if (top <= 0.0) return
        val scale = 1 / sqrt(top)
        echoes += FloatArray(bins) { b -> var m = 0.0; for (s in 0 until STEP) { val i = (at + b * STEP + s) % n; m = maxOf(m, hypot(re[i], im[i])) }; (m * scale).toFloat() }
        yaws += yaw
        around[(wrap(yaw) / (2 * PI) * SECTORS).toInt().coerceIn(0, SECTORS - 1)] = true
        if (echoes.size > MOST) { echoes.removeAt(0); yaws.removeAt(0) }
    }

    fun clear() { yaws.clear(); echoes.clear(); around.fill(false) }

    /** The picture so far. [arm] is how far the phone is held out, metres; null tries each and keeps the sharpest, which takes longer. */
    fun look(arm: Double? = null): DarkPicture? {
        if (frames < LEAST) return null
        val clean = clean()
        return (if (arm != null) listOf(arm) else ARMS).map { focus(clean, it) }.maxByOrNull { it.sharp }
    }

    /** Each distance against its own usual level: what doesn't change while you turn goes, and a loud distance counts no more than a quiet one. */
    private fun clean(): List<FloatArray> {
        val out = List(frames) { FloatArray(bins) }; val column = FloatArray(frames)
        for (b in 0 until bins) {
            for (q in 0 until frames) column[q] = echoes[q][b]
            column.sort(); val usual = column[frames / 2]
            for (q in 0 until frames) column[q] = (echoes[q][b] - usual).coerceAtLeast(0f)
            val sorted = column.copyOf().also { it.sort() }; val unit = sorted[(frames * 0.7).toInt()].coerceAtLeast(1e-6f)
            for (q in 0 until frames) out[q][b] = (column[q] / unit).coerceAtMost(6f)
        }
        return out
    }

    private fun focus(e: List<FloatArray>, arm: Double): DarkPicture {
        val rows = ((farM - nearM) / CELL).toInt(); val v = FloatArray(rows * WAYS); val held = FloatArray(rows * WAYS); val per = Sonar.M_PER_SAMPLE * STEP
        for (w in 0 until WAYS) {
            val way = w * 2 * PI / WAYS; var total = 0.0; val sum = DoubleArray(rows); val often = DoubleArray(rows)
            for (q in e.indices) {
                val c = cos(yaws[q] - way); val weight = 0.25 + 0.75 * c; if (weight <= 0) continue
                total += weight; val row = e[q]; val near = nearM - arm * c
                for (d in 0 until rows) { val b = ((near + d * CELL) / per).toInt(); if (b in 3 until bins) { sum[d] += row[b] * weight; if (row[b] > 1.5f) often[d] += weight } }
            }
            if (total > 0) for (d in 0 until rows) { v[d * WAYS + w] = (sum[d] / total).toFloat(); held[d * WAYS + w] = (often[d] / total).toFloat() }
        }
        val s = v.copyOf().also { it.sort() }; val mid = s[s.size / 2]
        val off = FloatArray(v.size) { abs(v[it] - mid) }.also { it.sort() }; val unit = (off[off.size / 2] * 1.4826f).coerceAtLeast(1e-6f)
        for (i in v.indices) v[i] = (v[i] - mid) / unit
        s.indices.forEach { s[it] = v[it] }; s.sort()
        return DarkPicture(nearM, CELL, rows, WAYS, v, held, arm, s.takeLast(12).average(), turned)
    }

    companion object {
        /** Echo samples in one stored step: 7 mm, well inside what a chirp can tell apart. */ const val STEP = 2
        const val CELL = 0.04; const val WAYS = 120; const val SECTORS = 36
        /** Frames before there is anything to say (about 3 seconds), and the most kept (about 40 seconds). */ const val LEAST = 70; const val MOST = 940
        val ARMS = listOf(0.2, 0.25, 0.3, 0.35, 0.4, 0.45, 0.5, 0.55, 0.6, 0.65)
        fun wrap(a: Double) = ((a % (2 * PI)) + 2 * PI) % (2 * PI)
        fun apart(a: Double, b: Double) = abs(wrap(a - b + PI) - PI)
    }
}

/** What came back from where. [v] is how far each cell stands above the ordinary, by distance then direction; under about 4 is nothing.
 * [held] is the part of your turn during which it kept answering: a wall does, a chance echo doesn't. */
class DarkPicture(val nearM: Double, val cell: Double, val rows: Int, val ways: Int, val v: FloatArray, val held: FloatArray, val arm: Double, val sharp: Double, val turned: Float) {
    fun at(row: Int, way: Int) = v[row * ways + way]

    /** Something that sent sound back: [corner] when it is where two found walls meet, whose echo has bounced off both. */
    data class Found(val metres: Double, val way: Double, val strength: Float, val corner: Boolean = false)

    /** The clearest things, strongest first. A direction is only claimed once you have been at least three quarters of the way round. */
    fun found(least: Float = SURE, most: Int = 8): List<Found> {
        if (turned < 0.75f) return emptyList()
        val left = v.copyOf(); val out = ArrayList<Found>()
        repeat(most * 3) {
            if (out.size >= most) return@repeat
            var top = 0; for (i in left.indices) if (left[i] > left[top]) top = i
            if (left[top] < least) return@repeat
            val d = nearM + (top / ways) * cell; val w = (top % ways) * 2 * PI / ways
            if (held[top] >= HELD) out += Found(d, w, left[top])
            for (r in 0 until rows) if (abs(nearM + r * cell - d) < 0.35) for (k in 0 until ways) if (DarkSight.apart(k * 2 * PI / ways, w) < 0.49) left[r * ways + k] = Float.NEGATIVE_INFINITY
        }
        return out.map { f -> f.copy(corner = out.any { a -> out.any { b -> a !== b && a !== f && b !== f && a.metres < f.metres && b.metres < f.metres && meets(a, b, f) } }) }
    }

    /** Two walls at right angles meet where one distance is added across the other. */
    private fun meets(a: Found, b: Found, f: Found): Boolean {
        if (abs(DarkSight.apart(a.way, b.way) - PI / 2) > 0.25) return false
        val x = a.metres * cos(a.way) + b.metres * cos(b.way); val y = a.metres * sin(a.way) + b.metres * sin(b.way)
        return abs(hypot(x, y) - f.metres) < 0.3 && DarkSight.apart(atan2(y, x), f.way) < 0.25
    }
    companion object { /** In made-up rooms walls keep answering for 0.56 of the turn or more, chance echoes for 0.41 or less. */ const val HELD = 0.5f; const val SURE = 8f }
}
