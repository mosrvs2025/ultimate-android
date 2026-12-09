package app.ultimate.launcher

import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Reads one letter drawn with a finger on the home screen (the Sketch style), on the phone and with no model: the stroke is resampled to
 * evenly spaced points, scaled to a square and centred, then compared point by point with a few hand-made strokes for each letter
 * (the "$1" way of matching gestures, without the rotation step so that an N and a Z stay different). It never answers with certainty:
 * it gives the closest letters, best first, so the screen can offer the next best when the first is wrong.
 */
object SketchLetters {
    data class P(val x: Float, val y: Float)
    data class Guess(val letter: Char, val score: Float)

    private const val N = 48

    /** Each letter as one or more single strokes on a 100 x 100 grid, y downwards, drawn the way most people draw them in one go. */
    private val SHAPES: Map<Char, List<List<Pair<Int, Int>>>> = mapOf(
        'A' to listOf(listOf(0 to 100, 50 to 0, 100 to 100), listOf(0 to 100, 50 to 0, 100 to 100, 25 to 55, 75 to 55)),
        'B' to listOf(
            listOf(0 to 0, 0 to 100, 0 to 0, 65 to 3, 85 to 22, 65 to 47, 5 to 50, 72 to 53, 92 to 75, 72 to 97, 0 to 100),
            listOf(0 to 100, 0 to 0, 65 to 3, 85 to 22, 65 to 47, 5 to 50, 72 to 53, 92 to 75, 72 to 97, 0 to 100),
        ),
        'C' to listOf(listOf(90 to 15, 60 to 0, 25 to 5, 5 to 35, 5 to 65, 25 to 95, 60 to 100, 90 to 85)),
        'D' to listOf(
            listOf(0 to 0, 0 to 100, 0 to 0, 55 to 5, 92 to 35, 92 to 65, 55 to 95, 0 to 100),
            listOf(0 to 100, 0 to 0, 55 to 5, 92 to 35, 92 to 65, 55 to 95, 0 to 100),
        ),
        'E' to listOf(
            listOf(85 to 8, 50 to 0, 15 to 12, 12 to 35, 45 to 50, 10 to 62, 12 to 90, 50 to 100, 88 to 90),
            listOf(90 to 0, 0 to 0, 0 to 50, 70 to 50, 0 to 50, 0 to 100, 90 to 100),
        ),
        'F' to listOf(listOf(90 to 0, 0 to 0, 0 to 100), listOf(90 to 0, 0 to 0, 0 to 50, 65 to 50, 0 to 50, 0 to 100)),
        'G' to listOf(listOf(90 to 15, 60 to 0, 20 to 5, 3 to 40, 10 to 78, 40 to 100, 78 to 95, 95 to 68, 95 to 55, 58 to 55)),
        'H' to listOf(listOf(0 to 0, 0 to 100, 0 to 55, 45 to 40, 90 to 55, 90 to 100), listOf(0 to 0, 0 to 100, 0 to 50, 100 to 50, 100 to 0, 100 to 100)),
        'I' to listOf(listOf(50 to 0, 50 to 100)),
        'J' to listOf(listOf(85 to 0, 85 to 72, 70 to 95, 42 to 100, 15 to 85)),
        'K' to listOf(listOf(90 to 0, 10 to 50, 90 to 100), listOf(0 to 0, 0 to 100, 0 to 55, 85 to 0, 15 to 50, 90 to 100)),
        'L' to listOf(listOf(0 to 0, 0 to 100, 80 to 100)),
        'M' to listOf(listOf(0 to 100, 0 to 0, 50 to 60, 100 to 0, 100 to 100), listOf(0 to 100, 20 to 0, 50 to 65, 80 to 0, 100 to 100)),
        'N' to listOf(listOf(0 to 100, 0 to 0, 100 to 100, 100 to 0)),
        'O' to listOf(
            listOf(50 to 0, 15 to 15, 0 to 50, 15 to 85, 50 to 100, 85 to 85, 100 to 50, 85 to 15, 50 to 0),
            listOf(50 to 0, 85 to 15, 100 to 50, 85 to 85, 50 to 100, 15 to 85, 0 to 50, 15 to 15, 50 to 0),
        ),
        'P' to listOf(
            listOf(0 to 100, 0 to 0, 65 to 3, 90 to 25, 65 to 48, 0 to 50),
            listOf(0 to 0, 0 to 100, 0 to 0, 65 to 3, 90 to 25, 65 to 48, 0 to 50),
        ),
        'Q' to listOf(listOf(50 to 0, 15 to 15, 0 to 50, 15 to 85, 50 to 100, 85 to 85, 100 to 50, 85 to 15, 50 to 0, 45 to 55, 100 to 105)),
        'R' to listOf(
            listOf(0 to 100, 0 to 0, 65 to 3, 90 to 25, 65 to 48, 5 to 50, 90 to 100),
            listOf(0 to 0, 0 to 100, 0 to 0, 65 to 3, 90 to 25, 65 to 48, 5 to 50, 90 to 100),
        ),
        'S' to listOf(listOf(90 to 10, 50 to 0, 10 to 15, 15 to 40, 50 to 50, 85 to 60, 90 to 85, 50 to 100, 10 to 90)),
        'T' to listOf(listOf(0 to 0, 100 to 0, 50 to 0, 50 to 100), listOf(0 to 0, 100 to 0)),
        'U' to listOf(listOf(0 to 0, 0 to 70, 20 to 100, 80 to 100, 100 to 70, 100 to 0)),
        'V' to listOf(listOf(0 to 0, 50 to 100, 100 to 0)),
        'W' to listOf(listOf(0 to 0, 25 to 100, 50 to 35, 75 to 100, 100 to 0)),
        'X' to listOf(listOf(0 to 0, 100 to 100, 100 to 0, 0 to 100), listOf(100 to 0, 0 to 100, 0 to 0, 100 to 100)),
        'Y' to listOf(listOf(0 to 0, 50 to 50, 100 to 0, 50 to 50, 50 to 100), listOf(0 to 0, 0 to 40, 30 to 55, 80 to 45, 100 to 0, 100 to 75, 70 to 100, 30 to 95)),
        'Z' to listOf(listOf(0 to 0, 100 to 0, 0 to 100, 100 to 100)),
    )

    private val TEMPLATES: List<Pair<Char, List<P>>> = SHAPES.flatMap { (c, strokes) -> strokes.map { s -> c to normalise(s.map { (x, y) -> P(x.toFloat(), y.toFloat()) }) } }

    /** The letters a template exists for. */
    val letters: Set<Char> get() = SHAPES.keys

    /** The closest letters to [stroke], best first (at most [count]); empty when the stroke is too small or short to be a letter. */
    fun guess(stroke: List<P>, count: Int = 3, allowed: Set<Char>? = null): List<Guess> {
        if (stroke.size < 2) return emptyList()
        val w = stroke.maxOf { it.x } - stroke.minOf { it.x }; val h = stroke.maxOf { it.y } - stroke.minOf { it.y }
        if (max(w, h) < 1e-3f || pathLength(stroke) < 1e-3f) return emptyList()
        val pts = normalise(stroke)
        return TEMPLATES.asSequence().filter { allowed == null || it.first in allowed }
            .map { (c, t) -> c to distance(pts, t) }
            .groupBy({ it.first }, { it.second }).map { (c, ds) -> Guess(c, score(ds.min())) }
            .sortedByDescending { it.score }.take(count)
    }

    /** A drawn stroke good enough to act on without asking: the best guess is a fair match and clearly ahead of the next. */
    fun confident(guesses: List<Guess>): Boolean {
        val a = guesses.getOrNull(0) ?: return false
        val b = guesses.getOrNull(1)?.score ?: 0f
        return a.score >= 0.70f && a.score - b >= 0.04f
    }

    /** A template drawn as a stroke of [steps] points at [scale] from [origin] (for tests and the demo). */
    fun sample(letter: Char, variant: Int = 0, scale: Float = 1f, origin: P = P(0f, 0f)): List<P> =
        SHAPES.getValue(letter)[variant].map { (x, y) -> P(origin.x + x * scale, origin.y + y * scale) }

    // ---- $1-style matching

    private fun score(d: Float): Float = (1f - d / (0.5f * sqrt(2f) * SIZE)).coerceIn(0f, 1f)
    private const val SIZE = 100f

    internal fun normalise(stroke: List<P>): List<P> {
        val r = resample(stroke, N)
        val minX = r.minOf { it.x }; val maxX = r.maxOf { it.x }; val minY = r.minOf { it.y }; val maxY = r.maxOf { it.y }
        // One scale for both directions: an I stays a thin line and an O stays round (stretching both to the square would make them alike).
        val s = SIZE / max(max(maxX - minX, maxY - minY), 1e-3f)
        val scaled = r.map { P((it.x - minX) * s, (it.y - minY) * s) }
        val cx = scaled.sumOf { it.x.toDouble() }.toFloat() / scaled.size; val cy = scaled.sumOf { it.y.toDouble() }.toFloat() / scaled.size
        return scaled.map { P(it.x - cx, it.y - cy) }
    }

    private fun pathLength(p: List<P>): Float = (1 until p.size).sumOf { hypot((p[it].x - p[it - 1].x).toDouble(), (p[it].y - p[it - 1].y).toDouble()) }.toFloat()

    internal fun resample(points: List<P>, n: Int): List<P> {
        val step = pathLength(points) / (n - 1)
        if (step <= 0f) return List(n) { points.first() }
        val out = ArrayList<P>(n); out.add(points.first())
        var acc = 0f
        var prev = points.first()
        var i = 1
        while (i < points.size) {
            val cur = points[i]
            val d = hypot((cur.x - prev.x).toDouble(), (cur.y - prev.y).toDouble()).toFloat()
            if (d > 0f && acc + d >= step) {
                val t = (step - acc) / d
                val q = P(prev.x + t * (cur.x - prev.x), prev.y + t * (cur.y - prev.y))
                out.add(q); prev = q; acc = 0f
                if (out.size == n) break
            } else { acc += d; prev = cur; i++ }
        }
        while (out.size < n) out.add(points.last())
        return out
    }

    private fun distance(a: List<P>, b: List<P>): Float = a.indices.sumOf { hypot((a[it].x - b[it].x).toDouble(), (a[it].y - b[it].y).toDouble()) }.toFloat() / a.size

    // ---- which apps a run of drawn letters means

    /**
     * The apps whose name, or a word in it, starts with [prefix] (letters drawn one after another), best first: a name that starts with it
     * before a later word that does, then [order] (the owner's sort), then alphabetical.
     */
    fun matches(apps: List<HomeApp>, prefix: String, order: (HomeApp) -> Int = { 0 }): List<HomeApp> {
        if (prefix.isEmpty()) return emptyList()
        val p = prefix.lowercase()
        fun rank(a: HomeApp): Int? {
            val l = a.label.lowercase()
            if (l.startsWith(p)) return 0
            val words = l.split(' ', '-', '_', '.', ':').filter { it.isNotEmpty() }
            return if (words.drop(1).any { it.startsWith(p) }) 1 else null
        }
        return apps.mapNotNull { a -> rank(a)?.let { a to it } }.sortedWith(compareBy({ it.second }, { order(it.first) }, { it.first.label.lowercase() })).map { it.first }
    }

    /** The letters that would still match an app after [prefix], so the recogniser only has to choose among letters that lead somewhere. */
    fun nextLetters(apps: List<HomeApp>, prefix: String): Set<Char> {
        val p = prefix.lowercase()
        val out = HashSet<Char>()
        apps.forEach { a ->
            val l = a.label.lowercase()
            val starts = listOf(l) + l.split(' ', '-', '_', '.', ':').drop(1)
            starts.forEach { w -> if (w.startsWith(p) && w.length > p.length) w[p.length].uppercaseChar().takeIf { it in 'A'..'Z' }?.let(out::add) }
        }
        return out
    }
}
