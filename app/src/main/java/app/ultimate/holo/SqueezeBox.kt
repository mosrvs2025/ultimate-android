package app.ultimate.holo

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

/**
 * The folding phone as an accordion: opening and closing the hinge pumps the bellows, and the chord buttons choose
 * what plays. Loudness follows how fast the hinge moves, like air through reeds. Pure: the sound is computed here
 * and played by whoever holds the speaker.
 */
class SqueezeBox(private val sampleRate: Int = 44100) {
    enum class Chord(val label: String, val notes: IntArray) {
        C("C", intArrayOf(60, 64, 67)), F("F", intArrayOf(53, 57, 60)), G("G", intArrayOf(55, 59, 62)),
        AM("Am", intArrayOf(57, 60, 64)), DM("Dm", intArrayOf(50, 53, 57)), EM("Em", intArrayOf(52, 55, 59)),
    }

    @Volatile var chord: Chord? = null
    /** 0..1: how hard the bellows are pushed. */
    @Volatile var pressure = 0f; private set

    private var lastDeg = Float.NaN
    private var lastMs = 0L
    private var level = 0f
    private val phases = DoubleArray(6)

    /** Feeds a hinge reading; the speed of the fold becomes bellows pressure. */
    fun hinge(deg: Float, tMs: Long) {
        if (!lastDeg.isNaN() && tMs > lastMs) {
            val speed = abs(deg - lastDeg) / ((tMs - lastMs) / 1000f) // degrees per second
            val target = (speed / FULL_DEG_PER_S).coerceIn(0f, 1f)
            // Rises fast, sags slowly like real bellows.
            val dt = (tMs - lastMs) / 1000.0
            pressure += (target - pressure) * (1 - exp(-dt / if (target > pressure) 0.03 else 0.25)).toFloat()
        }
        lastDeg = deg; lastMs = tMs
    }

    /** Without a fold sensor, a held button plays at a steady push instead. */
    fun steady(on: Boolean) { if (on) pressure = 0.6f else pressure = 0f }

    /** Lets the bellows sag when the hinge stops reporting (it only reports on change). */
    fun idle(tMs: Long) { if (tMs - lastMs > 120) { pressure *= 0.85f; if (pressure < 0.01f) pressure = 0f } }

    /** Fills [out] with the next mono samples, -1..1. */
    fun render(out: FloatArray) {
        val c = chord
        val target = if (c == null) 0f else pressure.pow(0.7f) * 0.32f
        for (i in out.indices) {
            level += (target - level) * 0.0015f
            var s = 0.0
            if (c != null && level > 1e-4f) {
                for (n in 0 until 3) {
                    val f = freq(c.notes[n])
                    // Two reeds per note, a few cents apart: the accordion's "wet" shimmer.
                    s += reed(n * 2, f) + reed(n * 2 + 1, f * DETUNE)
                }
                s /= 6.0
            } else for (k in phases.indices) phases[k] = 0.0
            out[i] = (s * level).toFloat()
        }
    }

    private fun reed(k: Int, f: Double): Double {
        phases[k] = (phases[k] + f / sampleRate) % 1.0
        val p = 2 * PI * phases[k]
        // A reed's bright, buzzy tone from its first few harmonics.
        return sin(p) + 0.5 * sin(2 * p) + 0.33 * sin(3 * p) + 0.2 * sin(4 * p) + 0.12 * sin(5 * p)
    }

    companion object {
        /** Folding this fast (degrees per second) is a full push. */
        const val FULL_DEG_PER_S = 150f
        const val DETUNE = 1.006
        fun freq(midi: Int) = 440.0 * 2.0.pow((midi - 69) / 12.0)
    }
}
