package app.ultimate.inbox

/** A notification that is in the shade right now. Kept in memory only. */
data class Waiting(val key: String, val pkg: String, val app: String, val title: String, val text: String, val at: Long, val category: String? = null)

/** One app's waiting notifications, newest first. [fresh] is how many you haven't looked at. */
data class NewsGroup(val pkg: String, val app: String, val items: List<Waiting>, val fresh: Int)

/** Pure: what the number on the helper counts, and how the card behind it is laid out. */
object News {
    fun fresh(all: Collection<Waiting>, seen: Long) = all.count { it.at > seen }

    /** Apps with something new first, then by the latest. */
    fun groups(all: Collection<Waiting>, seen: Long): List<NewsGroup> = all.groupBy { it.pkg }.map { (p, l) -> l.sortedByDescending { it.at }.let { NewsGroup(p, it[0].app, it, fresh(it, seen)) } }
        .sortedWith(compareByDescending<NewsGroup> { it.fresh > 0 }.thenByDescending { it.items[0].at })

    fun headline(groups: List<NewsGroup>): String {
        val n = groups.sumOf { it.fresh }; val apps = groups.count { it.fresh > 0 }
        return when { groups.isEmpty() -> "All clear"; n == 0 -> "Nothing new"; apps == 1 -> "$n new from ${groups.first { it.fresh > 0 }.app}"; else -> "$n new from $apps apps" }
    }

    fun ago(at: Long, now: Long): String { val m = ((now - at) / 60_000).coerceAtLeast(0); return when { m < 1 -> "now"; m < 60 -> "$m min"; m < 24 * 60 -> "${m / 60} h"; else -> "${m / 1440} d" } }
}
