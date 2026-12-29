package app.ultimate.launcher

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.core.Liquid
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/** Home as it was from [from] until [to]: every choice that makes it look and work the way it did. */
internal data class PastHome(val from: Long, val to: Long, val state: Map<String, String>)

/** The home you have, since when, and the ones before it, newest first. */
internal data class PastBook(val since: Long, val now: Map<String, String>, val old: List<PastHome> = emptyList())

/** What is worth keeping of how home used to be. Plain logic, tested without a phone. */
internal object PastMath {
    /** Shorter than this and you were only trying something. */
    const val LASTED = 10 * 60_000L
    const val MOST = 15
    const val DAYS = 60

    /** Home looks like [state] at [at]. [keep] writes down what was there however short it lasted, so going back can always be undone. */
    fun see(b: PastBook?, state: Map<String, String>, at: Long, keep: Boolean = false): PastBook {
        if (b == null || at < b.since) return PastBook(at, state, b?.old.orEmpty())
        if (b.now == state) return b
        val was = PastHome(b.since, at, b.now)
        // Back to one that is still on the list, which happens after trying something: it goes on from where it began.
        val same = b.old.firstOrNull { it.state == state }
        val old = (if (keep || was.to - was.from >= LASTED) listOf(was) else emptyList()) + b.old.filter { it.state != state && it.state != b.now }
        return PastBook(if (keep) at else same?.from ?: at, state, old.filter { at - it.to < DAYS * 86_400_000L }.take(MOST))
    }

    private val names = linkedMapOf(
        "homeStyle" to "home style", "favs" to "favourites", "favsShown" to "favourites", "favLayout" to "favourites", "dockIcons" to "favourites", "dockLabels" to "favourites",
        "dial" to "the dial", "smartDock" to "dock", "taskbar" to "dock", "dockPinned" to "dock", "dockHidden" to "dock", "placed" to "widgets and pages", "board" to "widgets and pages", "desk" to "widgets and pages",
        "cards" to "cards", "moments" to "cards", "arrange" to "where things sit", "accent" to "colours", "backdrop" to "background", "clock" to "clock", "showDate" to "clock", "clockLayout" to "clock",
        "face" to "letters", "iconShape" to "icons", "rail" to "letter rail", "railTicks" to "letter rail", "hidden" to "hidden apps", "drawerIcons" to "app list", "drawerShowIcons" to "app list", "drawerSort" to "app list",
        "swipeUp" to "gestures", "swipeDown" to "gestures", "doubleTap" to "gestures", "longPress" to "gestures", "searchShowsAll" to "search", "searchWeb" to "search", "searchEngine" to "search",
        "suggestions" to "suggestions", "liveLine" to "live line", "scenes" to "what changes by itself", "rules" to "living looks", "tilt" to "effects", "toys" to "effects", "effects" to "effects",
    )
    /** In words, what is not the same in [a] and [b], the most noticeable first. Something only one of them knew about isn't a difference. */
    fun differs(a: Map<String, String>, b: Map<String, String>): List<String> = names.filter { (k, _) -> a[k] != null && b[k] != null && a[k] != b[k] }.values.distinct()

    /** "Until yesterday, 21:40". */
    fun until(at: Long, now: Long, zone: ZoneId = ZoneId.systemDefault(), h24: Boolean = true): String {
        val t = Instant.ofEpochMilli(at).atZone(zone); val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate(); val hour = t.format(DateTimeFormatter.ofPattern(if (h24) "HH:mm" else "h:mm a"))
        val day: LocalDate = t.toLocalDate(); return "Until " + when (val d = ChronoUnit.DAYS.between(day, today)) { 0L -> hour; 1L -> "yesterday, $hour"; in 2L..6L -> t.format(DateTimeFormatter.ofPattern("EEEE")) + ", $hour"; else -> t.format(DateTimeFormatter.ofPattern("MMMM d")).also { check(d != 0L) } }
    }
    fun lasted(ms: Long): String { val m = ms / 60_000; val n = { x: Long, w: String -> "for $x $w" + (if (x == 1L) "" else "s") }; return when { m < 1 -> "for a moment"; m < 60 -> n(m, "minute"); m < 60 * 24 -> n(m / 60, "hour"); else -> n(m / 1440, "day") } }

    private fun json(m: Map<String, String>) = JSONObject().apply { m.forEach { (k, v) -> put(k, v) } }
    private fun map(o: JSONObject) = o.keys().asSequence().associateWith { o.getString(it) }
    fun write(b: PastBook): String = JSONObject().put("since", b.since).put("now", json(b.now)).put("old", JSONArray(b.old.map { JSONObject().put("from", it.from).put("to", it.to).put("state", json(it.state)) })).toString()
    fun read(s: String?): PastBook? = s?.let { runCatching { val o = JSONObject(it); val a = o.getJSONArray("old"); PastBook(o.getLong("since"), map(o.getJSONObject("now")), List(a.length()) { i -> a.getJSONObject(i).let { h -> PastHome(h.getLong("from"), h.getLong("to"), map(h.getJSONObject("state"))) } }) }.getOrNull() }
}

/** Remembers how home was, by looking now and then. Kept on the phone, for the person whose home it is. */
internal class HomePast(private val app: Context, who: String) {
    private val prefs = app.getSharedPreferences(PeopleMath.file("launcher_past", who), Context.MODE_PRIVATE)
    /** Each space has its own past (see [HomeSpaces]). */
    private var key = "book"
    private val _book = MutableStateFlow(PastMath.read(prefs.getString(key, null)))
    /** You are in [space] now. */
    @Synchronized fun turn(space: String) { val k = if (space == SpaceMath.FIRST) "book" else "book:$space"; if (k == key) return; key = k; _book.value = PastMath.read(prefs.getString(k, null)) }
    fun forget(space: String) = prefs.edit().remove("book:$space").apply()
    val book: StateFlow<PastBook?> = _book
    /** The favourites were the phone's own guess until now; written down before you choose your own. */
    @Synchronized fun guessed(favs: List<String>) { _book.value?.let { b -> if (b.now["favs"] == GUESSED && favs.isNotEmpty()) _book.value = b.copy(now = b.now + ("favs" to favs.joinToString(","))) } }
    @Synchronized fun see(state: Map<String, String>, at: Long = System.currentTimeMillis(), keep: Boolean = false) {
        val b = PastMath.see(_book.value, state, at, keep); if (b == _book.value) return
        _book.value = b; prefs.edit().putString(key, PastMath.write(b)).apply()
    }
    companion object { /** Favourites nobody chose yet. An empty list is one you emptied yourself. */ const val GUESSED = "-" }
}

/** How home was before ([book]), each as a small picture of itself, and one tap to go back. */
internal fun LazyListScope.pastItems(repo: LauncherRepo, apps: List<HomeApp>, cards: CardData, s: LauncherSettings, book: PastBook?, back: Int?, onBack: (PastHome) -> Unit) {
    item { PastTop(s, book, back, onBack) }
    if (book == null) return
    items(book.old, key = { it.to }) { p -> PastCard(repo, apps, cards, s, book, p) { onBack(p) } }
}

/** [back]: you just went back, and so many widgets couldn't come along. */
@Composable
private fun PastTop(s: LauncherSettings, book: PastBook?, back: Int?, onBack: (PastHome) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("When you change something, home remembers how it was. The last ${PastMath.MOST} are here, on this phone only.", color = Liquid.dim, fontSize = 14.sp, lineHeight = 19.sp)
        if (back != null) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(s.ink.copy(alpha = 0.14f)).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Home is back how it was." + when (back) { 0 -> ""; 1 -> " One widget has to be added again."; else -> " $back widgets have to be added again." }, Modifier.weight(1f), color = Color.White, fontSize = 15.sp, lineHeight = 20.sp)
            book?.old?.firstOrNull()?.let { p -> Chip("Undo", false, s.ink) { onBack(p) } }
        }
        if (book?.old.isNullOrEmpty()) Text("Nothing here yet. Change something on home, and tomorrow you can go back to today.", color = Color.White, fontSize = 15.sp, lineHeight = 21.sp, modifier = Modifier.padding(top = 12.dp))
    }
}

@Composable
private fun PastCard(repo: LauncherRepo, apps: List<HomeApp>, cards: CardData, s: LauncherSettings, book: PastBook, p: PastHome, onBack: () -> Unit) {
    val then = remember(p) { repo.settingsOf(p.state) }; val favs = remember(p, apps) { repo.favouritesOf(p.state) }; val now = remember(p) { System.currentTimeMillis() }; val c = androidx.compose.ui.platform.LocalContext.current
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color(0xFF141B24)).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
        HomePreview(repo, apps, favs, then, cards, emptyList(), 0.3f, description = "Home as it was")
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(PastMath.until(p.to, now, h24 = when (s.clock) { ClockStyle.H24 -> true; ClockStyle.H12 -> false; else -> android.text.format.DateFormat.is24HourFormat(c) }), color = Color.White, fontSize = 17.sp)
            Text("Like this " + PastMath.lasted(p.to - p.from), color = Liquid.dim, fontSize = 13.sp)
            val d = PastMath.differs(p.state, book.now); if (d.isNotEmpty()) Text("Different: " + d.take(4).joinToString(", ") + if (d.size > 4) " and ${d.size - 4} more" else "", color = Liquid.dim, fontSize = 13.sp, lineHeight = 18.sp)
            Spacer(Modifier.height(4.dp)); Chip("Go back to this", true, s.ink, onBack)
        }
    }
}
