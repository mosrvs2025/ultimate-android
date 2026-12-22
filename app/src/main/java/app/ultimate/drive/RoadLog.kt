package app.ultimate.drive

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/*
 * What the phone felt and picked up on a drive, and where: bumps in the road, hard braking, near misses. Only written while the dash
 * cam records with trip reports on, and kept only on this phone, so you can ask about it later or report a bad spot.
 */

enum class RoadEventKind(val word: String, val many: String) {
    Bump("bump", "bumps"), HardBrake("hard brake", "hard brakes"), HardStart("hard start", "hard starts"), SuddenStop("sudden stop", "sudden stops"),
    TooClose("too-close warning", "too-close warnings"), BrakeWarning("braking warning", "braking warnings"),
}

/** One thing that happened, where and when. [strength] is in g for bumps, 0 otherwise. */
data class RoadEvent(val kind: RoadEventKind, val atMs: Long, val lat: Double, val lon: Double, val strength: Float = 0f, val mps: Float = 0f) {
    fun encode() = String.format(Locale.US, "%s\t%d\t%.5f\t%.5f\t%.2f\t%.1f", kind.name, atMs, lat, lon, strength, mps)
    companion object {
        fun decode(l: String): RoadEvent? = runCatching { l.split('\t').let { RoadEvent(RoadEventKind.valueOf(it[0]), it[1].toLong(), it[2].toDouble(), it[3].toDouble(), it[4].toFloat(), it[5].toFloat()) } }.getOrNull()
    }
}

/**
 * Feels bumps in the road from the phone in its holder: a short, sharp up-and-down push that stands well clear of how much the phone
 * is shaking anyway. Turning and braking push sideways, so only the part along gravity counts. Much gentler than [Impact.Bump],
 * which is for a crash. Only while moving, so picking the phone up at a light isn't a pothole.
 */
class RoadBump(private val minG: Float = 0.45f, private val overShake: Float = 3.2f, private val cooldownMs: Long = 1_500) {
    private var gx = 0f; private var gy = 0f; private var gz = 0f
    private var shake = 0.05f
    private var peak = 0f; private var peakAt = 0L; private var last = Long.MIN_VALUE / 2
    private var lastSample = 0L

    fun gravity(x: Float, y: Float, z: Float) { gx = x; gy = y; gz = z }

    /** Takes one reading of acceleration without gravity (m/s²). Returns how hard the bump was, in g, once it has passed. */
    fun sample(atMs: Long, x: Float, y: Float, z: Float, mps: Float?): Float? {
        val n = sqrt(gx * gx + gy * gy + gz * gz)
        if (n < 5f) return null
        val up = abs(x * gx + y * gy + z * gz) / n / Impact.G
        val dt = (atMs - lastSample).coerceIn(1, 100); lastSample = atMs
        val need = max(minG, shake * overShake)
        if (peak == 0f) {
            if (mps != null && mps >= MIN_MPS && up >= need && atMs - last >= cooldownMs) { peak = up; peakAt = atMs }
            // Learns the usual shaking over about four seconds; a spike only nudges it.
            else shake += (up.coerceAtMost(need) - shake) * (dt / 4_000f)
            return null
        }
        if (up > peak) { peak = up; return null }
        if (atMs - peakAt < 350) return null
        return peak.also { peak = 0f; last = atMs }
    }

    companion object { const val MIN_MPS = 4f }
}

/** Networks a phone passes while driving, reduced to what's worth knowing: how many, and any that kept coming along. */
class RoadRadio(private val own: Set<String> = emptySet()) {
    private class Net(val name: String, val lat: Double, val lon: Double, val at: Long) { var far = 0.0; var last = at; var seen = 1
        // Where it was heard best.
        var dbm = -200; var bestLat = lat; var bestLon = lon; var bestAt = at; var mhz = 0; var open = false }
    private val nets = HashMap<String, Net>()

    private val path = ArrayDeque<Triple<Long, Double, Double>>()
    /** Where the phone is, as it drives. The last half minute is enough: a scan is at most a few seconds old. */
    fun moved(atMs: Long, lat: Double, lon: Double) { path.addLast(Triple(atMs, lat, lon)); while (path.size > 1 && atMs - path.first().first > 30_000) path.removeFirst() }
    /** Where it was at [atMs], or null if nothing was measured within five seconds of then. At speed, that is the difference between two streets. */
    fun where(atMs: Long): Pair<Double, Double>? = path.minByOrNull { abs(it.first - atMs) }?.takeIf { abs(it.first - atMs) <= 5_000 }?.let { it.second to it.third }

    /** Everything heard, for "Keep the list". [scramble] hides the router's address. */
    fun spots(scramble: (String) -> String): List<WifiSpot> = nets.map { (id, n) -> WifiSpot(scramble(id), n.name, n.bestLat, n.bestLon, n.dbm, n.bestAt, n.mhz, n.open, n.seen, n.far.toInt()) }.sortedBy { it.atMs }

    fun seen(atMs: Long, lat: Double, lon: Double, id: String, name: String, dbm: Int = -100, mhz: Int = 0, open: Boolean = false) {
        if (id in own) return
        try { note(atMs, lat, lon, id, name) } finally { nets[id]?.let { n -> if (dbm > n.dbm) { n.dbm = dbm; n.bestLat = lat; n.bestLon = lon; n.bestAt = atMs; n.mhz = mhz; n.open = open } } }
    }
    private fun note(atMs: Long, lat: Double, lon: Double, id: String, name: String) {
        val n = nets[id]
        if (n == null) { if (nets.size < 5_000) nets[id] = Net(name, lat, lon, atMs) }
        else { n.far = max(n.far, TripLog.metres(n.lat, n.lon, lat, lon)); n.last = atMs; n.seen++ }
    }

    val count get() = nets.size
    /** A network heard in places over [FOLLOW_M] apart isn't in a building: it's in your car, or in one that went your way. */
    fun travelling(): List<String> = nets.values.filter { it.far >= FOLLOW_M && it.seen >= 3 }.sortedByDescending { it.far }.map { it.name.ifBlank { "A hidden network" } }.distinct().take(5)
    companion object { const val FOLLOW_M = 1_500.0 }
}

/** What a drive's radios picked up: only the count and the ones that travelled along are kept here. The whole list is [WifiLog]'s, only when you ask for it. */
data class RoadSignals(val tripStart: Long, val networks: Int, val travelling: List<String>) {
    fun encode() = (listOf("Signals", tripStart, networks) + travelling.map { it.replace(Regex("[\\t\\n\\r]"), " ") }).joinToString("\t")
    companion object { fun decode(l: String): RoadSignals? = l.split('\t').takeIf { it[0] == "Signals" && it.size >= 3 }?.let { f -> RoadSignals(f[1].toLongOrNull() ?: return null, f[2].toIntOrNull() ?: return null, f.drop(3)) } }
}

/** A spot where the road is bad: bumps felt within a car's length or two of each other, over every drive kept. */
data class BadSpot(val lat: Double, val lon: Double, val hits: Int, val drives: Int, val strongest: Float, val lastAt: Long)

object RoadMath {
    /** GPS is good to several metres and a second at speed is twenty, so bumps this close are the same one. */
    const val SAME_SPOT_M = 30.0
    const val BIG_G = 1.0f

    fun during(all: List<RoadEvent>, t: Trip) = all.filter { it.atMs in t.startMs..t.endMs }.sortedBy { it.atMs }

    /** Bad spots, the ones felt on the most drives first, then the hardest. */
    fun spots(all: List<RoadEvent>, trips: List<Trip>): List<BadSpot> {
        val groups = ArrayList<MutableList<RoadEvent>>()
        for (e in all.filter { it.kind == RoadEventKind.Bump }.sortedBy { it.atMs }) {
            val near = groups.minByOrNull { near(it[0], e) }?.takeIf { near(it[0], e) <= SAME_SPOT_M }
            if (near != null) near += e else groups += mutableListOf(e)
        }
        return groups.map { g ->
            val drives = g.map { e -> trips.firstOrNull { e.atMs in it.startMs..it.endMs }?.startMs ?: (e.atMs / 3_600_000) }.distinct().size
            BadSpot(g.map { it.lat }.average(), g.map { it.lon }.average(), g.size, drives, g.maxOf { it.strength }, g.maxOf { it.atMs })
        }.sortedWith(compareByDescending<BadSpot> { it.drives }.thenByDescending { it.strongest })
    }

    private fun near(a: RoadEvent, b: RoadEvent) = TripLog.metres(a.lat, a.lon, b.lat, b.lon)
    fun size(g: Float) = if (g >= BIG_G) "Big bump" else "Bump"

    /** The dash cam clip that was kept around a moment, if any. Clips are a minute long. */
    fun clipAt(clips: List<Pair<Long, String>>, atMs: Long): String? = clips.filter { atMs in it.first - 2_000..it.first + DashLoop.CLIP_MS + 5_000 }.minByOrNull { abs(it.first - atMs) }?.second

    /** What was out of the ordinary on a drive, most telling first. Only what was measured. */
    fun curious(t: Trip, all: List<RoadEvent>, trips: List<Trip>, signals: RoadSignals?, mph: Boolean, zone: TimeZone = TimeZone.getDefault()): List<Pair<String, RoadEvent?>> {
        val mine = during(all, t); val bumps = mine.filter { it.kind == RoadEventKind.Bump }
        val clock = SimpleDateFormat("h:mm a", Locale.US).apply { timeZone = zone }
        fun at(e: RoadEvent) = clock.format(Date(e.atMs))
        return buildList {
            mine.filter { it.kind == RoadEventKind.BrakeWarning }.forEach { add("Close call: braking warning at ${at(it)}" to it) }
            mine.filter { it.kind == RoadEventKind.SuddenStop }.forEach { add("Sudden stop at ${at(it)}, from ${TripText.speed(it.mps, mph)}" to it) }
            bumps.maxByOrNull { it.strength }?.let { add("Hardest bump at ${at(it)}, ${"%.1f".format(Locale.US, it.strength)} g at ${TripText.speed(it.mps, mph)}" to it) }
            spots(all.filter { it.atMs <= t.endMs }, trips).filter { s -> s.drives >= 2 && bumps.any { TripLog.metres(it.lat, it.lon, s.lat, s.lon) <= SAME_SPOT_M * 1.5 } }.take(2)
                .forEach { s -> add("A bump you've now hit on ${s.drives} drives" to bumps.minByOrNull { TripLog.metres(it.lat, it.lon, s.lat, s.lon) }) }
            rough(bumps)?.let { (n, m, first) -> add("Rough stretch: $n bumps within ${TripText.distance(m, mph)}, from ${at(first)}" to first) }
            mine.filter { it.kind == RoadEventKind.HardBrake }.let { b -> if (b.isNotEmpty()) add("${b.size} hard brake${if (b.size == 1) "" else "s"}, ${if (b.size == 1) "at" else "the first at"} ${at(b[0])}" to b[0]) }
            usual(t, trips)?.let { u -> val d = (t.durationMs - u) / 60_000; if (abs(d) >= 5 && abs(d) * 5 >= u / 60_000) add("Took ${abs(d)} min ${if (d > 0) "longer" else "less"} than you usually need for this route" to null) }
            if (t.stoppedMs >= 5 * 60_000 && t.stoppedMs * 3 >= t.durationMs) add("Stood still for ${TripText.duration(t.stoppedMs)} of ${TripText.duration(t.durationMs)}" to null)
            signals?.let { s ->
                if (s.travelling.isNotEmpty()) add("Wi-Fi that travelled with you: ${s.travelling.joinToString()}. It was in your car or one going your way" to null)
                if (s.networks >= 5) add("Passed ${s.networks} Wi-Fi networks" to null)
            }
        }
    }

    /** At least four bumps within 400 m: how many, over how far, and the first. */
    private fun rough(b: List<RoadEvent>): Triple<Int, Double, RoadEvent>? = b.indices.mapNotNull { i ->
        val run = b.drop(i).takeWhile { near(b[i], it) <= 400.0 && it.atMs - b[i].atMs < 180_000 }
        if (run.size >= 4) Triple(run.size, near(run.first(), run.last()).coerceAtLeast(20.0), b[i]) else null
    }.maxByOrNull { it.first }

    /** The usual time between the same two ends, from at least three earlier drives. */
    private fun usual(t: Trip, trips: List<Trip>): Long? {
        fun ends(a: Trip, b: Trip) = listOf(a.route.first() to b.route.first(), a.route.last() to b.route.last()).all { (p, q) -> TripLog.metres(p.first, p.second, q.first, q.second) <= 300 }
        if (t.route.size < 2) return null
        val same = trips.filter { it.startMs < t.startMs && it.route.size >= 2 && ends(it, t) && abs(it.distanceM - t.distanceM) <= t.distanceM * 0.2 }.map { it.durationMs }.sorted()
        return if (same.size >= 3) same[same.size / 2] else null
    }

    /** Words to paste into a city's road repair form. Holds only the spots, never where the drive started or ended. */
    fun report(spots: List<BadSpot>, zone: TimeZone = TimeZone.getDefault()): String {
        val day = SimpleDateFormat("MMM d, h:mm a", Locale.US).apply { timeZone = zone }
        return "Bumps in the road, felt by my phone while driving (position good to about 20 m):\n" + spots.withIndex().joinToString("\n") { (i, s) ->
            "${i + 1}. ${size(s.strongest)}, last felt ${day.format(Date(s.lastAt))}" + (if (s.drives > 1) ", on ${s.drives} drives" else "") + String.format(Locale.US, "\n   https://www.google.com/maps?q=%.5f,%.5f", s.lat, s.lon)
        }
    }
}

/** Reads and writes the drive log. A private file beside the trips; the newest [KEEP] events stay. */
object RoadStore {
    private const val KEEP = 5_000
    /** Opens Drive on the Wi-Fi list of the drive that began at the time after it. */
    const val WIFI_LINK = "trip-wifi:"
    private fun file(c: Context) = File(c.filesDir, "road.txt")
    private fun lines(c: Context) = runCatching { file(c).readLines() }.getOrDefault(emptyList())
    private fun write(c: Context, l: List<String>) { val f = file(c); val t = File(f.path + ".new"); t.writeText(l.joinToString("\n")); if (!t.renameTo(f)) { f.writeText(t.readText()); t.delete() } }

    @Synchronized fun add(c: Context, events: List<RoadEvent>, signals: RoadSignals?) { val new = events.map { it.encode() } + listOfNotNull(signals?.encode()); if (new.isNotEmpty()) write(c, (lines(c) + new).takeLast(KEEP)) }
    @Synchronized fun events(c: Context): List<RoadEvent> = lines(c).mapNotNull(RoadEvent::decode)
    @Synchronized fun signals(c: Context): List<RoadSignals> = lines(c).mapNotNull(RoadSignals::decode)
    /** Forgets everything from one drive, when its trip is deleted. */
    @Synchronized fun forget(c: Context, fromMs: Long, toMs: Long) = write(c, lines(c).filterNot { l -> (RoadEvent.decode(l)?.atMs ?: RoadSignals.decode(l)?.tripStart)?.let { it in fromMs..toMs } ?: true }).also { WifiLog.forget(c, fromMs, toMs) }
    @Synchronized fun clear(c: Context) { file(c).delete(); WifiLog.clear(c) }

    /** The trips and kept clips Drive mode saved, for the parts of the app that don't have Drive mode's own store. Newest first. */
    fun trips(c: Context): List<Trip> = runCatching { File(c.filesDir, "trips.txt").readLines().mapNotNull(Trip::decode) }.getOrDefault(emptyList())
    fun clips(c: Context): List<Pair<Long, String>> = c.getSharedPreferences("drive", Context.MODE_PRIVATE).getString("kept", "").orEmpty().lines().mapNotNull { l -> l.split('\t').takeIf { it.size >= 4 }?.let { f -> f[1].toLongOrNull()?.let { it to f[0] } } }
    fun mph(c: Context) = c.getSharedPreferences("drive", Context.MODE_PRIVATE).let { p -> if (p.contains("mph")) p.getBoolean("mph", true) else DriveText.milesHere(Locale.getDefault().country) }
}
