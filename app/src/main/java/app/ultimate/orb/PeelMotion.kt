package app.ultimate.orb

/** Finger displacement in dp. Across a wall is a drag, away from it is a peel. */
internal object PeelMotion {
    const val RELEASE = 30f

    fun tension(away: Float): Float {
        val x = (away / RELEASE).coerceIn(0f, 1f)
        return x * (2f - x)
    }

    fun holds(away: Float, along: Float, slop: Float): Boolean =
        away < RELEASE && away >= -slop && kotlin.math.abs(along) <= maxOf(slop, away)
}
