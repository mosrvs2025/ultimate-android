package app.ultimate.drive

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** What happens when Ultimate notices you have started driving (your car's Bluetooth connected). */
enum class WhenDriving(val label: String, val sub: String) {
    Nothing("Do nothing", "Open Drive mode yourself when you want it"),
    Ask("Ask me", "A notification: Drive mode, or Drive mode with the dash cam"),
    Open("Open Drive mode", "Straight away, if Android lets Ultimate open over other apps; otherwise it asks"),
}

/** When the dash cam records. It never records unless you chose one of the last two. */
enum class DashStart(val label: String, val sub: String) {
    Off("Off", "Only when you tap Record"),
    Ask("Ask each drive", "Drive mode offers it when you start driving"),
    Auto("Start automatically", "Records as soon as you are driving; a notification always shows"),
}

/** Which app the big navigation buttons hand the route to. */
enum class NavApp(val label: String) { Maps("Google Maps"), Waze("Waze"), Any("Ask each time") }

/**
 * Notices driving from what the phone can tell without watching you all day: your car's Bluetooth (the strongest sign: it connects
 * when you get in and drops when you leave), and the speed from GPS while Drive mode or the dash cam is running. Pure, so every rule
 * is tested.
 *
 *  - The car connecting means driving; it disconnecting means not.
 *  - Without the car: going at least [startMps] (about 15 mph) for [startHoldMs] means driving; a gap of more than [gapMs] between
 *    fixes starts the count again, so one wild fix does not count.
 *  - Driving that was noticed from speed ends after [stopHoldMs] under [stopMps] (a long stop, not a traffic light). While the car is
 *    connected, standing still never ends it.
 */
class DriveDetector(
    private val startMps: Float = 6.7f, private val startHoldMs: Long = 20_000, private val stopMps: Float = 1.5f,
    private val stopHoldMs: Long = 300_000, private val gapMs: Long = 15_000,
) {
    enum class Why { Car, Speed }
    data class State(val driving: Boolean, val why: Why? = null, val mps: Float? = null)

    var state = State(false); private set
    private var car = false
    private var fastSince = -1L
    private var slowSince = -1L
    private var lastFix = -1L

    /** The car's Bluetooth connected or dropped. Returns the new state when driving started or stopped. */
    fun onCar(connected: Boolean): State? {
        car = connected
        state = if (connected) state.copy(driving = true, why = Why.Car) else State(false, null, state.mps)
        if (!connected) { fastSince = -1; slowSince = -1 }
        return report()
    }

    /** A GPS fix at [atMs] with speed [mps] (null when the fix had none). Fixes faster than any car are ignored. */
    fun onSpeed(atMs: Long, mps: Float?): State? {
        if (mps == null || mps.isNaN() || mps < 0f || mps > 90f) return null
        if (lastFix >= 0 && atMs - lastFix > gapMs) { fastSince = -1; slowSince = -1 }
        lastFix = atMs
        if (mps >= startMps) { if (fastSince < 0) fastSince = atMs } else fastSince = -1
        if (mps < stopMps) { if (slowSince < 0) slowSince = atMs } else slowSince = -1
        val now = state.copy(mps = mps)
        state = when {
            car -> now
            !now.driving && fastSince >= 0 && atMs - fastSince >= startHoldMs -> now.copy(driving = true, why = Why.Speed)
            now.driving && slowSince >= 0 && atMs - slowSince >= stopHoldMs -> State(false, null, mps)
            else -> now
        }
        return report()
    }

    /**
     * Called when GPS is listened to again after a break: with no car connected and no fix for as long as a stop takes to count,
     * a drive noticed by speed is over (it ended while nothing was watching).
     */
    fun expire(nowMs: Long): State? {
        if (!car && state.driving && lastFix >= 0 && nowMs - lastFix >= stopHoldMs) { state = State(false); fastSince = -1; slowSince = -1 }
        return report()
    }

    private var reported = false
    private fun report(): State? = if (state.driving != reported) { reported = state.driving; state } else null
}

/** A bump or a sudden stop: either keeps the clip that was recording. */
object Impact {
    const val G = 9.81f

    /**
     * A hit, from the phone's acceleration with gravity taken out (m/s²): at least [thresholdG] in two readings in a row, so one
     * spike from the phone rattling in its holder does not count.
     */
    class Bump(private val thresholdG: Float = 2.5f, private val cooldownMs: Long = 10_000) {
        private var over = 0
        private var last = -1L
        fun sample(atMs: Long, x: Float, y: Float, z: Float): Boolean {
            val g = sqrt(x * x + y * y + z * z) / G
            over = if (g >= thresholdG) over + 1 else 0
            if (over >= 2 && (last < 0 || atMs - last >= cooldownMs)) { last = atMs; over = 0; return true }
            return false
        }
    }

    /** A sudden stop from GPS: losing at least [dropMps] (about 25 km/h) within [withinMs]. */
    class SuddenStop(private val dropMps: Float = 7f, private val withinMs: Long = 2_500, private val cooldownMs: Long = 10_000) {
        private val recent = ArrayDeque<Pair<Long, Float>>()
        private var last = -1L
        fun sample(atMs: Long, mps: Float): Boolean {
            recent.addLast(atMs to mps)
            while (recent.isNotEmpty() && atMs - recent.first().first > withinMs) recent.removeFirst()
            val top = recent.maxOf { it.second }
            if (top - mps >= dropMps && (last < 0 || atMs - last >= cooldownMs)) { last = atMs; recent.clear(); return true }
            return false
        }
    }
}

/**
 * The dash cam's loop on the phone: one-minute clips, the oldest overwritten when the loop is full, kept clips left alone. Pure, so
 * what gets deleted is tested; [DashCamService] does the files.
 */
object DashLoop {
    const val CLIP_MS = 60_000L
    /** Room always left free on the phone, whatever the loop's size. */
    const val MIN_FREE = 1_000_000_000L

    data class Clip(val name: String, val startMs: Long, val bytes: Long)

    private val stamp get() = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)

    fun name(startMs: Long): String = "dash_${stamp.format(Date(startMs))}.mp4"

    /** When a clip started, from its name; null for a file that is not one of ours. */
    fun startOf(name: String): Long? = Regex("""dash_(\d{8}_\d{6})\.mp4""").matchEntire(name)?.groupValues?.get(1)?.let { runCatching { stamp.parse(it)?.time }.getOrNull() }

    /**
     * Which clips to delete, oldest first, so the loop fits in [limitBytes] and the phone keeps [MIN_FREE] free. [recording] (the clip
     * being written) is never deleted.
     */
    fun toDelete(clips: List<Clip>, limitBytes: Long, freeBytes: Long, recording: String?): List<Clip> {
        var total = clips.sumOf { it.bytes }
        var free = freeBytes
        val out = mutableListOf<Clip>()
        for (c in clips.sortedBy { it.startMs }) {
            if (total <= limitBytes && free >= MIN_FREE) break
            if (c.name == recording) continue
            out += c; total -= c.bytes; free += c.bytes
        }
        return out
    }

    /** The clips to keep for a moment at [atMs]: the one recording then and, if that moment was early in it, the one before. */
    fun around(clips: List<Clip>, atMs: Long, beforeMs: Long = 30_000): List<Clip> {
        val sorted = clips.sortedBy { it.startMs }
        val i = sorted.indexOfLast { it.startMs <= atMs }
        if (i < 0) return emptyList()
        return if (atMs - sorted[i].startMs < beforeMs && i > 0) listOf(sorted[i - 1], sorted[i]) else listOf(sorted[i])
    }
}

/** The words and numbers Drive mode shows. */
object DriveText {
    fun speed(mps: Float?, mph: Boolean): String = if (mps == null) "–" else (mps * if (mph) 2.23694f else 3.6f).roundToInt().toString()
    fun unit(mph: Boolean) = if (mph) "mph" else "km/h"

    /** The navigation tile's word, short enough for half the screen: "Maps" for Google Maps (or no choice), "Waze" for Waze. */
    fun mapsLabel(label: String, any: Boolean): String = if (any || label.contains("Maps")) "Maps" else label

    /** "4:05" for a clip running that long. */
    fun elapsed(ms: Long): String { val s = (ms / 1000).coerceAtLeast(0); return "%d:%02d".format(s / 60, s % 60) }

    /** "1.4 GB" / "350 MB". */
    fun size(bytes: Long): String = if (bytes >= 1_000_000_000) "%.1f GB".format(bytes / 1e9) else "${bytes / 1_000_000} MB"

    /** What is burned into the video: the time, the speed and where, on one line. */
    fun stamp(atMs: Long, mps: Float?, mph: Boolean, lat: Double?, lon: Double?, bearing: Float? = null): String = stampLines(atMs, mps, mph, lat, lon, bearing).joinToString("  ")

    /** "N", "NE", "E"…: the way you're heading, from GPS's bearing (degrees from north), or null when there is none. */
    fun heading(bearing: Float?): String? {
        if (bearing == null || !bearing.isFinite()) return null
        val i = (((bearing % 360f + 360f) % 360f + 22.5f) / 45f).toInt() % 8
        return listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")[i]
    }

    /** The stamp in two parts (time and speed; where), so a narrow (portrait) video can show it on two lines. */
    fun stampLines(atMs: Long, mps: Float?, mph: Boolean, lat: Double?, lon: Double?, bearing: Float? = null): List<String> {
        val t = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(atMs))
        val v = (if (mps == null) "" else "  ${speed(mps, mph)} ${unit(mph)}") + (heading(bearing)?.let { "  $it" } ?: "")
        val p = if (lat == null || lon == null) null else "%.5f, %.5f".format(Locale.US, lat, lon)
        return listOfNotNull(t + v, p)
    }

    /**
     * The dash cam's video bitrate: what dedicated dash cams use (about 5 Mbit/s at 720p, 9 at 1080p), well under a phone's own
     * camera (12 to 20), which filled the loop at 100 to 300 MB a minute. Road detail stays readable; a minute is about 40 or 70 MB.
     */
    fun dashBitrate(fullHd: Boolean): Int = if (fullHd) 9_000_000 else 5_000_000

    /** Roughly how much a minute of dash cam takes at [bitrate] (picture only), for the settings text. */
    fun mbPerMinute(bitrate: Int): Int = (bitrate.toLong() * 60 / 8 / 1_000_000).toInt()

    /** Whether this country drives in miles (the US, the UK and a few others). */
    fun milesHere(country: String): Boolean = country.uppercase() in setOf("US", "GB", "LR", "MM", "PR", "VI", "GU", "AS", "MP", "UM")
}

/** How a destination becomes a route in the navigation app you chose. */
object DriveNav {
    fun uri(dest: String, app: NavApp): String {
        val q = java.net.URLEncoder.encode(dest.trim(), "UTF-8")
        return when (app) {
            NavApp.Maps -> "google.navigation:q=$q"
            NavApp.Waze -> "https://waze.com/ul?q=$q&navigate=yes"
            NavApp.Any -> "geo:0,0?q=$q"
        }
    }

    fun pkg(app: NavApp): String? = when (app) { NavApp.Maps -> "com.google.android.apps.maps"; NavApp.Waze -> "com.waze"; NavApp.Any -> null }

    /** The places you drove to lately, newest first, without repeats (any case), at most [max]. */
    fun remember(recent: List<String>, dest: String, max: Int = 5): List<String> {
        val d = dest.trim(); if (d.isEmpty()) return recent
        return (listOf(d) + recent.filterNot { it.equals(d, ignoreCase = true) }).take(max)
    }
}

/** Whether a paired Bluetooth device looks like a car (its class says car audio or hands-free), so Drive mode can suggest it. */
object CarGuess {
    const val CAR_AUDIO = 0x0420
    private const val HANDSFREE = 0x0408
    fun looksLikeCar(deviceClass: Int?, name: String?): Boolean {
        if (deviceClass == CAR_AUDIO || deviceClass == HANDSFREE) return true
        val n = name.orEmpty().lowercase()
        return listOf("car", "auto", "sync", "uconnect", "mylink", "bmw", "audi", "toyota", "honda", "ford", "tesla", "kia", "hyundai", "mazda", "nissan", "subaru", "lexus", "chevy", "chevrolet", "volkswagen", "vw ", "mercedes", "volvo", "jeep").any { k -> n.contains(k) }
    }
}

