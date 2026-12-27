package app.ultimate.air

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot

/**
 * Where he is while you steer him: he holds on just beside the exact point, so what you aim at stays in view, and swings after it like something with weight.
 * He changes sides near an edge so he is never off the screen. In pixels. Pure.
 */
class Rider(private val gap: Float, private val half: Float) {
    var x = 0f; private set
    var y = 0f; private set
    var vx = 0f; private set
    var vy = 0f; private set
    private var right = true; private var below = true; private var here = false
    /** He starts from ([fx], [fy]), where he was floating, and flies over. */
    fun from(fx: Float, fy: Float) { x = fx; y = fy; vx = 0f; vy = 0f; here = true }
    fun gone() { here = false }

    /** One step after the point at ([px], [py]) on a screen of [w] by [h]. False once he hangs still. */
    fun step(px: Float, py: Float, w: Float, h: Float, dt: Float): Boolean {
        val reach = gap + 2 * half
        // Over to the other side only when this one is full, and back only with room to spare, so he doesn't flicker at the line.
        if (right && px + reach > w) right = false else if (!right && (px - reach < 0 || px + reach * 1.6f < w)) right = true
        if (below && py + reach > h) below = false else if (!below && (py - reach < 0 || py + reach * 1.6f < h)) below = true
        val tx = px + (if (right) 1 else -1) * (gap + half) ; val ty = py + (if (below) 1 else -1) * (gap + half)
        if (!here) { from(tx, ty); return false }
        var left = dt.coerceIn(0f, 0.05f)
        while (left > 0f) { val s = minOf(left, 0.008f); vx += ((tx - x) * PULL - vx * DRAG) * s; vy += ((ty - y) * PULL - vy * DRAG) * s; x += vx * s; y += vy * s; left -= s }
        if (abs(tx - x) + abs(ty - y) < 0.5f && hypot(vx, vy) < 4f) { x = tx; y = ty; vx = 0f; vy = 0f; return false }
        return true
    }
    private companion object { const val PULL = 420f; const val DRAG = 27f }
}
