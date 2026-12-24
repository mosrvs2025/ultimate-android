package app.ultimate.timeline

import kotlin.math.abs

/** Only counts of retained records. No message bodies, titles or package names. */
internal object DayContrast {
    data class Point(val source: Source, val day: Long, val minute: Int)
    data class Reading(val day: Long, val hours: List<Int>) {
        val count = hours.sum()
    }
    data class Result(val source: Source, val selected: Reading, val prior: List<Reading>) {
        val median = middle(prior.map { it.count })
        val delta = selected.count - median
        val outside = prior.all { selected.count > it.count } || prior.all { selected.count < it.count }
        val hourly = selected.hours.mapIndexed { i, n -> n - middle(prior.map { it.hours[i] }) }
        val peak = hourly.indices.maxByOrNull { abs(hourly[it]) }?.takeIf { hourly[it] != 0.0 }
    }

    private fun middle(values: List<Int>): Double {
        val v = values.sorted()
        return (v[(v.size-1)/2].toDouble() + v[v.size/2])/2
    }

    fun compare(points: List<Point>, day: Long, untilMinute: Int, excluded: Set<Long>): List<Result> {
        require(untilMinute in 0..1440)
        val days = (0..4).map { day - 7L*it }.filter { it == day || it !in excluded }
        val groups = points.filter { it.day in days && it.minute in 0 until untilMinute }
            .groupBy { it.source to it.day }
        return Source.entries.mapNotNull { source ->
            fun read(d: Long): Reading? {
                val records = groups[source to d] ?: return null
                val hours = IntArray((untilMinute+59)/60)
                records.forEach { hours[it.minute/60]++ }
                return Reading(d,hours.toList())
            }
            val selected = read(day) ?: return@mapNotNull null
            val prior = days.drop(1).mapNotNull { read(it) }
            if (prior.size < 3) null else Result(source,selected,prior)
        }.sortedWith(compareByDescending<Result> { it.outside }.thenByDescending { abs(it.delta)/(it.median+1) })
    }
}
