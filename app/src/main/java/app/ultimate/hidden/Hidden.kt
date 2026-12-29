package app.ultimate.hidden

import app.ultimate.orb.SkyMath
import app.ultimate.orb.Spot2
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import org.json.JSONArray
import org.json.JSONObject

/**
 * One line of light. [points] are x, y, z in metres, seen from the middle of the photographed spot: x to the picture's right, y straight out of
 * the wall towards you, z down the picture. That is how ARCore gives a picture it recognises, so the art needs no other way to find its place.
 */
class Stroke(val color: Int, val width: Float, val points: FloatArray) { val size get() = points.size / 3 }

/** Words lying on the wall, [tall] metres high, their middle at [x], [z]. */
data class Words(val text: String, val color: Int, val x: Float, val z: Float, val tall: Float)

/** When a piece shows itself. */
enum class Shows(val label: String) { Always("Any time"), Dark("Only after dark") }

/** Something left at a spot. [spotWidth] is how wide the photographed part of the wall is, as measured when it was left. */
data class Piece(
    val id: String, val title: String, val by: String, val lat: Double, val lon: Double, val within: Int, val madeAt: Long,
    val spotWidth: Float, val shows: Shows = Shows.Always, val strokes: List<Stroke> = emptyList(), val words: List<Words> = emptyList(),
    val mine: Boolean = true, val foundAt: Long? = null,
)

object HiddenMath {
    /** Metres between two places on the ground. */
    fun metres(aLat: Double, aLon: Double, bLat: Double, bLon: Double): Double {
        val r = PI / 180; val a = sin((bLat - aLat) * r / 2).pow(2) + cos(aLat * r) * cos(bLat * r) * sin((bLon - aLon) * r / 2).pow(2)
        return 2 * 6_371_000.0 * asin(sqrt(a.coerceIn(0.0, 1.0)))
    }
    /** Degrees from north, clockwise, from the first place to the second. */
    fun bearing(aLat: Double, aLon: Double, bLat: Double, bLon: Double): Double {
        val r = PI / 180; val d = (bLon - aLon) * r
        return (atan2(sin(d) * cos(bLat * r), cos(aLat * r) * sin(bLat * r) - sin(aLat * r) * cos(bLat * r) * cos(d)) / r + 360) % 360
    }
    fun compass(deg: Double) = listOf("north", "northeast", "east", "southeast", "south", "southwest", "west", "northwest")[(((deg % 360 + 360) % 360 + 22.5) / 45).toInt() % 8]

    /** GPS can't tell closer than this, so from here on the picture of the spot takes over. */
    fun close(p: Piece, away: Double, within: Int) = away <= maxOf(25, p.within.coerceAtMost(60)) + within.coerceAtMost(60)
    fun far(m: Double) = if (m < 1000) "${(m / 10).toInt().coerceAtLeast(1) * 10} m" else "%.1f km".format(java.util.Locale.US, m / 1000)

    fun open(p: Piece, now: Long) = p.shows == Shows.Always || SkyMath.sun(now, Spot2(p.lat, p.lon)).high < -4

    /** Where a line of sight from [eye] along [look] meets the wall (y = 0), or null when it runs away from it or meets it far off. */
    fun onWall(eye: FloatArray, look: FloatArray, lift: Float = 0.01f): FloatArray? {
        if (abs(look[1]) < 0.05f) return null
        val t = (lift - eye[1]) / look[1]; if (t <= 0.05f || t > 8f) return null
        return floatArrayOf(eye[0] + look[0] * t, lift, eye[2] + look[2] * t)
    }
    fun ahead(eye: FloatArray, look: FloatArray, by: Float) = FloatArray(3) { eye[it] + look[it] * by }

    /** Adds a point when the hand moved enough, eased a little so a shaky hand draws a smooth line. */
    fun add(points: MutableList<Float>, p: FloatArray): Boolean {
        val n = points.size; if (n == 0) { p.forEach(points::add); return true }
        val e = FloatArray(3) { points[n - 3 + it] + (p[it] - points[n - 3 + it]) * 0.6f }
        val d = sqrt((0..2).sumOf { ((e[it] - points[n - 3 + it]) * (e[it] - points[n - 3 + it])).toDouble() })
        if (d < 0.006 || n >= MOST_POINTS * 3) return false
        e.forEach(points::add); return true
    }

    /**
     * A ribbon that always faces you: each point twice (left and right edge), 8 numbers each: place, direction, side (-1 or 1), and how far
     * along the whole piece it is (0..1), so the art can draw itself.
     */
    fun ribbon(s: Stroke, from: Float, to: Float): FloatArray {
        val n = s.size; if (n < 2) return FloatArray(0); val out = FloatArray(n * 16); var o = 0
        for (i in 0 until n) { val a = (i - 1).coerceAtLeast(0) * 3; val b = (i + 1).coerceAtMost(n - 1) * 3
            for (side in intArrayOf(-1, 1)) {
                for (k in 0..2) out[o++] = s.points[i * 3 + k]
                for (k in 0..2) out[o++] = s.points[b + k] - s.points[a + k]
                out[o++] = side.toFloat(); out[o++] = from + (to - from) * i / (n - 1)
            } }
        return out
    }
    const val MOST_POINTS = 1_500
}

/** A piece as one small file: what was drawn, and the picture of the spot it belongs to. Everything in a file from someone else is checked. */
object HiddenFile {
    const val EXT = "hidden"; private const val TEXT = "piece.json"; private const val SPOT = "spot.jpg"
    private const val MOST_TEXT = 6_000_000; private const val MOST_SPOT = 3_000_000; const val MOST_STROKES = 400; private const val MOST_ALL = 120_000

    fun json(p: Piece): JSONObject = JSONObject().put("v", 1).put("id", p.id).put("title", p.title).put("by", p.by).put("lat", p.lat).put("lon", p.lon).put("within", p.within)
        .put("made", p.madeAt).put("wide", p.spotWidth.toDouble()).put("shows", p.shows.name)
        .put("lines", JSONArray(p.strokes.map { s -> JSONObject().put("c", s.color).put("w", s.width.toDouble()).put("p", JSONArray(s.points.map { Math.round(it * 1000) })) }))
        .put("words", JSONArray(p.words.map { JSONObject().put("t", it.text).put("c", it.color).put("x", it.x.toDouble()).put("z", it.z.toDouble()).put("h", it.tall.toDouble()) }))

    /** Null when it isn't a piece, or when anything in it is out of bounds. */
    fun piece(o: JSONObject): Piece? = runCatching {
        require(o.getInt("v") == 1); val id = o.getString("id"); require(Regex("[a-z0-9-]{4,40}").matches(id))
        val lat = o.getDouble("lat"); val lon = o.getDouble("lon"); require(abs(lat) <= 90 && abs(lon) <= 180)
        val wide = o.getDouble("wide").toFloat(); require(wide in 0.05f..20f)
        fun near(v: Float) = v.also { require(it.isFinite() && abs(it) <= 50f) }
        var all = 0; val lines = o.getJSONArray("lines"); require(lines.length() <= MOST_STROKES)
        val strokes = List(lines.length()) { i -> val l = lines.getJSONObject(i); val a = l.getJSONArray("p"); all += a.length(); require(a.length() % 3 == 0 && a.length() <= HiddenMath.MOST_POINTS * 3 && all <= MOST_ALL)
            Stroke(l.getInt("c"), l.getDouble("w").toFloat().also { require(it in 0.001f..0.5f) }, FloatArray(a.length()) { near(a.getInt(it) / 1000f) }) }
        val w = o.getJSONArray("words"); require(w.length() <= 40)
        val words = List(w.length()) { i -> val x = w.getJSONObject(i); Words(x.getString("t").take(80), x.getInt("c"), near(x.getDouble("x").toFloat()), near(x.getDouble("z").toFloat()), x.getDouble("h").toFloat().also { require(it in 0.01f..5f) }) }
        Piece(id, o.getString("title").take(60), o.getString("by").take(40), lat, lon, o.getInt("within").coerceIn(1, 5_000), o.getLong("made"), wide,
            Shows.entries.firstOrNull { it.name == o.getString("shows") } ?: Shows.Always, strokes, words, mine = false)
    }.getOrNull()

    fun write(p: Piece, spot: ByteArray, out: OutputStream) = ZipOutputStream(out).use { z ->
        z.putNextEntry(ZipEntry(TEXT)); z.write(json(p).toString().toByteArray()); z.closeEntry(); z.putNextEntry(ZipEntry(SPOT)); z.write(spot); z.closeEntry() }

    fun read(input: InputStream): Pair<Piece, ByteArray>? = runCatching {
        var p: Piece? = null; var spot: ByteArray? = null
        ZipInputStream(input).use { z -> var seen = 0
            while (seen++ < 8) { val e = z.nextEntry ?: break
                when (e.name) { TEXT -> p = piece(JSONObject(String(some(z, MOST_TEXT)))); SPOT -> spot = some(z, MOST_SPOT) } } }
        p!! to spot!!.also { require(it.size > 100) }
    }.getOrNull()
    private fun some(i: InputStream, most: Int): ByteArray { val o = ByteArrayOutputStream(); val b = ByteArray(8192)
        while (true) { val n = i.read(b); if (n < 0) return o.toByteArray(); require(o.size() + n <= most); o.write(b, 0, n) } }
}
