package app.ultimate.launcher

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/** When a space comes by itself. Only if you said so. */
internal sealed interface Comes {
    data object Never : Comes
    data object Car : Comes
    /** Between two times of day, in minutes after midnight. */
    data class Hours(val from: Int, val to: Int) : Comes
    /** At a place you named in Places. */
    data class At(val place: String, val name: String) : Comes
}

/** One of your home screens. [state] is everything that makes it look and work the way it does; the one you are in is as home is now, so its own is old. */
internal data class HomeSpace(val id: String, val name: String, val state: Map<String, String>, val comes: Comes = Comes.Never)

/** What the phone knows that can bring a space. */
internal data class SpaceSigns(val minute: Int, val car: Boolean = false, val place: String? = null)

/** All of them. [came] is the one that came by itself and is still being asked for, [from] the one you were in before it. */
internal data class SpaceBook(val all: List<HomeSpace> = emptyList(), val now: String = SpaceMath.FIRST, val came: String? = null, val from: String? = null) {
    val current: HomeSpace? get() = all.firstOrNull { it.id == now }
}

/** Several homes on one phone. Plain logic, tested without a phone. */
internal object SpaceMath {
    /** The home you already had. */
    const val FIRST = "home"
    const val MOST = 6
    const val NAME = 18
    fun tidy(name: String) = name.replace(Regex("\\s+"), " ").trim().take(NAME).trim()

    /** A new space: this home without its widgets, because one widget can't sit in two places. */
    fun fresh(state: Map<String, String>): Map<String, String> {
        val board = state["board"]?.takeIf { it != "-" }?.let { HomeBoard.decode(it) }?.filterNot { it is BoardItem.Widget }
        val desk = DeskPages.decode(state["desk"]); val lean = DeskPages.widgetIds(desk).fold(desk) { d, id -> DeskPages.dropWidget(d, id) }
        return state + mapOf("placed" to "", "board" to (board?.let { HomeBoard.encode(it) } ?: "-"), "desk" to DeskPages.encode(lean))
    }
    /** The widgets [state] holds. */
    fun widgets(state: Map<String, String>): Set<Int> = HomeWidgets.decode(state["placed"]).map { it.id }.toSet() +
        state["board"]?.takeIf { it != "-" }?.let { HomeBoard.decode(it) }.orEmpty().filterIsInstance<BoardItem.Widget>().map { it.id } + DeskPages.widgetIds(DeskPages.decode(state["desk"]))

    /** Adds one called [name] beside the one you are in, whose home is [state] now. The first time, that home becomes a space itself. */
    fun add(b: SpaceBook, name: String, state: Map<String, String>): SpaceBook? {
        val n = tidy(name).ifEmpty { return null }; val all = b.all.ifEmpty { listOf(HomeSpace(FIRST, "Home", state)) }; if (all.size >= MOST) return null
        val id = generateSequence(2) { it + 1 }.map { "s$it" }.first { i -> all.none { it.id == i } }
        return b.copy(all = all + HomeSpace(id, n, fresh(state)))
    }
    /** Into [id]; the one you leave keeps [state], home as it is now. */
    fun go(b: SpaceBook, id: String, state: Map<String, String>): SpaceBook? =
        if (id == b.now || b.all.none { it.id == id }) null else b.copy(all = b.all.map { if (it.id == b.now) it.copy(state = state) else it }, now = id)
    /** Never the one you are in. The last one left is just your home again. */
    fun remove(b: SpaceBook, id: String): SpaceBook {
        if (id == b.now || b.all.none { it.id == id }) return b
        val all = b.all.filter { it.id != id }; return b.copy(all = all, came = b.came?.takeIf { it != id }, from = b.from?.takeIf { it != id })
    }
    /** The space somebody means by [said]: its name, or the only one that begins like it or has it in it. The next one for nothing. */
    fun named(b: SpaceBook, said: String): HomeSpace? {
        fun n(s: String) = s.lowercase(java.util.Locale.ROOT).replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
        val t = n(said)
        if (t.isEmpty()) return after(b)
        return b.all.firstOrNull { n(it.name) == t } ?: b.all.filter { n(it.name).startsWith(t) || t.length > 2 && " $t " in " ${n(it.name)} " || n(it.name).length > 2 && " ${n(it.name)} " in " $t " }.singleOrNull() }
    fun after(b: SpaceBook): HomeSpace? = if (b.all.size < 2) null else b.all[(b.all.indexOfFirst { it.id == b.now } + 1).mod(b.all.size)]

    fun applies(c: Comes, s: SpaceSigns): Boolean = when (c) {
        Comes.Never -> false; Comes.Car -> s.car; is Comes.At -> s.place != null && s.place == c.place
        is Comes.Hours -> LivingLook.applies(When.Between(c.from, c.to), Signals(minuteOfDay = s.minute))
    }
    /** The car first, then a place, then the hour: the more particular one wins. */
    fun wanted(b: SpaceBook, s: SpaceSigns): String? = b.all.filter { applies(it.comes, s) }.minByOrNull { when (it.comes) { Comes.Car -> 0; is Comes.At -> 1; else -> 2 } }?.id

    /**
     * What should happen now: the book to keep, and the space to go to, if any. A space comes once when its moment begins and leaves when it ends.
     * If you go somewhere else meanwhile, you stay there.
     */
    fun look(b: SpaceBook, s: SpaceSigns): Pair<SpaceBook, String?> {
        val w = wanted(b, s); if (w == b.came) return b to null
        // You are still in the one that came, so it may be left again.
        val still = b.came != null && b.now == b.came
        if (w == null) return b.copy(came = null, from = null) to b.from.takeIf { f -> still && f != null && b.all.any { it.id == f } }
        // Something came earlier and you chose another: this new moment starts from where you are.
        val from = if (still) b.from else b.now
        return b.copy(came = w, from = from) to w.takeIf { it != b.now }
    }

    fun words(c: Comes, clock: (Int) -> String): String = when (c) { Comes.Never -> "Only when you pick it"; Comes.Car -> "Comes in the car"; is Comes.Hours -> "Comes from ${clock(c.from)} to ${clock(c.to)}"; is Comes.At -> "Comes at ${c.name}" }

    fun write(b: SpaceBook): String = JSONObject().put("now", b.now).putOpt("came", b.came).putOpt("from", b.from).put("all", JSONArray(b.all.map { s ->
        JSONObject().put("id", s.id).put("name", s.name).put("state", JSONObject().apply { s.state.forEach { (k, v) -> put(k, v) } }).apply { when (val c = s.comes) {
            Comes.Never -> Unit; Comes.Car -> put("comes", "car"); is Comes.Hours -> put("comes", "hours").put("a", c.from).put("b", c.to); is Comes.At -> put("comes", "at").put("place", c.place).put("placeName", c.name) } }
    })).toString()
    fun read(t: String?): SpaceBook = t?.let { runCatching {
        val o = JSONObject(it); val a = o.getJSONArray("all"); fun word(k: String) = if (o.has(k)) o.getString(k) else null
        val all = List(a.length()) { i -> a.getJSONObject(i).let { s -> val st = s.getJSONObject("state")
            HomeSpace(s.getString("id"), s.getString("name"), st.keys().asSequence().associateWith { k -> st.getString(k) }, when (s.optString("comes")) { "car" -> Comes.Car; "hours" -> Comes.Hours(s.getInt("a"), s.getInt("b")); "at" -> Comes.At(s.getString("place"), s.getString("placeName")); else -> Comes.Never }) } }
        SpaceBook(all, word("now") ?: FIRST, word("came"), word("from")).takeIf { b -> b.all.isEmpty() || b.current != null }
    }.getOrNull() } ?: SpaceBook()
}

/** Your spaces, kept on the phone for the person whose home it is. */
internal class HomeSpaces(app: Context, who: String) {
    private val prefs = app.getSharedPreferences(PeopleMath.file("launcher_spaces", who), Context.MODE_PRIVATE)
    private val _book = MutableStateFlow(SpaceMath.read(prefs.getString("book", null)))
    val book: StateFlow<SpaceBook> = _book
    /** In a car right now, as home already knows it. */
    @Volatile var car = false
    fun keep(b: SpaceBook) { if (b == _book.value) return; _book.value = b; prefs.edit().putString("book", SpaceMath.write(b)).commit() }
    companion object { /** Somebody asked to see them from elsewhere (Alfie, search). */ val asked = MutableStateFlow(false) }
}

/** For the watch: which space you are in, and each one's id, name and colour. Empty while there is only one home. */
internal fun LauncherRepo.spacesForWatch(): Pair<String, List<Triple<String, String, androidx.compose.ui.graphics.Color>>> { val b = spaces.book.value
    return b.now to b.all.takeIf { it.size > 1 }.orEmpty().map { s -> Triple(s.id, s.name, if (s.id == b.now) settings.value.ink else settingsOf(s.state).ink) } }

/** Steps into a space from elsewhere. Home says so, with the way back. */
internal fun LauncherRepo.goSpaceFromAfar(id: String): Boolean = goSpace(id).also { if (it) spaceCame.value = spaces.book.value.current?.name }
