package app.ultimate.drive

internal object BlueprintClock {
    const val TTL = 5_000_000_000L
    fun fresh(fix: Long?, now: Long) = fix != null && fix > 0 && fix <= now && now - fix < TTL
    fun state(fix: Long?, now: Long): String = when {
        fix == null -> "Searching for GPS"
        !fresh(fix, now) -> "GPS lost · speed hidden"
        else -> "GPS live"
    }
}

/** FIFO by arrival. Late observations retain their independent acquisition timestamp. */
internal class History<T>(private val capacity: Int, private val span: Long) {
    private val items = java.util.ArrayDeque<Pair<Long,T>>()
    var overflow = 0
        private set
    init { require(capacity > 0 && span >= 0) }
    private fun trim(now: Long) {
        while (items.isNotEmpty() && items.first.first < now - span) items.removeFirst()
    }
    fun add(now: Long, value: T) {
        trim(now)
        if (items.size == capacity) { items.removeFirst(); overflow++ }
        items.addLast(now to value)
    }
    fun read(now: Long, from: Long): List<T> {
        trim(now)
        return items.filter { it.first in from..now }.map { it.second }
    }
}
