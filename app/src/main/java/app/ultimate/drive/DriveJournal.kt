package app.ultimate.drive

internal class DriveJournal {
    private companion object { const val MAX = 400 }
    private var lead = false
    private var end: Long? = null
    private var frames = 0
    private var losses = 0
    private var clips = 0
    private var slowest = 0L
    private var spent = 0L
    private var lines = 0
    private val events = StringBuilder()

    fun record(ms: Long, event: String) {
        if (event.startsWith("clip ")) {
            clips++
            end?.let { events.appendLine("+$ms ms | callback gap ${ms-it} ms") }
            end = null
        }
        if (event.startsWith("end ")) end = ms
        events.appendLine("+$ms ms | $event")
    }

    fun check(ms: Long, elapsed: Long, seen: Boolean) {
        frames++
        if (!seen && lead) losses++
        slowest = maxOf(slowest, elapsed); spent += elapsed
        // Several of these come every second. Only a change is worth a line; the rest is counted.
        if (seen != lead && lines < MAX) { lines++; record(ms, "car ahead ${if (seen) "seen" else "lost"} (check took $elapsed ms)") }
        lead = seen
    }

    fun render() = buildString {
        appendLine("Clip starts $clips · road frames $frames · lead present to absent transitions $losses")
        if (frames == 0) appendLine("Tracking unavailable") else appendLine("Road checks took ${spent / frames} ms on average, $slowest ms at most")
        if (clips == 0) appendLine("Clip timing unavailable")
        appendLine("Times from trip start. Callback gaps are estimates. Speech requests do not guarantee audible playback.")
        append(events)
    }
}

internal fun reportText(log: String, route: List<Pair<Double,Double>>? = null, names: List<String>? = null) =
    buildString {
        appendLine(log)
        route?.forEach { appendLine("GPS ${it.first},${it.second}") }
        names?.forEach { appendLine("Wi-Fi " + it.replace(Regex("[\\p{C}]"), " ")) }
    }
