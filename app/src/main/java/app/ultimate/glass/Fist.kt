package app.ultimate.glass

import kotlin.math.hypot

/** Whether a hand is a fist or open, from its 21 points (x and y in turn, in the same measure both ways). Null when it is something in between. */
object Fist {
    fun of(p: FloatArray): Boolean? { if (p.size < 42) return null; fun d(a: Int, b: Int) = hypot(p[a * 2] - p[b * 2], p[a * 2 + 1] - p[b * 2 + 1])
        // A finger is out when its tip is well further from the wrist than its middle joint, and in when it is nearer.
        var out = 0; var closed = 0; for (tip in intArrayOf(8, 12, 16, 20)) { val r = d(tip, 0) / d(tip - 2, 0).coerceAtLeast(1e-4f); if (r > 1.18f) out++; if (r < 1.02f) closed++ }
        return when { closed == 4 -> true; out == 4 -> false; else -> null } }
}
