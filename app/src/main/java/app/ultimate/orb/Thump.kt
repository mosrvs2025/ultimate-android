package app.ultimate.orb

import kotlin.math.pow
import kotlin.math.roundToInt

/** What a hit feels like in your hand: how long the motor runs and rests, and how hard, 0 to 255. The harder he hits, the longer and stronger. Pure; `OrbService.feel` plays it. */
data class Thump(val ms: LongArray, val hard: IntArray) {
    val lasts get() = ms.sum()
    val peak get() = hard.max()
    override fun equals(other: Any?) = other is Thump && ms.contentEquals(other.ms) && hard.contentEquals(other.hard)
    override fun hashCode() = ms.contentHashCode() * 31 + hard.contentHashCode()

    companion object {
        /** Slower than this he only rolls against the edge. In dp a second, like [Body.knock]. */
        const val SOFTEST = 150f
        /** As hard as it gets: a monster throw. */
        const val HARDEST = 6_500f
        /** A shock: one hard snap, then it buzzes out. */
        val zap = of(28 to 255, 14 to 0, 18 to 210, 12 to 0, 14 to 160, 16 to 0, 12 to 110, 20 to 0, 10 to 60)
        private fun of(vararg p: Pair<Int, Int>) = Thump(LongArray(p.size) { p[it].first.toLong() }, IntArray(p.size) { p[it].second.coerceIn(0, 255) })

        /** How hard that is, 0 to 1. A hand tells soft hits apart better than hard ones, so it climbs quickly at first. */
        fun force(knock: Float) = ((knock - SOFTEST) / (HARDEST - SOFTEST)).coerceIn(0f, 1f).pow(0.65f)

        /** Coming off a wall: a tap when it was light, a thud with some weight after it when it was hard. Null when there is nothing to feel. */
        fun hit(knock: Float): Thump? {
            if (knock < SOFTEST) return null
            val f = force(knock); val first = (10 + 26 * f).roundToInt() to (50 + 205 * f).roundToInt()
            return if (f < 0.45f) of(first) else of(first, (10 + 40 * f).roundToInt() to (110 * f).roundToInt())
        }
        /** Flat against the wall: the slap, then the goo wobbling into shape. */
        fun splat(knock: Float): Thump { val f = force(knock); return of((22 + 20 * f).roundToInt() to (150 + 105 * f).roundToInt(), 26 to 0, 34 to (120 * (0.5f + 0.5f * f)).roundToInt(), 34 to 0, 30 to (70 * (0.5f + 0.5f * f)).roundToInt(), 40 to 0, 24 to 40) }
        /** Through the glass: the crack, a breath, then pieces coming down, quicker and lighter, never evenly. */
        val shatter = of(48 to 255, 14 to 70, 22 to 0, 16 to 235, 12 to 0, 9 to 170, 26 to 0, 12 to 210, 17 to 0, 7 to 130, 34 to 0, 10 to 160, 13 to 0, 6 to 95, 41 to 0, 8 to 115, 29 to 0, 6 to 70, 52 to 0, 6 to 55)
        /** Back in through the other side: the same glass, less of it. */
        val burst = of(36 to 230, 16 to 0, 12 to 180, 22 to 0, 8 to 120, 31 to 0, 7 to 80, 44 to 0, 6 to 50)
        /** Behind the glass, [k] of the knocks: further away at first. */
        fun behind(k: Int) = of(14 to 60 + 25 * k)
        /** Knocking to get back in, louder each time. */
        fun knocking(k: Int) = of(18 + 6 * k to 130 + 60 * k)
    }
}
