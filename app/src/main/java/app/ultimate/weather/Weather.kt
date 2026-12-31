package app.ultimate.weather

import app.ultimate.fusion.Conditions
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import org.json.JSONArray
import org.json.JSONObject

enum class Air(val word: String) { Clear("Clear"), Part("Some clouds"), Cloudy("Cloudy"), Fog("Fog"), Drizzle("Drizzle"), Rain("Rain"), Snow("Snow"), Storm("Thunderstorm");
    val wet get() = this == Drizzle || this == Rain || this == Snow || this == Storm
    companion object { /** From the world's weather codes. */ fun of(code: Int) = when (code) { 0, 1 -> Clear; 2 -> Part; 3 -> Cloudy; 45, 48 -> Fog; in 51..57 -> Drizzle; in 61..67, in 80..82 -> Rain; in 71..77, 85, 86 -> Snow; in 95..99 -> Storm; else -> Part } }
}
data class Hour(val at: Long, val c: Double, val air: Air, /** In percent. */ val chance: Int?, val cloud: Int?, val wind: Double?, /** How hard it falls, 0 to 1, when the radar saw it. */ val force: Float? = null)
data class Day(val at: Long, val high: Double, val low: Double, val air: Air)
/** What the weather service said, and when. Temperatures are kept in Celsius. */
data class Weather(val at: Long, val c: Double, val feels: Double?, val air: Air, val cloud: Int?, val wind: Double?, val hours: List<Hour>, val days: List<Day>, /** The clock they live by there. */ val zone: String? = null, /** Millimetres in the last quarter of an hour. */ val fell: Double? = null, /** Every quarter of an hour for the next hours: when, and how many millimetres. */ val quarters: List<Pair<Long, Double>> = emptyList(), val now: Now? = null) {
    /** The sky at [t]: what was measured when that is close, the forecast otherwise, and null when neither says. */
    fun around(t: Long): Hour? { val h = said(t) ?: return null; val n = now?.takeIf { t in it.at - 5 * MIN..it.until } ?: return h; return h.copy(air = n.air, force = n.force, cloud = if (n.air.wet) maxOf(h.cloud ?: 90, 75) else h.cloud) }
    /** The same without what the radar or you say. */
    fun said(t: Long): Hour? = if (abs(t - at) < 45 * MIN) Hour(at, c, air, null, cloud, wind) else hours.minByOrNull { abs(it.at - t) }?.takeIf { abs(it.at - t) <= 60 * MIN }
    companion object { const val MIN = 60_000L; const val HOUR = 60 * MIN }
}

/** Everything about the weather that is not a screen: asking, reading, and saying it. Pure. */
object WeatherTalk {
    /** The place goes out rounded to about a kilometre, and nothing else does. */
    fun url(lat: Double, lon: Double) = "https://api.open-meteo.com/v1/forecast?latitude=${Conditions.roundForSending(lat)}&longitude=${Conditions.roundForSending(lon)}" +
        "&current=temperature_2m,apparent_temperature,weather_code,cloud_cover,wind_speed_10m,precipitation&minutely_15=precipitation&forecast_minutely_15=12&hourly=temperature_2m,weather_code,precipitation_probability,cloud_cover,wind_speed_10m" +
        "&daily=temperature_2m_max,temperature_2m_min,weather_code&timeformat=unixtime&timezone=auto&past_days=1&forecast_days=4"

    private fun JSONArray?.num(i: Int): Double? = if (this == null || i >= length() || isNull(i)) null else getDouble(i)
    fun parse(text: String?): Weather? = runCatching {
        val o = JSONObject(text ?: return null); val n = o.getJSONObject("current"); val h = o.getJSONObject("hourly"); val d = o.getJSONObject("daily"); val t = h.getJSONArray("time"); val dt = d.getJSONArray("time")
        fun now(k: String) = if (n.has(k) && !n.isNull(k)) n.getDouble(k) else null
        Weather(n.getLong("time") * 1000, now("temperature_2m") ?: return null, now("apparent_temperature"), Air.of(now("weather_code")?.toInt() ?: return null), now("cloud_cover")?.toInt(), now("wind_speed_10m"),
            (0 until t.length()).mapNotNull { i -> Hour(t.getLong(i) * 1000, h.getJSONArray("temperature_2m").num(i) ?: return@mapNotNull null, Air.of(h.getJSONArray("weather_code").num(i)?.toInt() ?: return@mapNotNull null), h.optJSONArray("precipitation_probability").num(i)?.toInt(), h.optJSONArray("cloud_cover").num(i)?.toInt(), h.optJSONArray("wind_speed_10m").num(i)) },
            (0 until dt.length()).mapNotNull { i -> Day(dt.getLong(i) * 1000, d.getJSONArray("temperature_2m_max").num(i) ?: return@mapNotNull null, d.getJSONArray("temperature_2m_min").num(i) ?: return@mapNotNull null, Air.of(d.getJSONArray("weather_code").num(i)?.toInt() ?: return@mapNotNull null)) }, o.optString("timezone").ifBlank { null }, now("precipitation"),
            o.optJSONObject("minutely_15")?.let { q -> val a = q.optJSONArray("time"); val r = q.optJSONArray("precipitation"); (0 until (a?.length() ?: 0)).mapNotNull { i -> (a!!.getLong(i) * 1000) to (r.num(i) ?: return@mapNotNull null) } }.orEmpty())
    }.getOrNull()

    /** Where people measure in Fahrenheit. */
    fun fahrenheit(l: Locale = Locale.getDefault()) = l.country in setOf("US", "PR", "GU", "VI", "AS", "BS", "BZ", "KY", "PW", "LR", "FM", "MH")
    fun deg(c: Double, f: Boolean) = "${(if (f) c * 9 / 5 + 32 else c).roundToInt()}°"
    private fun word(a: Air, day: Boolean) = if (a == Air.Clear && day) "Sunny" else a.word
    fun clock(t: Long, zone: ZoneId, h24: Boolean): String = Instant.ofEpochMilli(t).atZone(zone).let { z -> if (h24) z.format(DateTimeFormatter.ofPattern("HH:mm")) else z.format(DateTimeFormatter.ofPattern(if (z.minute == 0) "h a" else "h:mm a", Locale.US)) }

    /** What changes in the next twelve hours, when something worth knowing does. */
    fun next(w: Weather, now: Long, zone: ZoneId, h24: Boolean): String? {
        val here = w.around(now) ?: return null; val ahead = w.hours.filter { it.at > now && it.at <= now + 12 * Weather.HOUR }
        w.now?.takeIf { now <= it.until }?.let { n -> fun mins(t: Long) = (((t - now) / Weather.MIN).toInt() / 5 * 5).coerceAtLeast(5)
            if (here.air.wet) n.dryAt?.takeIf { it > now }?.let { return "Stops in about ${mins(it)} min" } else n.rainAt?.takeIf { it > now }?.let { return "${if (here.c <= 1.0) "Snow" else "Rain"} in about ${mins(it)} min" } }
        quarter(w, now)?.let { t -> return if (here.air.wet) "Dry around ${clock(t, zone, h24)}" else "${if (here.c <= 1.0) "Snow" else "Rain"} around ${clock(t, zone, h24)}" }
        fun likely(h: Hour) = h.air.wet && (h.chance ?: 100) >= 40
        return if (here.air.wet) ahead.firstOrNull { !it.air.wet }?.let { "Dry around ${clock(it.at, zone, h24)}" } else ahead.firstOrNull(::likely)?.let { "${it.air.word} around ${clock(it.at, zone, h24)}" }
    }
    /** When it starts or stops within the next hours, to the quarter of an hour. Two quarters have to agree. */
    private fun quarter(w: Weather, now: Long): Long? { val wet = w.around(now)?.air?.wet ?: return null; val l = w.quarters.filter { it.first > now }; if (w.quarters.isEmpty() || now - w.at > 60 * Weather.MIN) return null
        for (i in 0 until l.size - 1) if ((l[i].second >= 0.1) != wet && (l[i + 1].second >= 0.1) != wet) return l[i].first; return null }
    /** "54° in Springfield · Cloudy · Rain around 4 PM". [place]: "in Springfield". */
    fun line(w: Weather, now: Long, day: Boolean, f: Boolean, zone: ZoneId, h24: Boolean, place: String? = null): String? = w.around(now)?.let { h -> listOfNotNull(deg(h.c, f) + (place?.let { " $it" } ?: ""), word(h.air, day), next(w, now, zone, h24)).joinToString(" · ") }

    /** When the next rain or snow starts, if that is within [min] minutes and it is dry now. */
    fun soon(w: Weather, now: Long, min: Int = 90): Hour? = if (w.around(now)?.air?.wet != false) null else w.now?.takeIf { now <= it.until }?.rainAt?.takeIf { it > now && it <= now + min * Weather.MIN }?.let { t -> w.around(now)!!.let { it.copy(at = t, air = if (it.c <= 1.0) Air.Snow else Air.Rain) } } ?: w.hours.firstOrNull { it.at > now && it.at <= now + min * Weather.MIN && it.air.wet && (it.chance ?: 0) >= 55 }

    fun asks(text: String): Boolean = Regex("\\b(?:weather|forecast|umbrella|jacket|temperature outside)\\b|\\b(?:is it|will it|going to|gonna)\\b.*\\b(?:rain|snow|raining|snowing|storm|hot|cold|sunny|warm)\\b|how (?:hot|cold|warm) is it|\\b(?:sunset|sunrise)\\b|when does the sun|(?:phase|full) (?:of the )?moon|moon phase|full moon|moon tonight").containsMatchIn(text.lowercase()) &&
        // Those are about a gadget, a story or another place.
        !Regex("\\b(?:battery|phone|cpu|write|imagine|story|poem|song|oven|room)\\b|\\bweather (?:in|for|at) (?!the (?:morning|afternoon|evening)|here|my|today|tomorrow|tonight)").containsMatchIn(text.lowercase())

    private val WHERE = Regex("\\b(?:weather|forecast|temperature|hot|cold|warm|sunny|rain\\w*|snow\\w*|storm\\w*)\\b.*?\\b(?:in|for|at|near|over in) (.+)$")
    private val WHEN = Regex("\\s+(?:today|tomorrow|tonight|right now|now|like|this (?:morning|afternoon|evening|week|weekend)|at the moment|please)$"); private val MONTHS = java.time.Month.entries.map { it.name.lowercase() }.toSet()
    /** The other place a question about the weather names, as it was said. It still has to be a town. */
    fun where(text: String): String? { var t = text.lowercase().trim().trimEnd('?', '.', '!'); while (true) t = WHEN.find(t)?.let { t.substring(0, it.range.first) } ?: break
        return WHERE.find(t)?.groupValues?.get(1)?.trim()?.takeIf { it.length in 2..40 && it !in MONTHS && !Regex("(?:the|my|an?|here|this|that|\\d+) ?.*").matches(it) } }

    /** The answer to a question about the sky. [w] null: only what the clock and the place tell. Null when it can't know. */
    fun answer(text: String, w: Weather?, now: Long, day: Boolean, rise: Long?, set: Long?, moon: String, f: Boolean, zone: ZoneId, h24: Boolean, place: String? = null): String? {
        val t = text.lowercase()
        if ("moon" in t) return "$moon tonight."
        if (Regex("sunset|sun (?:go|goes|going) down|sun set").containsMatchIn(t)) return set?.let { "The sun ${if (it > now) "sets" else "set"} at ${clock(it, zone, h24)}." }
        if (Regex("sunrise|sun (?:come|comes|coming) up|sun rise").containsMatchIn(t)) return rise?.let { "The sun ${if (it > now) "comes up" else "came up"} at ${clock(it, zone, h24)}." }
        if (w == null) return null
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        if ("tomorrow" in t) return w.days.firstOrNull { Instant.ofEpochMilli(it.at + 12 * Weather.HOUR).atZone(zone).toLocalDate() == today.plusDays(1) }?.let { "Tomorrow: ${word(it.air, true).lowercase()}, ${deg(it.low, f)} to ${deg(it.high, f)}." }
        val here = w.around(now) ?: return null; val next = next(w, now, zone, h24)
        val high = w.days.firstOrNull { Instant.ofEpochMilli(it.at + 12 * Weather.HOUR).atZone(zone).toLocalDate() == today }
        if (Regex("rain|umbrella|snow|storm").containsMatchIn(t)) return when { here.air.wet -> "It's ${doing(here.air)} now.${next?.let { " $it." } ?: " I see no end to it in the next 12 hours."}"; next != null -> "Yes. $next."; else -> "I don't see any in the next 12 hours." }
        val feels = w.feels?.takeIf { abs(it - here.c) >= 2.5 && abs(now - w.at) < 90 * Weather.MIN }?.let { ", feels like ${deg(it, f)}" } ?: ""
        return "${deg(here.c, f)} and ${word(here.air, day).lowercase()}${place?.let { " $it" } ?: ""}$feels.${next?.let { " $it." } ?: ""}${high?.let { " High of ${deg(it.high, f)}, low of ${deg(it.low, f)}." } ?: ""}"
    }
    private fun doing(a: Air) = when (a) { Air.Snow -> "snowing"; Air.Drizzle -> "drizzling"; Air.Storm -> "storming"; else -> "raining" }
}
