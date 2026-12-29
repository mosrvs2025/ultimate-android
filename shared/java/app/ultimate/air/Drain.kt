package app.ultimate.air

import java.util.Locale

/** The watch's battery at one moment: how full, whether it was on the charger, and which parts of this app were running, by their names. */
data class Sip(val at: Long, val left: Int, val charging: Boolean, val on: Set<String>)

/**
 * What the watch really uses, from its battery noted every half hour or so while it is awake anyway. Compared are the hours something ran with the hours it
 * didn't. Only that: it also matters what else you did in those hours, so it takes [ENOUGH] of each before it says anything. Pure.
 */
object Drain {
    const val HOUR = 3_600_000L; const val KEEP = 7 * 24 * HOUR
    /** Hours needed before a number is worth showing: the battery only counts in whole percents. */
    const val ENOUGH = 8.0
    /** A longer hole between two notes could hide a charge. */
    private const val HOLE = 8 * HOUR

    fun line(s: Sip) = "${s.at}\t${s.left}\t${if (s.charging) 1 else 0}\t${s.on.joinToString(",")}"
    fun read(line: String): Sip? { val p = line.split('\t'); if (p.size != 4) return null
        return Sip(p[0].toLongOrNull() ?: return null, p[1].toIntOrNull()?.takeIf { it in 0..100 } ?: return null, p[2] == "1", p[3].split(',').filter { it.isNotBlank() }.toSet()) }
    /** [l] with [s] behind it, a week back at most. A clock that was turned back starts again. */
    fun add(l: List<Sip>, s: Sip): List<Sip> = l.filter { it.at < s.at && s.at - it.at <= KEEP }.takeLast(600) + s

    data class Rate(val hours: Double, val perHour: Double)
    /** [on] and [off]: with and without the part called [name]. */
    data class Part(val name: String, val on: Rate, val off: Rate)
    data class Seen(val all: Rate?, val parts: List<Part>)

    fun seen(l: List<Sip>): Seen {
        val steps = l.zipWithNext().filter { (a, b) -> !a.charging && !b.charging && b.left <= a.left && b.at - a.at in 1..HOLE }
        fun rate(s: List<Pair<Sip, Sip>>) = s.sumOf { (a, b) -> b.at - a.at }.toDouble().div(HOUR).takeIf { it >= ENOUGH }?.let { h -> Rate(h, s.sumOf { (a, b) -> a.left - b.left } / h) }
        // A stretch in which it was switched counts for neither side.
        val parts = l.flatMapTo(LinkedHashSet()) { it.on }.mapNotNull { n -> val on = rate(steps.filter { (a, b) -> n in a.on && n in b.on }); val off = rate(steps.filter { (a, b) -> n !in a.on && n !in b.on }); if (on != null && off != null) Part(n, on, off) else null }
        return Seen(rate(steps), parts.sortedByDescending { it.on.perHour - it.off.perHour })
    }
    fun rate(v: Double) = String.format(Locale.US, "%.1f%%", v)
    fun words(p: Part) = "${rate(p.on.perHour)} an hour with it, ${rate(p.off.perHour)} without"
    /** One line for the phone's report. */
    fun tell(l: List<Sip>): String? { val s = seen(l); val a = s.all ?: return null
        return "${rate(a.perHour)} an hour, over ${Math.round(a.hours)} h" + s.parts.joinToString("") { "; ${it.name}: ${words(it)}" } + "; on now: " + l.last().on.joinToString().ifEmpty { "nothing" } }
}
