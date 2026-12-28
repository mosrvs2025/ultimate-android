package app.ultimate.whisper

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Brings what is too high to hear down to where you can: 16.4 kHz becomes 0, 20 kHz becomes 3.6. What was already audible is left out, so it can't feed itself. Pure. */
class Lower(private val by: Double = 16_400.0, private val gain: Float = 14f) {
    /** Two-pole filters, two in a row. */
    private class Biquad(high: Boolean, hz: Double, q: Double) { private val w = 2 * PI * hz / WhisperCode.RATE; private val al = sin(w) / (2 * q); private val c = cos(w); private val a0 = 1 + al; private val b1 = (if (high) -(1 + c) else 1 - c) / a0; private val b0 = (if (high) (1 + c) / 2 else (1 - c) / 2) / a0; private val a1 = -2 * c / a0; private val a2 = (1 - al) / a0; private var x1 = 0.0; private var x2 = 0.0; private var y1 = 0.0; private var y2 = 0.0
        fun of(x: Double): Double { val y = b0 * x + b1 * x1 + b0 * x2 - a1 * y1 - a2 * y2; x2 = x1; x1 = x; y2 = y1; y1 = y; return y } }
    private val high = List(3) { Biquad(true, 16_900.0, 0.8) }; private val low = List(2) { Biquad(false, 6_000.0, 0.7) }; private var turn = 0.0
    fun of(x: FloatArray): FloatArray = FloatArray(x.size) { i -> var v = x[i].toDouble(); for (f in high) v = f.of(v); v *= 2 * cos(turn); turn += 2 * PI * by / WhisperCode.RATE; if (turn > 2 * PI) turn -= 2 * PI; for (f in low) v = f.of(v); (v * gain).coerceIn(-0.9, 0.9).toFloat() }
}
