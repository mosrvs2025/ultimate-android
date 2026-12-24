package app.ultimate.inbox

import java.util.TimeZone

/**
 * One thing an app keeps notifying about: a person, a chat, or a notice that comes back. [writers] are who writes most in a
 * group chat; [latest] are its last few different texts, newest first; [find] is what to search the history for to read them all.
 */
data class Bunch(val name: String, val person: Boolean, val count: Int, val opened: Int, val writers: List<Pair<String, Int>>, val latest: List<Rec>, val find: String)

/**
 * What an app's number is made of. [bunches] come most first; [singles] is how many came only once, each different.
 * [peak] is the hour most arrive in, only when one hour clearly stands out.
 */
data class Behind(val count: Int, val bunches: List<Bunch>, val singles: Int, val peak: Int?, val night: Int) {
    /** "Mostly Family (312) and Sam (120)". Empty when there is too little to say. */
    val line: String get() {
        val top = bunches.filter { it.count * 10 >= count }.take(2).ifEmpty { bunches.take(1) }
        return when {
            count < 3 -> ""
            top.isEmpty() -> "All different, nothing repeats"
            top.sumOf { it.count } == count && top.size == 1 -> "All ${top[0].name}"
            else -> (if (top.sumOf { it.count } * 2 >= count) "Mostly " else "Most from ") + top.joinToString(" and ") { "${it.name} (${it.count})" }
        }
    }
}

/** Works out who and what is behind a count, from the notifications kept on the phone. Pure. */
object BehindMath {
    private val digits = Regex("\\d+"); private val spaces = Regex("\\s+")
    /** "Sam: on my way", the way chat apps write who said what. A link or a time isn't a name. */
    private val writer = Regex("^([^:\\n/]{1,40}): \\S")
    private const val DAY = 86_400_000L

    fun of(recs: List<Rec>, zone: TimeZone = TimeZone.getDefault()): Behind {
        val groups = recs.groupBy(::key)
        val bunches = groups.filter { (k, l) -> l.size >= 2 && k.isNotEmpty() }.map { (_, l) -> bunch(l) }.sortedWith(compareByDescending<Bunch> { it.count }.thenBy { it.name })
        val hours = IntArray(24); recs.forEach { hours[hour(it.at, zone)]++ }
        val top = hours.indices.maxByOrNull { hours[it] } ?: 0
        // Spread evenly, an hour gets a 24th. Three times that is worth saying.
        return Behind(recs.size, bunches, recs.size - bunches.sumOf { it.count }, top.takeIf { recs.size >= 20 && hours[it] * 8 >= recs.size }, recs.count { hour(it.at, zone) < 6 })
    }

    /** Who it is from, else what it says with the numbers left out, so "3 new posts" and "8 new posts" are one thing. */
    private fun key(r: Rec): String = r.who?.trim()?.takeIf { it.isNotEmpty() }?.let { "w:" + it.lowercase() } ?: label(r).lowercase().replace(digits, "#").replace(spaces, " ").trim()

    /** The title, unless it only repeats the app's name. */
    private fun label(r: Rec): String = r.title.trim().takeIf { it.isNotEmpty() && !it.equals(r.app, ignoreCase = true) } ?: r.text.lineSequence().firstOrNull().orEmpty().trim().ifEmpty { r.title.trim() }

    private fun bunch(l: List<Rec>): Bunch {
        val new = l.maxBy { it.at }; val who = new.who?.trim()?.takeIf { it.isNotEmpty() }; val name = (who ?: label(new)).take(60)
        val said = if (who == null) emptyList() else l.flatMap { it.text.lines() }.mapNotNull { writer.find(it)?.groupValues?.get(1)?.trim() }.filter { !it.equals(who, ignoreCase = true) }
            .groupingBy { it }.eachCount().filter { it.value >= 3 }.entries.sortedByDescending { it.value }.take(3).map { it.key to it.value }
        // Numbers change from one to the next, so search for the longest part without any.
        val find = if (who != null) who else name.split(digits).maxByOrNull { it.length }.orEmpty().trim()
        return Bunch(name, who != null, l.size, l.count { it.fate == Fate.Tapped }, said, l.sortedByDescending { it.at }.distinctBy { it.title to it.text }.take(4), find)
    }

    private fun hour(at: Long, zone: TimeZone) = (Math.floorMod(at + zone.getOffset(at), DAY) / 3_600_000L).toInt()
}
