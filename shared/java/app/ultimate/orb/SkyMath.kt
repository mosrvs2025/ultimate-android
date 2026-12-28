package app.ultimate.orb

import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/** Where on Earth. */
data class Spot2(val lat: Double, val lon: Double)

/**
 * Where the sun and the moon stand, worked out on the device from the time and the place: within about a degree, so sunrise is right to a few
 * minutes. Pure. Without a place it takes the middle latitudes and your time zone, which is about right.
 */
object SkyMath {
    private const val R = PI / 180
    private fun days(ms: Long) = ms / 86_400_000.0 - 10_957.5
    private fun turn(deg: Double) = ((deg % 360) + 540) % 360 - 180

    /** How high above the horizon and how far past due south it is, both in degrees: before noon that is negative. [set]: the angle at which it goes down. */
    data class Seat(val high: Double, val past: Double, val set: Double) {
        val up get() = high > -0.8
        /** Across the sky: 0 as it rises, 1 as it sets. */ val across get() = (0.5 + past / (2 * set.coerceAtLeast(20.0))).toFloat()
    }
    private fun seat(ms: Long, at: Spot2, ra: Double, dec: Double): Seat {
        val h = turn(280.16 + 360.9856235 * days(ms) + at.lon - ra); val f = at.lat.coerceIn(-89.0, 89.0) * R
        return Seat(asin((sin(f) * sin(dec * R) + cos(f) * cos(dec * R) * cos(h * R)).coerceIn(-1.0, 1.0)) / R, h, acos((-tan(f) * tan(dec * R)).coerceIn(-1.0, 1.0)) / R)
    }
    private fun sunLong(d: Double): Double { val g = (357.529 + 0.98560028 * d) * R; return 280.459 + 0.98564736 * d + 1.915 * sin(g) + 0.020 * sin(2 * g) }
    fun sun(ms: Long, at: Spot2): Seat { val l = sunLong(days(ms)) * R; val e = 23.439 * R; return seat(ms, at, atan2(cos(e) * sin(l), cos(l)) / R, asin(sin(e) * sin(l)) / R) }
    private fun moonLong(d: Double) = 218.316 + 13.176396 * d + 6.289 * sin((134.963 + 13.064993 * d) * R)
    fun moon(ms: Long, at: Spot2): Seat { val d = days(ms); val l = moonLong(d) * R; val b = 5.128 * sin((93.272 + 13.229350 * d) * R) * R; val e = 23.439 * R
        return seat(ms, at, atan2(sin(l) * cos(e) - tan(b) * sin(e), cos(l)) / R, asin(sin(b) * cos(e) + cos(b) * sin(e) * sin(l)) / R) }
    /** 0 new, 0.25 growing half, 0.5 full, 0.75 shrinking half. */
    fun phase(ms: Long): Float { val d = days(ms); return ((((moonLong(d) - sunLong(d)) % 360 + 360) % 360) / 360).toFloat() }
    fun phaseName(p: Float) = when { p < 0.03f || p > 0.97f -> "New moon"; p < 0.22f -> "Growing crescent"; p < 0.28f -> "Half moon, growing"; p < 0.47f -> "Nearly full, growing"; p < 0.53f -> "Full moon"; p < 0.72f -> "Past full"; p < 0.78f -> "Half moon, shrinking"; else -> "Shrinking crescent" }

    /** Sunrise and sunset on the day of [ms]; a null is a day without one. */
    fun day(ms: Long, at: Spot2, zone: ZoneId): Pair<Long?, Long?> {
        val from = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
        fun h(t: Long) = sun(t, at).high + 0.833
        var rise: Long? = null; var set: Long? = null
        for (k in 0 until 96) { val a = from + k * 900_000L; val b = a + 900_000L; val x = h(a); val y = h(b); if (x < 0 == y < 0) continue
            var lo = a; var hi = b; repeat(10) { val m = (lo + hi) / 2; if (h(m) < 0 == x < 0) lo = m else hi = m }; if (x < 0) rise = rise ?: hi else set = hi }
        return rise to set
    }
    /** A place that fits a time zone, when the real one isn't known. */
    fun guess(z: ZonedDateTime) = Spot2(37.0, (z.offset.totalSeconds - z.zone.rules.getDaylightSavings(z.toInstant()).seconds) / 240.0)
    fun heaven(ms: Long, at: Spot2): Heaven { val high = sun(ms, at).high.toFloat(); return Heaven(((high + 5f) / 9f).coerceIn(0f, 1f), (1f - abs(high - 0.5f) / 10f).coerceIn(0f, 1f), phase(ms)) }
}
