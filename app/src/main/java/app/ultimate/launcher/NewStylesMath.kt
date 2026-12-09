package app.ultimate.launcher

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt

/**
 * Bubbles: every app as a round bubble on a honeycomb that spirals out from the middle (your favourites in the centre), panned with a
 * finger in any direction. Bubbles near the middle of the screen are full size and shrink towards the edges, like looking through a lens,
 * so many apps fit and the ones you are looking at are big.
 */
object BubbleMath {
    data class Cell(val q: Int, val r: Int)

    private val DIRS = listOf(Cell(1, 0), Cell(1, -1), Cell(0, -1), Cell(-1, 0), Cell(-1, 1), Cell(0, 1))

    /** The first [n] cells of a hexagonal spiral: the centre, then ring 1 (6 cells), ring 2 (12 cells) and so on. */
    fun spiral(n: Int): List<Cell> {
        if (n <= 0) return emptyList()
        val out = ArrayList<Cell>(n); out.add(Cell(0, 0))
        var ring = 1
        while (out.size < n) {
            // Start each ring at its bottom-left corner and walk its six sides.
            var c = Cell(DIRS[4].q * ring, DIRS[4].r * ring)
            for (side in 0 until 6) for (step in 0 until ring) {
                if (out.size == n) return out
                out.add(c); c = Cell(c.q + DIRS[side].q, c.r + DIRS[side].r)
            }
            ring++
        }
        return out
    }

    /** The ring a cell is on (0 for the centre). */
    fun ring(c: Cell): Int = (abs(c.q) + abs(c.r) + abs(c.q + c.r)) / 2

    /** Where a cell's centre sits, [pitch] apart, with the centre cell at (0, 0). */
    fun position(c: Cell, pitch: Float): Pair<Float, Float> = (pitch * (c.q + c.r / 2f)) to (pitch * (sqrt(3f) / 2f) * c.r)

    /**
     * How big a bubble [d] from the middle of the screen is drawn, where [radius] is the distance to the nearest screen edge: full size in
     * the middle 55%, shrinking smoothly to 30% at the edge, and gone a little past it.
     */
    fun scale(d: Float, radius: Float): Float {
        if (radius <= 0f) return 1f
        val t = d / radius
        return when {
            t <= 0.55f -> 1f
            t >= 1.15f -> 0f
            t >= 1f -> 0.3f * (1.15f - t) / 0.15f
            else -> { val u = (t - 0.55f) / 0.45f; 1f - 0.7f * (u * u * (3 - 2 * u)) }
        }
    }

    /** How far a bubble is pulled in towards the middle, so the shrunken ones at the edge close up instead of leaving gaps. */
    fun pull(d: Float, radius: Float): Float = if (radius <= 0f) d else d * (1f - 0.18f * ((d / radius - 0.55f) / 0.6f).coerceIn(0f, 1f))

    /** How far the honeycomb may be panned each way so its outer ring can reach the middle of the screen, and no further. */
    fun panLimit(n: Int, pitch: Float): Float = if (n <= 1) 0f else (spiral(n).maxOf { ring(it) }) * pitch

    /** The pan kept inside a circle of [limit]. */
    fun clampPan(x: Float, y: Float, limit: Float): Pair<Float, Float> {
        val d = hypot(x, y)
        return if (d <= limit || d == 0f) x to y else (x * limit / d) to (y * limit / d)
    }

    /** The order apps sit in, centre outwards: favourites first in their own order, then the rest as [rest] has them. */
    fun order(favourites: List<HomeApp>, rest: List<HomeApp>): List<HomeApp> {
        val fav = favourites.map { it.pkg }.toSet()
        return favourites + rest.filter { it.pkg !in fav }
    }

    /** Which app is nearest the middle of the screen given the pan, for its name under the honeycomb; -1 when there are none. */
    fun nearest(n: Int, pitch: Float, panX: Float, panY: Float): Int {
        var best = -1; var bestD = Float.MAX_VALUE
        spiral(n).forEachIndexed { i, c ->
            val (x, y) = position(c, pitch)
            val d = hypot(x + panX, y + panY)
            if (d < bestD) { bestD = d; best = i }
        }
        return best
    }
}

/**
 * Shelves: apps sorted into shelves you scroll sideways (Talk, Watch & listen, Photos, Get around, Money, Work, Games, Shop, Tools), so
 * there is nothing to organise. Each app is put on a shelf by the category it gives Android, or else by words in its name and package.
 * It is a guess and says so: anything it can't place goes on "Everything else".
 */
object ShelfMath {
    enum class Shelf(val title: String) {
        Talk("Talk"), Media("Watch & listen"), Photos("Photos & camera"), Travel("Get around"), Money("Money"),
        Work("Work & notes"), Games("Games"), Shop("Shop"), Tools("Tools"), Other("Everything else"),
    }

    // Android's ApplicationInfo.CATEGORY_* values (stable since API 26).
    private const val GAME = 0; private const val AUDIO = 1; private const val VIDEO = 2; private const val IMAGE = 3
    private const val SOCIAL = 4; private const val NEWS = 5; private const val MAPS = 6; private const val PRODUCTIVITY = 7

    private val WORDS: List<Pair<Shelf, List<String>>> = listOf(
        Shelf.Talk to listOf("messag", "chat", "whatsapp", "telegram", "signal", "messenger", "instagram", "facebook", "snapchat", "tiktok", "twitter", "threads", "discord", "slack", "reddit", "bumble", "tinder", "hinge", "linkedin", "dialer", "contacts", "phone", "mms", "teams", "zoom", "meet", "duo", "skype", "wechat", "line"),
        Shelf.Media to listOf("music", "spotify", "youtube", "netflix", "podcast", "audio", "video", "player", "tv", "prime", "hulu", "disney", "twitch", "soundcloud", "pandora", "radio", "plex", "hbo", "max", "audible", "kindle", "news"),
        Shelf.Photos to listOf("camera", "gallery", "photo", "lightroom", "snapseed", "vsco", "picsart", "lens", "editor"),
        Shelf.Travel to listOf("maps", "map", "uber", "lyft", "waze", "transit", "airbnb", "booking", "expedia", "airline", "flight", "trip", "travel", "doordash", "ubereats", "grubhub", "weather"),
        Shelf.Money to listOf("bank", "wallet", "pay", "venmo", "cash", "paypal", "zelle", "chase", "finance", "credit", "robinhood", "coinbase", "invest", "money", "wellsfargo", "citi"),
        Shelf.Work to listOf("mail", "gmail", "outlook", "calendar", "docs", "sheets", "slides", "office", "word", "excel", "drive", "notes", "keep", "notion", "todo", "tasks", "evernote", "onenote", "dropbox", "business", "authenticator"),
        Shelf.Games to listOf("game", "games", "play.games", "puzzle", "chess", "candy", "roblox", "minecraft"),
        Shelf.Shop to listOf("shop", "amazon", "ebay", "etsy", "walmart", "target", "costco", "store.app", "temu", "shein", "aliexpress", "instacart"),
        Shelf.Tools to listOf("settings", "clock", "calculator", "files", "file", "myfiles", "browser", "chrome", "firefox", "bing", "search", "assistant", "bixby", "health", "fitness", "wear", "galaxy", "smartthings", "vpn", "tailscale", "termux", "flashlight", "recorder", "scanner"),
    )

    /** The shelf for one app: Android's category when it gives one we use, else the first shelf whose words appear in its name or package. */
    fun shelfOf(label: String, pkg: String, category: Int): Shelf {
        when (category) {
            GAME -> return Shelf.Games; AUDIO, VIDEO, NEWS -> return Shelf.Media; IMAGE -> return Shelf.Photos
            SOCIAL -> return Shelf.Talk; MAPS -> return Shelf.Travel; PRODUCTIVITY -> return Shelf.Work
        }
        val words = label.lowercase().split(' ', '-', '_', '.', ':').filter { it.isNotEmpty() }
        val parts = pkg.lowercase().split('.').filter { it.isNotEmpty() && it !in setOf("com", "android", "app", "apps", "org", "net", "co", "google", "samsung", "sec", "mobile", "io") }
        // The name first (what you call it), then the package (who made it): "Business Suite" by Facebook is work, not chat.
        for (tokens in listOf(words, parts)) for ((shelf, keys) in WORDS) if (keys.any { k -> tokens.any { t -> t == k || (k.length >= 4 && t.startsWith(k)) } }) return shelf
        return Shelf.Other
    }

    data class Row(val title: String, val apps: List<HomeApp>, val shelf: Shelf?)

    /**
     * The shelves to show, in order: Favourites, then "New" (installed in the last [newDays] days, newest first), then each non-empty shelf
     * by size (biggest first), with "Everything else" always last. [categoryOf] gives an app's Android category (-1 when none).
     */
    fun rows(apps: List<HomeApp>, favourites: List<HomeApp>, now: Long, categoryOf: (HomeApp) -> Int, newDays: Int = 14): List<Row> {
        val out = ArrayList<Row>()
        if (favourites.isNotEmpty()) out.add(Row("Favourites", favourites, null))
        val fresh = apps.filter { it.installedAt > 0 && now - it.installedAt in 0..newDays * 86_400_000L }.sortedByDescending { it.installedAt }
        if (fresh.isNotEmpty()) out.add(Row("New", fresh, null))
        val by = apps.groupBy { shelfOf(it.label, it.pkg, categoryOf(it)) }
        by.filterKeys { it != Shelf.Other }.entries.sortedWith(compareByDescending<Map.Entry<Shelf, List<HomeApp>>> { it.value.size }.thenBy { it.key.ordinal })
            .forEach { (s, list) -> out.add(Row(s.title, list.sortedBy { it.label.lowercase() }, s)) }
        by[Shelf.Other]?.takeIf { it.isNotEmpty() }?.let { out.add(Row(Shelf.Other.title, it.sortedBy { a -> a.label.lowercase() }, Shelf.Other)) }
        return out
    }

    /** A shelf with only [max] - 1 apps or fewer keeps everything; a longer one gets a "+N" bubble at the end that opens the whole shelf. */
    fun cut(list: List<HomeApp>, max: Int): Pair<List<HomeApp>, Int> = if (list.size <= max) list to 0 else list.take(max - 1) to (list.size - (max - 1))
}

/** Pinch on the home screen to try another style: what counts as a pinch. */
object PinchMath {
    /** Two fingers that have drawn together to [zoom] of where they started (a pinch in) open the styles. */
    fun opens(zoom: Float): Boolean = zoom in 0.01f..0.72f
}
