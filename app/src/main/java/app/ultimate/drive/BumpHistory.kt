package app.ultimate.drive

internal object BumpHistory {
    data class Match(val passes: Int, val medianG: Float, val currentG: Float)

    // Use at most one observation per previous drive. Nearby lanes may differ.
    fun compare(current: RoadEvent, history: List<Pair<Long,RoadEvent>>): Match? {
        if (!usable(current)) return null
        val readings = history.filter { (_,e) ->
            usable(e) && e.atMs < current.atMs &&
                kotlin.math.abs(e.mps-current.mps) <= current.mps*0.12f &&
                distance(current,e) <= 20.0
        }.groupBy { it.first }.values.map { group ->
            group.minBy { distance(current,it.second) }.second.strength
        }.sorted()
        val n = readings.size
        if (n < 3) return null
        return Match(n,(readings[(n-1)/2]+readings[n/2])/2,current.strength)
    }

    fun say(m: Match): String { val r = m.currentG / m.medianG; val n = "your last ${m.passes} drives here"; return when { r > 1.25f -> "harder than on $n"; r < 0.8f -> "softer than on $n"; else -> "about the same as on $n" } + " (%.2f g, usually %.2f g)".format(java.util.Locale.US, m.currentG, m.medianG) }

    private fun usable(e: RoadEvent) = e.kind == RoadEventKind.Bump &&
        e.strength.isFinite() && e.strength > 0 && e.mps in 3f..60f
    private fun distance(a: RoadEvent,b: RoadEvent) = TripLog.metres(a.lat,a.lon,b.lat,b.lon)
}
