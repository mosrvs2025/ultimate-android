package app.ultimate.weather

import android.content.Context
import java.text.Normalizer
import java.util.Locale
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sqrt
import org.json.JSONObject

/** A place you can have the weather of. [people] in thousands. */
data class Town(val name: String, val region: String, val country: String, val lat: Double, val lon: Double, val people: Int = 1) {
    /** "Springfield, Illinois" here, "Lyon, France" abroad. */
    fun label(home: String = Locale.getDefault().country): String = listOf(name, if (country == home || country.isEmpty()) region else Locale("", country).getDisplayCountry(Locale.US)).filter { it.isNotBlank() }.distinct().joinToString(", ")
    fun line() = listOf(name, region, country, lat, lon, people).joinToString("\t") { it.toString().replace('\t', ' ').replace('\n', ' ') }
}

/** Towns of the world from GeoNames, on the phone, so naming where you are tells nobody. Pure but for [each]. */
object Towns {
    fun read(line: String): Town? { val p = line.split('\t'); if (p.size < 6) return null
        return Town(p[0].ifBlank { return null }, p[1], p[2], p[3].toDoubleOrNull()?.takeIf { it in -90.0..90.0 } ?: return null, p[4].toDoubleOrNull()?.takeIf { it in -180.0..180.0 } ?: return null, p[5].toIntOrNull() ?: 1) }
    /** All of them, the biggest first. Read again each time: it is wanted rarely, and 60,000 towns are a lot to keep. Empty in an edition without the list. */
    fun <T> each(c: Context, use: (Sequence<Town>) -> T): T = runCatching { c.assets.open("towns.txt").bufferedReader().useLines { l -> use(l.mapNotNull(::read)) } }.getOrElse { use(emptySequence()) }

    private val MARKS = Regex("\\p{M}+"); private val REST = Regex("[^\\p{L}\\p{N}]+")
    fun plain(s: String): String = (if (s.all { it.code < 128 }) s else Normalizer.normalize(s, Normalizer.Form.NFD).replace(MARKS, "")).lowercase(Locale.ROOT).replace(REST, " ").trim()

    private fun km(a: Town, lat: Double, lon: Double): Double { val dx = ((a.lon - lon + 540) % 360 - 180) * cos(Math.toRadians(lat)); return 111.2 * hypot(a.lat - lat, dx) }
    /** About how far a town reaches from its middle. */
    private fun reach(t: Town) = 1.0 + sqrt(t.people * 1000.0) / 150
    /** The town you are in or by, and whether you are in it. A big one reaches further. Null in the middle of nowhere. */
    fun near(towns: Sequence<Town>, lat: Double, lon: Double): Pair<Town, Boolean>? = towns.filter { kotlin.math.abs(it.lat - lat) < 0.7 }.map { it to km(it, lat, lon) }.filter { it.second <= 60 }.minByOrNull { (t, d) -> d - reach(t) }?.let { (t, d) -> t to (d <= reach(t) + 2) }

    /** While you type: names that begin like it, a full match first, and after a comma or a space the region or country. */
    fun like(towns: Sequence<Town>, typed: String, most: Int = 8): List<Town> { val q = plain(typed); if (q.length < 2) return emptyList(); val whole = ArrayList<Town>(); val some = ArrayList<Town>()
        for (t in towns) { val n = plain(t.name); if (n == q) { if (whole.size < most) whole += t } else if (n.startsWith(q)) { if (some.size < most) some += t } else if (q.startsWith("$n ") && belongs(t, q.substring(n.length + 1), false)) { if (whole.size < most) whole += t } }
        return (whole + some).take(most) }
    /** The one meant by a name said in full, with or without where it is: "Paris", "Paris Texas". The biggest when there are several. */
    fun find(towns: Sequence<Town>, said: String): Town? { val q = plain(said); if (q.length < 2) return null; return towns.firstOrNull { t -> val n = plain(t.name); n == q || q.startsWith("$n ") && belongs(t, q.substring(n.length + 1), true) } }
    private fun belongs(t: Town, rest: String, whole: Boolean): Boolean = listOf(plain(t.region), plain(Locale("", t.country).getDisplayCountry(Locale.US)), t.country.lowercase(Locale.ROOT)).any { it.isNotEmpty() && if (whole) it == rest else it.startsWith(rest) }

    /** Asked only when the list here doesn't have it, like a village or a postal code. Only what you typed goes out. */
    fun url(typed: String) = "https://geocoding-api.open-meteo.com/v1/search?count=8&language=en&format=json&name=" + java.net.URLEncoder.encode(typed.trim().take(60), "UTF-8")
    fun parse(text: String?): List<Town>? = runCatching { val a = JSONObject(text ?: return null).optJSONArray("results") ?: return emptyList()
        (0 until a.length()).map { a.getJSONObject(it) }.map { o -> Town(o.getString("name"), o.optString("admin1"), o.optString("country_code"), o.getDouble("latitude"), o.getDouble("longitude"), (o.optLong("population") / 1000).toInt().coerceAtLeast(1)) } }.getOrNull()
}
