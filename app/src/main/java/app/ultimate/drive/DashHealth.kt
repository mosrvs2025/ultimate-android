package app.ultimate.drive

import kotlin.math.*

internal object DashHealth {
    fun fresh(now: Long, at: Long) = now - at in 0L until 1_500L
    fun progressLost(now: Long, at: Long) = at > 0 && now - at >= 6_000L
    fun summary(available: Boolean?, frames: Int, recent: Boolean, vehicles: Int) = when {
        available == false -> "Road watch unavailable"
        available == null || frames == 0 -> "Starting road watch…"
        !recent -> "Waiting for new frames"
        vehicles > 0 -> "No lead confirmed"
        else -> "No vehicle detected"
    }
    /** Full horizontal field of view. Remove only sky and dashboard on portrait cameras. */
    data class Band(val top: Int, val height: Int) {
        fun y(fraction: Float, originalHeight: Int) = (fraction * originalHeight - top) / height
        fun restore(box: Seen, originalHeight: Int) = box.copy(
            top = (top + height * box.top) / originalHeight, bottom = (top + height * box.bottom) / originalHeight)
    }
    fun band(width: Int, height: Int): Band {
        val h = (width * 0.86f).roundToInt().coerceIn(1,height)
        return Band((height * 0.545f - h / 2f).roundToInt().coerceIn(0,height-h),h)
    }
}

/** A cue to check, never an assertion about belt status. One hit per listening session. */
internal class CabinTone {
    private var hits = 0
    private var silence = 0
    private var lastBurst = -1000
    private var window = 0
    private var fired = false

    // Goertzel bins spaced 10 Hz apart for 100 ms blocks at 16 kHz.
    fun sample(pcm: ShortArray): Boolean {
        require(pcm.size == 1600)
        if (fired) return false
        val energy = pcm.sumOf { it.toDouble()*it }
        fun power(bin: Int): Double {
            val k = 2.0*cos(2.0*PI*bin/pcm.size)
            var a = 0.0; var b = 0.0
            for (v in pcm) { val next = v + k*a - b; b = a; a = next }
            return a*a + b*b - k*a*b
        }
        val tone = (193..198).sumOf { power(it) }
        val match = tone > 1e10 && tone > 0.003*energy*pcm.size &&
            tone > 8*(power(188)+power(201)+power(206))
        window++
        if (match) {
            hits++
            silence = 0
            if (hits == 6) {
                fired = window-lastBurst in 35..115
                lastBurst = window
            }
        } else if (++silence >= 5) hits = 0
        return fired
    }
}
