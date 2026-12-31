package app.ultimate.skate

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.sqrt

/** What a quick turn of the hand makes the board do. */
enum class Trick(val label: String, val points: Int) {
    Ollie("Ollie", 50), Kickflip("Kickflip", 150), Heelflip("Heelflip", 150), Shuvit("Shuvit", 120), FrontFlip("Front flip", 250)
}

/** [turns] is 2 for a really quick one. [side] is -1 to the left, 1 to the right. */
class Flick(val trick: Trick, val turns: Int, val side: Int)

/**
 * The phone in your hand, read as a skateboard: how it leans, and the quick turns that are tricks. The way it is held at the start is level,
 * so it works flat, slanted or sitting up. Pure. Axes as Android has them: x to the right, y up the screen, z out of it.
 */
class Grip {
    /** To the right, in radians. */ var lean = 0f; private set
    /** The top end up, in radians. */ var nose = 0f; private set
    /** Whether it knows how you hold it. */ val ready get() = seen >= FIRST
    private var lean0 = 0f; private var nose0 = 0f; private var seen = 0
    private val gone = FloatArray(3); private var wait = 0f; private var calm = CALM
    private var up = floatArrayOf(0f, 0f, 1f); private var lift = 0f

    /** The way it is held from now on is level. */
    fun level() { seen = 0; lean = 0f; nose = 0f; gone.fill(0f) }

    /** Which way is up, as the gravity sensor has it. */
    fun gravity(x: Float, y: Float, z: Float) {
        val l = sqrt(x * x + y * y + z * z); if (l < 1f) return
        up[0] = x / l; up[1] = y / l; up[2] = z / l
        val a = -asin(up[0].coerceIn(-1f, 1f)); val b = atan2(up[1], up[2])
        if (seen < FIRST) { seen++; lean0 += (a - lean0) / seen; nose0 += around(b - nose0) / seen; return }
        lean = a - lean0; nose = around(b - nose0)
    }

    /** How fast it turns, in radians a second, for the last [dt] seconds. A flick is a turn that is quick for long enough; the way back afterwards isn't one. */
    fun turn(x: Float, y: Float, z: Float, dt: Float): Flick? {
        val w = floatArrayOf(x, y, z); val most = maxOf(abs(x), abs(y), abs(z)); wait -= dt
        if (most < SLOW) calm += dt else calm = 0f
        if (wait > 0 || resting && calm < CALM) return null
        resting = false
        for (i in 0..2) gone[i] = if (abs(w[i]) > FAST && (gone[i] == 0f || gone[i] * w[i] > 0)) gone[i] + w[i] * dt else 0f
        val i = (0..2).maxBy { abs(gone[it]) }; if (abs(gone[i]) < FAR) return null
        val right = gone[i] > 0; val turns = if (abs(w[i]) > HARD) 2 else 1
        gone.fill(0f); wait = REST; calm = 0f; resting = true
        return when (i) { 0 -> if (right) Flick(Trick.Ollie, turns, 0) else Flick(Trick.FrontFlip, 1, 0); 1 -> if (right) Flick(Trick.Heelflip, turns, 1) else Flick(Trick.Kickflip, turns, -1); else -> Flick(Trick.Shuvit, turns, if (right) -1 else 1) }
    }
    private var resting = false

    /** A jerk without gravity, in m/s². Straight up is a jump, too. */
    fun jerk(x: Float, y: Float, z: Float, dt: Float): Boolean {
        val a = x * up[0] + y * up[1] + z * up[2]; lift = if (a > LIFT) lift + dt else 0f
        if (lift < 0.03f || wait > 0) return false
        lift = 0f; wait = REST; calm = 0f; resting = true; return true
    }

    private fun around(a: Float): Float { var r = a; while (r > PI) r -= (2 * PI).toFloat(); while (r < -PI) r += (2 * PI).toFloat(); return r }
    companion object { private const val FIRST = 12; private const val FAST = 4.5f; private const val HARD = 15f; private const val SLOW = 2f; private const val FAR = 0.42f; private const val REST = 0.3f; private const val CALM = 0.06f; private const val LIFT = 9f }
}
