package app.ultimate.room

import android.content.Context
import app.ultimate.ask.AskText
import java.io.File

/** Something a room scan saw: in which room, what it stands by, and when it was last there. */
data class Seen(val thing: RoomObject, val room: SavedRoom, val by: String?, val height: String?)

/**
 * "Where's my backpack?" out of the rooms you scanned. It only ever says where a scan saw it and when, because it may have moved since.
 * Pure but for [rooms].
 */
object WhereIs {
    /** The words people use, for the names the detector has. A phone isn't here: the one you ask is in your hand. */
    private val WORDS = mapOf(
        "backpack" to listOf("backpack", "back pack", "rucksack", "bookbag", "book bag", "bag"), "handbag" to listOf("handbag", "purse", "bag"), "suitcase" to listOf("suitcase", "luggage"),
        "laptop" to listOf("laptop", "macbook", "chromebook"), "remote" to listOf("remote", "remote control", "tv remote"), "keyboard" to listOf("keyboard"), "mouse" to listOf("mouse"),
        "umbrella" to listOf("umbrella"), "book" to listOf("book"), "bottle" to listOf("bottle", "water bottle"), "cup" to listOf("cup", "mug"), "bowl" to listOf("bowl"), "scissors" to listOf("scissors"),
        "hair drier" to listOf("hair dryer", "hair drier", "hairdryer", "blow dryer"), "teddy bear" to listOf("teddy bear", "teddy"), "vase" to listOf("vase"), "clock" to listOf("clock"),
        "potted plant" to listOf("plant", "potted plant"), "chair" to listOf("chair"), "couch" to listOf("couch", "sofa"), "tv" to listOf("tv", "television"))

    private val ASKING = Regex("^(?:where(?: ?s| is| are| did i (?:put|leave|lose|last see))|find|i lost|lost|i cant find|cant find|have you seen|did you see) (?:my |the |our |a )?(.+?)(?: at| again| now)?$")

    /** What [text] asks the whereabouts of, in the detector's names, or nothing when it isn't such a question. */
    fun asked(text: String, named: List<String> = emptyList()): List<String> {
        val what = ASKING.find(AskText.words(text).joinToString(" "))?.groupValues?.get(1) ?: return emptyList()
        // The whole of it has to be the thing: "where is my book club file" isn't about a book.
        return WORDS.filter { (_, w) -> w.any { it == what || it + "s" == what } }.keys.toList() + named.filter { n -> val a = plain(n); a == what || a + "s" == what || a == what + "s" || a.endsWith(" $what") }
    }
    private fun plain(name: String) = AskText.words(name).joinToString(" ").removePrefix("my ").removePrefix("the ")
    /** The same, with the things you named yourself in it. */
    fun asked(c: Context, text: String): List<String> = asked(text, if (ASKING.containsMatchIn(AskText.words(text).joinToString(" "))) names(c) else emptyList())
    @Volatile private var known: Pair<Int, List<String>>? = null
    private fun names(c: Context): List<String> { val v = RoomStore.changes; known?.takeIf { it.first == v }?.let { return it.second }
        return rooms(c).flatMap { r -> r.objects.filter { it.pin }.map { it.label } }.distinct().also { known = v to it } }

    /** Every one of [labels] the rooms know, the surest first: still there on the last look, then the latest seen. */
    fun find(labels: List<String>, rooms: List<SavedRoom>): List<Seen> = rooms.flatMap { r -> r.objects.filter { it.label in labels && RoomLabels.plausible(it, r.stats) }.map { Seen(it, r, by(it, r), height(it, r)) } }
        .sortedWith(compareBy<Seen> { it.thing.state != "here" }.thenByDescending { it.thing.lastAt }.thenByDescending { it.thing.seen })

    /** The things in [rooms] a person could lose, the latest seen first, each kind once. */
    fun losable(rooms: List<SavedRoom>): List<Seen> = find(WORDS.keys.filter { it !in FIXED } + rooms.flatMap { r -> r.objects.filter { it.pin }.map { it.label } }.distinct(), rooms).filter { it.thing.state == "here" }.distinctBy { it.thing.label }.sortedByDescending { it.thing.lastAt }
    private val FIXED = setOf("tv", "couch", "chair", "potted plant", "clock", "vase")

    /** The big thing nearest to it, when one is close enough to help. */
    internal fun by(o: RoomObject, r: SavedRoom): String? = beside(o.label, o.at, r.objects)
    fun beside(label: String, at: P3, all: List<RoomObject>): String? = all.filter { !it.pin && it.label != label && it.state == "here" && RoomLabels.radius(it.label) >= 0.7f }
        .map { it to kotlin.math.hypot(it.at.x - at.x, it.at.z - at.z) }.filter { it.second <= 1.6f + RoomLabels.radius(it.first.label) / 2 }.minByOrNull { it.second }?.first?.label?.let { if (it == "tv") "TV" else it }

    /** Where it was before, or where it nearly always is, in one line; null when it never moved. */
    fun habit(o: RoomObject): String? {
        val spots = o.was.mapNotNull { it.by }; val most = spots.groupingBy { it }.eachCount().maxByOrNull { it.value }
        return if (most != null && most.value >= 3 && most.value * 2 > o.was.size) "It's usually by the ${most.key}" else o.was.lastOrNull()?.by?.let { "Before that it was by the $it" }
    }
    /** What a scan found somewhere else than last time: "Backpack moved. It was by the bed". */
    fun moves(all: List<RoomObject>, now: Long): List<String> = all.filter { it.was.lastOrNull()?.to == now }.map { o -> "${o.label.replaceFirstChar { it.uppercase() }} moved" + o.was.last().by?.let { ". It was by the $it" }.orEmpty() }

    /** Roughly how high, only for things small enough for that to help. Scans are good to several centimetres, so only the ends are named. */
    internal fun height(o: RoomObject, r: SavedRoom): String? { if (RoomLabels.radius(o.label) > 0.4f) return null
        val h = o.at.y - (r.stats.floorY ?: return null); return when { h < 0.3f -> "near the floor"; h > 1.4f -> "up high"; else -> null } }

    /** "the bedroom", but a name that is a name stays one: "Mum's room". */
    fun the(name: String): String { val n = name.trim(); return if (n.first().isUpperCase() && n.drop(1).any { it.isUpperCase() } || n.contains('\'') || n.contains('’')) n else "the " + n.replaceFirstChar { it.lowercase() }.removePrefix("the ") }
    /** "In the bedroom, by the bed". */
    fun place(s: Seen): String {
        return "In ${the(s.room.name)}" + s.by?.let { ", by the $it" }.orEmpty() + s.height?.let { ", $it" }.orEmpty() }

    /** What Room scan opens with to show one thing: the room and the thing. */
    fun link(s: Seen) = "$LINK${s.room.id}/${s.thing.id}"
    fun unlink(source: String?): Pair<String, String>? = source?.takeIf { it.startsWith(LINK) }?.removePrefix(LINK)?.split('/')?.takeIf { it.size in 2..3 }?.let { it[0] to it[1] }
    /** The same, but he takes you there. */
    fun lead(s: Seen) = link(s) + "/go"
    fun leads(source: String?) = source?.startsWith(LINK) == true && source.endsWith("/go")
    private const val LINK = "room:"

    fun rooms(c: Context): List<SavedRoom> = File(c.filesDir, "rooms").let { if (it.isDirectory) RoomStore(it).list() else emptyList() }
}
