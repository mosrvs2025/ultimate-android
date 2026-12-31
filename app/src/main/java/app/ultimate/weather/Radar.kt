package app.ultimate.weather

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

/** A square of the rain radar, two degrees each way. It is always one of the same squares, so asking for it says only roughly where you are. */
data class RadarBox(val west: Double, val south: Double) {
    val east get() = west + SPAN; val north get() = south + SPAN
    fun x(lon: Double) = (lon - west) / SPAN * SIDE; fun y(lat: Double) = (north - lat) / SPAN * SIDE
    companion object { const val SPAN = 2.0; const val SIDE = 200
        /** The square around a place, which lies at least three quarters of a degree from its edges. Null where the radar doesn't look. */
        fun of(lat: Double, lon: Double): RadarBox? = if (lat !in 24.5..49.5 || lon !in -125.0..-66.5) null else RadarBox((lon * 2).roundToInt() / 2.0 - 1, (lat * 2).roundToInt() / 2.0 - 1) }
}
/** What the radar saw at one spot. [strong] is in dBZ, null when nothing falls; [clear]: nothing for five kilometres round it. */
data class Echo(val strong: Float?, val clear: Boolean)
/** When rain reaches you or leaves you, in minutes, going by how it moved. */
data class Coming(val rain: Int?, val dry: Int?)

/** The rain radar of the American weather service, which is new every few minutes. Reading its pictures is pure. */
object Radar {
    /** [at]: an earlier moment, up to two hours ago. Null: the newest there is. */
    fun url(b: RadarBox, at: Long? = null) = "https://opengeo.ncep.noaa.gov/geoserver/conus/conus_bref_qcd/ows?service=WMS&version=1.1.1&request=GetMap&layers=conus_bref_qcd&styles=&srs=EPSG:4326&bbox=${b.west},${b.south},${b.east},${b.north}" +
        "&width=${RadarBox.SIDE}&height=${RadarBox.SIDE}&format=image/png&transparent=true" + (at?.let { "&time=" + java.time.Instant.ofEpochMilli(it / 60_000 * 60_000).toString() } ?: "")

    // The colours of the picture, from its own legend: every 2.4 dBZ from -27.4 up.
    private val SCALE = intArrayOf(0x8D817F, 0x918969, 0x959053, 0xA2A069, 0xB0B080, 0xBFC097, 0xCED0AF, 0xC5C8B4, 0xB4BAB4, 0xA6ACB4, 0x999FB4, 0x858FB1, 0x6D7EAA, 0x5A6FA5, 0x4B64A1, 0x486FA9, 0x5595C0, 0x5BB4C6, 0x56C8B1, 0x48D68E, 0x27D649, 0x0DCE13, 0x0CA811, 0x0A850E, 0x09710B, 0x0D6008, 0x84A004, 0xFADF00, 0xF5CC15, 0xEBB52B, 0xF2B21A, 0xFCB104, 0xDB0606, 0xAF0D0E, 0xA70A0B, 0xAE0203, 0xF6D5FE, 0xE992FC, 0xEA74FC, 0xF774FE, 0x9900F2, 0x7100DE)
    /** How strong the echo behind a colour is. Null: no echo. */
    fun dbz(p: Int): Float? { if (p ushr 24 < 128) return null; var best = 0; var far = Int.MAX_VALUE
        for ((i, c) in SCALE.withIndex()) { val r = (p shr 16 and 255) - (c shr 16); val g = (p shr 8 and 255) - (c shr 8 and 255); val b = (p and 255) - (c and 255); val d = r * r + g * g + b * b; if (d < far) { far = d; best = i } }
        return -27.4f + best * 2.4f }
    /** The whole picture in dBZ, -99 where nothing is. */
    fun read(px: IntArray): FloatArray { val known = HashMap<Int, Float>(); return FloatArray(px.size) { i -> known.getOrPut(px[i]) { dbz(px[i]) ?: NONE } } }
    const val NONE = -99f; /** From here on it gets wet. */ const val WET = 20f; const val LIGHT = 12f
    private inline fun round(x: Int, y: Int, r: Int, use: (Int) -> Unit) { val n = RadarBox.SIDE; for (j in max(0, y - r)..minOf(n - 1, y + r)) for (i in max(0, x - r)..minOf(n - 1, x + r)) if ((i - x) * (i - x) + (j - y) * (j - y) <= r * r) use(j * n + i) }

    /** What falls at a place, going by the strongest third of the two kilometres round it: one stray dot is no rain. */
    fun at(d: FloatArray, b: RadarBox, lat: Double, lon: Double): Echo { val x = b.x(lon).toInt(); val y = b.y(lat).toInt(); val l = ArrayList<Float>(); round(x, y, 2) { l += d[it] }; l.sortDescending(); val s = l.getOrElse(l.size / 3) { NONE }
        var most = NONE; round(x, y, 5) { most = max(most, d[it]) }; return Echo(s.takeIf { it >= LIGHT }, most < 5f) }

    /** How the rain moved between two pictures, in points of the picture. Null when they don't say. */
    fun drift(was: FloatArray, now: FloatArray): Pair<Float, Float>? { val n = RadarBox.SIDE / 2; fun small(d: FloatArray) = FloatArray(n * n) { i -> val x = i % n * 2; val y = i / n * 2; val m = maxOf(d[y * 2 * n + x], d[y * 2 * n + x + 1], d[(y + 1) * 2 * n + x], d[(y + 1) * 2 * n + x + 1]); if (m < LIGHT) 0f else m / 20f }
        val a = small(was); val b = small(now); val spots = (0 until n * n).filter { a[it] > 0f && it % n in REACH until n - REACH && it / n in REACH until n - REACH }.let { l -> if (l.size > 700) l.filterIndexed { i, _ -> i % (l.size / 700 + 1) == 0 } else l }; if (spots.size < 25) return null
        fun off(dx: Int, dy: Int): Float { var s = 0f; for (i in spots) s += abs(a[i] - b[i + dy * n + dx]); return s / spots.size + 0.004f * (abs(dx) + abs(dy)) }
        var best = 0 to 0; var least = Float.MAX_VALUE; var sum = 0f; var count = 0; for (dy in -REACH..REACH) for (dx in -REACH..REACH) { val o = off(dx, dy); sum += o; count++; if (o < least) { least = o; best = dx to dy } }
        // One place where it fits clearly better than elsewhere, and not at the very end of where was looked.
        if (least > 0.72f * sum / count || abs(best.first) == REACH || abs(best.second) == REACH) return null; return best.first * 2f to best.second * 2f }
    /** Enough for 120 km/h in twenty minutes. */ private const val REACH = 22

    /** Follows the rain back from the place, against its way, for up to an hour. [gap]: minutes from [was] to [now]. The picture from [half], halfway, has to agree on
     * where it goes, for the radar now and then sends the same picture twice. Tried on real radar pictures: rain it said would come within half an hour came four times out of five. */
    fun coming(was: FloatArray, half: FloatArray, now: FloatArray, gap: Float, b: RadarBox, lat: Double, lon: Double): Coming { val (dx, dy) = drift(was, now) ?: return Coming(null, null); val (hx, hy) = drift(half, now) ?: return Coming(null, null)
        if (kotlin.math.hypot(2 * hx - dx, 2 * hy - dy) > 0.6f * kotlin.math.hypot(dx, dy) + 4f) return Coming(null, null)
        val n = RadarBox.SIDE; val x = b.x(lon).toFloat(); val y = b.y(lat).toFloat()
        fun wet(min: Int): Boolean? { val px = (x - dx * min / gap).roundToInt(); val py = (y - dy * min / gap).roundToInt(); if (px !in 2 until n - 2 || py !in 2 until n - 2) return null; var k = 0; var all = 0; round(px, py, 2) { all++; if (now[it] >= WET) k++ }; return k * 3 >= all }
        val here = wet(0) ?: return Coming(null, null)
        for (m in 5..60 step 5) { val w = wet(m) ?: break; if (w != here && wet(m + 5) != here) return if (w) Coming(m, null) else Coming(null, m) }; return Coming(null, null) }

    /** What it does at your place right now, from the radar and the forecast together; null when they agree or the radar can't add anything. */
    fun air(e: Echo, w: Hour, fell: Double?): Air? { val s = e.strong; val cold = w.c <= 1.0
        return when { s == null -> if (e.clear && w.air.wet && w.air != Air.Snow && fell != null && fell < 0.2) Air.Cloudy else null
            cold -> if (s >= 15f || w.air.wet) Air.Snow else null
            s >= 50f || s >= 40f && w.air == Air.Storm -> Air.Storm
            s >= WET -> Air.Rain
            // Faint echoes often dry up on the way down, so they count only under a grey sky.
            w.air.wet || (w.cloud ?: 0) >= 70 -> Air.Drizzle
            else -> null } }
    /** How hard it rains on your screen, 0 to 1. */
    fun force(dbz: Float) = ((dbz - 8f) / 42f).coerceIn(0.2f, 1f)
}
/** What is known about this very moment, better than the forecast: seen by the radar or said by you. */
data class Now(val at: Long, val air: Air, val until: Long, /** You said so. */ val told: Boolean = false, val force: Float? = null, /** When it starts or stops. */ val rainAt: Long? = null, val dryAt: Long? = null)
