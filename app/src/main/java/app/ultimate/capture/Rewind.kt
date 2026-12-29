package app.ultimate.capture

/**
 * The last while of a recording, in memory only. A video can only begin at a whole picture ([key]), so everything before the newest one that is
 * still old enough goes. [most] bytes is the ceiling: then it holds less time, and [held] says how much. Times in microseconds.
 */
class Rewind<T>(private val keep: Long, private val most: Long, private val at: (T) -> Long, private val key: (T) -> Boolean, private val size: (T) -> Int) {
    private val all = ArrayDeque<T>(); private val keys = ArrayDeque<T>(); private var newest = 0L
    var bytes = 0L; private set
    /** How far back it reaches now. */
    val held: Long get() = keys.firstOrNull()?.let { (newest - at(it)).coerceIn(0, keep) } ?: 0L

    fun add(x: T) {
        all.addLast(x); bytes += size(x); newest = maxOf(newest, at(x)); if (key(x)) keys.addLast(x)
        while (keys.size > 1 && (at(keys[1]) <= newest - keep || bytes > most)) { while (all.first() !== keys[1]) bytes -= size(all.removeFirst()); keys.removeFirst() }
    }

    /** At least the last [want], from a whole picture on. With [cut] so much of the end is left out, unless hardly anything would be left. */
    fun last(want: Long, cut: Long = 0): List<T> {
        val first = keys.firstOrNull() ?: return emptyList(); val end = if (newest - at(first) > cut * 2) newest - cut else newest
        val from = at(keys.lastOrNull { at(it) <= end - want } ?: first)
        return all.filter { at(it) in from..end }
    }

    companion object {
        /** Up to this much memory; the sharpest and smoothest recordings then reach less far back. */
        const val MOST = 48_000_000L
        val CHOICES = listOf(30, 60, 120)
        fun says(s: Int) = if (s < 60) "$s seconds" else if (s == 60) "minute" else "${s / 60} minutes"
    }
}
