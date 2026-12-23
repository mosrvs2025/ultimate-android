package app.ultimate.wear

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sign
import kotlin.math.sqrt

/**
 * Your arm as a pointer: where you point is where the phone's cursor goes. Pure, so the feel of it is tested.
 *
 * It measures turning against which way is up, not against the watch. Swinging your arm sideways is left and right, raising
 * it is up and down, however the wrist happens to be rolled. Rolling the wrist itself moves nothing, which leaves it free
 * to be the click: a quick twist out and back taps.
 *
 * The forearm runs along the watch's x axis, but which end the hand is on depends on the wrist and on how the watch is
 * worn. [Training] finds out by letting the arm hang, when the hand points at the floor.
 */
class WristPointer(var fit: Fit = Fit()) {
    /** [hand] is +1 or -1: which way along x the hand is. [wide] and [tall] are the swings, in radians, that cross the screen. */
    data class Fit(val hand: Int = 1, val wide: Float = 0.70f, val tall: Float = 0.55f) {
        fun save() = "$hand,$wide,$tall"
        companion object {
            fun read(s: String?): Fit? {
                val p = s?.split(',') ?: return null
                val hand = p.getOrNull(0)?.toIntOrNull()?.takeIf { it == 1 || it == -1 } ?: return null
                val wide = p.getOrNull(1)?.toFloatOrNull()?.takeIf { it in SWING } ?: return null
                val tall = p.getOrNull(2)?.toFloatOrNull()?.takeIf { it in SWING } ?: return null
                return Fit(hand, wide, tall)
            }
        }
    }

    /** One reading, taken apart: turning right, turning up, rolling (radians a second), and how far the arm points up (-1 to 1). */
    data class Turn(val right: Float, val up: Float, val roll: Float, val raised: Float)

    /** Where the cursor is, as shares of the screen. */
    var x = 0.5f; private set
    var y = 0.5f; private set
    /** The arm is hanging down, or pointing at the ceiling: nothing moves. */
    var resting = false; private set

    private val trail = ArrayDeque<Triple<Long, Float, Float>>()
    private var twistAt = 0L
    private var twistWay = 0f
    private var stillUntil = 0L
    private var quietUntil = 0L

    fun centre() { x = 0.5f; y = 0.5f; trail.clear(); twistWay = 0f }

    /** One gyroscope reading ([w], radians a second) with the latest gravity ([g]). True when it completes a twist: a tap. */
    fun feed(w: FloatArray, g: FloatArray, now: Long, dt: Float): Boolean {
        val t = turn(w, g, fit.hand) ?: return false
        // Leaves rest a little later than it enters, so an arm near the edge doesn't flicker.
        resting = abs(t.raised) > if (resting) 0.76f else 0.84f
        if (resting) { twistWay = 0f; return false }

        val aim = hypot(t.right, t.up)
        if (twistWay != 0f && now - twistAt > TWIST_MS) twistWay = 0f
        if (twistWay == 0f && now >= quietUntil && abs(t.roll) > OUT && abs(t.roll) > aim * 1.6f) {
            twistAt = now; twistWay = sign(t.roll)
            // The roll was already nudging the cursor before it was fast enough to count. Go back to where you were aiming.
            trail.lastOrNull { now - it.first >= REWIND_MS }?.let { x = it.second; y = it.third }
            stillUntil = now + TWIST_MS
        }
        if (twistWay != 0f && t.roll * twistWay < -BACK) { twistWay = 0f; stillUntil = now + 220; quietUntil = now + 450; return true }
        if (now < stillUntil) return false

        // Tremor is slow and small: below a slow crawl, movement counts for less, so aiming at a small button is steady.
        val k = (aim / 0.12f).coerceIn(0f, 1f)
        x = (x + t.right * dt * k / fit.wide).coerceIn(0f, 1f)
        y = (y - t.up * dt * k / fit.tall).coerceIn(0f, 1f)
        trail.addLast(Triple(now, x, y)); while (trail.size > 2 && now - trail.first().first > 400) trail.removeFirst()
        return false
    }

    companion object {
        val SWING = 0.2f..1.8f
        /** A twist: rolling out this fast, then back this fast, within this long. */
        const val OUT = 4.5f; const val BACK = 2.5f; const val TWIST_MS = 420L
        const val REWIND_MS = 80L

        fun turn(w: FloatArray, g: FloatArray, hand: Int): Turn? {
            val m = sqrt(g[0] * g[0] + g[1] * g[1] + g[2] * g[2]); if (!(m > 1f) || w.any { !it.isFinite() }) return null
            val ux = g[0] / m; val uy = g[1] / m; val uz = g[2] / m
            // Forearm f = (hand, 0, 0). Raising it turns about f × up = hand * (0, -uz, uy), a level line across the arm.
            val level = hypot(uy, uz)
            val up = if (level < 0.05f) 0f else hand * (-w[1] * uz + w[2] * uy) / level
            // Counter-clockwise seen from above is turning left.
            return Turn(-(w[0] * ux + w[1] * uy + w[2] * uz), up, w[0] * hand, ux * hand)
        }
    }

    /** Three things to do once, hands free: let the arm hang, sweep across the phone, sweep up it. */
    class Training {
        enum class Step { Hang, Across, Up, Done }
        var step = Step.Hang; private set
        /** What went wrong with the last try, or null. */
        var hint: String? = null; private set
        private var hand = 1
        private var wide = 0f
        private var tall = 0f
        private var hangSince = 0L
        private var sum = 0f
        private var lastMove = 0L
        private var ready = false
        val fit get() = Fit(hand, wide, tall)

        /** Returns true when a step was just finished. */
        fun feed(w: FloatArray, g: FloatArray, now: Long, dt: Float): Boolean {
            val t = turn(w, g, if (step == Step.Hang) 1 else hand) ?: return false
            when (step) {
                Step.Hang -> {
                    if (abs(t.raised) < 0.85f) { hangSince = 0L; return false }
                    if (hangSince == 0L) hangSince = now
                    if (now - hangSince < 900) return false
                    hand = if (t.raised < 0) 1 else -1
                    step = Step.Across; clear(); return true
                }
                Step.Across, Step.Up -> {
                    // The arm has to be up, and still for a moment, before a sweep starts: lifting it isn't one.
                    if (abs(t.raised) > 0.84f) { clear(); return false }
                    val aim = hypot(t.right, t.up)
                    if (aim > 0.35f) lastMove = now else if (lastMove == 0L) lastMove = now
                    if (!ready) { if (now - lastMove > 500) ready = true; return false }
                    sum += (if (step == Step.Across) t.right else t.up) * dt
                    if (now - lastMove < 350 || abs(sum) < 0.06f) return false
                    val swing = sum; clear(); ready = true; lastMove = now
                    if (swing < 0) { hint = null; return false } // Going back to the start.
                    if (swing < SWING.start) { hint = "A little bigger"; return false }
                    hint = null
                    // A bit less than the sweep reaches both edges, so you never have to stretch.
                    val v = (swing * 0.9f).coerceIn(SWING)
                    if (step == Step.Across) { wide = v; step = Step.Up; ready = false } else { tall = v; step = Step.Done }
                    return true
                }
                Step.Done -> return false
            }
        }
        private fun clear() { sum = 0f; lastMove = 0L; ready = false }
    }
}
