package app.ultimate.drive

/** Fixed memory, elapsed-time bins. Empty bins are gaps, never zeroes. */
internal class BlueprintTrack(val start: Long, val end: Long, val unit: String, size: Int = 360) {
    val bins = FloatArray(size) { Float.NaN }
    var min = Float.POSITIVE_INFINITY
        private set
    var max = Float.NEGATIVE_INFINITY
        private set
    var peak = start
        private set
    fun fraction(ns: Long) = ((ns-start).toDouble()/(end-start).coerceAtLeast(1L)).coerceIn(0.0,1.0).toFloat()
    fun index(f: Float) = (f.coerceIn(0f,1f)*bins.size).toInt().coerceAtMost(bins.lastIndex)
    /** The earliest and latest readings, by time: where the reading started and ended up. */
    var first = Float.NaN
        private set
    var last = Float.NaN
        private set
    /**
     * How much the reading had really changed by the end: the middle value of the last part against the middle value of the first. One odd reading, or
     * a value that wobbles around the same level, comes to about nothing.
     */
    fun drift(): Float {
        val seen = bins.filter { !it.isNaN() }
        if (seen.size < 6) return if (first.isFinite() && last.isFinite()) last - first else 0f
        val n = (seen.size / 5).coerceAtLeast(3)
        fun mid(l: List<Float>) = l.sorted()[l.size / 2]
        return mid(seen.takeLast(n)) - mid(seen.take(n))
    }
    private var firstAt = Long.MAX_VALUE
    private var lastAt = Long.MIN_VALUE
    fun add(ns: Long, value: Float) {
        if (ns !in start..end || !value.isFinite()) return
        if (ns < firstAt) { firstAt = ns; first = value }
        if (ns >= lastAt) { lastAt = ns; last = value }
        if (value > max) { max = value; peak = ns }
        min = minOf(value,min)
        val i = index(fraction(ns))
        if (bins[i].isNaN() || value > bins[i]) bins[i] = value
    }
}
