package app.ultimate.recorder

/** The sums behind clips: the chosen stretch, which handle a finger moves, looping, and what a clip carries over. Tested without a phone. */
object ClipMath {
    const val MIN_MS = 1_000L

    /** [startMs]..[endMs] put in order and inside [durationMs], or null when it is shorter than a second. */
    fun range(startMs: Long, endMs: Long, durationMs: Long): Pair<Long, Long>? {
        val a = minOf(startMs, endMs).coerceIn(0, durationMs); val b = maxOf(startMs, endMs).coerceIn(0, durationMs)
        return if (b - a >= MIN_MS) a to b else null
    }

    /** A starting selection around [atMs]: 30 seconds from there, or what is left. */
    fun initial(atMs: Long, durationMs: Long): Pair<Long, Long> {
        val start = atMs.coerceIn(0, (durationMs - MIN_MS).coerceAtLeast(0))
        return start to minOf(durationMs, start + 30_000)
    }

    /** Which edge a touch at [ms] moves: the nearer one. */
    fun nearerIsStart(ms: Long, start: Long, end: Long) = kotlin.math.abs(ms - start) <= kotlin.math.abs(ms - end)

    /** Moves one edge to [ms], keeping at least a second between them and both inside the recording. */
    fun drag(start: Long, end: Long, ms: Long, moveStart: Boolean, durationMs: Long): Pair<Long, Long> =
        if (moveStart) ms.coerceIn(0, end - MIN_MS) to end else start to ms.coerceIn(start + MIN_MS, durationMs)

    /** While looping the selection, where playback should be: back to the start once it passes the end. */
    fun loop(positionMs: Long, start: Long, end: Long): Long? = if (positionMs >= end || positionMs < start - 500) start else null

    fun name(parent: String, start: Long, end: Long) = "$parent (clip ${app.ultimate.core.formatDuration(start)}–${app.ultimate.core.formatDuration(end)})"

    /** The parent's waveform for just that stretch. */
    fun peaks(peaks: List<Float>, start: Long, end: Long, durationMs: Long): List<Float> {
        if (peaks.isEmpty() || durationMs <= 0) return emptyList()
        val a = (peaks.size * start / durationMs).toInt().coerceIn(0, peaks.size - 1)
        val b = (peaks.size * end / durationMs).toInt().coerceIn(a + 1, peaks.size)
        return peaks.subList(a, b).toList()
    }

    fun bookmarks(marks: List<Long>, start: Long, end: Long) = marks.filter { it in start until end }.map { it - start }
}
