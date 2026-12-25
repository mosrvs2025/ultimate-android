package app.ultimate.wear

import kotlin.math.abs

/**
 * Hears a hand wave from the accelerometer alone, the cheapest sensor on the watch: the forearm is upright, and the hand
 * swings side to side a few times, quicker than an arm swings when walking.
 *
 * Watch axes, screen up: X runs from 9 to 3 o'clock, along the forearm. On the left wrist it points to the hand, so a raised
 * hand reads about +9.8 there and a hanging one about -9.8; on the right wrist it is the other way round ([up] = -1).
 */
class WristWave(var up: Int = 1) {
    /** Takes a raised arm of either wrist and remembers which way it was, for the first try after switching it on. */
    var learning = false
    private var gx = 0f; private var gy = 0f; private var gz = 0f; private var began = false
    private var side = 0; private var swings = 0; private var swungAt = 0L; private var quietUntil = Long.MIN_VALUE

    /** One reading in m/s² with gravity in it, at [ms]. True when a wave has just happened. */
    fun feed(x: Float, y: Float, z: Float, ms: Long): Boolean {
        if (!began) { began = true; gx = x; gy = y; gz = z }
        // What stays is gravity; what comes and goes is the hand.
        gx += (x - gx) * SLOW; gy += (y - gy) * SLOW; gz += (z - gz) * SLOW
        val raised = if (learning) abs(gx) > UPRIGHT else gx * up > UPRIGHT
        if (!raised) { side = 0; swings = 0; return false }
        if (swings > 0 && ms - swungAt > LONGEST) { side = 0; swings = 0 }
        val push = y - gy
        if (ms < quietUntil || abs(push) < PUSH) return false
        val s = if (push > 0) 1 else -1
        if (s == side) return false
        // Two pushes too close together are a knock, not a hand going there and back.
        swings = if (side != 0 && ms - swungAt >= SHORTEST) swings + 1 else 1
        side = s; swungAt = ms
        if (swings < SWINGS) return false
        side = 0; swings = 0; quietUntil = ms + QUIET
        if (learning) { up = if (gx > 0) 1 else -1; learning = false }
        return true
    }

    companion object {
        const val SLOW = 0.06f
        /** m/s² along the forearm: within about 50 degrees of straight up. */
        const val UPRIGHT = 6.2f
        const val PUSH = 3f
        const val SHORTEST = 80L
        /** Walking swings an arm once in about half a second each way; a wave is quicker. */
        const val LONGEST = 420L
        const val SWINGS = 5
        const val QUIET = 4_000L
    }
}

/**
 * When to listen: only for [LEASE] after the phone last said its screen is on and the helper is out, or while trying it out.
 * If the phone goes away without a word, it simply runs out.
 */
class WaveLease {
    private var until = 0L
    fun hear(text: String, now: Long) { when (text) { "wave:listen" -> until = now + LEASE; "wave:rest" -> until = 0L } }
    fun tryOut(now: Long) { until = maxOf(until, now + TRY) }
    fun left(now: Long) = (until - now).coerceAtLeast(0L)
    companion object { const val LEASE = 60_000L; const val TRY = 25_000L }
}
