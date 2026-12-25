package app.ultimate.keeps

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/**
 * A moment you asked to keep. Everything in it was true then; a null is something the phone didn't know, and it is never filled in with a guess.
 * [levels] is how loud its sound was, 0 to 100, ten times a second.
 */
data class Keepsake(
    val at: Long, val note: String = "", val place: String = "", val lat: Double? = null, val lon: Double? = null,
    val bpm: Int? = null, val song: String? = null, val moving: String? = null, val job: String? = null, val levels: List<Int> = emptyList(),
) {
    val hasSound get() = levels.isNotEmpty()
    fun json(): JSONObject = JSONObject().put("at", at).put("note", note).put("place", place).apply {
        lat?.let { put("lat", it) }; lon?.let { put("lon", it) }; bpm?.let { put("bpm", it) }; song?.let { put("song", it) }; moving?.let { put("moving", it) }; job?.let { put("job", it) }
        if (levels.isNotEmpty()) put("levels", JSONArray(levels))
    }
    companion object {
        private fun JSONObject.text(k: String) = if (has(k)) getString(k) else null
        fun of(o: JSONObject) = Keepsake(o.getLong("at"), o.optString("note"), o.optString("place"), if (o.has("lat")) o.getDouble("lat") else null, if (o.has("lon")) o.getDouble("lon") else null,
            if (o.has("bpm")) o.getInt("bpm") else null, o.text("song"), o.text("moving"), o.text("job"), o.optJSONArray("levels")?.let { a -> List(a.length()) { a.getInt(it) } }.orEmpty())
    }
}

/** Where the sun and moon really were. Good to about half a degree for the sun and a few hours for the moon. */
object SkyMath {
    private const val RAD = PI / 180
    /** How high the sun stood, in degrees; below 0 it was under the horizon. */
    fun sun(at: Long, lat: Double, lon: Double): Double {
        val d = at / 86_400_000.0 + 2440587.5 - 2451545.0
        val g = (357.529 + 0.98560028 * d) * RAD; val q = 280.459 + 0.98564736 * d
        val l = (q + 1.915 * sin(g) + 0.020 * sin(2 * g)) * RAD; val e = (23.439 - 0.00000036 * d) * RAD
        val ra = atan2(cos(e) * sin(l), cos(l)); val dec = asin(sin(e) * sin(l))
        val turn = ((18.697374558 + 24.06570982441908 * d) * 15 + lon) * RAD - ra
        return asin(sin(lat * RAD) * sin(dec) + cos(lat * RAD) * cos(dec) * cos(turn)) / RAD
    }
    /** With no place known, only the hour is: high at one in the afternoon, on the horizon around seven. */
    fun byClock(at: Long, zone: ZoneId): Double { val t = Instant.ofEpochMilli(at).atZone(zone).toLocalTime().toSecondOfDay() / 3600.0; return 48 * cos((t - 13) / 24 * 2 * PI) }
    fun height(k: Keepsake, zone: ZoneId) = if (k.lat != null && k.lon != null) sun(k.at, k.lat, k.lon) else byClock(k.at, zone)

    /** The moon's age as a share of its month: 0 new, 0.5 full. */
    fun moon(at: Long): Float { val m = (at / 86_400_000.0 - 10962.7597) / 29.530588861; return (m - kotlin.math.floor(m)).toFloat() }
    fun moonName(p: Float) = when { p < 0.03f || p > 0.97f -> "new moon"; p < 0.22f -> "crescent moon"; p < 0.28f -> "half moon"; p < 0.45f -> "nearly full moon"; p <= 0.55f -> "full moon"; p < 0.72f -> "waning moon"; p < 0.78f -> "half moon"; else -> "thin moon" }

    /** One heartbeat over its own length, [p] from 0 to 1: the two thumps you hear. */
    fun beat(p: Float): Float { fun hump(c: Float, w: Float) = exp(-((p - c) / w) * ((p - c) / w))
        return hump(0.10f, 0.05f) + 0.55f * hump(0.32f, 0.07f) }
}

/** A moment whose day has come round again. */
data class Back(val at: Long, val key: String, val text: String)

/** The words. Pure, so they are tested. */
object KeepTalk {
    private fun date(at: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()

    /** Today's moment from a week, a month, half a year or whole years ago. The longest ago wins. */
    fun back(all: List<Keepsake>, now: Long, zone: ZoneId): Back? {
        val today = date(now, zone)
        for (n in 50 downTo 1) back(all, zone, today.minusYears(n.toLong()), "${n}y", if (n == 1) "A year ago today" else "$n years ago today")?.let { return it }
        return back(all, zone, today.minusMonths(6), "6m", "Six months ago today") ?: back(all, zone, today.minusMonths(1), "1m", "A month ago today") ?: back(all, zone, today.minusWeeks(1), "1w", "A week ago today")
    }
    private fun back(all: List<Keepsake>, zone: ZoneId, day: LocalDate, key: String, said: String): Back? {
        // Of several that day, the one you said the most about.
        val k = all.filter { date(it.at, zone) == day }.maxByOrNull { it.note.length * 4 + (if (it.hasSound) 20 else 0) + (if (it.place.isNotBlank()) 5 else 0) } ?: return null
        val what = if (k.note.isNotBlank()) ": \u201c${short(k.note, 60)}\u201d" else " you kept a moment" + if (k.place.isNotBlank()) ", at ${k.place}." else "."
        return Back(k.at, "back:${k.at}:$key", "$said$what Want to see it?")
    }
    fun short(s: String, n: Int) = if (s.length <= n) s else s.take(n - 1).substringBeforeLast(' ', s.take(n - 1)).trimEnd() + "\u2026"

    /** What he says right after. Only what he really has. */
    fun kept(k: Keepsake): String {
        val with = listOfNotNull(k.song?.substringBefore(" \u00b7 ")?.let { "\u201c${short(it, 28)}\u201d" }, k.bpm?.let { "your heart at $it" })
        return if (with.isEmpty()) "Got it. I'm keeping this one." else "Got it. I'm keeping this one, with ${with.joinToString(" and ")}."
    }
    fun ago(at: Long, now: Long, zone: ZoneId): String {
        val d = ChronoUnit.DAYS.between(date(at, zone), date(now, zone))
        return when { d <= 0 -> "Today"; d == 1L -> "Yesterday"; d < 7 -> "$d days ago"; d < 14 -> "Last week"; d < 60 -> "${d / 7} weeks ago"; d < 365 -> "${d / 30} months ago"; d < 730 -> "A year ago"; else -> "${d / 365} years ago" }
    }
    /** The name you gave the nearest moment within [within] metres. */
    fun named(all: List<Keepsake>, lat: Double, lon: Double, within: Double = 150.0): String? = all.filter { it.place.isNotBlank() && it.lat != null && it.lon != null }
        .map { it.place to metres(lat, lon, it.lat!!, it.lon!!) }.filter { it.second <= within }.minByOrNull { it.second }?.first
    fun metres(a: Double, b: Double, c: Double, d: Double): Double { val r = PI / 180; val x = (d - b) * r * cos((a + c) / 2 * r); val y = (c - a) * r; return 6_371_000 * kotlin.math.sqrt(x * x + y * y) }
}
