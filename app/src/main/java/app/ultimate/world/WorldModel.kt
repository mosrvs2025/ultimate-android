package app.ultimate.world

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt

/** One moment something was heard: how strongly, and where the phone stood, give or take [within] metres. [key] is a salted code, never the address. */
data class Hearing(val key: String, val kind: String, val name: String, val dbm: Int, val lat: Double, val lon: Double, val within: Int, val at: Long, val yours: Boolean = false)

/** About where something is. [within] is an honest guess at how far off that may be, in metres; [from] is how many hearings it rests on. */
data class Pin(val key: String, val kind: String, val name: String, val lat: Double, val lon: Double, val within: Int, val from: Int, val best: Int, val lastAt: Long, val yours: Boolean)

/** One of your places, as the map and the export need it. [hours]: how often you were seen there at each hour of the day. */
data class WorldPlace(val name: String, val lat: Double?, val lon: Double?, val within: Int?, val firstAt: Long, val lastAt: Long, val looks: Int, val hours: List<Int>, val things: List<PlaceThing>)
data class PlaceThing(val kind: String, val name: String, val dbm: Int, val share: Float)

/** Works out where things are from where they were heard. Pure. */
object WorldMath {
    private const val M_PER_DEG = 111_132.0
    fun metres(aLat: Double, aLon: Double, bLat: Double, bLon: Double): Double = hypot((bLat - aLat) * M_PER_DEG, (bLon - aLon) * M_PER_DEG * cos(Math.toRadians((aLat + bLat) / 2)))

    /**
     * The middle of where it was heard, near and sharp hearings counting most. A phone can't tell direction, so a thing heard from one spot
     * only is put there with a wide circle, and never tighter than the phone knew its own place.
     */
    fun pin(all: List<Hearing>): Pin? {
        val h = all.filter { it.within in 1..100 && it.lat.isFinite() && it.lon.isFinite() }.ifEmpty { return null }
        // Ten decibels more is about three times nearer in the open, a bit less indoors.
        fun weight(x: Hearing) = 10.0.pow(x.dbm / 20.0) / maxOf(x.within, 5)
        val sum = h.sumOf(::weight); val lat = h.sumOf { it.lat * weight(it) } / sum; val lon = h.sumOf { it.lon * weight(it) } / sum
        val spread = h.sumOf { metres(lat, lon, it.lat, it.lon) * weight(it) } / sum; val sharp = h.minOf { it.within }
        // Heard from around it, the spread says how sure this is. Heard from one side only, it may be as far off as such a signal carries.
        val span = h.maxOf { metres(lat, lon, it.lat, it.lon) }; val best = h.maxOf { it.dbm }
        val carries = when { best > -50 -> 8.0; best > -65 -> 20.0; best > -78 -> 40.0; else -> 70.0 }
        val within = maxOf(sharp.toDouble(), if (span < 10) carries else spread + carries / 2)
        val last = h.maxBy { it.at }
        return Pin(last.key, last.kind, h.lastOrNull { it.name.isNotBlank() }?.name.orEmpty(), lat, lon, within.roundToInt(), h.size, best, last.at, h.any { it.yours })
    }
    fun pins(all: List<Hearing>): List<Pin> = all.groupBy { it.key }.values.mapNotNull(::pin).sortedByDescending { it.best }

    /** Keeps the most telling hearings of each thing: the strongest ones, and only one for each few steps, so a long stay in one spot doesn't outweigh a walk. */
    fun thin(all: List<Hearing>, each: Int = 24): List<Hearing> = all.groupBy { it.key }.values.flatMap { g ->
        g.sortedByDescending { it.dbm }.distinctBy { Triple((it.lat * M_PER_DEG / 6).roundToInt(), (it.lon * M_PER_DEG / 6).roundToInt(), 0) }.take(each) }
}

/** Where the phone stood at [at] on its own clock, give or take [within] metres. */
data class Step(val at: Long, val lat: Double, val lon: Double, val within: Int)

/** Your steps while mapping, so something heard a moment ago is put where you stood then and not where you are now. Pure. */
class Trail(private val keepMs: Long = 60_000) {
    private val steps = ArrayDeque<Step>()
    val last get() = steps.lastOrNull()
    fun add(s: Step) { if (steps.lastOrNull()?.let { s.at <= it.at } == true) return; steps.addLast(s); while (s.at - steps.first().at > keepMs) steps.removeFirst() }
    /** Where you were at [at], between two steps when it falls between them. Null when no step is within four seconds. */
    fun at(at: Long): Step? {
        val i = steps.indexOfFirst { it.at >= at }; val b = steps.getOrNull(i); val a = if (i < 0) steps.lastOrNull() else steps.getOrNull(i - 1)
        if (a != null && b != null && b.at - a.at <= 8_000) { val f = (at - a.at).toDouble() / (b.at - a.at); return Step(at, a.lat + (b.lat - a.lat) * f, a.lon + (b.lon - a.lon) * f, maxOf(a.within, b.within)) }
        return listOfNotNull(a, b).minByOrNull { kotlin.math.abs(it.at - at) }?.takeIf { kotlin.math.abs(it.at - at) <= 4_000 }
    }
}

/** What goes into the file. Off means it isn't in there at all. */
data class WorldChoice(val exact: Boolean = false, val wifi: Boolean = true, val bluetooth: Boolean = true, val times: Boolean = true)

/** Writes your places as one file that both you and an AI can read. Pure: what goes in is tested. It is only ever shared by you. */
object WorldExport {
    private fun day(ms: Long, z: ZoneId) = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.US).withZone(z).format(Instant.ofEpochMilli(ms))
    private fun clean(s: String) = s.replace(Regex("[\\s|`]+"), " ").trim().take(80)
    private fun strength(dbm: Int) = when { dbm > -55 -> "very strong"; dbm > -67 -> "strong"; dbm > -78 -> "fair"; else -> "faint" }

    /** The hours that hold most of the time there, as ranges like 17-23. */
    fun usual(hours: List<Int>): String? {
        val most = hours.maxOrNull()?.takeIf { it > 0 && hours.size == 24 && hours.sum() >= 6 } ?: return null
        val on = hours.map { it * 3 >= most }; if (on.all { it }) return "any time of day"
        val start = (0 until 24).first { on[it] && !on[(it + 23) % 24] }; val out = ArrayList<String>(); var k = 0
        while (k < 24) { val a = (start + k) % 24; if (!on[a]) { k++; continue }; var n = 0; while (k + n < 24 && on[(a + n) % 24]) n++; out += "%02d-%02d".format(a, (a + n) % 24); k += n }
        return out.joinToString(", ")
    }

    fun markdown(places: List<WorldPlace>, pins: List<Pin>, c: WorldChoice, now: Long, zone: ZoneId = ZoneId.systemDefault()): String = buildString {
        appendLine("# My places, from my phone (${day(now, zone)})"); appendLine()
        appendLine("_Made on my phone by the Ultimate app from what it noticed itself. I'm sharing it so you can help me understand my days and places._"); appendLine()
        appendLine("How to read it: strength is how loud a signal was, not a distance. A circle in metres is how far off a spot may be. Hours are when I was seen there, not when I arrived or left.")
        if (!c.exact) appendLine("I left out exact locations on purpose.")
        fun wanted(kind: String) = when (kind) { "Wi-Fi" -> c.wifi; "Bluetooth" -> c.bluetooth; else -> true }
        places.forEach { p ->
            appendLine(); appendLine("## ${clean(p.name)}")
            if (c.exact && p.lat != null && p.lon != null) appendLine("- Where: %.5f, %.5f (within %d m)".format(Locale.US, p.lat, p.lon, p.within ?: 0))
            if (c.times) { appendLine("- Seen from ${day(p.firstAt, zone)} to ${day(p.lastAt, zone)}, looked at ${p.looks} times"); usual(p.hours)?.let { appendLine("- Usually there: $it") } }
            val near = p.things.filter { wanted(it.kind) }
            near.groupBy { it.kind }.forEach { (kind, l) -> appendLine("- $kind heard here (${l.size}): " + l.sortedByDescending { it.dbm }.take(25).joinToString("; ") { "${clean(it.name).ifEmpty { "no name" }} (${strength(it.dbm)}, ${(it.share * 100).roundToInt().coerceIn(0, 100)}% of looks)" }) }
        }
        val shown = pins.filter { wanted(it.kind) }
        if (shown.isNotEmpty()) {
            appendLine(); appendLine("## What I heard while walking around"); appendLine()
            appendLine(if (c.exact) "| What | Kind | Mine | Spot | Within | Heard |\n|---|---|---|---|---|---|" else "| What | Kind | Mine | Within | Heard |\n|---|---|---|---|---|")
            shown.take(300).forEach { x -> appendLine("| ${clean(x.name).ifEmpty { "no name" }} | ${x.kind} | ${if (x.yours) "yes" else ""} |" + (if (c.exact) " %.5f, %.5f |".format(Locale.US, x.lat, x.lon) else "") + " ${x.within} m | ${x.from} times |") }
        }
        appendLine(); appendLine("## Questions I'd like answered"); appendLine()
        listOf("What patterns do you see in where I am and when?", "Which places have weak Wi-Fi, and what would help?", "Is there anything here that surprises you or that I should look into?", "What should my phone do by itself at each of these places?").forEach { appendLine("- $it") }
    }
}
