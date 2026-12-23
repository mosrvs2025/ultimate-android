package app.ultimate.drive

internal object RouteHistory {
    private fun distance(a: Pair<Double, Double>, b: Pair<Double, Double>) =
        TripLog.metres(a.first, a.second, b.first, b.second)

    // Compare paths, not sample indices. Reject sparse traces that could fake a detour.
    private fun usable(t: Trip) = t.durationMs > 0 && t.route.size >= 10 &&
        distance(t.route.first(), t.route.last()) > 500 &&
        t.route.zipWithNext().all { (a,b) -> distance(a,b) <= 250 }

    private fun diverges(a: Trip, b: Trip): Boolean {
        var run = 0
        for (p in a.route.drop(2).dropLast(2)) {
            if (b.route.none { distance(it,p) < 200 }) run++ else run = 0
            if (run >= 4) return true
        }
        return false
    }

    data class Comparison(val count: Int, val medianMs: Long)
    fun compare(t: Trip, history: List<Trip>): Comparison? {
        if (!usable(t)) return null
        val times = history.asSequence().filter { it.endMs <= t.startMs && usable(it) }
            .filter { distance(t.route.first(),it.route.first()) <= 180 && distance(t.route.last(),it.route.last()) <= 180 }
            .filter { diverges(t,it) || diverges(it,t) }
            .map { it.durationMs }.sorted().toList()
        if (times.isEmpty()) return null
        return Comparison(times.size, (times[(times.size-1)/2] + times[times.size/2])/2)
    }
}
