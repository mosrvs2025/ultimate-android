package app.ultimate.wear

import app.ultimate.orb.Wall
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot

/**
 * Him in a round room: he falls to whichever side is down, rolls along the edge and bounces off it. In dp and seconds, measured from the middle of
 * the screen. [r] is how far his middle may go. Pure.
 */
internal class Bowl(private val r: Float) {
    var x = 0f; private set
    var y = 0f; private set
    var vx = 0f; private set
    var vy = 0f; private set
    /** How hard he hit the edge in the last step, or 0. */ var knock = 0f; private set
    val speed get() = hypot(vx, vy)

    fun put(px: Float, py: Float) { val d = hypot(px, py); val k = if (d > r) r / d else 1f; x = px * k; y = py * k; vx = 0f; vy = 0f }
    fun throwIt(px: Float, py: Float) { val s = hypot(px, py); val k = if (s > MAX) MAX / s else 1f; vx = px * k; vy = py * k }

    /** One frame, with ([ax], [ay]) pulling, in dp a second squared. True once he lies still. */
    fun step(ax: Float, ay: Float, dt: Float): Boolean {
        knock = 0f; val t = dt.coerceIn(0f, 0.05f); val n = (t * 480).toInt().coerceAtLeast(1); val h = t / n
        repeat(n) {
            vx += ax * h; vy += ay * h; val drag = exp(-0.35f * h); vx *= drag; vy *= drag; x += vx * h; y += vy * h
            val d = hypot(x, y)
            if (d > r) { val nx = x / d; val ny = y / d; x = nx * r; y = ny * r; val out = vx * nx + vy * ny
                if (out > 0f) { knock = maxOf(knock, out); val back = if (out < 60f) 1f else 1f + BOUNCE; vx -= nx * out * back; vy -= ny * out * back }
                // Along the edge he rolls, and slows down.
                val rub = exp(-2.2f * h); vx *= rub; vy *= rub }
        }
        val s = speed; if (s > MAX) { vx *= MAX / s; vy *= MAX / s }
        if (s > 9f) return false
        // Still, and nothing pulls him on: in the open that is no pull at all, at the edge only the pull along it counts.
        val pull = hypot(ax, ay); if (pull < 1f) { vx = 0f; vy = 0f; return true }
        if (hypot(x, y) < r - 0.6f) return false
        if (abs(ax * y - ay * x) / r > 0.12f * pull || ax * x + ay * y < 0f) return false
        vx = 0f; vy = 0f; return true
    }

    companion object {
        /** What one g pulls, in dp a second squared: the screen is small, so less than on the phone. */ const val G = 1_500f
        const val BOUNCE = 0.62f; const val MAX = 2_400f
        /** Hits the edge harder than this and he goes through. Falling across the whole screen gives about 800. */ const val THROUGH = 1_250f
        /** Harder than this and he sees stars. */ const val DIZZY = 700f

        /** The accelerometer's reading as what pulls him across the screen (right and down). A flat watch pulls him nowhere. */
        fun pull(sx: Float, sy: Float): Pair<Float, Float> { val k = G / 9.81f; val x = -sx * k; val y = sy * k; return if (hypot(sx, sy) < 0.7f) 0f to 0f else x to y }
        /** The side he left through, and how far along it, as the phone understands it. */
        fun side(x: Float, y: Float, r: Float): Pair<Wall, Float> = (if (abs(x) >= abs(y)) { if (x < 0) Wall.Left else Wall.Right } else if (y < 0) Wall.Ceiling else Wall.Floor) to ((y / r + 1f) / 2f).coerceIn(0.1f, 0.9f)
        /** The crown let go after [turns] of winding: how fast he shoots off. */
        fun wound(turns: Float) = (500f + 520f * abs(turns)).coerceAtMost(MAX)
    }
}
