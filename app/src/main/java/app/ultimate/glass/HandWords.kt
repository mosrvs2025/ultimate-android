package app.ultimate.glass

import java.util.Locale

/** Hands as the game page wants them: where the palm is, 0 to 1 across and down, and which way the hand points. */
object HandWords {
    /** Of each hand: wrist, root of the first finger, of the middle one and of the little one, as x and y with [wide] across. */
    fun of(hands: List<FloatArray>, wide: Float): String = hands.filter { it.size >= 8 && it.all(Float::isFinite) }.joinToString(",", "[", "]") { p -> val x = (p[0] + p[2] + p[4] + p[6]) / 4; val y = (p[1] + p[3] + p[5] + p[7]) / 4; "[" + listOf(x / wide, y, (p[4] - p[0]) / wide, p[5] - p[1]).joinToString(",") { String.format(Locale.ROOT, "%.4f", it) } + "]" }
}
