package app.ultimate.left

import app.ultimate.ask.AskText
import app.ultimate.drive.TripLog
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** What sort of thing it is, and the words people call it by. */
enum class ThingKind(val words: Set<String>) {
    Buds(setOf("earbud", "earbuds", "buds", "bud", "headphones", "headphone", "headset", "earphones", "earphone", "airpods", "airpod")),
    Watch(setOf("watch", "smartwatch", "ring", "band", "tracker")),
    Car(setOf("car", "truck", "van", "vehicle")),
    Speaker(setOf("speaker", "soundbar")),
    Computer(setOf("laptop", "computer", "tablet", "pc", "macbook", "ipad")),
    Phone(setOf("phone")),
    Other(emptySet());

    companion object {
        /** From what the device says it is ([major] and [device] are Android's BluetoothClass numbers), then from its name. */
        fun of(major: Int, device: Int, name: String): ThingKind {
            val n = AskText.words(name).toSet()
            fun named(k: ThingKind) = n.any { it in k.words } || k == Buds && AskText.plain(name).let { "buds" in it || "airpods" in it }
            return when {
                device == 0x0420 -> Car
                named(Buds) -> Buds
                major == 0x0700 || named(Watch) -> Watch
                named(Speaker) || device == 0x0414 || device == 0x041C -> Speaker
                named(Car) -> Car
                major == 0x0400 && device in setOf(0x0404, 0x0408, 0x0418) -> Buds
                major == 0x0100 || named(Computer) -> Computer
                major == 0x0200 -> Phone
                else -> Other
            }
        }
    }
}

/** A place the phone was: [accuracy] in metres, [at] when Android measured it. */
data class Spot(val lat: Double, val lon: Double, val accuracy: Int, val at: Long)

/**
 * Something that connects to the phone, and where the phone was when it last let go. Only the newest is kept: this is not a history.
 * [links]: which of Bluetooth's two kinds of link are up (1 classic, 2 low energy). Watches and earbuds often use both, and drop one while the other stays.
 * [on]: connected, as far as the phone has heard. [since]: when that last changed. [spot] belongs to the last time it disconnected, at [leftAt].
 */
data class Thing(val address: String, val name: String, val kind: ThingKind, val on: Boolean = false, val since: Long = 0, val spot: Spot? = null, val leftAt: Long = 0, val links: Int = 0)

object LeftThings {
    fun connected(all: List<Thing>, t: Thing, now: Long, link: Int = 0): List<Thing> {
        val old = all.firstOrNull { it.address == t.address } ?: t
        return put(all, old.copy(name = t.name, kind = t.kind, on = true, since = if (old.on) old.since else now, links = old.links or link))
    }

    /** It let go at [now]. The old place goes at once: an old place with a new time would send you to the wrong spot. */
    fun left(all: List<Thing>, t: Thing, now: Long) = put(all, t.copy(on = false, since = now, leftAt = now, spot = null, links = 0))

    /** One link of [address] went down. Null: another is still up, so it is still connected. [link] 0: Android didn't say which, so take its word that it left. */
    fun unlinked(all: List<Thing>, address: String, link: Int): List<Thing>? {
        val t = all.firstOrNull { it.address == address } ?: return null
        val rest = if (link == 0) 0 else t.links and link.inv()
        return if (!t.on || rest == 0) null else all.map { if (it === t) t.copy(links = rest) else it }
    }

    /** Adds the place found a moment after it let go at [leftAt], unless something has happened to it since. */
    fun placed(all: List<Thing>, address: String, leftAt: Long, spot: Spot) = all.map { if (it.address == address && it.leftAt == leftAt && !it.on) it.copy(spot = spot) else it }

    private fun put(all: List<Thing>, t: Thing) = listOf(t) + all.filter { it.address != t.address }

    /** A connection heard before the phone last started, or with Bluetooth off, is over, whatever was written down. */
    fun settled(all: List<Thing>, bootAt: Long, bluetooth: Boolean) = all.map { if (it.on && (!bluetooth || it.since < bootAt)) it.copy(on = false, links = 0) else it }

    /** Whether a place measured [ageMs] before the thing let go still says where it was. */
    fun fresh(spot: Spot, leftAt: Long, maxAgeMs: Long = 2 * 60_000L, maxAccuracy: Int = 200) = leftAt - spot.at <= maxAgeMs && spot.accuracy <= maxAccuracy

    /** Things people lose that never connect to a phone, so the answer is that it can't know. */
    private val SILENT = setOf("key", "keys", "wallet", "purse", "glasses", "sunglasses", "remote", "passport", "umbrella", "charger")
    /** Whether [text] names a sort of thing worth asking about here. "My resume" isn't one: that's a file. */
    fun speaksOf(text: String) = AskText.words(text).any { w -> w in SILENT || ThingKind.entries.any { w in it.words } }

    private val PLAINLY = Regex("^(?:where(?:s| is| are| did i (?:put|leave|lose))|find|i lost|lost|i cant find|cant find|have you seen) my (?:\\p{L}+ )?(\\p{L}+)$")
    /** "Where did I put my earphones" needs no guessing. Your car isn't here: its parking spot answers that. */
    fun plainly(text: String) = PLAINLY.find(AskText.words(text).joinToString(" "))?.groupValues?.get(1)?.let { w -> listOf(ThingKind.Buds, ThingKind.Watch, ThingKind.Speaker).any { w in it.words } } == true

    private val ASKING = Regex("^(where|wheres|find|lost|locate|i lost|i cant find|cant find|did i leave|when did)\\b")
    private val PLAIN = setOf("galaxy", "samsung", "the", "my", "pro", "ultra", "plus", "le", "bluetooth", "of", "s", "is", "are", "where", "find", "phone", "home")

    /** Whether [text] asks where one of [all] is, by its own name ("where are my Bose"). */
    fun asked(text: String, all: List<Thing>): Boolean { val t = AskText.plain(text).trim(); return ASKING.containsMatchIn(t) && named(t, all).isNotEmpty() }

    private fun named(text: String, all: List<Thing>): List<Thing> {
        val w = AskText.words(text).toSet()
        val hits = all.map { t -> t to AskText.words(t.name).count { it in w && it !in PLAIN && it.length > 1 } }
        val best = hits.maxOfOrNull { it.second } ?: 0
        return if (best == 0) emptyList() else hits.filter { it.second == best }.map { it.first }
    }

    /** The things a question means, newest first. Null: it named something there is none of ([topic]: words the question reader didn't know, like "keys"). Everything, when it named nothing in particular. */
    fun find(text: String, all: List<Thing>, topic: List<String> = emptyList()): List<Thing>? {
        val newest = all.sortedByDescending { maxOf(it.since, it.leftAt) }
        val w = AskText.words(text).toSet()
        val kinds = ThingKind.entries.filter { k -> w.any { it in k.words } }
        named(text, newest).let { n -> val m = if (kinds.isEmpty()) n else n.filter { it.kind in kinds }; if (m.isNotEmpty()) return m }
        if (kinds.isEmpty()) return if (topic.isEmpty() && w.none { it in SILENT }) newest else null
        return newest.filter { it.kind in kinds }.ifEmpty { null }
    }

    private val COMPASS = listOf("north", "north-east", "east", "south-east", "south", "south-west", "west", "north-west")
    /** Which way [to] is from [from], in words. */
    fun way(from: Spot, to: Spot): String {
        val a = Math.toRadians(from.lat); val b = Math.toRadians(to.lat); val d = Math.toRadians(to.lon - from.lon)
        val deg = (Math.toDegrees(atan2(sin(d) * cos(b), cos(a) * sin(b) - sin(a) * cos(b) * cos(d))) + 360) % 360
        return COMPASS[((deg + 22.5) / 45).toInt() % 8]
    }
    fun metres(a: Spot, b: Spot) = TripLog.metres(a.lat, a.lon, b.lat, b.lon)
    /** Too close to tell apart from where you are. */
    fun here(a: Spot, b: Spot) = metres(a, b) <= maxOf(60, a.accuracy + b.accuracy)
    /** "350 ft", "1.2 mi", "80 m", "3 km". */
    fun distance(m: Double, miles: Boolean): String {
        fun tidy(v: Double) = if (v >= 10) "${Math.round(v)}" else String.format(java.util.Locale.getDefault(), "%.1f", v)
        return if (miles) { if (m < 305) "${Math.round(m * 3.28084 / 50) * 50} ft" else "${tidy(m / 1609.344)} mi" } else if (m < 1000) "${Math.round(m / 10) * 10} m" else "${tidy(m / 1000)} km"
    }

    fun encode(all: List<Thing>): String = JSONArray().apply { all.forEach { t -> put(JSONObject().put("a", t.address).put("n", t.name).put("k", t.kind.name).put("on", t.on).put("since", t.since).put("left", t.leftAt).put("links", t.links)
        .apply { t.spot?.let { put("lat", it.lat).put("lon", it.lon).put("acc", it.accuracy).put("fix", it.at) } }) } }.toString()

    fun decode(s: String): List<Thing> = runCatching { val a = JSONArray(s); (0 until a.length()).mapNotNull { i -> runCatching { val o = a.getJSONObject(i)
        Thing(o.getString("a"), o.getString("n"), ThingKind.entries.firstOrNull { it.name == o.optString("k") } ?: ThingKind.Other, o.optBoolean("on"), o.optLong("since"),
            if (o.has("lat")) Spot(o.getDouble("lat"), o.getDouble("lon"), o.getInt("acc"), o.getLong("fix")) else null, o.optLong("left"), o.optInt("links")) }.getOrNull() } }.getOrDefault(emptyList())
}
