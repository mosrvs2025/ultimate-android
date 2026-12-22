package app.ultimate.drive

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * Traffic lights, stop signs and trip reports, all worked out on the phone. The detector finds lights and stop signs (they are in
 * the same COCO model as cars); which colour a light shows is read from the pixels inside its box. A trip is summed up from the
 * GPS fixes the dash cam already takes, and kept only on the phone.
 */

enum class LightState(val word: String) { Red("Red"), Amber("Amber"), Green("Green"), Unknown("Light") }

object TrafficLights {
    /**
     * Which lamp is lit in a traffic light's box, from its pixels (ARGB). A lit lamp is bright and strongly coloured; the housing
     * is dark and the sky is pale, so both are ignored. Unknown when too few pixels look like a lit lamp, or two colours tie.
     */
    fun classify(argb: IntArray): LightState {
        var red = 0; var amber = 0; var green = 0
        for (p in argb) {
            val r = (p shr 16) and 0xFF; val g = (p shr 8) and 0xFF; val b = p and 0xFF
            val mx = max(r, max(g, b)); val mn = min(r, min(g, b))
            if (mx < 150 || mx - mn < 70) continue
            val h = hue(r, g, b, mx, mn)
            when {
                h < 18f || h >= 335f -> red++
                h < 55f -> amber++
                h in 85f..200f -> green++
            }
        }
        val lit = red + amber + green
        if (lit < max(3, argb.size / 120)) return LightState.Unknown
        val top = max(red, max(amber, green))
        // The winner must clearly beat the others; a red lamp's warm halo is often counted a little as amber.
        val second = listOf(red, amber, green).sortedDescending()[1]
        if (second * 10 > top * 6) return LightState.Unknown
        return when (top) { red -> LightState.Red; green -> LightState.Green; else -> LightState.Amber }
    }

    private fun hue(r: Int, g: Int, b: Int, mx: Int, mn: Int): Float {
        val d = (mx - mn).toFloat()
        val h = when (mx) { r -> ((g - b) / d) % 6f; g -> (b - r) / d + 2f; else -> (r - g) / d + 4f } * 60f
        return if (h < 0) h + 360f else h
    }
}

/** What signals road watch sees on one frame. */
data class SignalView(val light: LightState?, val stopSign: Boolean, val alert: RoadAlert?)

/**
 * Follows the light that matters (the biggest one in the upper part of the picture, near the middle) and says when it turns green
 * while you are waiting at it, the way the "traffic is moving" nudge works. Never says anything while you are moving.
 */
class SignalWatch(private val warnGreen: Boolean = true) {
    private val recent = ArrayDeque<LightState>()
    private var stoppedSince = -1L
    private var sawRed = false
    private var told = false
    private var stopSignFrames = 0

    /** Red lights you waited at this drive (counted once per stop). */
    var redWaits = 0; private set
    var stopSigns = 0; private set
    private var lastStopSignMs = Long.MIN_VALUE / 2

    fun feed(atMs: Long, ownMps: Float?, lights: List<Pair<Seen, LightState>>, signs: List<Seen>): SignalView {
        val light = pick(lights)
        recent.addLast(light ?: LightState.Unknown); while (recent.size > 6) recent.removeFirst()
        val steady = steady()

        // A stop sign counts when seen on a few frames in a row, at most once every 20 s.
        stopSignFrames = if (signs.any { it.score >= 0.5f }) stopSignFrames + 1 else 0
        if (stopSignFrames == 3 && atMs - lastStopSignMs > 20_000) { stopSigns++; lastStopSignMs = atMs }

        var alert: RoadAlert? = null
        if (ownMps != null && ownMps < RoadWatch.STOPPED_MPS) {
            if (stoppedSince < 0) { stoppedSince = atMs; sawRed = false; told = false }
            if (steady == LightState.Red && atMs - stoppedSince >= 1_500 && !sawRed) { sawRed = true; redWaits++ }
            if (warnGreen && sawRed && !told && greenNow()) { told = true; alert = RoadAlert.LightGreen }
        } else if (ownMps == null || ownMps > RoadWatch.MOVING_MPS) {
            stoppedSince = -1
        }
        return SignalView(steady, stopSignFrames >= 3, alert)
    }

    /** The colour seen on most of the last few frames, or null with nothing clear. */
    private fun steady(): LightState? {
        val known = recent.filter { it != LightState.Unknown }
        if (known.size < 2) return null
        return known.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
    }

    /** Green on the last two frames. */
    private fun greenNow() = recent.size >= 2 && recent[recent.size - 1] == LightState.Green && recent[recent.size - 2] == LightState.Green

    companion object {
        /** The light facing you: upper part of the picture, not off at the edges, biggest first. */
        fun pick(lights: List<Pair<Seen, LightState>>): LightState? =
            lights.filter { (s, _) -> s.bottom < 0.7f && abs(s.centerX - 0.5f) < 0.38f && s.score >= 0.4f }
                .maxByOrNull { (s, _) -> (s.right - s.left) * (s.bottom - s.top) }?.second
    }
}

/** One GPS fix. */
data class TripPoint(val atMs: Long, val lat: Double, val lon: Double, val mps: Float?, val accuracyM: Float)

/** A drive, summed up. Distances in metres, times in milliseconds, speeds in metres per second. */
data class Trip(
    val startMs: Long,
    val endMs: Long,
    val distanceM: Double,
    val movingMs: Long,
    val stoppedMs: Long,
    val maxMps: Float,
    val stops: Int,
    val hardBrakes: Int,
    val hardStarts: Int,
    val tooClose: Int,
    val brakeWarnings: Int,
    val redWaits: Int,
    val stopSigns: Int,
    /** A simplified route, for drawing (latitude, longitude pairs). */
    val route: List<Pair<Double, Double>>,
    val speedTrace: List<Pair<Long,Float>> = emptyList(),
) {
    val durationMs get() = endMs - startMs
    val avgMovingMps: Float get() = if (movingMs <= 0) 0f else (distanceM / (movingMs / 1000.0)).toFloat()

    /** 100 is a calm drive; hard brakes, hard starts and warnings take points off. */
    val smoothness: Int get() = (100 - 6 * hardBrakes - 4 * hardStarts - 5 * tooClose - 8 * brakeWarnings).coerceIn(0, 100)

    fun encode(): String = listOf(
        startMs, endMs, "%.1f".format(java.util.Locale.US, distanceM), movingMs, stoppedMs, "%.2f".format(java.util.Locale.US, maxMps), stops,
        hardBrakes, hardStarts, tooClose, brakeWarnings, redWaits, stopSigns,
        route.joinToString(";") { "%.5f,%.5f".format(java.util.Locale.US, it.first, it.second) },
        speedTrace.joinToString(";") { "${it.first},${it.second}" },
    ).joinToString("\t")

    companion object {
        fun decode(line: String): Trip? = runCatching {
            val f = line.split('\t')
            Trip(
                f[0].toLong(), f[1].toLong(), f[2].toDouble(), f[3].toLong(), f[4].toLong(), f[5].toFloat(), f[6].toInt(),
                f[7].toInt(), f[8].toInt(), f[9].toInt(), f[10].toInt(), f[11].toInt(), f[12].toInt(),
                f.getOrNull(13).orEmpty().split(';').filter { it.isNotBlank() }.map { p -> p.split(',').let { it[0].toDouble() to it[1].toDouble() } },
                f.getOrNull(14).orEmpty().split(';').mapNotNull { pair ->
                    val time=pair.substringBefore(',').toLongOrNull() ?: return@mapNotNull null
                    val v=pair.substringAfter(',').toFloatOrNull() ?: return@mapNotNull null
                    if (time>=0 && v.isFinite() && v>=0f) time to v else null
                },
            )
        }.getOrNull()
    }
}

/**
 * Builds a [Trip] from GPS fixes (about one a second) and road watch's counts. Hard braking and hard starts come from how fast the
 * GPS speed changes over two seconds, which smooths out single noisy fixes; fixes that are vague (over 30 m) are not used for
 * distance.
 */
class TripLog(val startMs: Long, private val onEvent: (RoadEvent) -> Unit = {}) {
    private val trace = ArrayList<Pair<Long,Float>>()
    private var distance = 0.0
    private var last: TripPoint? = null
    private var movingMs = 0L; private var stoppedMs = 0L
    private var maxMps = 0f
    private var stops = 0; private var stoppedRun = -1L; private var countedStop = false
    private var hardBrakes = 0; private var hardStarts = 0
    private var lastBrakeMs = Long.MIN_VALUE / 2; private var lastStartMs = Long.MIN_VALUE / 2
    private val speeds = ArrayDeque<Pair<Long, Float>>()
    private val route = ArrayList<Pair<Double, Double>>()
    private var routeLast: TripPoint? = null

    fun add(p: TripPoint) {
        val prev = last
        if (prev != null) {
            val dt = p.atMs - prev.atMs
            if (dt in 1..10_000) {
                val v = p.mps ?: 0f
                if (p.mps != null) { if (v >= RoadWatch.MOVING_MPS) movingMs += dt else stoppedMs += dt }
                if (p.accuracyM <= 30f && prev.accuracyM <= 30f) {
                    val d = metres(prev.lat, prev.lon, p.lat, p.lon)
                    // A jump no car makes (GPS settling) is not counted.
                    if (d / (dt / 1000.0) < 70.0 && (v >= 1f || d > 8.0)) distance += d
                }
            }
        }
        if (p.mps==null || (prev!=null && p.atMs-prev.atMs>10000L)) stoppedRun = -1L
        p.mps?.let { v ->
            if (v > maxMps && p.accuracyM <= 30f) maxMps = v
            speeds.addLast(p.atMs to v)
            while (speeds.size > 1 && p.atMs - speeds.first().first > 2_500) speeds.removeFirst()
            val (t0, v0) = speeds.first()
            val span = (p.atMs - t0) / 1000f
            if (span >= 1.5f) {
                val a = (v - v0) / span
                if (a <= -HARD_BRAKE && v0 >= 4f && p.atMs - lastBrakeMs > 8_000) { hardBrakes++; lastBrakeMs = p.atMs; onEvent(RoadEvent(RoadEventKind.HardBrake, p.atMs, p.lat, p.lon, 0f, v0)) }
                if (a >= HARD_START && p.atMs - lastStartMs > 8_000) { hardStarts++; lastStartMs = p.atMs; onEvent(RoadEvent(RoadEventKind.HardStart, p.atMs, p.lat, p.lon, 0f, v)) }
            }
            // A stop: standing still for 3 s after moving.
            if (v < RoadWatch.STOPPED_MPS) {
                if (stoppedRun < 0) { stoppedRun = p.atMs; countedStop = false }
                if (!countedStop && p.atMs - stoppedRun >= 3_000 && maxMps > RoadWatch.MOVING_MPS) { stops++; countedStop = true }
            } else if (v > RoadWatch.MOVING_MPS) stoppedRun = -1
        }
        if (p.accuracyM <= 30f) {
            val rl = routeLast
            if (rl == null || metres(rl.lat, rl.lon, p.lat, p.lon) >= 25.0) { route += p.lat to p.lon; routeLast = p }
        }
        val speed = p.mps
        if (speed!=null && speed.isFinite() && speed>=0f && p.accuracyM<=30f &&
            (trace.isEmpty() || p.atMs-startMs-trace.last().first>=5000L)) {
            trace.add((p.atMs-startMs) to speed)
        }
        last = p
    }

    fun finish(endMs: Long, tooClose: Int, brakeWarnings: Int, redWaits: Int, stopSigns: Int): Trip {
        last?.let { l -> if (route.lastOrNull() != (l.lat to l.lon) && l.accuracyM <= 30f) route += l.lat to l.lon }
        return Trip(startMs, endMs, distance, movingMs, stoppedMs, maxMps, stops, hardBrakes, hardStarts, tooClose, brakeWarnings, redWaits, stopSigns, simplify(route, MAX_ROUTE),trace.toList())
    }

    companion object {
        /** m/s² over two seconds: a firm stop is about 3, an emergency stop 7 or more. */
        const val HARD_BRAKE = 3.5f
        const val HARD_START = 3.0f
        const val MAX_ROUTE = 300
        /** Trips shorter than this are not kept (moving the car in a car park). */
        const val MIN_KEEP_M = 300.0

        fun metres(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val r = 6_371_000.0
            val p1 = Math.toRadians(lat1); val p2 = Math.toRadians(lat2)
            val dp = p2 - p1; val dl = Math.toRadians(lon2 - lon1)
            val a = sin(dp / 2) * sin(dp / 2) + cos(p1) * cos(p2) * sin(dl / 2) * sin(dl / 2)
            return 2 * r * atan2(sqrt(a), sqrt(1 - a))
        }

        /** Keeps at most [n] points, evenly through the route, always keeping the ends. */
        fun simplify(pts: List<Pair<Double, Double>>, n: Int): List<Pair<Double, Double>> =
            if (pts.size <= n) pts else List(n) { i -> pts[(i.toLong() * (pts.size - 1) / (n - 1)).toInt()] }
    }
}

/** Words for trips. */
object TripText {
    fun distance(m: Double, mph: Boolean): String = if (mph) {
        val mi = m / 1609.344; if (mi < 10) "%.1f mi".format(java.util.Locale.US, mi) else "${mi.roundToInt()} mi"
    } else {
        val km = m / 1000.0; if (km < 10) "%.1f km".format(java.util.Locale.US, km) else "${km.roundToInt()} km"
    }

    fun speed(mps: Float, mph: Boolean): String = if (mph) "${(mps * 2.23694f).roundToInt()} mph" else "${(mps * 3.6f).roundToInt()} km/h"

    fun duration(ms: Long): String {
        val m = (ms / 60_000).toInt()
        return if (m < 60) "$m min" else "${m / 60} h ${m % 60} min"
    }

    /** One word for how the drive went, from its smoothness. */
    fun feel(t: Trip): String = when {
        t.smoothness >= 90 -> "Smooth"
        t.smoothness >= 70 -> "Mostly smooth"
        t.smoothness >= 50 -> "A bit jumpy"
        else -> "Rough"
    }

    /** The notable moments, in plain words ("2 hard brakes · waited at 3 red lights"); empty for a calm drive. */
    fun moments(t: Trip): List<String> = buildList {
        fun n(k: Int, one: String, many: String) { if (k > 0) add(if (k == 1) "1 $one" else "$k $many") }
        n(t.hardBrakes, "hard brake", "hard brakes")
        n(t.hardStarts, "hard start", "hard starts")
        n(t.brakeWarnings, "braking warning", "braking warnings")
        n(t.tooClose, "too-close warning", "too-close warnings")
        if (t.redWaits > 0) add(if (t.redWaits == 1) "waited at 1 red light" else "waited at ${t.redWaits} red lights")
        n(t.stopSigns, "stop sign", "stop signs")
        n(t.stops, "stop", "stops")
    }
}
