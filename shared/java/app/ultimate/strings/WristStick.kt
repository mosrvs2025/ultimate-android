package app.ultimate.strings

import kotlin.math.exp
import kotlin.math.sqrt

/**
 * The wrist as a drumstick. A stroke is a hand going down that stops at once; going up again is none, whichever arm the watch is on.
 * Takes the push without gravity and the direction of up, both as the watch's sensors give them. Pure.
 */
class WristStick {
    /** Which drum: by how the wrist is turned. */ enum class Pad(val label: String, val how: String, val shape: Shape, val hz: Float) { Boom("Boom", "Watch up", Shape.Drum, 58f), Snap("Snap", "Watch sideways", Shape.Drum, 225f), Ding("Ding", "Watch down", Shape.Bell, 1_046.5f) }
    data class Stroke(val pad: Pad, val power: Float)
    private var up = floatArrayOf(0f, 0f, 9.81f); private var fall = 0f; private var last = 0L; private var hit = 0L
    val pad get() = pad(up[2] / size(up))
    private fun size(v: FloatArray) = sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]).coerceAtLeast(0.1f)

    fun gravity(x: Float, y: Float, z: Float) { up = floatArrayOf(x, y, z) }
    /** [at] in milliseconds. */
    fun push(x: Float, y: Float, z: Float, at: Long): Stroke? { val dt = ((at - last) / 1000f).coerceIn(0f, 0.05f); last = at; val a = (x * up[0] + y * up[1] + z * up[2]) / size(up); val was = fall
        fall = (fall + a * dt) * exp(-dt / 0.35f); if (a < STOP || was > -FAST || at - hit < 140) return null
        hit = at; fall = 0f; return Stroke(pad, (0.35f + (-was - FAST) * 0.45f).coerceIn(0.35f, 1f)) }

    companion object { const val STOP = 9f; const val FAST = 0.45f; fun pad(z: Float) = when { z > 0.55f -> Pad.Boom; z < -0.35f -> Pad.Ding; else -> Pad.Snap } }
}
