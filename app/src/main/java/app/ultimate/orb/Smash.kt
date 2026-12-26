package app.ultimate.orb

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/**
 * Thrown so hard that it goes through the edge: the glass breaks, for a moment everything is slow, and it is behind the screen. You see its light
 * go by under the glass to the other side, where it breaks in again, still going the way you threw it. Then the glass mends itself. It is a
 * drawing over the screen. In pixels and seconds; [u] is how many pixels a dp is.
 */
class Smash(private val u: Float) {
    class Hole(val wall: Wall, val at: Offset, val seed: Int, /** 1 lets the helper through. */ val size: Float, /** Only cracks, all round: bumped from behind. */ val star: Boolean = false) { var age = 0f; /** Since it started closing, less than 0 before that. */ var closing = -1f }
    class Shard(var x: Float, var y: Float, var vx: Float, var vy: Float, var turn: Float, var spin: Float, val size: Float, var life: Float, val shape: List<Offset>, /** It tumbles, and glints when it is flat towards you. */ var flip: Float, val flipping: Float, val tint: Color)
    val holes = ArrayList<Hole>(); val shards = ArrayList<Shard>()
    /** Where it is behind the glass, while it is there. */
    var behind: Behind? = null; var along = 0f
    /** What the pieces land on. */
    var floor = Float.MAX_VALUE
    private var slow = 0f; private var clock = 0f
    val empty get() = holes.isEmpty() && shards.isEmpty() && behind == null
    fun clear() { holes.clear(); shards.clear(); behind = null; slow = 0f }

    /** It hits [w] at [at] from inside, or comes in through it: the pieces fly into the room either way. */
    fun burst(w: Wall, at: Offset, seed: Int, size: Float = 1f, pieces: Int = 34) {
        holes += Hole(w, at, seed, size); val r = java.util.Random(seed * 613L + 7); if (size >= 1f) slow = SLOW
        repeat(pieces) { val a = inward(w) + (r.nextFloat() - 0.5f) * 2.7f; val v = (260f + 1_150f * r.nextFloat()) * u
            // A few big ones, many small, and dust.
            shards += Shard(at.x, at.y, cos(a) * v, sin(a) * v - 200f * u, r.nextFloat() * 360f, (r.nextFloat() - 0.5f) * 1_400f, (3f + 17f * r.nextFloat() * r.nextFloat()) * u, 0.85f + 0.5f * r.nextFloat(),
                List(3 + r.nextInt(2)) { k -> val b = (k + 0.8f * r.nextFloat()) * 1.7f; Offset(cos(b), sin(b)) * (0.6f + 0.6f * r.nextFloat()) }, r.nextFloat() * 6.28f, 5f + 12f * r.nextFloat(), PRISM[r.nextInt(PRISM.size)]) }
    }
    /** It bumps into the glass from behind, on its way. */
    fun bumped(at: Offset, seed: Int) { holes += Hole(Wall.Floor, at, seed, 0.42f, star = true) }
    fun close() { for (h in holes) if (h.closing < 0f) h.closing = 0f }
    fun step(dt: Float) {
        clock += dt; val t = if (slow > 0f) dt * 0.3f else dt; slow = (slow - dt).coerceAtLeast(0f)
        for (h in holes) { h.age += t; if (h.closing >= 0f) h.closing += t }; holes.removeAll { it.closing > CLOSES }
        val i = shards.iterator(); while (i.hasNext()) { val s = i.next(); s.life -= t; if (s.life <= 0f) { i.remove(); continue }; s.vx *= exp(-0.9f * t); s.vy += 2_600f * u * t; s.x += s.vx * t; s.y += s.vy * t; s.turn += s.spin * t; s.flip += s.flipping * t
            if (s.y > floor && s.vy > 0f) { s.y = floor; s.vy *= -0.34f; s.vx *= 0.6f; s.spin *= 0.5f } }
    }

    fun draw(g: DrawScope) = with(g) {
        behind?.let { light(it) }
        for (h in holes) hole(h)
        for (s in shards) shard(s)
    }

    private fun DrawScope.shard(s: Shard) {
        val a = (s.life / 0.3f).coerceAtMost(1f); val face = cos(s.flip); val thin = kotlin.math.abs(face).coerceAtLeast(0.12f); val glint = ((face - 0.9f) / 0.1f).coerceIn(0f, 1f)
        val p = Path().apply { s.shape.forEachIndexed { k, o -> val x = s.x + o.x * s.size; val y = s.y + o.y * s.size * thin; if (k == 0) moveTo(x, y) else lineTo(x, y) }; close() }
        rotate(s.turn, Offset(s.x, s.y)) {
            drawPath(p, Brush.linearGradient(listOf(Color(0xFFF4FAFF), s.tint, Color(0xFF26324A)), Offset(s.x - s.size, s.y - s.size), Offset(s.x + s.size, s.y + s.size)), a * 0.9f)
            if (glint > 0f) drawPath(p, Color.White, a * glint)
            drawPath(p, Color.White, a * 0.8f, Stroke(1f * u, join = StrokeJoin.Round))
        }
        if (glint > 0f && s.size > 9 * u) { val l = s.size * 1.5f * glint; val c = Color.White.copy(alpha = a * glint); drawLine(c, Offset(s.x - l, s.y), Offset(s.x + l, s.y), 1.2f * u, StrokeCap.Round); drawLine(c, Offset(s.x, s.y - l), Offset(s.x, s.y + l), 1.2f * u, StrokeCap.Round) }
    }

    /** Its glow through the glass, with its eyes in it, and what it leaves behind on the way. */
    private fun DrawScope.light(b: Behind) {
        val q = along.coerceIn(0f, 1f); val seen = (q / 0.12f).coerceIn(0f, 1f)
        for (k in 10 downTo 1) { val p = q - k * 0.028f; if (p <= 0f) continue; val c = b.at(p); val r = (54f - 3.6f * k) * u; drawCircle(Brush.radialGradient(listOf(Color(0xFF8E7CFF).copy(alpha = 0.2f * (1 - k / 11f) * seen), Color.Transparent), c, r), r, c) }
        // Closer to the glass as it goes, so sharper and brighter.
        val c = b.at(q); val near = 0.55f + 0.45f * q; val r = (104f - 22f * q) * u
        drawCircle(Brush.radialGradient(0f to Color(0xFFBFFBF3).copy(alpha = 0.72f * near * seen), 0.3f to Color(0xFF7DF3E6).copy(alpha = 0.46f * near * seen), 0.62f to Color(0xFF8E7CFF).copy(alpha = 0.24f * near * seen), 1f to Color.Transparent, center = c, radius = r), r, c)
        drawCircle(Color(0xFF0B0D18), 24f * u, c, alpha = 0.34f * near * seen)
        val look = b.at((q + 0.04f).coerceAtMost(1f)) - b.at((q - 0.04f).coerceAtLeast(0f)); val l = look.getDistance().coerceAtLeast(1f); val to = Offset(look.x / l, look.y / l) * (6f * u)
        for (side in intArrayOf(-1, 1)) drawOval(Color.White, c + to + Offset(side * 8.5f * u - 3.6f * u, -5.5f * u), androidx.compose.ui.geometry.Size(7.2f * u, 11f * u), alpha = 0.85f * near * seen)
    }

    private fun DrawScope.hole(h: Hole) {
        val r = java.util.Random(h.seed * 211L + 3); val shut = if (h.closing < 0f) 0f else (h.closing / CLOSES).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }; val left = 1f - shut
        val grow = 1f - exp(-26f * h.age); val open = grow * left * h.size; val middle = inward(h.wall); val whole = h.size >= 1f
        fun go(a: Float, d: Float) = Offset(h.at.x + cos(a) * d, h.at.y + sin(a) * d)
        // The moment it breaks: a flash, and a ring running out through the glass with its colours a little apart.
        if (whole && h.age < 0.42f) { val k = 1f - h.age / 0.42f; val rr = (90f + 260f * h.age) * u
            drawCircle(Brush.radialGradient(0f to Color.White.copy(alpha = 0.95f * k * k), 0.35f to Color(0xFF7DF3E6).copy(alpha = 0.5f * k * k), 1f to Color.Transparent, center = h.at, radius = rr), rr, h.at)
            val out = (30f + 720f * h.age) * u; for ((n, c) in listOf(Color(0xFF7DF3E6), Color.White, Color(0xFFFF8AD8)).withIndex()) drawCircle(c, (out + (n - 1) * 5f * u).coerceAtLeast(1f), h.at, alpha = 0.5f * k * k, style = Stroke((1.5f + 7f * k) * u)) }
        // The cracks: from the hole into the glass, thinner as they go, some of them forking, and joined up like a web.
        val n = if (h.star) 9 else 11; val fan = if (h.star) 6.2832f else 3.1f; val lines = ArrayList<List<Offset>>(); val forks = ArrayList<Pair<Offset, Offset>>()
        repeat(n) { k -> val a0 = middle + ((k + 0.5f) / n - 0.5f) * fan + (r.nextFloat() - 0.5f) * 0.2f; val long = (62f + 130f * r.nextFloat()) * u * h.size; var a = a0; var d = (if (h.star) 2f else 30f) * u * h.size
            val pts = ArrayList<Offset>(); pts += go(a0, d * open); repeat(STEPS) { a += (r.nextFloat() - 0.5f) * 0.34f; d += long / STEPS; pts += go(a, d * (0.25f + 0.75f * grow) * left) }
            lines += pts; val fork = r.nextFloat() < 0.6f; val fa = a + (if (r.nextBoolean()) 0.5f else -0.5f); if (fork) forks += pts[3] to pts[3] + Offset(cos(fa), sin(fa)) * (long * 0.34f * grow * left) }
        val web = ArrayList<Triple<Offset, Offset, Int>>(); for (j in 1..3) for (k in 0 until if (h.star) n else n - 1) if (r.nextFloat() < 0.78f - 0.16f * j) web += Triple(lines[k][j], lines[(k + 1) % n][j], j)
        // Light runs out along them as it breaks, and back in as they mend.
        val wave = if (h.closing < 0f) h.age * 13f else (1f - shut) * 7f - 1f
        fun lit(j: Int) = exp(-(wave - j) * (wave - j) / 1.4f)
        for (pts in lines) for (j in 1 until pts.size) lit(j).let { if (it > 0.03f) drawLine((if (j % 2 == 0) Color(0xFF8E7CFF) else Color(0xFF7DF3E6)).copy(alpha = 0.55f * it), pts[j - 1], pts[j], 8f * u, StrokeCap.Round) }
        for (pass in 0..1) { val shift = if (pass == 0) Offset(1.1f * u, 1.4f * u) else Offset.Zero; val c = if (pass == 0) Color(0xFF05070D) else Color(0xFFF4FAFF)
            for (pts in lines) for (j in 1 until pts.size) drawLine(c.copy(alpha = (if (pass == 0) 0.55f else 0.95f) * left), pts[j - 1] + shift, pts[j] + shift, (2.6f - 0.42f * j) * u * (if (h.star) 0.6f else 1f), StrokeCap.Round)
            for ((p, q) in forks) drawLine(c.copy(alpha = (if (pass == 0) 0.45f else 0.8f) * left), p + shift, q + shift, 1f * u, StrokeCap.Round)
            for ((p, q, j) in web) drawLine(c.copy(alpha = (if (pass == 0) 0.35f else 0.62f) * left), p + shift, q + shift, (1.3f - 0.2f * j) * u, StrokeCap.Round) }
        // Mending: sparks from all round go back in.
        if (shut > 0f && whole) for (k in 0 until 18) { val a = middle + (r.nextFloat() - 0.5f) * 3.1f + shut * 1.6f; val d = (60f + 110f * r.nextFloat()) * u * left; val s = (1.4f + 2.2f * r.nextFloat()) * u; val x = kotlin.math.sin(shut * 3.1416f); drawCircle(PRISM[k % PRISM.size], s * 2.6f, go(a, d), alpha = 0.28f * x); drawCircle(Color.White, s, go(a, d), alpha = 0.95f * x) }
        if (h.star || open < 0.02f) return
        // The hole itself, with the dark behind it, a few lights a long way off, and a broken rim.
        fun ring(k: Float) = java.util.Random(h.seed * 97L + 1).let { q -> Path().apply { for (i in 0 until 17) { val a = i / 17f * 6.2832f; val d = HOLE * u * open * k * (if (i % 2 == 0) 1.16f else 0.84f) * (0.88f + 0.24f * q.nextFloat()); val p = go(a, d); if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }; close() } }
        val glow = HOLE * 2.1f * u * open; if (whole) drawCircle(Brush.radialGradient(listOf(Color(0xFF7DF3E6).copy(alpha = 0.5f), Color(0xFF8E7CFF).copy(alpha = 0.22f), Color.Transparent), h.at, glow), glow, h.at)
        drawPath(ring(1.1f), Brush.linearGradient(listOf(Color(0xFFF4FAFF), Color(0xFF7D9CC4)), h.at - Offset(40 * u, 40 * u), h.at + Offset(40 * u, 40 * u)))
        drawPath(ring(1f), Brush.radialGradient(listOf(Color(0xFF3A2C8C), Color(0xFF0B0D18), Color(0xFF020308)), h.at, HOLE * 1.2f * u))
        val far = java.util.Random(h.seed * 31L + 5)
        if (whole) for (k in 0 until 9) { val a = far.nextFloat() * 6.2832f + clock * 0.5f; val d = HOLE * 0.72f * u * open * far.nextFloat(); drawCircle(PRISM[k % PRISM.size], (0.8f + far.nextFloat()) * u, go(a, d), alpha = 0.9f * left) }
    }

    /** The way behind the glass, from the hole it went out by to the one it comes in by. */
    data class Behind(val from: Offset, val over: Offset, val to: Offset) { fun at(q: Float) = from * ((1 - q) * (1 - q)) + over * (2 * (1 - q) * q) + to * (q * q) }

    companion object {
        /** Half as wide as the hole, in dp, and how long it takes to close, in seconds. */
        const val HOLE = 40f; const val CLOSES = 0.9f
        /** How long everything is slow when it breaks. */
        const val SLOW = 0.16f
        private const val STEPS = 5
        /** Out through one edge and back in: when its light sets off and gets there, when it bumps into the glass on the way, when it knocks at the other side, and when it is through. */
        const val QUIET = 0.3f; const val THERE = 1.25f; val BUMPS = listOf(0.62f, 0.95f); val KNOCKS = listOf(1.25f, 1.42f); const val AWAY = 1.62f
        private val PRISM = listOf(Color(0xFF7DF3E6), Color(0xFF8E7CFF), Color(0xFFFF8AD8), Color(0xFFFFD27A), Color(0xFF7FB6FF))
        /** Which way the room is from a wall, as an angle on the screen. */
        fun inward(w: Wall) = when (w) { Wall.Left -> 0f; Wall.Right -> 3.1416f; Wall.Ceiling -> 1.5708f; Wall.Floor -> -1.5708f }
        /** Out on the right is in on the left, as if the phone were a room you can go round the back of. The same as between two phones. */
        fun back(w: Wall) = Trip.through(w)
        /** Out by [out] at [at], on a screen [w] by [h]. [slope]: how far it went along the wall for each pixel towards it, so it comes in further on the way it was going. */
        fun behind(out: Wall, at: Offset, slope: Float, w: Float, h: Float): Behind {
            val s = slope.takeIf { it.isFinite() }?.coerceIn(-1f, 1f) ?: 0f
            val to = if (out.side) Offset(if (out == Wall.Right) 0f else w, (at.y + s * w * 0.35f).coerceIn(h * 0.14f, h * 0.74f)) else Offset((at.x + s * h * 0.2f).coerceIn(w * 0.16f, w * 0.84f), if (out == Wall.Floor) 0f else h)
            return Behind(at, (at + to) / 2f + if (out.side) Offset(0f, -h * 0.09f) else Offset((if (at.x < w / 2) 1 else -1) * w * 0.16f, 0f), to)
        }
    }
}
