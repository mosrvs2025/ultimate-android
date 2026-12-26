package app.ultimate.wear

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * The watch as a wand. Nothing you do counts until you wake it: turn your wrist there and back and there again, like a key in a
 * stiff lock. It buzzes, and the next move is the spell. So talking with your hands does nothing.
 *
 * A move is read whole, once the hand has come to rest, not at its first jerk: a flick swings out and comes back, a circle keeps
 * turning the same way round, a cast goes straight along the arm without turning.
 *
 * Watch axes, screen up: X runs along the forearm (toward the hand when [up] is 1, as [WristWave] learned it), Y from 6 to 12
 * o'clock, Z out of the screen. Gyroscope in rad/s, acceleration without gravity in m/s². Pure, so it is tested.
 */
class Wand(var up: Int = 1) {
    enum class Spell(val key: String, val label: String) {
        Cast("cast", "Cast forward"), Left("left", "Flick left"), Right("right", "Flick right"), Up("up", "Flick up"), Down("down", "Flick down"),
        CircleRight("circle_right", "Circle clockwise"), CircleLeft("circle_left", "Circle the other way"), TurnRight("turn_right", "Twist right"), TurnLeft("turn_left", "Twist left"),
    }
    sealed interface Said { data object Awake : Said; data class Did(val spell: Spell) : Said; /** The time ran out, or the move wasn't one it knows. */ data object Faded : Said }

    var awakeUntil = 0L; private set
    val awake get() = awakeUntil > 0L
    private var last = 0L
    private var keySide = 0; private var keyTurns = 0; private var keyAt = 0L; private var keyRoll = 0f; private var keyFast = false; private var keyCounted = false; private var even = 0f; private var rested = true

    // The move so far: how far it has turned about each axis, the furthest it got, and how far round its direction has gone.
    private var moving = false; private var began = 0L; private var stillSince = 0L
    private var roll = 0f; private var lift = 0f; private var side = 0f
    private var farRoll = 0f; private var farLift = 0f; private var farSide = 0f
    private var way = Float.NaN; private var round = 0f; private var push = 0f; private var pushedAt = 0L

    fun sleep() { awakeUntil = 0L; keySide = 0; keyTurns = 0; clear() }

    /** The hardest push along the arm, first one way: a cast starts toward the hand. */
    fun accel(x: Float) { if (abs(x) > 3f) pushedAt = last; if (awake && abs(push) < CAST && abs(x) > abs(push)) push = x * up }

    fun gyro(x: Float, y: Float, z: Float, now: Long): Said? {
        val dt = ((now - last).coerceIn(0L, 60L)) / 1000f; last = now
        if (!awake) return if (key(x, dt, now)) { awakeUntil = now + AWAKE; rested = false; clear(); Said.Awake } else null
        val speed = maxOf(abs(x), abs(y), abs(z))
        // The turn that woke it has to finish first, or it would be read as the spell.
        if (!rested) { if (speed < REST) { if (stillSince == 0L) stillSince = now; if (now - stillSince >= 120) { rested = true; clear() } } else stillSince = 0L; push = 0f; return fade(now) }
        if (!moving) { if (speed < START && abs(push) < CAST) return fade(now); moving = true; began = now }
        roll += x * dt; lift += y * dt; side += z * dt
        if (abs(roll) > abs(farRoll)) farRoll = roll; if (abs(lift) > abs(farLift)) farLift = lift; if (abs(side) > abs(farSide)) farSide = side
        if (hypot(y, z) > START) {
            val w = atan2(y, z)
            // A circle's direction creeps round; a flick's jumps to the opposite, and a jump is not going round.
            if (!way.isNaN()) { var d = w - way; while (d > PI) d -= (2 * PI).toFloat(); while (d < -PI) d += (2 * PI).toFloat(); if (abs(d) < 0.9f) round += d }
            way = w
        }
        // Still means the arm too: the stop at the end of a push is part of the push.
        if (speed < REST && now - pushedAt >= 60) { if (stillSince == 0L) stillSince = now } else stillSince = 0L
        if (stillSince == 0L || now - stillSince < SETTLE) { if (now - began > LONGEST) { sleep(); return Said.Faded }; return null }
        val did = read(); if (did == null) { clear(); return fade(now) }
        sleep(); return Said.Did(did)
    }

    private fun fade(now: Long): Said? { if (now < awakeUntil) return null; sleep(); return Said.Faded }

    private fun read(): Spell? {
        val swing = hypot(farLift, farSide)
        if (abs(round) > ROUND && swing > 0.25f) return if (round * up > 0) Spell.CircleLeft else Spell.CircleRight
        if (push >= CAST && swing < 0.55f && abs(farRoll) < 0.7f) return Spell.Cast
        if (abs(farRoll) > 0.75f && abs(farRoll) > swing * 1.3f) return if (farRoll * up > 0) Spell.TurnRight else Spell.TurnLeft
        if (swing < 0.35f) return null
        // About the axis out of the screen is sideways; about the one across the wrist is up and down. In between is neither.
        return when { abs(farSide) > abs(farLift) * 1.4f -> if (farSide > 0) Spell.Left else Spell.Right
            abs(farLift) > abs(farSide) * 1.4f -> if (farLift * up < 0) Spell.Up else Spell.Down
            else -> null }
    }

    /** Three quick turns of the forearm, each the other way and each a real turn, not a jolt. Turning a door handle is one or two. */
    private fun key(raw: Float, dt: Float, now: Long): Boolean {
        // Evened out over a few readings, so one jolt from a footstep is not a fast turn.
        even += (raw - even) * 0.4f; val x = even
        if (keyTurns > 0 && now - keyAt > 420) keyTurns = 0
        val s = if (x > 0) 1 else -1
        if (s != keySide) { keySide = s; keyRoll = 0f; keyFast = false; keyCounted = false }
        keyRoll += abs(x) * dt; if (abs(x) >= KEY) keyFast = true
        if (keyCounted || !keyFast || keyRoll < 0.45f) return false
        keyCounted = true; keyTurns++; keyAt = now
        if (keyTurns < 3) return false
        keyTurns = 0; return true
    }

    private fun clear() { moving = false; began = 0L; stillSince = 0L; roll = 0f; lift = 0f; side = 0f; farRoll = 0f; farLift = 0f; farSide = 0f; way = Float.NaN; round = 0f; push = 0f }

    companion object {
        const val AWAKE = 4_000L; const val KEY = 5f; const val START = 1.4f; const val REST = 0.9f; const val SETTLE = 140L; const val LONGEST = 2_500L
        /** m/s² along the arm. */ const val CAST = 9f
        /** Radians round: about 285 degrees, because nobody closes a circle exactly. */ const val ROUND = 5f
    }
}
