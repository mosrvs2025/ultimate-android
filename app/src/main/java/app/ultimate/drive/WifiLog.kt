package app.ultimate.drive

import android.content.Context
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.cos

/**
 * One Wi-Fi network passed on a drive, put where the phone was when it heard it best (the router itself is somewhere near there).
 * [id] is a scrambled form of the router's address that only this phone can match again, [mhz] its channel, [seen] how often it was heard.
 */
data class WifiSpot(val id: String, val name: String, val lat: Double, val lon: Double, val dbm: Int, val atMs: Long, val mhz: Int = 0, val open: Boolean = false, val seen: Int = 1, val farM: Int = 0) {
    fun encode() = listOf(id, String.format(Locale.US, "%.5f", lat), String.format(Locale.US, "%.5f", lon), dbm, atMs, mhz, if (open) 1 else 0, seen, farM, name.replace(Regex("[\\t\\n\\r]"), " ")).joinToString("\t")
    val band get() = when (mhz) { in 2_400..2_500 -> "2.4 GHz"; in 4_900..5_924 -> "5 GHz"; in 5_925..7_200 -> "6 GHz"; else -> "" }
    /** Heard in places far apart, so it was moving too. */
    val moving get() = farM >= RoadRadio.FOLLOW_M && seen >= 3
    companion object {
        fun decode(l: String): WifiSpot? = runCatching { l.split('\t', limit = 10).let { f -> WifiSpot(f[0], f[9], f[1].toDouble(), f[2].toDouble(), f[3].toInt(), f[4].toLong(), f[5].toInt(), f[6] == "1", f[7].toInt(), f[8].toInt()) } }.getOrNull()
    }
}

/** Networks with the same name: one home's router and its extenders, or a chain of shops. */
data class WifiName(val name: String, val spots: List<WifiSpot>) {
    val best get() = spots.maxBy { it.dbm }
    val open get() = spots.any { it.open }
    val moving get() = spots.any { it.moving }
    val firstAt get() = spots.minOf { it.atMs }
}

/** What to show of a list of networks. Pure, so it is tested. */
enum class WifiFilter(val label: String) { All("All"), Strong("Strong"), Open("Open"), Moving("Moved with you"), Before("Passed before") }

object WifiMath {
    const val STRONG = -65

    fun filter(all: List<WifiSpot>, f: WifiFilter, before: Map<String, Int>) = when (f) {
        WifiFilter.All -> all; WifiFilter.Strong -> all.filter { it.dbm >= STRONG }; WifiFilter.Open -> all.filter { it.open }
        WifiFilter.Moving -> all.filter { it.moving }; WifiFilter.Before -> all.filter { it.id in before }
    }

    /** Named networks in the order they were passed; those that hide their name come last, together. */
    fun names(all: List<WifiSpot>, query: String = ""): List<WifiName> = all.groupBy { it.name.trim() }.map { (n, s) -> WifiName(n, s) }
        .filter { query.isBlank() || it.name.contains(query.trim(), true) }.sortedWith(compareBy<WifiName> { it.name.isBlank() }.thenBy { it.firstAt })

    /** Networks heard in one spot share a dot: everything within [metres] of the dot's first. */
    fun dots(all: List<WifiSpot>, metres: Double = 25.0): List<List<WifiSpot>> {
        val out = ArrayList<MutableList<WifiSpot>>()
        all.sortedBy { it.atMs }.forEach { s -> (out.firstOrNull { d -> abs(d[0].lat - s.lat) < 0.001 && abs(d[0].lon - s.lon) < 0.001 / cos(Math.toRadians(s.lat)).coerceAtLeast(0.1) && TripLog.metres(d[0].lat, d[0].lon, s.lat, s.lon) <= metres })?.add(s) ?: out.add(mutableListOf(s)) }
        return out
    }

    fun strength(dbm: Int) = when { dbm >= -55 -> "very strong"; dbm >= STRONG -> "strong"; dbm >= -78 -> "fair"; else -> "faint" }

    /** What is worth knowing about them, in a line or two. [before]: how many earlier drives each was heard on. */
    fun facts(all: List<WifiSpot>, before: Map<String, Int>): List<String> = buildList {
        if (all.isEmpty()) return@buildList
        val open = all.count { it.open }
        if (open > 0) add("$open had no password")
        val again = all.count { it.id in before }
        if (again > 0) add("$again you've passed on earlier drives")
        all.filter { it.name.isNotBlank() }.groupBy { it.name.trim() }.maxByOrNull { it.value.size }?.takeIf { it.value.size >= 4 }?.let { add("the most common name was ${it.key} (${it.value.size})") }
        dots(all, 150.0).maxByOrNull { it.size }?.takeIf { it.size >= 8 && it.size * 2 < all.size }?.let { add("the busiest spot had ${it.size} at once") }
    }
}

/** The lists, one private file for each drive, left out of backups. Only written while "Keep the list" is on. */
object WifiLog {
    private const val DRIVES = 200
    private fun dir(c: Context) = File(c.noBackupFilesDir, "drive-wifi")
    private fun files(c: Context) = dir(c).listFiles().orEmpty().mapNotNull { f -> f.name.toLongOrNull()?.let { it to f } }

    /** Hides the router's address behind a secret made on this phone, so the file can say "again" but not which router. */
    fun scramble(c: Context, address: String): String {
        val p = c.getSharedPreferences("drive_wifi", Context.MODE_PRIVATE)
        val salt = p.getString("salt", null) ?: UUID.randomUUID().toString().also { p.edit().putString("salt", it).apply() }
        return MessageDigest.getInstance("SHA-256").digest((salt + address).toByteArray()).take(6).joinToString("") { "%02x".format(it) }
    }

    @Synchronized fun save(c: Context, tripStart: Long, all: List<WifiSpot>) {
        if (all.isEmpty()) return
        dir(c).mkdirs(); File(dir(c), "$tripStart").writeText(all.joinToString("\n") { it.encode() })
        files(c).sortedByDescending { it.first }.drop(DRIVES).forEach { it.second.delete() }
    }
    @Synchronized fun read(c: Context, tripStart: Long): List<WifiSpot> = runCatching { File(dir(c), "$tripStart").readLines().mapNotNull(WifiSpot::decode) }.getOrDefault(emptyList())
    /** The drives that have a list. */
    fun kept(c: Context): Set<Long> = files(c).map { it.first }.toSet()
    /** On how many drives before [tripStart] each network was heard. */
    @Synchronized fun before(c: Context, tripStart: Long): Map<String, Int> = files(c).filter { it.first < tripStart }.flatMap { (t, _) -> read(c, t).map { it.id }.distinct() }.groupingBy { it }.eachCount()
    @Synchronized fun forget(c: Context, fromMs: Long, toMs: Long) = files(c).filter { it.first in fromMs..toMs }.forEach { it.second.delete() }
    @Synchronized fun clear(c: Context) { dir(c).deleteRecursively() }
}
