package app.ultimate.orb

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot

/** Where the helper may fly: its top-left corner stays inside this. */
data class Room(val left: Float, val top: Float, val right: Float, val bottom: Float)

/**
 * The helper as a thing with weight: it trails your finger on a spring, and thrown, it falls and bounces. Pure, in pixels and seconds, so the
 * motion is tested. [u] is how many pixels a dp is.
 */
class Body(var x: Float, var y: Float, private val u: Float) {
    var vx = 0f; var vy = 0f
    /** How many times it hit something since it was thrown, and how hard and which way the last hit was. */
    var hits = 0; private set
    var knock = 0f; private set
    var wall = Wall.Floor; private set
    val knockSide get() = wall.side

    val speed get() = hypot(vx, vy) / u
    fun halt() { vx = 0f; vy = 0f; hits = 0 }
    fun throwIt(px: Float, py: Float) { val s = hypot(px, py) / u; val k = if (s > MAX) MAX / s else 1f; vx = px * k; vy = py * k; hits = 0 }

    /** One frame on a spring towards ([tx], [ty]). True once it is there. */
    fun follow(tx: Float, ty: Float, dt: Float, stiff: Float, damp: Float): Boolean {
        steps(dt) { h -> vx += (stiff * (tx - x) - damp * vx) * h; vy += (stiff * (ty - y) - damp * vy) * h; x += vx * h; y += vy * h }
        if (hypot(tx - x, ty - y) > 0.6f * u || speed > 12f) return false
        x = tx; y = ty; vx = 0f; vy = 0f; return true
    }

    /** Pushed for a frame, in dp a second squared: the phone moved around it. */
    fun push(ax: Float, ay: Float, dt: Float) { val h = dt.coerceIn(0f, 0.05f) * u; val x = vx + ax * h; val y = vy + ay * h; val s = hypot(x, y) / u; val k = if (s > MAX) MAX / s else 1f; vx = x * k; vy = y * k }

    /**
     * One frame in the air. [knock] is how hard it hit something in this frame, in dp a second, or 0. True once it lies still. It falls towards
     * [down]; with [weight] 0 it floats.
     */
    fun fly(r: Room, dt: Float, down: Wall = Wall.Floor, weight: Float = 1f): Boolean {
        knock = 0f; val dx = when (down) { Wall.Left -> -1f; Wall.Right -> 1f; else -> 0f }; val dy = when (down) { Wall.Floor -> 1f; Wall.Ceiling -> -1f; else -> 0f }
        // What it lies on stops a slow bounce and rubs along the way.
        fun back(v: Float, at: Wall): Float { val s = abs(v); hit(s, at); return if (at == down && weight > 0f) { if (at.side) vy *= 0.88f else vx *= 0.88f; if (s < 160 * u) 0f else s * BOUNCE } else s * BOUNCE }
        steps(dt) { h ->
            vx += GRAVITY * weight * dx * u * h; vy += GRAVITY * weight * dy * u * h; val drag = exp(-0.25f * h); vx *= drag; vy *= drag
            x += vx * h; y += vy * h
            if (x < r.left) { x = r.left; vx = back(vx, Wall.Left) } else if (x > r.right) { x = r.right; vx = -back(vx, Wall.Right) }
            if (y < r.top) { y = r.top; vy = back(vy, Wall.Ceiling) } else if (y > r.bottom) { y = r.bottom; vy = -back(vy, Wall.Floor) }
            // Rolling along what it lies on.
            if (weight > 0f && lies(r, down)) { if (down.side) { if (vx == 0f) vy *= exp(-3.5f * h) } else if (vy == 0f) vx *= exp(-3.5f * h) }
        }
        return weight > 0f && lies(r, down) && abs(vy) < 30 * u && abs(vx) < 30 * u
    }
    private fun lies(r: Room, down: Wall) = when (down) { Wall.Floor -> y >= r.bottom - 0.5f; Wall.Ceiling -> y <= r.top + 0.5f; Wall.Left -> x <= r.left + 0.5f; Wall.Right -> x >= r.right - 0.5f }

    private fun hit(v: Float, at: Wall) { val s = v / u; if (s > 160) { hits++; if (s > knock) { knock = s; wall = at } } }
    /** Small equal steps, so a slow frame can't throw it through a wall or make the spring explode. */
    private inline fun steps(dt: Float, step: (Float) -> Unit) { val n = (dt.coerceIn(0f, 0.05f) * 480).toInt().coerceAtLeast(1); repeat(n) { step(dt.coerceIn(0f, 0.05f) / n) } }

    companion object {
        const val GRAVITY = 3_000f; const val BOUNCE = 0.66f
        /** Let go faster than this (dp a second) and it is a throw. Slower, and it is put down. */
        const val THROW = 1_300f
        /** Hits a wall harder than this and it splats. More than falling the whole height of a screen gives, so only a hard throw does it. */
        const val SPLAT = 2_600f
        const val SNAP = 50L
        private const val MAX = 4_500f

        /** The speed at letting go, from the last tenth of a second of [path]: time in ms, x, y. Out of a swing only the last [SNAP] ms are the throw. */
        fun flick(path: List<Triple<Long, Float, Float>>, ms: Long = 100): Pair<Float, Float> {
            val end = path.lastOrNull() ?: return 0f to 0f
            val from = path.firstOrNull { end.first - it.first <= ms } ?: return 0f to 0f
            val t = (end.first - from.first) / 1000f
            return if (t < 0.008f) 0f to 0f else (end.second - from.second) / t to (end.third - from.third) / t
        }
    }
}

/** How it is moving right now, for its face: read only while drawing, so moving costs a redraw and nothing more. */
class BuddyMove {
    /** Speed, where 1 is fast. */ var vx by mutableFloatStateOf(0f); var vy by mutableFloatStateOf(0f)
    /** Fresh from a hit: 1 flat against it, fading to 0. */ var hit by mutableFloatStateOf(0f)
    /** 1 when it hit a side, 0 for floor or ceiling. */ var side by mutableFloatStateOf(0f)
    fun still() { vx = 0f; vy = 0f; hit = 0f }
}
