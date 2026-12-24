package app.ultimate.orb

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** What the phone did that it feels. */
sealed interface Felt {
    /** Jerked: it is flung the other way, in dp a second across the screen. */
    data class Jolt(val vx: Float, val vy: Float) : Felt
    /** The phone is falling, or was tossed: nothing weighs anything. */
    data object Falling : Felt
    data object Landed : Felt
    /** The real floor is now at this side of the screen, and has been for a while. */
    data class Lean(val down: Wall) : Felt
}

/**
 * Reads the phone's own movement, so the helper can be a thing with weight inside it: what it feels is the phone's push, the other way round.
 * Pure: metres a second squared in, across the screen to the right and down.
 */
class Feel {
    /** The push it feels right now, in dp a second squared; 0 when the phone is about still. */
    var pushX = 0f; private set
    var pushY = 0f; private set
    /** Which side of the screen the real floor is at. */
    var down = Wall.Floor; private set
    var falling = false; private set
    private var vx = 0f; private var vy = 0f; private var last = 0L; private var quiet = 0L; private var fell = 0L; private var leaning = Wall.Floor; private var leanAt = 0L

    /** [ax], [ay]: how the phone speeds up across its screen. [gx], [gy], [gz]: the way down. [az] is through the screen. [at] in ns. */
    fun step(ax: Float, ay: Float, az: Float, gx: Float, gy: Float, gz: Float, at: Long): List<Felt> {
        val dt = if (last == 0L) 0f else ((at - last) / 1e9f).coerceIn(0f, 0.05f); last = at; val out = ArrayList<Felt>(1)
        // Held still, a phone feels its own weight; falling, it feels nothing. "Down" pulls and speeding up is the opposite of being held up.
        val felt = sqrt((ax - gx).let { it * it } + (ay - gy).let { it * it } + (az - gz).let { it * it })
        val weighs = hypot(hypot(gx, gy), gz) > 5f
        if (weighs && felt < 2.5f) { if (fell == 0L) fell = at; if (!falling && at - fell > 110_000_000L) { falling = true; out += Felt.Falling } }
        else { fell = 0L; if (falling && felt > 6f) { falling = false; out += Felt.Landed } }
        val a = hypot(ax, ay); val pushed = a > 5f && !falling
        pushX = if (pushed) -ax * GAIN else 0f; pushY = if (pushed) -ay * GAIN else 0f
        // How fast it got lately. A knock on a table is sharp but over at once, and a step is slow: neither adds up.
        val keep = exp(-dt / 0.12f); vx = vx * keep + ax * dt; vy = vy * keep + ay * dt
        if (!falling && hypot(vx, vy) > JERK && a > 10f && at > quiet) { out += Felt.Jolt(-vx * GAIN, -vy * GAIN); quiet = at + 350_000_000L }
        val flat = hypot(gx, gy); val now = if (flat < 6.5f || maxOf(abs(gx), abs(gy)) < 0.85f * flat) null else if (abs(gx) > abs(gy)) { if (gx > 0) Wall.Right else Wall.Left } else if (gy > 0) Wall.Floor else Wall.Ceiling
        // Longer than the screen takes to turn itself: when it does, this never happens.
        if (now == null || now == down) leanAt = 0L else if (now != leaning || leanAt == 0L) { leaning = now; leanAt = at } else if (at - leanAt > 1_400_000_000L) { down = now; leanAt = 0L; out += Felt.Lean(now) }
        return out
    }
    /** The screen turned: down is down again. */
    fun turned() { down = Wall.Floor; leanAt = 0L; vx = 0f; vy = 0f }
    /** Nothing comes in any more. */
    fun rest() { pushX = 0f; pushY = 0f; vx = 0f; vy = 0f; last = 0L; falling = false; fell = 0L; leanAt = 0L }

    companion object {
        /** A metre a second is this many dp a second. Really it would be four times as much, and you would never see it go. */
        const val GAIN = 1_500f
        /** Got this fast, in metres a second, in about a tenth of one. */
        const val JERK = 1.0f
        /** From the phone's own axes, where y is up, to across its screen when that is turned [rotation] quarters. */
        fun across(x: Float, y: Float, rotation: Int): Pair<Float, Float> = when (rotation) { 1 -> -y to -x; 2 -> -x to y; 3 -> y to x; else -> x to -y }
        /** Where a point of a [w] by [h] screen is after it turned [quarters]: the same spot on the glass. */
        fun moved(x: Float, y: Float, w: Float, h: Float, quarters: Int): Pair<Float, Float> { var p = x to y; var a = w; var b = h; repeat(Math.floorMod(quarters, 4)) { p = p.second to a - p.first; val t = a; a = b; b = t }; return p }
    }
}

/**
 * A small, friendly wave of the phone: side to side at least five times, a hand's pace apart, and mostly sideways. Walking is slower, a car
 * is quicker, and one jerk is one jerk. Pure: metres a second squared across the screen, time in ns.
 */
class Waver {
    private var side = 0; private var turns = 0; private var turned = 0L; private var quiet = 0L
    fun step(ax: Float, ay: Float, at: Long): Boolean {
        if (turned > 0 && at - turned > 480_000_000L) { side = 0; turns = 0 }
        if (at < quiet || abs(ax) < 2.2f || abs(ax) < 1.4f * abs(ay)) return false
        val s = if (ax > 0) 1 else -1; if (s == side) return false
        val gap = at - turned; turns = if (side != 0 && gap > 85_000_000L) turns + 1 else 1; side = s; turned = at
        if (turns < TURNS) return false
        hush(at, 5_000_000_000L); return true
    }
    /** Not for the next [ns]: it was just thrown about, or just waved. */
    fun hush(at: Long, ns: Long = 1_500_000_000L) { quiet = at + ns; side = 0; turns = 0 }
    companion object { const val TURNS = 6 }
}

/** Which way up it is, in degrees. */
class Spin {
    var angle = 0f; var v = 0f
    fun free(dt: Float) { angle += v * dt; v *= exp(-0.9f * dt) }
    /** Rights itself, feet towards [down], the short way round. */
    fun upright(dt: Float, down: Wall = Wall.Floor, stiff: Float = 130f, damp: Float = 15f) {
        val feet = feet(down); val to = feet + ((angle - feet) / 360f).roundToInt() * 360f; val h = dt.coerceIn(0f, 0.05f) / 4
        repeat(4) { v += (stiff * (to - angle) - damp * v) * h; angle += v * h }
    }
    fun still() { angle = 0f; v = 0f }
    companion object {
        fun feet(down: Wall) = when (down) { Wall.Floor -> 0f; Wall.Left -> 90f; Wall.Ceiling -> 180f; Wall.Right -> -90f }
        /** How it hangs there after the screen turned under it: still the way it was, and trembling. */
        fun hang(quarters: Int, t: Float): Float { val q = Math.floorMod(quarters, 4); return (if (q == 3) 90f else -90f * q) + 7f * sin(2 * PI.toFloat() * 5.5f * t) * (0.35f + 0.65f * cos((t / HANG).coerceIn(0f, 1f) * PI.toFloat()).let { (1 - it) / 2 }) }
        /** How long it takes to notice there is nothing under it. */
        const val HANG = 1.15f
    }
}
