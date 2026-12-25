package app.ultimate.fusion

import kotlin.math.abs
import kotlin.math.roundToInt

/** How far teaching has come, in words anyone can follow. */
object CalibrationWords {
    fun left(c: Correction) = (Calibrator.MIN_RUNS - c.n).coerceAtLeast(0)
    fun done(c: Correction) = left(c) == 0
    fun say(c: Correction, what: String): String = when {
        c.n == 0 -> "Not taught yet. Two ${what}s of a length you know will do it."
        !done(c) -> "One done. One more $what of a length you know."
        c.active -> { val p = ((c.factor - 1) * 100).let { if (abs(it) < 1) 1 else abs(it).roundToInt() }; "Learned from ${c.n}. It measured ${p}% too ${if (c.factor > 1) "short" else "long"}, and now corrects for that." }
        else -> "Checked against ${c.n}. It was already close, so nothing needed changing."
    }
    /** A length someone typed, in metres, or null when it can't teach anything. */
    fun metres(typed: String): Double? = typed.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it in 50.0..50_000.0 }
    fun length(m: Double) = if (m >= 1000) "%.2f km".format(java.util.Locale.US, m / 1000).replace(".00", "") else "${m.roundToInt()} m"
}
