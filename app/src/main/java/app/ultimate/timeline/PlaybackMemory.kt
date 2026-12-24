package app.ultimate.timeline

internal object PlaybackMemory {
    data class Play(val title: String, val detail: String, val app: String, val start: Long, val end: Long)
    data class Window(val start: Long, val end: Long)
    data class Entry(val play: Play, val drivingMs: Long, val nearby: Map<Source,Int>)

    fun recall(target: Play, plays: List<Play>, trips: List<Window>, events: List<Pair<Long,Source>>): List<Entry> {
        val sorted = events.sortedBy { it.first }
        val ordered = trips.filter { it.end > it.start }.sortedBy { it.start }
        return (plays + target).asSequence().filter {
            it == target || (target.title.isNotBlank() && it.title.trim() == target.title.trim() &&
                it.detail.trim() == target.detail.trim() && it.app == target.app)
        }.distinct().sortedByDescending { it.start }.map { play ->
            var covered = 0L
            var cursor = play.start
            for (trip in ordered) {
                if (trip.start >= play.end) break
                val from = maxOf(cursor,trip.start)
                val to = minOf(play.end,trip.end)
                if (to > from) {
                    covered += to-from
                    cursor = to
                }
            }
            val first = play.start - 300_000
            var i = sorted.binarySearch { if (it.first < first) -1 else 1 }.inv()
            val counts = mutableMapOf<Source,Int>()
            while (i < sorted.size && sorted[i].first < play.start + 300_000) {
                val source = sorted[i++].second
                if (source != Source.Watched) counts[source] = (counts[source] ?: 0)+1
            }
            Entry(play,covered,counts)
        }.toList()
    }
}
