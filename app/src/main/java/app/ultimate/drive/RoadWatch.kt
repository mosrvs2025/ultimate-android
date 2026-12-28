package app.ultimate.drive

import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.roundToInt
import kotlin.math.tan

/*
 * Road watch: what the dash cam's picture says about the road ahead, worked out on the phone from an object detector's boxes.
 * Nothing here leaves the phone. It is a helper, not a safety system: a phone camera sees less than a driver, and the distances
 * are estimates from the size of a box.
 *
 * Ideas taken from openpilot (MIT License, Copyright (c) 2018 Comma.ai, Inc.): the "lead" is the vehicle in your own path,
 * the following gap is judged in seconds rather than metres, a forward-collision warning comes from the time left at the
 * current closing speed, and a stopped driver is told when the car in front has moved off.
 */

/** What road watch looks for, by the detector's label, with a typical width (metres) used to judge distance. */
enum class RoadKind(val label: String, val widthM: Float, val vehicle: Boolean, val word: String) {
    Car("car", 1.8f, true, "Car"),
    Truck("truck", 2.5f, true, "Truck"),
    Bus("bus", 2.55f, true, "Bus"),
    Motorbike("motorcycle", 0.8f, true, "Motorbike"),
    Bike("bicycle", 0.6f, true, "Bike"),
    Person("person", 0.5f, false, "Person"),
    /** Signals: not things you follow, read separately (see Trips.kt). */
    TrafficLight("traffic light", 0.3f, false, "Traffic light"),
    StopSign("stop sign", 0.75f, false, "Stop sign");

    companion object { fun of(label: String?): RoadKind? = entries.firstOrNull { it.label.equals(label, ignoreCase = true) } }
}

/** One thing in a frame. The box is in fractions (0..1) of the upright picture: left, top, right, bottom. */
data class Seen(val kind: RoadKind, val left: Float, val top: Float, val right: Float, val bottom: Float, val score: Float) {
    val width get() = right - left
    val centerX get() = (left + right) / 2f
}

object RoadGeometry {
    /** Field of view across the long side of the picture when the phone doesn't report its lens: a typical main camera. */
    const val DEFAULT_FOV_DEG = 70.0

    /**
     * The lens's focal length in pixels, for a picture [longSidePx] long. From the lens and sensor sizes when the phone gives
     * them (millimetres), otherwise from [DEFAULT_FOV_DEG].
     */
    fun focalPx(longSidePx: Int, focalMm: Float?, sensorLongMm: Float?): Float =
        if (focalMm != null && sensorLongMm != null && focalMm > 0f && sensorLongMm > 0f) focalMm / sensorLongMm * longSidePx
        else (longSidePx / 2.0 / tan(Math.toRadians(DEFAULT_FOV_DEG / 2))).toFloat()

    /** Field of view across the long side, in degrees, for a focal length in pixels: shown in settings so the guess can be checked. */
    fun fovDeg(longSidePx: Int, focalPx: Float): Double = Math.toDegrees(2 * atan(longSidePx / 2.0 / focalPx))

    /** How far away something is, from how wide its box is: its usual width times the focal length over its width in pixels. */
    fun distanceM(s: Seen, uprightWidthPx: Int, focalPx: Float): Float {
        val px = s.width * uprightWidthPx
        return if (px < 1f) Float.POSITIVE_INFINITY else focalPx * s.kind.widthM / px
    }

    /**
     * In your path: centred within your lane, taken as the middle of the picture (the phone faces the way the car goes) give or
     * take half a lane (1.75 m) at the vehicle's own distance, which its box width gives, plus a little for an off-centre mount.
     */
    fun inPath(s: Seen): Boolean = abs(s.centerX - 0.5f) < 0.03f + 0.9f * s.width * LANE_HALF_M / s.kind.widthM

    const val LANE_HALF_M = 1.75f
}

enum class RoadAlert(val say: String, val text: String) {
    TooClose("Too close", "Too close to the car ahead"),
    Brake("Brake", "Braking hard ahead?"),
    TrafficMoved("Traffic is moving", "The car ahead has moved off"),
    LightGreen("Light's green", "The light has turned green"),
    Wake("Wake up! Eyes open!", "Your eyes were shut"),
    Tired("You look tired. Please stop for a break soon.", "You look tired. Time for a break"),
}

/** The vehicle ahead of you. [gapS] is how many seconds behind it you are; [ttcS] the seconds left at the closing speed. */
data class Lead(val kind: RoadKind, val distanceM: Float, val gapS: Float?, val closingMps: Float?, val ttcS: Float?, val box: Seen)

/** One frame's reading: the lead, what else is in view, and a warning when one starts on this frame. */
data class RoadView(
    val atMs: Long,
    val lead: Lead?,
    val vehicles: Int,
    val people: Int,
    val bikes: Int,
    val alert: RoadAlert?,
    val seen: List<Seen>,
)

/**
 * Turns frames of boxes into a lead, a following gap and warnings. Feed it a few frames a second with your speed (from GPS,
 * metres per second, or null when there is none). Every warning needs your speed, so a parked phone never warns.
 */
class RoadWatch(
    private val tooCloseGapS: Float = 1.0f,
    private val warnTooClose: Boolean = true,
    private val warnBrake: Boolean = true,
    private val warnMoved: Boolean = true,
    /** Where your own car's bonnet and dashboard start, as a fraction down the picture: nothing whose top is below this is a vehicle ahead. */
    private val hoodLine: Float = RoadFilter.DEFAULT_HOOD_LINE,
) {
    private val filter = RoadFilter(hoodLine)
    private var confirmFrames = 0
    private var lastPick: Seen? = null
    private val history = ArrayDeque<Pair<Long, Float>>()
    private var leadKind: RoadKind? = null
    private var smoothed = 0f
    private var lastLeadMs = -1L

    private var closeSince = -1L
    private var lastTooClose = Long.MIN_VALUE / 2
    private var brakeFrames = 0
    private var lastBrake = Long.MIN_VALUE / 2
    private var stoppedSince = -1L
    private var stopAnchor = Float.NaN
    private var movedTold = false

    /**
     * One frame. [dark] (a night picture) asks for surer boxes and more frames before a vehicle counts, because headlights,
     * tail lights and windscreen glare look like cars to the detector at night.
     */
    fun feed(atMs: Long, ownMps: Float?, raw: List<Seen>, uprightWidthPx: Int, focalPx: Float, dark: Boolean = false,
        /** Whether a box, that many metres away, is in your lane. */ mine: (Seen, Float) -> Boolean = { s, _ -> RoadGeometry.inPath(s) }): RoadView {
        // Your own bonnet, dashboard and mount (and anything stuck in the same place while you drive) are dropped first.
        val seen = filter.keep(atMs, ownMps, raw)
        val minScore = if (dark) NIGHT_MIN_SCORE else DAY_MIN_SCORE
        val candidates = seen.filter { it.kind.vehicle && it.score >= minScore && mine(it, RoadGeometry.distanceM(it, uprightWidthPx, focalPx)) &&
            // Closer than a few metres at road speed is a box on your own car or glare, not a car you are following.
            !(ownMps != null && ownMps >= 5f && RoadGeometry.distanceM(it, uprightWidthPx, focalPx) < MIN_LEAD_M_MOVING) }
        val pick = candidates.minByOrNull { RoadGeometry.distanceM(it, uprightWidthPx, focalPx) }
        // A vehicle counts as the lead only once it has been seen in the same place on a few frames in a row.
        val same = pick != null && lastPick?.let { it.kind == pick.kind && RoadFilter.iou(it, pick) > 0.3f } == true
        confirmFrames = if (pick == null) 0 else if (same) confirmFrames + 1 else 1
        lastPick = pick
        val confirmed = pick?.takeIf { confirmFrames >= (if (dark) NIGHT_CONFIRM else DAY_CONFIRM) }
        val lead = confirmed?.let { trackLead(atMs, it, RoadGeometry.distanceM(it, uprightWidthPx, focalPx), ownMps) } ?: run {
            if (lastLeadMs >= 0 && atMs - lastLeadMs > LOST_MS) { history.clear(); leadKind = null; lastLeadMs = -1 }
            null
        }
        val alert = decide(atMs, ownMps, lead)
        return RoadView(
            atMs, lead,
            vehicles = seen.count { it.kind == RoadKind.Car || it.kind == RoadKind.Truck || it.kind == RoadKind.Bus },
            people = seen.count { it.kind == RoadKind.Person },
            bikes = seen.count { it.kind == RoadKind.Bike || it.kind == RoadKind.Motorbike },
            alert = alert, seen = seen,
        )
    }

    private fun trackLead(atMs: Long, box: Seen, raw: Float, ownMps: Float?): Lead {
        // A different vehicle (or a jump in distance no car makes in a moment) starts the history again.
        val fresh = leadKind != box.kind || lastLeadMs < 0 || atMs - lastLeadMs > LOST_MS || abs(raw - smoothed) > maxOf(4f, smoothed * 0.4f)
        if (fresh) { history.clear(); smoothed = raw } else smoothed += (raw - smoothed) * 0.5f
        leadKind = box.kind; lastLeadMs = atMs
        history.addLast(atMs to smoothed)
        while (history.isNotEmpty() && atMs - history.first().first > WINDOW_MS) history.removeFirst()
        val closing = closingSpeed()
        val gap = ownMps?.takeIf { it >= 2f }?.let { smoothed / it }
        val ttc = closing?.takeIf { it > 0.5f }?.let { smoothed / it }
        return Lead(box.kind, smoothed, gap, closing, ttc, box)
    }

    /** How fast the gap is shrinking (m/s, positive when closing in): the slope of distance over the last moments. */
    private fun closingSpeed(): Float? {
        if (history.size < 3) return null
        val t0 = history.first().first
        val span = history.last().first - t0
        if (span < 600) return null
        val n = history.size
        val mt = history.sumOf { (it.first - t0) / 1000.0 } / n
        val md = history.sumOf { it.second.toDouble() } / n
        var num = 0.0; var den = 0.0
        history.forEach { (t, d) -> val x = (t - t0) / 1000.0 - mt; num += x * (d - md); den += x * x }
        return if (den <= 0.0) null else (-num / den).toFloat()
    }

    private fun decide(atMs: Long, ownMps: Float?, lead: Lead?): RoadAlert? {
        if (ownMps == null) { closeSince = -1; brakeFrames = 0; stoppedSince = -1; return null }

        // Traffic moved: you have been stopped behind a car for a few seconds, and it has pulled away while you are still stopped.
        if (ownMps < STOPPED_MPS) {
            if (stoppedSince < 0) { stoppedSince = atMs; stopAnchor = Float.NaN; movedTold = false }
            if (lead != null && lead.distanceM <= 12f && atMs - stoppedSince >= 3_000) stopAnchor = if (stopAnchor.isNaN()) lead.distanceM else minOf(stopAnchor, lead.distanceM)
            if (warnMoved && !movedTold && !stopAnchor.isNaN() && lead != null && lead.distanceM >= stopAnchor + 3f) { movedTold = true; return RoadAlert.TrafficMoved }
        } else if (ownMps > MOVING_MPS) { stoppedSince = -1; stopAnchor = Float.NaN }

        // Brake: closing in fast with little time left, on two frames in a row (one odd box is not enough).
        val urgent = lead != null && ownMps >= 5f && lead.distanceM < 40f && (lead.closingMps ?: 0f) >= 2.5f && (lead.ttcS ?: Float.MAX_VALUE) < 2.0f
        brakeFrames = if (urgent) brakeFrames + 1 else 0
        if (warnBrake && brakeFrames >= 2 && atMs - lastBrake > 10_000) { lastBrake = atMs; brakeFrames = 0; return RoadAlert.Brake }

        // Too close: under the gap (a second by default) at road speed, for three seconds.
        val close = lead?.gapS != null && ownMps >= 8f && lead.gapS < tooCloseGapS
        if (!close) closeSince = -1 else if (closeSince < 0) closeSince = atMs
        if (warnTooClose && close && atMs - closeSince >= 3_000 && atMs - lastTooClose > 30_000) { lastTooClose = atMs; return RoadAlert.TooClose }
        return null
    }

    companion object {
        const val LOST_MS = 1_000L
        const val WINDOW_MS = 1_500L
        const val STOPPED_MPS = 0.5f
        const val MOVING_MPS = 2f
        const val DAY_MIN_SCORE = 0.5f
        const val NIGHT_MIN_SCORE = 0.6f
        const val DAY_CONFIRM = 3
        const val NIGHT_CONFIRM = 4
        const val MIN_LEAD_M_MOVING = 3.5f
    }
}

/**
 * What road watch must not mistake for a car ahead: your own bonnet, dashboard and phone mount, which sit at the bottom of the
 * picture and never move while you drive. Two rules: nothing whose top is below the bonnet line, and nothing that touches the
 * bottom of the picture and stays in exactly the same place for a couple of seconds while you are moving (a real car that close
 * moves on the picture; your bonnet doesn't). Places learned that way are ignored for the rest of the drive.
 */
class RoadFilter(private val hoodLine: Float = DEFAULT_HOOD_LINE) {
    private data class Anchor(val box: Seen, val sinceMs: Long, var lastMs: Long)
    private val anchors = mutableListOf<Anchor>()
    private val ego = mutableListOf<Seen>()

    /** Places learned as part of your own car this drive. */
    val learned: List<Seen> get() = ego.toList()

    fun keep(atMs: Long, ownMps: Float?, seen: List<Seen>): List<Seen> {
        val moving = ownMps != null && ownMps >= MOVING_MPS
        anchors.removeAll { atMs - it.lastMs > ANCHOR_GAP_MS }
        return seen.filter { s ->
            if (s.top >= hoodLine) return@filter false
            if (ego.any { iou(it, s) > EGO_IOU }) return@filter false
            // Most of the picture wide and down at its bottom edge while you drive: that would be a car touching yours. It is your own bonnet or the road itself.
            if (moving && s.width >= OWN_WIDE && s.bottom >= OWN_LOW) return@filter false
            if (s.bottom >= BOTTOM_EDGE && moving) {
                val a = anchors.firstOrNull { iou(it.box, s) > STILL_IOU }
                if (a == null) anchors += Anchor(s, atMs, atMs)
                else {
                    a.lastMs = atMs
                    if (atMs - a.sinceMs >= STILL_MS) { if (ego.size < 4) ego += a.box; anchors.remove(a); return@filter false }
                }
            }
            true
        }
    }

    companion object {
        /** About the bottom third: where a dashboard-mounted phone sees its own car. A car ahead's roof is always above it. */
        const val DEFAULT_HOOD_LINE = 0.68f
        const val BOTTOM_EDGE = 0.93f
        const val OWN_WIDE = 0.55f; const val OWN_LOW = 0.88f
        const val MOVING_MPS = 3f
        const val STILL_IOU = 0.85f
        const val EGO_IOU = 0.6f
        const val STILL_MS = 2_000L
        const val ANCHOR_GAP_MS = 800L

        /** How much two boxes overlap: the shared area over the area either covers (1 is the same box). */
        fun iou(a: Seen, b: Seen): Float {
            val w = minOf(a.right, b.right) - maxOf(a.left, b.left); val h = minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)
            if (w <= 0f || h <= 0f) return 0f
            val i = w * h
            val u = a.width * (a.bottom - a.top) + b.width * (b.bottom - b.top) - i
            return if (u <= 0f) 0f else i / u
        }
    }
}

/** Whether a picture is a night one, from its average brightness on a coarse grid (cheap enough for every frame). */
object RoadLight {
    const val DARK_LUMA = 60

    fun isDark(lumas: IntArray): Boolean = lumas.isNotEmpty() && lumas.average() < DARK_LUMA

    fun luma(argb: Int): Int = (((argb shr 16) and 0xff) * 299 + ((argb shr 8) and 0xff) * 587 + (argb and 0xff) * 114) / 1000
}

object RoadText {
    fun distance(m: Float, mph: Boolean): String =
        if (!m.isFinite()) "–" else if (mph) "${(m * 3.28084f).roundToInt()} ft" else "${m.roundToInt()} m"

    /** "Car ahead · 18 m · 1.2 s behind". */
    fun lead(l: Lead, mph: Boolean): String = buildString {
        append("${l.kind.word} ahead · ${distance(l.distanceM, mph)}")
        l.gapS?.let { append(" · %.1f s behind".format(java.util.Locale.US, it)) }
    }

    fun counts(v: RoadView): String = listOf(
        v.vehicles to ("vehicle" to "vehicles"), v.people to ("person" to "people"), v.bikes to ("bike" to "bikes"),
    ).joinToString(" · ") { (n, w) -> "$n ${if (n == 1) w.first else w.second}" }
}
