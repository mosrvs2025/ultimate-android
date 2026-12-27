package app.ultimate.glow

import kotlin.math.PI
import kotlin.math.sin

/** The numbers behind it. Pure. */
object GlowMath {
    /** In over the first half second, out over the last. */
    fun fade(s: Float, total: Float): Float = smooth(minOf(s / 0.5f, (total - s) / 0.8f))
    /** When the two bolts of Electric meet, and the surges after it: when, and how strong. Far enough apart not to strobe. */
    const val STRIKE = 0.42f
    val SURGES = listOf(STRIKE to 1f, 0.86f to 0.75f, 1.32f to 0.55f)
    /** Electric is there at once, and its current dies slowly over the last third. */
    fun current(s: Float, total: Float): Float = smooth((total - s) / (total * 0.35f))
    /** A crooked line, -1..1: big bends with small ones on top. [n] is which bolt it is; the same [n] always looks the same. */
    fun jag(i: Int, n: Int, k: Int): Float { val a = rnd(n * 31 + i / 3, k); val b = rnd(n * 31 + i / 3 + 1, k); return (a + (b - a) * (i % 3) / 3f - 0.5f) * 1.3f + (rnd(n * 17 + i, k + 50) - 0.5f) * 0.7f }
    fun smooth(t: Float) = t.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
    /** How far up both sides the light has climbed, 0 at the charger to 1 at the top. */
    fun climb(s: Float) = 1f - (1f - (s / 1.5f).coerceIn(0f, 1f)).let { it * it * it }
    /** One slow breath every three seconds, 0..1. */
    fun breath(s: Float) = (1f - kotlin.math.cos(s * 2 * PI.toFloat() / 3f)) / 2f
    /** The quiet glow is bright up to where the battery is, and faint above. [high] is how far up the screen. */
    fun lit(high: Float, level: Int) = 0.22f + 0.78f * smooth((level / 100f - high) / 0.06f + 0.5f)
    /** The same scatter every time for the same [i] and [k]. */
    fun rnd(i: Int, k: Int): Float { val x = sin(i * 127.1f + k * 311.7f) * 43758.547f; return x - kotlin.math.floor(x) }
    fun until(ms: Long): String? { val m = (ms / 60_000).toInt(); return when { ms <= 0 -> null; m < 1 -> "almost full"; m < 60 -> "full in $m min"; m % 60 == 0 -> "full in ${m / 60} h"; else -> "full in ${m / 60} h ${m % 60} min" } }
}
