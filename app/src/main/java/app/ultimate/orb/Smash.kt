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
 * Thrown so hard that it goes through the edge: a hole with cracks round it, pieces flying, and the same again where it comes back in. It is a
 * drawing over the screen, and it closes up by itself. In pixels and seconds; [u] is how many pixels a dp is.
 */
class Smash(private val u: Float) {
    class Hole(val wall: Wall, val at: Offset, val seed: Int, /** 1 lets the helper through. */ val size: Float) { var age = 0f; /** Since it started closing, less than 0 before that. */ var closing = -1f }
    class Shard(var x: Float, var y: Float, var vx: Float, var vy: Float, var turn: Float, val spin: Float, val size: Float, var life: Float, val shape: List<Offset>)
    val holes = ArrayList<Hole>(); val shards = ArrayList<Shard>()
    val empty get() = holes.isEmpty() && shards.isEmpty()
    fun clear() { holes.clear(); shards.clear() }

    /** It hits [w] at [at] from inside, or comes in through it: the pieces fly into the room either way. */
    fun burst(w: Wall, at: Offset, seed: Int, size: Float = 1f, pieces: Int = 26) {
        holes += Hole(w, at, seed, size); val r = java.util.Random(seed * 613L + 7)
        repeat(pieces) { val a = inward(w) + (r.nextFloat() - 0.5f) * 2.7f; val v = (260f + 1_150f * r.nextFloat()) * u
            shards += Shard(at.x, at.y, cos(a) * v, sin(a) * v - 200f * u, r.nextFloat() * 360f, (r.nextFloat() - 0.5f) * 1_400f, (5f + 13f * r.nextFloat() * r.nextFloat()) * u, 0.9f + 0.6f * r.nextFloat(),
                List(3 + r.nextInt(2)) { k -> val b = (k + 0.8f * r.nextFloat()) * 1.7f; Offset(cos(b), sin(b)) * (0.6f + 0.6f * r.nextFloat()) }) }
    }
    fun close() { for (h in holes) if (h.closing < 0f) h.closing = 0f }
    fun step(dt: Float) {
        for (h in holes) { h.age += dt; if (h.closing >= 0f) h.closing += dt }; holes.removeAll { it.closing > CLOSES }
        val i = shards.iterator(); while (i.hasNext()) { val s = i.next(); s.life -= dt; if (s.life <= 0f) { i.remove(); continue }; s.vx *= exp(-0.9f * dt); s.vy += 2_600f * u * dt; s.x += s.vx * dt; s.y += s.vy * dt; s.turn += s.spin * dt }
    }

    fun draw(g: DrawScope) = with(g) {
        for (h in holes) hole(h)
        for (s in shards) { val a = (s.life / 0.3f).coerceAtMost(1f); val p = Path().apply { s.shape.forEachIndexed { k, o -> if (k == 0) moveTo(s.x + o.x * s.size, s.y + o.y * s.size) else lineTo(s.x + o.x * s.size, s.y + o.y * s.size) }; close() }
            rotate(s.turn, Offset(s.x, s.y)) { drawPath(p, Brush.linearGradient(listOf(Color(0xFFEAF6FF), Color(0xFF6E8FB8), Color(0xFF26324A)), Offset(s.x - s.size, s.y - s.size), Offset(s.x + s.size, s.y + s.size)), a); drawPath(p, Color.White, a * 0.8f, Stroke(1f * u, join = StrokeJoin.Round)) } }
    }

    private fun DrawScope.hole(h: Hole) {
        val r = java.util.Random(h.seed * 211L + 3); val shut = if (h.closing < 0f) 0f else (h.closing / CLOSES).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }; val left = 1f - shut
        val grow = 1f - exp(-26f * h.age); val open = grow * left * h.size; val middle = inward(h.wall)
        fun go(a: Float, d: Float) = Offset(h.at.x + cos(a) * d, h.at.y + sin(a) * d)
        // The cracks: from the hole into the glass, thinner as they go, some of them forking.
        repeat(9) { k -> val a0 = middle + ((k + 0.5f) / 9 - 0.5f) * 3.1f + (r.nextFloat() - 0.5f) * 0.24f; val long = (62f + 120f * r.nextFloat()) * u * h.size; var a = a0; var d = 30f * u * h.size
            val pts = ArrayList<Offset>(); pts += go(a0, d * open); val steps = 5; repeat(steps) { a += (r.nextFloat() - 0.5f) * 0.34f; d += long / steps; pts += go(a, d * (0.25f + 0.75f * grow) * left) }
            val fork = r.nextFloat() < 0.6f; val fa = a + (if (r.nextBoolean()) 0.5f else -0.5f); val from = pts[3]; val tip = from + Offset(cos(fa), sin(fa)) * (long * 0.34f * grow * left)
            for (pass in 0..1) { val shift = if (pass == 0) Offset(1.1f * u, 1.4f * u) else Offset.Zero; val c = if (pass == 0) Color(0xFF05070D) else Color(0xFFF4FAFF)
                for (j in 1 until pts.size) drawLine(c.copy(alpha = (if (pass == 0) 0.55f else 0.95f) * left), pts[j - 1] + shift, pts[j] + shift, (2.6f - 0.42f * j) * u, StrokeCap.Round)
                if (fork) drawLine(c.copy(alpha = (if (pass == 0) 0.45f else 0.8f) * left), from + shift, tip + shift, 1f * u, StrokeCap.Round) } }
        if (open < 0.02f) return
        // The hole itself, with the dark behind it and a broken rim.
        fun ring(k: Float) = java.util.Random(h.seed * 97L + 1).let { q -> Path().apply { for (i in 0 until 17) { val a = i / 17f * 6.2832f; val d = HOLE * u * open * k * (if (i % 2 == 0) 1.16f else 0.84f) * (0.88f + 0.24f * q.nextFloat()); val p = go(a, d); if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }; close() } }
        drawPath(ring(1.1f), Brush.linearGradient(listOf(Color(0xFFF4FAFF), Color(0xFF7D9CC4)), h.at - Offset(40 * u, 40 * u), h.at + Offset(40 * u, 40 * u)))
        drawPath(ring(1f), Brush.radialGradient(listOf(Color(0xFF241C5C), Color(0xFF0B0D18), Color(0xFF020308)), h.at, HOLE * 1.2f * u))
    }

    companion object {
        /** Half as wide as the hole, in dp, and how long it takes to close, in seconds. */
        const val HOLE = 40f; const val CLOSES = 0.9f
        /** Out through one edge and back in: how long it is gone, and when it knocks. */
        const val AWAY = 1.75f; val KNOCKS = listOf(0.95f, 1.22f, 1.42f)
        /** Which way the room is from a wall, as an angle on the screen. */
        fun inward(w: Wall) = when (w) { Wall.Left -> 0f; Wall.Right -> 3.1416f; Wall.Ceiling -> 1.5708f; Wall.Floor -> -1.5708f }
        /** Up through the floor, always. Unless that is where it went. */
        fun back(w: Wall) = if (w == Wall.Floor) Wall.Ceiling else Wall.Floor
    }
}
