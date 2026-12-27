package app.ultimate.echo

/** Hold through brief gaps between events. Missing sensors cannot leave a stale pause. */
internal class HandsetMotion {
    @Volatile private var untilNs = 0L

    @Volatile private var deafUntilNs = 0L

    /** Our own buzz shakes the phone without moving it, so slides are not believed for a moment. Turning still is. */
    fun buzzing(nowNs: Long) { deafUntilNs = nowNs + 150_000_000L }

    fun sample(timeNs: Long, rotation: Boolean, magnitude: Float) {
        if (!rotation && timeNs < deafUntilNs) return
        val threshold = if (rotation) 0.3f else 1.2f // rad/s or m/s²
        if (magnitude > threshold) untilNs = maxOf(untilNs, timeNs + 220_000_000L)
    }

    fun moving(nowNs: Long) = nowNs < untilNs
    fun reset() { untilNs = 0L; deafUntilNs = 0L }
}
